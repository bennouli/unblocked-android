# Unblocked for Android

A blocker map for goals: the Android app next to the [web app and server](../unblocked) and the [iOS app](../unblocked-ios).
Kotlin, Jetpack Compose and Material 3, from Android 8 (API 26) on.

```sh
./gradlew installDebug          # on the emulator or phone that is connected
./gradlew testDebugUnitTest     # logic, sync and screens, on this computer
./gradlew lint
./gradlew assembleRelease       # small and unsigned
scripts/e2e.sh ../unblocked     # the tests in the emulator, with a local Worker
```

Gradle runs with JDK 25 and downloads it if there is none. Where the SDK is, Android Studio writes into
`local.properties`; without it, set `ANDROID_HOME`. The SDK needs the platform `android-37.2`.

## The server

A release build, and a debug build on a phone, talk to https://unblocked.bennouli.dev. A debug build in the emulator talks to
the Worker on this computer (`pnpm start` in the web repo), after this, once for each start of the emulator:

```sh
adb reverse tcp:8787 tcp:8787
```

To sign in there, ask for a code with any email address: it is in the terminal of the Worker. The emulator's own name for
this computer, 10.0.2.2, doesn't work: since Android 17 that needs a permission for the local network.

## Where things live

In `app/src/main/java/dev/bennouli/unblocked/`:

- `model/Goal.kt`: the rules (what is blocked, ready, waiting, unattainable)
- `model/MapLayout.kt`: where the steps and arrows of the map go
- `model/GoalSummary.kt`: what the lists and the map say about a goal and its steps
- `model/GoalStore.kt`: the state of the app, every action, and Undo
- `sync/AccountSession.kt`: who is signed in, their goals, and when those are synced
- `sync/AccountGoals.kt`, `sync/GoalEntry.kt`: what this device has of an account, and what becomes of it when a goal is
  edited, sent or received
- `sync/SyncRun.kt`: one run of the sync
- `sync/WireGoal.kt`, `sync/WireProtocol.kt`: goals and requests as JSON
- `sync/HttpServer.kt`: requests to `/api`. The contract is `docs/backend.md` of the web repo
- `platform/`: the token in the Android Keystore, and whether there is a network
- `ui/UnblockedApp.kt`: the screens on top of each other. The others in `ui/` are named after what they show
- `ui/theme/Color.kt`: the colours
- `ui/theme/Type.kt`: the font

`ServerAddress.kt` is in `app/src/debug` and `app/src/release`.

## Tests

- `app/src/test`: on this computer. `ui/AppTest.kt` uses the screens with Robolectric
- `app/src/androidTest`: the few flows that need a real Android
- `app/src/sharedTest`: what both need: a fake server, example goals, and `Screens`, which uses the app like a person
- `scripts/worker.sh ../unblocked ./gradlew testDebugUnitTest --tests '*WorkerTest'`: the sync against the real Worker

`app/src/test/resources/server/` has copies of `docs/openapi.json` and `shared/merge.vectors.json` of the web repo. Copy them
again when they change there.

The icons are Material Symbols Rounded by Google (Apache License 2.0).
The font is [Sunghyun Sans](https://cho.sh/mini/sans) 1.2.0 (SIL Open Font License 1.1); its licence is in
`app/src/main/assets/licenses`.

## License

All rights reserved, see `LICENSE`. The code is here to be read, not to be reused.
