# VictorRoot

An offline Android dashboard for the Victorious Framework. This first build inventories manager apps in the current Android profile and displays device, OS, kernel, security patch and ABI details.

## How to read a scan

- **Visible** means Android returned package metadata for a known app ID. The version comes from that package. This does not verify its signature, running service or privileges.
- **Not visible** covers missing, hidden, renamed and otherwise unavailable packages.
- **Check blocked** means Android denied the query.

VictorRoot checks common IDs for Magisk, KernelSU, KernelSU Next, APatch, SukiSU Nova and Shizuku. Shizuku can run through ADB. Multiple matches are shown independently. The scan runs on resume or when you tap Scan again. Results stay in memory.

The app never executes su, grants permissions, installs modules or modifies boot images. Existing superuser decisions remain with the installed provider.

## Build and test

Use JDK 17, Gradle 9.8.2 and Android SDK platform 37 with build tools 37.0.0. Set ANDROID_HOME to the SDK directory. From the repository root run

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Android 8.0 or newer is required. On an unrooted device, confirm that the dashboard opens without a superuser prompt. Try a device with a known manager, then switch back to VictorRoot and check that the version refreshes. Root access should stay unverified in both cases.

The next milestone is an explicit, user-initiated verification step with separate denied, unavailable and timeout outcomes.

Architecture, decisions and progress are tracked in [docs/GUIDE.md](docs/GUIDE.md).
