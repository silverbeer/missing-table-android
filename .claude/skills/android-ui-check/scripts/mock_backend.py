"""Mock of the missing-table API for emulator checks. Loopback only.

Match 900, Mock Home (players 101-115) v Mock Away (201-215). Any sign-in works.

Control: POST /_mock/reset?stage=scheduled|first|half|second|pens&red=<player_id>&checks=ok|clean|fail&cup=1
         cup=1 makes it a tournament match, which adds the Scouting tab.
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


def reset(stage="first", red=None, checks="ok", cup=None, rating="ok"):
    S.clear()
    S.update(next=1000, events=[], log=[], seen=set(), checks=checks, cup=cup, rating=rating, kicks=[], shootout=None,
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
    if stage == "pens":
        S["clock"].update(kickoff_time=ago(110), halftime_start=ago(65), second_half_start=ago(53))
        S["shootout"] = ago(3)
        S["kicks"] = [{"id": 500 + i, "match_id": MATCH, "event_type": "penalty_kick", "team_id": t,
                       "penalty_scored": ok, "created_at": ago(2)}
                      for i, (t, ok) in enumerate([(HOME, True), (AWAY, True), (HOME, False), (AWAY, True)])]
    if red:
        event("red_card", team_id=int(red) // 100, player_id=int(red), match_minute=12)


def status():
    c = S["clock"]
    return "completed" if c["match_end_time"] else "live" if c["kickoff_time"] else "scheduled"


def summary():
    return {"id": MATCH, "match_date": now().date().isoformat(), "scheduled_kickoff": now().isoformat(),
            "home_team_id": HOME, "away_team_id": AWAY, "home_team_name": "Mock Home", "away_team_name": "Mock Away",
            "home_score": 0, "away_score": 0, "season_id": 1, "age_group_id": 1, "age_group_name": "U15",
            "match_type_name": "League", "match_type_id": 1, "can_manage": True, "match_status": status(),
            **({"tournament_id": 1} if S["cup"] else {})}


def live():
    pitch = [e for e in S["events"] if e["event_type"] in
             ("substitution", "position_change", "red_card", "yellow_card")]
    return {"match_id": MATCH, "match_status": status(), "home_score": 0, "away_score": 0, "half_duration": 45,
            "home_team_id": HOME, "away_team_id": AWAY, "home_team_name": "Mock Home", "away_team_name": "Mock Away",
            "age_group_name": "U15", "recent_events": S["events"][::-1][:50], "pitch_events": pitch, **S["clock"],
            **({"shootout_start": S["shootout"], "shootout_best_of": 5, "shootout_eligible": True,
                "shootout_kicks": S["kicks"]} if S["shootout"] else {})}


def rating_row(rank, tid, team, rating, conf, conf_rank, tier, mp=12, w=7, d=3, l=2, move=(None, None),
               badges=(), comparable=True):
    return {"rank": rank, "team_id": tid, "team": team, "club_logo_url": None, "rating": rating,
            "rank_change_7d": move[0], "rating_change_7d": move[1], "w": w, "d": d, "l": l, "mp": mp,
            "conference": conf, "registered_division": None, "conference_rank": conf_rank, "tier": tier,
            "badges": list(badges), "xconf_mp": 4, "comparable_nationally": comparable}


def power_rating(q):
    """GET /api/rankings: national with tiers, or by conference; the pro list at U16 up."""
    if S["rating"] == "fail":
        return ({"detail": "The Power Rating is unavailable right now"}, 503)
    age, listing = q.get("age_group", "U15"), q.get("listing", "homegrown")
    base = {"league": "Homegrown", "age_group": age, "season": "2026-2027", "listing": listing,
            "conferences": ["Northeast", "Florida"], "tiers": [], "teams": [], "unranked": [],
            "run": {"id": 13, "computed_at": "2026-12-20T10:00:04Z", "matches_counted": 410},
            "movement_since": {"run_id": 9, "computed_at": "2026-12-13T10:00:02Z"},
            "publication": {"national": True, "reason": None},
            "coverage": {"min_matches": 6, "note": "410 matches rated across 8 conferences."}}
    if S["rating"] == "empty":
        return ({**base, "run": None, "movement_since": None, "publication": None, "coverage": None,
                 "reason": "No Power Rating has been run for this age group yet."},)
    tiers = [{"key": "elite", "label": "Elite", "min": 1700}, {"key": "contender", "label": "Contender", "min": 1600},
             {"key": "above_average", "label": "Above average", "min": 1500}]
    if listing == "pro_academy":
        return ({**base, "view": "national", "tiers": tiers, "conferences": ["Pro Player Pathway"], "teams": [
            rating_row(1, 701, "Pro Academy FC", 1720, "Pro Player Pathway", 1, "elite", move=(0, 6)),
            rating_row(2, 702, "City Pro Academy", 1655, "Pro Player Pathway", 2, "contender", move=(1, 11))]},)
    teams = [
        rating_row(1, 1, "Mock Home", 1742, "Northeast", 1, "elite", mp=14, w=11, d=2, l=1, move=(2, 18)),
        rating_row(2, 2, "Mock Away", 1688, "Northeast", 2, "contender", move=(-1, -9), badges=["provisional"]),
        rating_row(3, 3, "Harbour FC", 1604, "Florida", 1, "contender", move=(0, 0)),
        rating_row(4, 4, "Valley United Academy of Football", 1517, "Florida", 2, "above_average", mp=9, w=4, d=2,
                   l=3, move=(None, None), badges=["low_cross_conference"]),
        rating_row(5, 5, "Riverside SC", 1462, "Northeast", 3, None, move=(-2, -21)),
        rating_row(None, 6, "Island Rovers", 1530, "Northeast", 4, None, comparable=False)]
    unranked = [{"team_id": 7, "team": "Late Starters", "conference": "Florida", "mp": 4, "needed": 6},
                {"team_id": 8, "team": "New Club", "conference": None, "registered_division": "West", "mp": 2,
                 "needed": 6}]
    if q.get("view") == "conference":
        teams = sorted(teams, key=lambda t: (t["conference"], t["conference_rank"]))
        return ({**base, "view": "conference", "teams": [{**t, "rank": None, "tier": None} for t in teams],
                 "unranked": unranked},)
    return ({**base, "view": "national", "tiers": tiers, "teams": teams, "unranked": unranked},)


def power_rating_team(tid, q):
    """GET /api/rankings/teams/{id}: why it is rated there. Team 7 has no rated match."""
    if S["rating"] == "fail":
        return ({"detail": "The Power Rating is unavailable right now"}, 503)
    if tid == 7:
        return ({"team": "Late Starters", "in_run": False, "reason": "No rated match in this run yet."},)

    def mv(i, day, opp, res, gf, ga, exp, delta, after, opp_r, comp="League", doubled=False, pf=None, pa=None):
        return {"match_id": 900 + i, "match_date": day, "opponent_id": 50 + i, "opponent": opp, "result": res,
                "goals_for": gf, "goals_against": ga, "penalties_for": pf, "penalties_against": pa, "expected": exp,
                "delta": delta, "competition": comp, "rating_after": after, "opponent_rating": opp_r,
                "doubled": doubled}
    deltas = [mv(1, "2026-09-06", "Mock Away", "W", 2, 1, 0.5, 30.0, 1530, 1500, doubled=True),
              mv(2, "2026-09-20", "Riverside SC", "W", 4, 0, 0.54, 79.6, 1610, 1495, doubled=True),
              mv(3, "2026-10-04", "Harbour FC", "D", 1, 1, 0.61, -6.6, 1603, 1540, comp="MLS NEXT Fest", pf=4, pa=5),
              mv(4, "2026-12-06", "Valley United Academy of Football", "W", 3, 0, 0.62, 139.0, 1742, 1517)]
    return ({"team": "Mock Home", "listing": "homegrown", "in_run": True, "rating": 1742, "rank": 1,
             "conference": "Northeast", "conference_rank": 1, "badges": ["provisional"], "ranked": True,
             "needed": None, "mp": 14, "w": 11, "d": 2, "l": 1, "start_rating": 1500,
             "sos": {"rating": 1513, "rank": 3, "of": 19, "scope": "conference"},
             "biggest_movers": sorted(deltas, key=lambda m: -abs(m["delta"]))[:3], "deltas": deltas,
             "unrated": [{"match_id": 990, "match_date": "2026-08-29", "opponent_id": 99, "opponent": "Springfield SYC",
                          "result": "L", "goals_for": 0, "goals_against": 5, "competition": "Copa Rayados East Coast",
                          "reason": "untracked_tournament", "reason_text": "Not a rated tournament"}],
             "history": [{"run_id": 7, "computed_at": "2026-11-29T10:00:00Z", "rating": 1603},
                         {"run_id": 9, "computed_at": "2026-12-13T10:00:00Z", "rating": 1724},
                         {"run_id": 13, "computed_at": "2026-12-20T10:00:00Z", "rating": 1742}]},)


def table():
    rows = [("Mock Home", 8, 6, 1, 1, 19, 7, 2, "WWDWW"), ("Mock Away", 8, 5, 2, 1, 15, 8, 0, "WDWLW"),
            ("Harbour FC", 7, 3, 1, 3, 11, 12, -1, "LWDLW"), ("Valley United", 8, 0, 2, 6, 4, 22, 0, "LLDLL")]
    return {"standings": [
        {"team": n, "team_id": i + 1, "played": p, "wins": w, "draws": d, "losses": lo, "goals_for": gf,
         "goals_against": ga, "goal_difference": gf - ga, "points": 3 * w + d, "position_change": mv,
         "form": list(f), "points_per_match": round((3 * w + d) / p, 2)}
        for i, (n, p, w, d, lo, gf, ga, mv, f) in enumerate(rows)]}


def past(i, home, away, hs, as_):
    names = {HOME: "Mock Home", AWAY: "Mock Away", 3: "Harbour FC"}
    return {"id": 700 + i, "match_date": f"2026-10-{i + 1:02d}", "home_team_id": home, "away_team_id": away,
            "home_team_name": names[home], "away_team_name": names[away], "home_score": hs, "away_score": as_,
            "season_name": "2026-2027", "match_type_id": 1, "match_type_name": "Flex" if i % 2 else "League"}


def preview():
    return {"home_team_id": HOME, "away_team_id": AWAY, "has_qop_data": True,
            "home_qop_rank": 4, "home_qop_rank_change": 2, "away_qop_rank": 9, "away_qop_rank_change": -3,
            "home_team_recent": [past(1, HOME, 3, 2, 0), past(2, 3, HOME, 1, 1), past(3, HOME, 3, 0, 1)],
            "away_team_recent": [past(4, AWAY, 3, 0, 2), past(5, 3, AWAY, 0, 3)],
            "common_opponents": [{"opponent_id": 3, "opponent_name": "Harbour FC",
                                  "home_team_matches": [past(1, HOME, 3, 2, 0)],
                                  "away_team_matches": [past(4, AWAY, 3, 0, 2)]}],
            "head_to_head": [past(6, HOME, AWAY, 2, 1), past(7, AWAY, HOME, 1, 1)]}


def matchup():
    def side(team, name, form):
        return {"dossier": {"team": {"id": team, "name": name, "pro_academy": team == HOME},
                            "age_group": {"id": 1, "name": "U15"}, "totals": {"played": 8},
                            "conferences": [{"division": {"id": 1, "name": "Northeast"}, "position": team,
                                             "table_size": 12, "wins": 5, "draws": 2, "losses": 1,
                                             "gf_per_game": 2.1, "ga_per_game": 1.0}],
                            "form": [{"match_id": i, "result": r} for i, r in enumerate(form)]}, "badges": []}
    return {"home": side(HOME, "Mock Home", "WWDLW"), "away": side(AWAY, "Mock Away", "LWWDL")}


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
                 "api/age-groups": [{"id": 1, "name": "U15"}, {"id": 2, "name": "U16"}], "api/match-types": [{"id": 1, "name": "League"}],
                 "api/match-types/available": [{"id": 1, "name": "League", "has_standings": True, "in_division": 4}],
                 "api/leagues": [{"id": 1, "name": "Homegrown"}], "api/table": table(),
                 "api/divisions": [{"id": 1, "name": "Northeast", "league_id": 1}],
                 "api/divisions/available": [{"id": 1, "name": "Northeast", "league_id": 1}],
                 f"api/matches/preview/{HOME}/{AWAY}": preview(),
                 "api/users/me/team-follows": {"follows": []}, "api/motw": {"motw": None, "picks": []},
                 "api/users/me/notification-preferences": {"preferences": {}}}
        if p in fixed:
            return (fixed[p],)
        if p == "api/rankings":
            return power_rating(q)
        if r := re.fullmatch(r"api/rankings/teams/(\d+)", p):
            return power_rating_team(int(r[1]), q)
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
        if p == "matchup":
            return (matchup(),)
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
