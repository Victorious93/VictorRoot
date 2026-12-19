# VictorRoot living guide

Victorious Framework · keep this file current with every PR that changes scope, architecture or status.

## What VictorRoot is

An offline Android dashboard for rooted and root-curious devices. It reports which root/privilege manager apps are visible in the current Android profile and basic device facts (model, Android/API level, security patch, kernel, ABIs). It is read-only except for one root check that runs only when the user taps it.

## Architecture (v0.2.0)

| Piece | File | Role |
|---|---|---|
| Manager list and scan logic | `app/src/main/kotlin/Inventory.kt` | Known package IDs, `Status` (`Visible`, `Unseen`, `Restricted`), `inventory(lookup)` which isolates `SecurityException` per package |
| Root check | `app/src/main/kotlin/RootCheck.kt` | Fixed command `su -c id -u`, 20 s timeout, process always destroyed, output capped at 256 bytes; outcomes `Granted`, `Denied`, `Unavailable`, `TimedOut`, `Failed` |
| UI | `app/src/main/kotlin/MainActivity.kt` | Single Compose screen; rescans on every resume and on "Scan again"; results kept in memory only |
| Package visibility | `app/src/main/AndroidManifest.xml` | `<queries>` lists only the known manager IDs (no `QUERY_ALL_PACKAGES`) |
| Tests | `app/src/test/kotlin/InventoryTest.kt` | JUnit 5: hidden packages stay unknown, denials are isolated, manifest queries only known IDs and declares no permissions; `RootCheckTest` covers the fixed command, each outcome, the timeout kill and the output cap |
| CI | `.github/workflows/android.yml` | JDK 17, SDK package `platforms;android-37.0` / build tools 37.0.0, Gradle 9.8.2; runs unit tests and builds the debug APK, uploads it as an artifact |

## Decisions

- **No permissions, no network.** The scan only asks PackageManager about a fixed list of IDs. A visible package does not prove root works.
- **Root check is tap-only and fixed (v0.2).** Never on launch or resume; one hard-coded command with no input; denial is read from su's exit code, a grant needs exit 0 and uid 0 in the output; a timeout kills the process. stderr is merged into stdout so a chatty su cannot block on a full pipe. No root session is kept.
- **Fixed package list via `<queries>`** instead of `QUERY_ALL_PACKAGES`, so the app needs no broad visibility permission and the test fails if a permission or extra package slips in.
- **No Gradle wrapper yet.** The README tells builders to use Gradle 9.8.2 directly; CI pins the same version. Adding a wrapper later is fine if a builder wants one.

## Status

| Date | Change | State |
|---|---|---|
| 2026-12-19 | First build: manager inventory and device panel (Codex branch `codex/victorroot-dashboard`) | Merged in PR #1, CI green |
| 2026-12-19 | CI workflow and this guide | Merged in PR #1, CI green |
| 2026-12-19 | Tap-only root check, v0.2.0 | In PR, waiting on CI |

Nothing has been run on a real device yet.

## Next milestone

Not decided yet. Candidates, none started:

- Show richer device facts that need no root (bootloader lock state as Android reports it, SELinux mode, verified boot state).
- Export a scan as text for sharing in a bug report.

## Device test checklist

1. Install the debug APK on an unrooted device; the dashboard opens with no superuser prompt.
2. On a device with a known manager, check it shows as Visible with a version.
3. Switch away and back; the scan refreshes.
4. Unrooted device: Check root access reports su not available.
5. Rooted device: grant, deny and ignore the prompt in turn; expect granted, denied and no answer (or denied, if the manager auto-denies first).
