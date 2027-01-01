# HomeSnap Dev 4B

This branch contains the experimental Android source for **HomeSnap Dev 4B** (version code 7). It builds on [HomeSnap by mostrowski123](https://github.com/mostrowski123/homesnap) and adds silent helper reconnection, adjustable Home gesture timing, task history and diagnostic exports.

**Privacy:** While enabled, the helper records app package names, task IDs and navigation times locally. Automatic recovery is off by default. Keep diagnostic ZIPs private. See the [privacy and retention guide](docs/DEV-4B.md#privacy-and-retention) before installation.

## Choose a version

| Branch | Purpose |
|---|---|
| [main](https://github.com/darkytoothpaste/homesnap/tree/main) | Original app source and fork documentation |
| [fix-shizuku-cold-start](https://github.com/darkytoothpaste/homesnap/tree/fix-shizuku-cold-start) | Cold-start changes submitted in [upstream PR #5](https://github.com/mostrowski123/homesnap/pull/5) |
| development | Experimental Dev 4B source, tests and diagnostic tools |

## Build and test

Evaluate every development build and experimental variant using the [six evaluation criteria](docs/EVALUATION.md). Copy the [build scorecard](docs/SCORECARD.md) for each configuration and report all six outcomes, including untested items.

Use JDK 21 and Android SDK platform 36. Run the Gradle wrapper from the repository root.

**Windows PowerShell**

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

**Linux or macOS**

```sh
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The development package is `moe.matthew.homesnap.dev`. Android requires the same signing certificate for in-place updates. A local debug build usually uses a different key from an existing installation. Export any needed diagnostics before replacing a build.

## Use the recorder

1. Start [Shizuku](https://shizuku.rikka.app/guide/setup/) and choose a third-party launcher on ColorOS 17. Only enable one HomeSnap helper at a time.
2. Open HomeSnap, grant Shizuku access and check the active cancellation delay. The helper runs with shell privileges.
3. Leave automatic recovery off while gathering evidence. Open **Recents diagnostics**, then **View history** to inspect recorded task order.

Read the [Dev 4B guide](docs/DEV-4B.md) for operating instructions and the [technical notes](DIAGNOSTICS.md) for log formats, detection limits and optional ADB collection.

## Attribution and review

Copyright (c) 2026 mostrowski123. Preserve the original [MIT License](LICENSE) with redistributed copies, including APK distributions.

The fork's changes were generated with AI and have not undergone human code review. [Validation notes](docs/DEV-4B.md#validation) describe what was tested. Experimental recovery can interrupt intentional Recents use.
