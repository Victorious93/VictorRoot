# VictorRoot living guide

Victorious Framework · keep this file current with every PR that changes scope, architecture or status.

## What VictorRoot is

An offline Android dashboard for rooted and root-curious devices. It reports which root/privilege manager apps are visible in the current Android profile and basic device facts (model, Android/API level, security patch, kernel, ABIs). It is read-only.

## Architecture (v0.1.0)

| Piece | File | Role |
|---|---|---|
| Manager list and scan logic | `app/src/main/kotlin/Inventory.kt` | Known package IDs, `Status` (`Visible`, `Unseen`, `Restricted`), `inventory(lookup)` which isolates `SecurityException` per package |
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
| 2026-12-19 | First build: manager inventory and device panel (Codex branch `codex/victorroot-dashboard`) | In PR, waiting on CI |
| 2026-12-19 | CI workflow and this guide | In PR, waiting on CI |

Nothing has been run on a real device yet.

## Next milestone

An explicit, user-initiated root verification step, per the README:

- Runs only when the user taps a button, never on launch or resume.
- Runs one fixed command (no user-supplied input), with a hard timeout.
- Reports distinct outcomes: granted, denied, `su` unavailable, timed out, error.
- Never caches or escalates beyond that single check; no module installs, no boot image changes.

## Device test checklist

1. Install the debug APK on an unrooted device; the dashboard opens with no superuser prompt.
2. On a device with a known manager, check it shows as Visible with a version.
3. Switch away and back; the scan refreshes.
