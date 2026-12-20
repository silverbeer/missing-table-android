# Missing Table scorer (Android)

Kotlin and Compose app for scoring youth football matches from the touchline,
often with no signal. The backend and web app are in `~/gitrepos/missing-table`.

## Build and test

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew testLocalDebugUnitTest assembleLocalDebug
```

- JDK 17. Android Studio's bundled JDK is too new for this Gradle.
- Flavors: `local` (the emulator's host, port 8000) and `prod`.
- `.claude/hooks/pr-gate.sh` runs the unit tests on `gh pr create`.
- UI changes need a check on a phone-size emulator: the `android-ui-check` skill.
- Never record test events on real matches.
- Merging doesn't ship. The `android-release` skill does.

## Live scoring

- Scoring writes go through `LiveMatchRepository` and the sync queue, never
  straight to the API. The queue sends in order: subs before position changes.
- Stamp the minute at the first tap, not when the action is confirmed or sent.
- An implausible action needs a confirm. Every action needs a one-tap undo.
- Offline or after a failed call, say so. Never imply all is well.
- Business rules live in the backend. Show its messages; don't restate its rules.

## Colours and components

- `ui/theme/MtColours.kt` is copied from missing-table's `frontend/design/` and
  never edited here. Change `colours.json` there, then copy the file again.
- Screens use `MaterialTheme.colorScheme`, or `MaterialTheme.mt` for what
  Material has no role for: win, loss, pitch, a red fill. No `Color(0x...)`.
- `error` and `mt.success` are for text. White goes on `mt.dangerSolid`.
- Look in `ui/common` before styling a control: `PrimaryButton`,
  `SecondaryButton`, `DestructiveButton`, `MtCard`, `EmptyState`. A new one
  needs `@LightDarkPreviews` and a 48dp touch target.
- `ThemeContrastTest` fails if text drops below 4.5:1.

## Mirrored with the web

Change both sides, with tests:

| Here (`domain/`) | Web (`frontend/src/`) |
|---|---|
| `OnPitch.kt` | `utils/onPitch.js` |
| `Formations.kt` slot codes | `config/formations.js` |

## Wording

British football terms in the app: match, pitch, kit, draw, nil, half-time,
full-time.
