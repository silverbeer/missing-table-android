#!/usr/bin/env bash
# Emulator checks against the mock API. See ../SKILL.md.
#   check.sh start | red-card | half-time | offline | table-offline | rating | looks | stop
# `start` records what it started in $MT_UI_OUT; `stop` ends only that.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../../../.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
PKG=com.missingtable.scorer.local
PORT=5580   # console port for an emulator booted here, so its serial is known
tmp="${TMPDIR:-/tmp}"
export MT_UI_OUT="${MT_UI_OUT:-${tmp%/}/mt-ui-check}"
mkdir -p "$MT_UI_OUT"

ui() { python3 "$HERE/ui.py" "$@"; }
running_emulator() { "$ADB" devices | awk '$1 ~ /^emulator-/ && $2 == "device" {print $1; exit}'; }
mock_up() { curl -sf -m 2 -o /dev/null http://127.0.0.1:8000/_mock/log; }

wait_for() { # wait_for SECONDS WHAT COMMAND...
  local end=$((SECONDS + $1)) what=$2; shift 2
  until "$@"; do
    ((SECONDS < end)) || { echo "timed out waiting for $what (logs in $MT_UI_OUT)" >&2; exit 1; }
    sleep 0.5
  done
}
booted() { [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; }

start_mock() {
  if mock_up; then echo "mock already running"; return; fi
  if lsof -nP -iTCP:8000 -sTCP:LISTEN >/dev/null; then
    echo "port 8000 is in use, probably by the real backend. Stop it first, or ask its owner." >&2
    exit 1
  fi
  nohup python3 "$HERE/mock_backend.py" >"$MT_UI_OUT/mock.log" 2>&1 &
  echo $! >"$MT_UI_OUT/mock.pid"
  wait_for 10 "the mock API" mock_up
}

start_emulator() {
  ANDROID_SERIAL="$(running_emulator)"
  if [ -z "$ANDROID_SERIAL" ]; then
    local avd="${MT_AVD:-$("$EMULATOR" -list-avds | head -1)}"
    [ -n "$avd" ] || { echo "no AVD: create a phone in Android Studio" >&2; exit 1; }
    ANDROID_SERIAL="emulator-$PORT"
    nohup "$EMULATOR" -avd "$avd" -port "$PORT" -no-window -no-audio -no-boot-anim \
      >"$MT_UI_OUT/emulator.log" 2>&1 &
    echo "$ANDROID_SERIAL" >"$MT_UI_OUT/emulator.serial"
  fi
  export ANDROID_SERIAL
  echo "using $ANDROID_SERIAL"
}

cmd_start() {
  start_mock
  start_emulator   # boots while gradle builds
  if [ -z "${JAVA_HOME:-}" ]; then
    export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
  fi
  (cd "$REPO" && ./gradlew -q assembleLocalDebug)
  wait_for 180 "the emulator to boot" booted
  # The package service can come up after boot is reported, so retry.
  wait_for 60 "the app to install" \
    "$ADB" install -r "$REPO/app/build/outputs/apk/local/debug/app-local-debug.apk"
}

# Signed in with empty app data, so an earlier run's queue can't leak in.
fresh() { # fresh RESET_QUERY
  ui net=on "reset=$1"
  "$ADB" shell pm clear "$PKG" >/dev/null
  ui launch tap=Username type=mock tap=Password type=mock back "tap=Sign in" "gone=Sign in"
}

cmd_red_card() {
  fresh stage=first
  ui "tap=Mock Home vs Mock Away" "tap=Score live" tap=CARD "wait=Which team\?" "tap=Mock Home" tap=RED \
    "wait=Who got the card\?" "tap=Keeper K" writes=card "gone=Who got the card\?" \
    tap=SUB "wait=10 on the pitch.*" shot=red-card-short "tap=Cancel subs"
  # One tap on the timeline takes it back.
  ui "tap=Delete event" writes=card,delete tap=SUB "wait=Lucas B" "gone=10 on the pitch.*" "tap=Cancel subs"
  # Short of a keeper, a defender goes in goal.
  ui "reset=stage=first&red=101" "wait=red_card" tap=SUB "wait=10 on the pitch.*" "tap=4" "wait=empty" \
    shot=red-card-picker "tap=GK" "wait=#4 Lucas B → GK" "tap=DONE.*" writes=position shot=red-card-done log
}

cmd_half_time() {
  fresh stage=first
  # 20 minutes in is too early: it asks, and "Keep playing" writes nothing.
  ui "tap=Mock Home vs Mock Away" "tap=Score live" "tap=HALF-TIME" "wait=Go to half-time\?" shot=half-time-confirm \
    "tap=Keep playing" "gone=Go to half-time\?" writes= \
    "tap=HALF-TIME" "tap=Half-time" "tap=Undo" writes=clock,clock "wait=HALF-TIME"
  # Switching two players during the break: one write per player.
  ui "reset=stage=half" "wait=Half-time.*left" tap=SWITCH "wait=Tap two players to switch them." \
    "tap=5" "wait=#5 .*now tap.*" "tap=9" "wait=#5 Theo W → RWB" shot=half-time-switch \
    "tap=DONE.*" writes=position,position shot=half-time-done log
}

cmd_offline() {
  trap 'ui net=on' EXIT
  fresh stage=second
  ui "tap=Mock Home vs Mock Away" "tap=Score live" "wait=END MATCH" net=off \
    tap=SUB "tap=4" "wait=ON for #4 Lucas B \(RCB\)" "tap=12" "tap=.*stays on at RWB.*" \
    "wait=.*Declan M goes off.*" "tap=DONE.*" "wait=3 pending.*" writes= shot=offline-queued
  # Back online the queue drains in order: the sub, then the moves.
  ui net=on "gone=.*pending.*" writes=substitution,position,position shot=offline-synced log
}

# No signal on the Table tab: it says so, and Try again loads it once there is.
cmd_table_offline() {
  trap 'ui net=on' EXIT
  fresh stage=scheduled
  # Nothing loaded yet.
  ui "wait=Mock Home vs Mock Away" net=off tap=Table "wait=Couldn't load the table" shot=table-offline \
    "tap=Try again" "wait=Couldn't load the table" net=on "tap=Try again" "wait=Harbour FC" \
    "gone=Couldn't load the table" shot=table-online
  # Filters loaded, then the signal goes: U15's table must not sit under U16.
  # A read on the dead connection can take the app's whole 30s timeout to fail.
  MT_UI_TIMEOUT=60 ui net=off "tap=U16" "gone=Harbour FC" "wait=Couldn't load the table" net=on "tap=Try again" "wait=Harbour FC" writes=
}

# The Power Rating: the list, a team's details, how it works; then the
# empty and failed states. Light, then dark.
cmd_rating() {
  trap 'ui theme=light' EXIT
  local t
  for t in light dark; do
    fresh "stage=scheduled"
    ui "theme=$t" launch tap=Rating "tap=See the Power Rating" "wait=Place 1, Mock Home.*" "shot=$t-rating-national" \
      "tap=By conference" "wait=Choose a conference" "shot=$t-rating-conference" \
      "tap=U16" "tap=Pro academies" "wait=.*Pro Academy FC.*" "shot=$t-rating-pro" "tap=Homegrown" "tap=National" \
      "tap=Place 1, Mock Home.*" "wait=Results that moved it most" "shot=$t-rating-team" back \
      "tap=How it works" "wait=In short" "shot=$t-rating-how" back
  done
  # No run yet and a failed load each say so; Try again recovers.
  ui reset=rating=empty "tap=U17" "wait=No Power Rating yet" shot=rating-empty \
    reset=rating=fail "tap=U19" "wait=The Power Rating is unavailable right now." shot=rating-failed \
    reset=rating=ok "tap=Try again" "wait=Place 1, Mock Home.*" writes=
}

# The main screens, light then dark, for a change to colours or components.
cmd_looks() {
  trap 'ui theme=light' EXIT
  local t
  for t in light dark; do
    "$ADB" shell pm clear "$PKG" >/dev/null
    ui "theme=$t" launch wait=Username "shot=$t-login"
    fresh "stage=scheduled&cup=1"
    ui "tap=Mock Home vs Mock Away" wait=Scouting "shot=$t-scouting" "tap=Recent Form" "wait=QoP #4" "shot=$t-preview" \
      back tap=Table "wait=Harbour FC" "shot=$t-table" right "shot=$t-table-form"
    ui "reset=stage=scheduled" launch "tap=Mock Home vs Mock Away" "tap=Lineup & start scoring" \
      "wait=ASSIGN" "shot=$t-lineup"
    # Full-time brings up the checks card.
    ui "reset=stage=second" launch "tap=Mock Home vs Mock Away" "tap=Score live" "tap=END MATCH" \
      "tap=End match" \
      "wait=.*no minutes.*" "shot=$t-checks"
    ui "reset=stage=second&red=101" launch "tap=Mock Home vs Mock Away" "tap=Score live" "wait=END MATCH" "shot=$t-live" \
      tap=SWITCH "tap=5" "wait=#5 .*now tap.*" "shot=$t-subs"
    ui "reset=stage=pens" launch "tap=Mock Home vs Mock Away" "wait=Score live" "shot=$t-head-to-head" \
      "tap=Score live" "wait=.*Scored" "shot=$t-shootout"
  done
}

cmd_stop() {
  local pid serial
  if [ -f "$MT_UI_OUT/mock.pid" ]; then
    pid="$(cat "$MT_UI_OUT/mock.pid")"
    if ps -p "$pid" -o command= | grep -q mock_backend.py; then kill "$pid"; echo "stopped mock"; fi
    rm "$MT_UI_OUT/mock.pid"
  fi
  if [ -f "$MT_UI_OUT/emulator.serial" ]; then
    serial="$(cat "$MT_UI_OUT/emulator.serial")"
    "$ADB" -s "$serial" emu kill || true
    rm "$MT_UI_OUT/emulator.serial"
  fi
}

cmd="${1:-}"
case "$cmd" in
  start | stop) ;;
  red-card | half-time | offline | table-offline | rating | looks)
    ANDROID_SERIAL="$(running_emulator)"
    [ -n "$ANDROID_SERIAL" ] && mock_up || { echo "run check.sh start first" >&2; exit 1; }
    export ANDROID_SERIAL
    rm -f "$MT_UI_OUT/failed.png" ;;
  *) sed -n '2,4p' "$0" >&2; exit 2 ;;
esac
"cmd_${cmd//-/_}"
[ "$cmd" = start ] || [ "$cmd" = stop ] || echo "PASSED $cmd"
