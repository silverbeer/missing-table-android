"""Mock of the missing-table API for emulator checks. Loopback only.

Match 900, Mock Home (players 101-115) v Mock Away (201-215). Any sign-in works.

Control: POST /_mock/reset?stage=scheduled|first|half|second&red=<player_id>&checks=ok|clean|fail
Writes:  GET /_mock/log  (every mutating call and /checks read, in arrival order)
"""
import json
import re
import threading
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

MATCH, HOME, AWAY = 900, 1, 2
LOCK = threading.Lock()
CODES = ["GK", "LCB", "CB", "RCB", "LWB", "LCM", "CDM", "RCM", "RWB", "LST", "RST"]
NAMES = ["Keeper K", "Omar P", "Nico R", "Lucas B", "Theo W", "Sam D", "Eli F", "Max H", "Declan M",
         "Josh A", "Jack C", "Gabe T", "Benjamin S", "Ravi N", "Finn O"]
S = {}


def now():
    return datetime.now(timezone.utc)


def roster(team):
    return [{"id": team * 100 + i + 1, "team_id": team, "jersey_number": i + 1, "display_name": n,
             "first_name": n.split()[0], "last_name": n.split()[1], "positions": []}
            for i, n in enumerate(NAMES)]


def lineup(team):
    return {"match_id": MATCH, "team_id": team, "formation_name": "3-5-2",
            "positions": [{"player_id": team * 100 + i + 1, "position": c} for i, c in enumerate(CODES)]}


def event(kind, **kw):
    S["next"] += 1
    e = {"id": S["next"], "match_id": MATCH, "event_type": kind, "message": kind,
         "created_at": now().isoformat(), **kw}
    S["events"].append(e)
    return e


