# VictorRoot

An offline Android dashboard for the Victorious Framework. It inventories manager apps in the current Android profile, displays device, OS, kernel, security patch and ABI details, and can check root access once when you ask.

## How to read a scan

- **Visible** means Android returned package metadata for a known app ID. The version comes from that package. This does not verify its signature, running service or privileges.
- **Not visible** covers missing, hidden, renamed and otherwise unavailable packages.
- **Check blocked** means Android denied the query.

VictorRoot checks common IDs for Magisk, KernelSU, KernelSU Next, APatch, SukiSU Nova and Shizuku. Shizuku can run through ADB. Multiple matches are shown independently. The scan runs on resume or when you tap Scan again. Results stay in memory.

## Checking root access

Nothing runs as root until you tap **Check root access**. The tap runs one fixed command, `su -c id -u`, which asks su for the app's user ID. It is never built from input. Your root manager may show a prompt; VictorRoot waits up to 20 seconds and then stops the process. Outcomes:

- **Granted**: su reported user ID 0 for that one check.
- **Denied**: su ran but exited with an error, which is how managers report a refusal.
- **su not available**: Android could not start an su binary for this app.
- **No answer from su**: nothing came back within 20 seconds, so the check was stopped.
- **Check failed**: anything else, such as su answering without root.

The result stays in memory only. VictorRoot keeps no root shell open, grants no permissions, installs no modules and never modifies boot images. Existing superuser decisions remain with the installed provider.

## Build and test

Use JDK 17, Gradle 9.8.2 and Android SDK platform 37 with build tools 37.0.0. Set ANDROID_HOME to the SDK directory. From the repository root run

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Android 8.0 or newer is required. On an unrooted device, confirm that the dashboard opens without a superuser prompt and that Check root access reports su not available. Try a device with a known manager, then switch back to VictorRoot and check that the version refreshes. Root access should stay unverified until you tap Check root access. On a rooted device, try granting, denying and ignoring the prompt to see each outcome.

Architecture, decisions and progress are tracked in [docs/GUIDE.md](docs/GUIDE.md).
