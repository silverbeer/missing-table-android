---
name: android-ui-check
description: Check live scoring on a phone-size emulator against a mock API — red card, half-time and offline scenarios, with screenshots and the list of writes the app sent. Use after changing the live, lineup or sync code, before a PR with UI changes, or when asked to check a change on the emulator. Needs no backend or account.
---

# Android UI check

Runs the `local` build against a mock API, so match state is set up in one call
and every write is visible. For Maestro flows, real accounts or the real
backend, use `android-e2e`; its tool paths and emulator notes apply here too.

## Run

```bash
C=.claude/skills/android-ui-check/scripts/check.sh
$C start        # mock API, emulator if none is running, build, install
$C red-card
$C half-time
$C offline
$C stop         # always, pass or fail: ends only what start began
```

Run the scenarios one at a time: they share the emulator and the mock. Each
one clears the local app's data and signs in, so any of them can run alone.
A failed step prints what was on screen, saves `failed.png` and exits 1.

| Scenario | Checks |
|---|---|
| `red-card` | a red leaves ten on the pitch; one tap on the timeline takes it back; a defender can go in goal |
| `half-time` | going in early asks first; undo takes it back; two players switch during the break |
| `offline` | a sub waits in the queue and says so, then sends the sub before the position changes |
| `table-offline` | the Table tab says it could not load, and Try again loads it once there is signal |
| `rating` | the Power Rating list, conference and pro views, a team's details and How it works, light and dark; then no run yet, a failed load and Try again |
| `looks` | nothing beyond reaching each screen: shots of the main screens, light then dark, for a change to colours or components |

Port 8000 must be free. If the real backend has it, `start` stops and says so:
ask before stopping the backend.

## Check the result

1. Read the screenshots. A pass means the text was found, not that it looks
   right: look for cut-off labels, overlaps and wrong colours. They are in
   `$MT_UI_OUT` (default `$TMPDIR/mt-ui-check`); each `shot` line prints its path.
2. Read the write log printed at the end: the right players, and the minute of
   the first tap.

## Check something else

`ui.py` runs steps in order; its docstring lists them.

```bash
U=.claude/skills/android-ui-check/scripts/ui.py
python3 $U "reset=stage=second&red=101" launch "tap=Mock Home vs Mock Away" \
  "tap=Score live" tap=SUB "wait=10 on the pitch.*" shot=sub log
```

- `TEXT` is a regex for the whole label: escape `?`, `(` and `+`.
- Only what is on screen is found. Add `scroll` first for anything lower down.
- When several labels match, the last one is tapped, which is the one in the
  open sheet or dialog.
- `net=off` stays off after a failure. Run `net=on` before anything else.
- Reset options: `stage=scheduled|first|half|second|pens`, `red=<player_id>`,
  `checks=ok|clean|fail` (the kick-off and full-time warnings), `cup=1` (a
  tournament match, with the Scouting tab).
- `theme=light|dark` goes before `launch`.
- The mock is not the backend: it enforces almost no rules and its timeline
  messages are event names. Add a route to `mock_backend.py` when a screen
  needs one.

Add a scenario to `check.sh` when a change brings a flow worth keeping. End it
with `writes=`, which fails on a missing, extra or out-of-order write.