def reset(stage="first", red=None, checks="ok"):
    S.clear()
    S.update(next=1000, events=[], log=[], seen=set(), checks=checks,
             lineups={HOME: lineup(HOME), AWAY: lineup(AWAY)},
             clock={"kickoff_time": None, "halftime_start": None, "second_half_start": None,
                    "match_end_time": None})
    ago = lambda m: (now() - timedelta(minutes=m)).isoformat()
    if stage == "first":
        S["clock"]["kickoff_time"] = ago(20)
    if stage == "half":
        S["clock"].update(kickoff_time=ago(50), halftime_start=ago(4))
    if stage == "second":
        S["clock"].update(kickoff_time=ago(75), halftime_start=ago(30), second_half_start=ago(18))
    if red:
        event("red_card", team_id=int(red) // 100, player_id=int(red), match_minute=12)


def status():
    c = S["clock"]
    return "completed" if c["match_end_time"] else "live" if c["kickoff_time"] else "scheduled"


def summary():
    return {"id": MATCH, "match_date": now().date().isoformat(), "scheduled_kickoff": now().isoformat(),
            "home_team_id": HOME, "away_team_id": AWAY, "home_team_name": "Mock Home", "away_team_name": "Mock Away",
            "home_score": 0, "away_score": 0, "season_id": 1, "age_group_id": 1, "age_group_name": "U15",
            "match_type_name": "League", "match_type_id": 1, "can_manage": True, "match_status": status()}


def live():
    pitch = [e for e in S["events"] if e["event_type"] in
             ("substitution", "position_change", "red_card", "yellow_card")]
    return {"match_id": MATCH, "match_status": status(), "home_score": 0, "away_score": 0, "half_duration": 45,
            "home_team_id": HOME, "away_team_id": AWAY, "home_team_name": "Mock Home", "away_team_name": "Mock Away",
            "age_group_name": "U15", "recent_events": S["events"][::-1][:50], "pitch_events": pitch, **S["clock"]}


def checks():
    stage = {"scheduled": "kickoff", "completed": "full_time"}.get(status())
    if S["checks"] == "clean" or stage is None:
        return {"stage": stage, "warnings": []}
    p = lambda i: {"player_id": 100 + i, "jersey_number": i, "name": NAMES[i - 1]}
    if stage == "kickoff":
        w = [("short_lineup", HOME, "Mock Home", "Only 10 starters in the lineup.", []),
             ("sent_off_last_match", HOME, "Mock Home", "Sent off in the last match:", [p(9)]),
             ("a_brand_new_code", AWAY, "Mock Away", "A check this app has never heard of.", [])]
    else:
        w = [("no_minutes", HOME, "Mock Home", "In the squad with no minutes:", [p(13), p(14)]),
             ("minutes_total", AWAY, "Mock Away", "Team minutes do not add up.", [])]
    return {"stage": stage, "warnings": [
        {"code": c, "team_id": t, "team_name": n, "message": m, "players": pl} for c, t, n, m, pl in w]}


class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def out(self, body, code=200):
        data = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def handle_any(self):
        n = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(n) if n else b""
        try:
            body = json.loads(raw) if raw else {}
        except ValueError:
            body = {}
        u = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        with LOCK:
            self.out(*self.route(self.command, u.path.strip("/"), q, body))

    do_GET = do_POST = do_PUT = do_PATCH = do_DELETE = handle_any

    def route(self, m, p, q, body):
        if p == "_mock/reset":
            reset(**q)
            return ({"ok": True, "status": status()},)
        if p == "_mock/log":
            return (S["log"],)
        if p in ("api/auth/login", "api/auth/refresh"):
            return ({"access_token": "mock", "refresh_token": "mock",
                     "expires_at": int(now().timestamp()) + 86400},)
        if p == "api/auth/me":
            return ({"user": {"id": "mock-user", "email": "mock@example.com",
                              "profile": {"username": "mock", "role": "admin", "display_name": "Mock Scorer"}}},)
        if p == "api/matches":
            return ([summary()],)
        if p == f"api/matches/{MATCH}":
            return (summary(),)
        season = {"id": 1, "name": "2026-2027", "is_current": True,
                  "start_date": "2026-08-01", "end_date": "2027-07-31"}
        fixed = {"api/current-season": season, "api/seasons": [season],
                 "api/age-groups": [{"id": 1, "name": "U15"}], "api/match-types": [{"id": 1, "name": "League"}],
                 "api/match-types/available": [{"id": 1, "name": "League"}],
                 "api/users/me/team-follows": {"follows": []}, "api/motw": {"motw": None, "picks": []},
                 "api/users/me/notification-preferences": {"preferences": {}}}
        if p in fixed:
            return (fixed[p],)
        if r := re.fullmatch(r"api/teams/(\d+)/roster", p):
            return ({"roster": roster(int(r[1]))},)
        if r := re.fullmatch(rf"api/matches/{MATCH}/(.+)", p):
            return self.match_route(m, r[1], body)
        if m == "GET" and re.search(r"(leagues|divisions|tournaments|available)$", p):
            return ([],)
        return ({"detail": "Not Found"}, 404)

    def match_route(self, m, p, body):
        if p == "live":
            return (live(),)
        if p == "checks":
            S["log"].append(["GET", "checks", {"mode": S["checks"], "status": status()}])
            return ({"detail": "mock failure"}, 500) if S["checks"] == "fail" else (checks(),)
        if r := re.fullmatch(r"lineup/(\d+)", p):
            team = int(r[1])
            if m == "PUT":
                S["log"].append([m, p, body])
                S["lineups"][team] = {"match_id": MATCH, "team_id": team, **body}
            return (S["lineups"].get(team),)
        if p.startswith("suspension-risk/"):
            return ({"previous_match": None, "players": []},)
        if m not in ("POST", "DELETE"):
            return ({"detail": "Not Found"}, 404)
        S["log"].append([m, p, body])
        cid = body.get("client_event_id")
        if cid and cid in S["seen"]:
            return ({"replay": True},)
        S["seen"].add(cid)
        common = {k: body.get(k) for k in ("team_id", "match_minute", "extra_time")}
        if p == "live/substitution":
            gone = {e["player_id"] for e in S["events"] if e["event_type"] == "red_card"}
            if {body["player_in_id"], body["player_out_id"]} & gone:
                return ({"detail": "sent off"}, 409)
            event("substitution", player_id=body["player_in_id"], player_out_id=body["player_out_id"], **common)
        elif p == "live/position":
            event("position_change", player_id=body["player_id"], position=body["position"], **common)
        elif p == "live/card":
            event(body["card_type"], player_id=body.get("player_id"), **common)
        elif p == "live/clock":
            at = body.get("occurred_at") or now().isoformat()
            key = {"start_first_half": "kickoff_time", "start_halftime": "halftime_start",
                   "start_second_half": "second_half_start", "end_match": "match_end_time"}.get(body["action"])
            if key and not S["clock"][key]:
                S["clock"][key] = at
            cleared = {"cancel_halftime": ("halftime_start", "second_half_start"),
                       "cancel_second_half": ("second_half_start",)}.get(body["action"], ())
            for key in cleared:
                S["clock"][key] = None
        elif r := re.fullmatch(r"live/events/(\d+)", p):
            S["events"] = [e for e in S["events"] if e["id"] != int(r[1])]
        elif p == "live/reopen":
            S["clock"]["match_end_time"] = None
        return ({"ok": True},)


if __name__ == "__main__":
    reset()
    ThreadingHTTPServer(("127.0.0.1", 8000), H).serve_forever()
