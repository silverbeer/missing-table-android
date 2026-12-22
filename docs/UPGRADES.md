# Upgrades

Dependabot opens PRs on the first of each month (`.github/dependabot.yml`).
Nothing here is urgent enough to merge just before a match day.

## Monthly: libraries

Merge the grouped minor and patch PR when CI passes and the `android-ui-check`
scenarios pass on it.

Run its `offline` scenario, and read the write log, whenever one of these
changes. They carry the queue of scored actions, and unit tests don't cover a
real reconnect:

- Room
- WorkManager
- OkHttp
- Retrofit
- kotlinx.serialization

A major arrives as its own PR. Read its migration notes before merging it. The
Compose BOM is numbered by year, so its first update each year looks like a
major.

If a library needs a newer `compileSdk` or Kotlin, hold that library back until
the next platform round rather than pulling the platform forward.

## Twice a year, off-season: the platform

One PR per step, in this order, with CI and all the emulator scenarios passing
before the next:

1. Gradle (`./gradlew wrapper --gradle-version X`, run twice)
2. Android Gradle plugin (AGP)
3. Kotlin, with KSP and the compiler plugins
4. `compileSdk`
5. `targetSdk`: changes how the app behaves, so read the behaviour changes
6. JDK, only with a reason (below)

The order can change when one step needs another first, so look up the current
limits every time:

| Question | Where |
|---|---|
| Which Gradle and SDK does this AGP need? | [AGP releases](https://developer.android.com/build/releases/about-agp) |
| Which Gradle and AGP does this Kotlin support? | [Kotlin Gradle plugin](https://kotlinlang.org/docs/gradle-configure-project.html) |
| Which JDK runs this Gradle? | [Gradle compatibility](https://docs.gradle.org/current/userguide/compatibility.html) |
| Which KSP goes with this Kotlin? | [KSP releases](https://github.com/google/ksp/releases) |

Dependabot's Kotlin, AGP and Gradle PRs wait for this round.

### Where we are (December 2026)

| | Version |
|---|---|
| JDK | 17 |
| Gradle | 8.14.2 |
| AGP | 8.10.1 |
| Kotlin | 2.1.21 |
| KSP | 2.1.21-2.0.1 |
| compileSdk, targetSdk | 36 |

Looked up in December 2026:

- AGP 9.0 needs Gradle 9.1 and JDK 17. It has Kotlin built in, which replaces
  the `org.jetbrains.kotlin.android` plugin.
- Gradle 8.14 runs on JDK 24 at most. Gradle 9.1 is the first to run on 25.
- Kotlin 2.1.21 is tested only up to Gradle 8.12.1 and AGP 8.7.2, so this
  build is already past it. Kotlin 2.2.20 covers Gradle 8.14 and AGP 8.11.1.
- Recent KSP versions no longer include the Kotlin version in their own.

### Held for the platform round (December 2026)

The library round in SB-2216 stopped short of these. Each moves as soon as the
platform step it waits on is done:

| Library | Held at | Newer needs |
|---|---|---|
| androidx.core | 1.18.0 | 1.19 and up: AGP 9.1 |
| navigation | 2.9.8 | 2.10 and up: AGP 9.1 |
| lifecycle | 2.9.2 | 2.9.3 and up: Compose 1.9 (a BOM update); 2.11: AGP 9.1 |
| activity | 1.11.0 | 1.12 and up: Compose 1.9 |
| kotlinx.serialization | 1.9.0 | 1.10 and up: Kotlin 2.3 (1.13 is built with 2.4) |

A library that pulls Compose past the BOM leaves Compose on mixed versions,
which can crash at run time. Check with
`./gradlew :app:dependencies --configuration localReleaseRuntimeClasspath`
that every `androidx.compose` library resolves to one version.

## JDK

Move only with a reason, such as a Gradle or AGP version that requires it, and
one LTS at a time. Two separate changes, in this order:

1. **What runs Gradle.**
   - each Mac: the Homebrew JDK and `org.gradle.java.home` in
     `~/.gradle/gradle.properties`
   - `.claude/hooks/pr-gate.sh`, `run.sh` and `CLAUDE.md`
   - four `setup-java` entries in `.github/workflows`: one in `android-pr.yml`,
     one in `android-e2e.yml`, two in `android-release.yml`
2. **What the app is compiled with and for**, in `app/build.gradle.kts`:
   `jvmToolchain`, then `compileOptions` and `jvmTarget`.

Between the two, the old JDK must stay installed on the Macs and in CI: the
toolchain still compiles with it, and Gradle won't download a missing one.
