"""Drive the app on an emulator by its visible text.

ui.py step...

  tap=TEXT wait=TEXT gone=TEXT   TEXT is a regex matching the whole label
  type=TEXT                      into the field just tapped
  back  scroll  right            scroll moves down one screen, right moves a wide table along
  launch                         restart the app
  net=on|off                     Wi-Fi and mobile data
  theme=light|dark               before launch: changing it restarts the screen
  shot=NAME  texts               screenshot; list what is on screen
  reset=QUERY                    reset the mock, e.g. reset=stage=half&red=101
  log                            print the mock's write log
  writes=A,B                     wait until the write log is exactly A,B (writes= for none)

Only finds what is on screen, so scroll first. Any step that fails takes a
screenshot and exits 1. Screenshots go to $MT_UI_OUT, never the repo.
"""
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.request
import xml.etree.ElementTree as ET

SDK = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Library/Android/sdk")
ADB = f"{SDK}/platform-tools/adb"
OUT = os.environ.get("MT_UI_OUT") or os.path.join(tempfile.gettempdir(), "mt-ui-check")
PKG = "com.missingtable.scorer.local"
TIMEOUT = int(os.environ.get("MT_UI_TIMEOUT", 25))


def adb(*args):
    return subprocess.run([ADB, *args], capture_output=True, timeout=60, check=True).stdout


def pick_emulator():
    """Never a phone: a plugged-in device may hold a scorer's real data."""
    if not os.environ.get("ANDROID_SERIAL", "").startswith("emulator-"):
        found = re.findall(r"^(emulator-\d+)\tdevice$", adb("devices").decode(), re.M)
        if not found:
            sys.exit("no emulator running")
        os.environ["ANDROID_SERIAL"] = found[0]


def dump():
    """Every node as (attributes, [x1, y1, x2, y2]); empty if the dump failed."""
    raw = adb("exec-out", "uiautomator dump /dev/tty").decode(errors="replace")
    i, j = raw.find("<?xml"), raw.rfind("</hierarchy>")
    if i < 0 or j < 0:
        return []
    return [(n.attrib, list(map(int, re.findall(r"\d+", n.get("bounds")))))
            for n in ET.fromstring(raw[i:j + 12]).iter("node")]


def nodes():
    return [(t, box) for a, box in dump() for t in {a.get("text"), a.get("content-desc")} - {"", None}]


def shot(name):
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, f"{name}.png")
    with open(path, "wb") as f:
        f.write(adb("exec-out", "screencap -p"))
    print("shot", path)


def fail(message):
    print("FAILED", message)
    shot("failed")
    sys.exit(1)


def find(pattern, want=True):
    end = time.time() + TIMEOUT
    while True:
        seen = nodes()
        hits = [n for n in seen if re.fullmatch(pattern, n[0], re.S)]
        if seen and bool(hits) == want:
            return hits
        if time.time() > end:
            fail(f"{'no' if want else 'still'} {pattern!r}; on screen: {[n[0] for n in seen]}")


def tap(pattern):
    x1, y1, x2, y2 = find(pattern)[-1][1]
    adb("shell", f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")


def type_into(pattern, text):
    """Wait for focus first: right after boot it lags, and the text lands in the last field."""
    end = time.time() + TIMEOUT
    while True:
        x1, y1, x2, y2 = find(pattern)[-1][1]
        if any(a.get("focused") == "true" and b[0] <= x1 and b[1] <= y1 and b[2] >= x2 and b[3] >= y2
               and a.get("class") == "android.widget.EditText" for a, b in dump()):
            adb("shell", f"input text '{text}'")
            return
        if time.time() > end:
            fail(f"{pattern!r} never took focus")
        tap(pattern)


def mock(path, method="GET"):
    req = urllib.request.Request("http://127.0.0.1:8000/_mock/" + path, method=method)
    return json.loads(urllib.request.urlopen(req, timeout=5).read())


def writes():
    """live/substitution -> substitution, lineup/1 -> lineup, DELETE -> delete."""
    return ["delete" if m == "DELETE" else p.removeprefix("live/").split("/")[0]
            for m, p, _ in mock("log") if m != "GET"]


def expect_writes(value):
    want = [w for w in value.split(",") if w]
    end = time.time() + TIMEOUT
    while (got := writes()) != want:
        if time.time() > end or got[:len(want)] != want[:len(got)]:
            fail(f"writes: wanted {want}, got {got}")
        time.sleep(0.3)
    print("writes", got)


def step(kind, value, tapped):
    if kind == "tap":
        tap(value)
    elif kind == "wait":
        find(value)
    elif kind == "gone":
        find(value, want=False)
    elif kind == "type":
        type_into(tapped, value)
    elif kind == "back":
        adb("shell", "input keyevent 4")
    elif kind == "scroll":
        adb("shell", "input swipe 540 1900 540 500 300")
    elif kind == "right":
        adb("shell", "input swipe 950 850 150 850 300")
    elif kind == "launch":
        adb("shell", f"am force-stop {PKG}; am start -n {PKG}/com.missingtable.scorer.MainActivity")
    elif kind == "net":
        state = {"on": "enable", "off": "disable"}[value]
        adb("shell", f"svc wifi {state}; svc data {state}")
    elif kind == "theme":
        adb("shell", "cmd uimode night " + {"light": "no", "dark": "yes"}[value])
    elif kind == "shot":
        shot(value)
    elif kind == "texts":
        print([n[0] for n in nodes()])
    elif kind == "reset":
        mock("reset?" + value, "POST")
    elif kind == "log":
        for method, path, body in mock("log"):
            print(method, path, {k: v for k, v in (body or {}).items() if k != "client_event_id"})
    elif kind == "writes":
        expect_writes(value)
    else:
        sys.exit(f"unknown step {kind!r}\n{__doc__}")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    pick_emulator()
    last_tap = None
    for arg in sys.argv[1:]:
        name, _, rest = arg.partition("=")
        step(name, rest, last_tap)
        if name == "tap":
            last_tap = rest
