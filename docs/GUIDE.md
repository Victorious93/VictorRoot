# VictorRoot living guide

Victorious Framework · keep this file current with every PR that changes scope, architecture or status.

## What VictorRoot is

An offline Android dashboard for rooted and root-curious devices. It reports which root/privilege manager apps are visible in the current Android profile and basic device facts (model, Android/API level, security patch, kernel, ABIs). It is read-only.

## Architecture (v0.2.0)

| Piece | File | Role |
|---|---|---|
| Manager list and scan logic | `app/src/main/kotlin/Inventory.kt` | Known package IDs, `Status` (`Visible`, `Unseen`, `Restricted`), `inventory(lookup)` which isolates `SecurityException` per package |
| Optional access check | `app/src/main/kotlin/RootCheck.kt` | Single fixed UID probe, bounded output, timed wait and process cleanup |
| UI | `app/src/main/kotlin/MainActivity.kt` | Single Compose screen; rescans on every resume and on "Scan again"; results kept in memory only |
| Package visibility | `app/src/main/AndroidManifest.xml` | `<queries>` lists only the known manager IDs (no `QUERY_ALL_PACKAGES`) |
| Tests | `app/src/test/kotlin/InventoryTest.kt` | JUnit 5: hidden packages stay unknown, denials are isolated, manifest queries only known IDs and declares no permissions |
| CI | `.github/workflows/android.yml` | JDK 17, SDK package `platforms;android-37.0` / build tools 37.0.0, Gradle 9.8.2; runs unit tests and builds the debug APK, uploads it as an artifact |

## Decisions

- **No permissions, no network, no `su` in v0.1.** The scan only asks PackageManager about a fixed list of IDs. A visible package does not prove root works.
- **Fixed package list via `<queries>`** instead of `QUERY_ALL_PACKAGES`, so the app needs no broad visibility permission and the test fails if a permission or extra package slips in.
- **No Gradle wrapper yet.** The README tells builders to use Gradle 9.8.2 directly; CI pins the same version. Adding a wrapper later is fine if a builder wants one.

## Status

| Date | Change | State |
|---|---|---|
| 2026-12-19 | First build: manager inventory and device panel (Codex branch `codex/victorroot-dashboard`) | Merged in PR #1 |
| 2026-12-19 | CI workflow and this guide | Merged in PR #1 |
| 2026-12-19 | Optional root check and simulated process tests | Device validation pending |

## Access check behavior

Only the dedicated button starts the check. An interruptible worker waits up to 20 seconds for the su client. Leaving the composition cancels the worker. The response is limited to 512 bytes and raw output is never displayed or logged. The last outcome stays in memory on this screen. No access decision is reused.

Missing executable, explicit denial, nonzero UID, timeout and ambiguous failures cannot produce a successful check. Provider-specific messages may be reported as inconclusive. RootCheckTest uses simulated processes without invoking host su.

## Device test checklist

1. Install the debug APK on an unrooted device; the dashboard opens with no superuser prompt.
2. On a device with a known manager, check it shows as Visible with a version.
3. Switch away and back; the scan refreshes.
4. With su absent, tap Check root access and verify no success is reported.
5. On a rooted test device, deny the prompt, then use the provider to allow one check. Confirm only a clean UID 0 response shows success.
6. Leave a prompt unanswered and verify the button recovers. The provider may deny first. Rotating the screen must never start another request.
