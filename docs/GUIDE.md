# VictorRoot living guide

Victorious Framework · keep this file current with every PR that changes scope, architecture or status.

## What VictorRoot is

VictorRoot has two goals. Install and manage one supported root provider from a single app, and retain offline System Center diagnostics. It reports which root/privilege manager apps are visible in the current Android profile and basic device facts (model, Android/API level, security patch, kernel, ABIs). Routine scans are read-only. With a saved recovery plan and explicit confirmation, VictorRoot can request root to change one module disable marker. The installer can save and delete its own private image copies.

## Architecture

| Piece | File | Role |
|---|---|---|
| History | `History.kt`, `HistoryPanel.kt` | Separate, manual health and complete module baselines. Five each in noBackupFilesDir. Serialized IO and atomic replacement. No manager versions, UID results or raw commands stored. |
| Local review | `Review.kt`, `ReviewPanel.kt` | Fixed suggestions and previewed text sharing. Only scan time and predefined categories cross the boundary. |
| Client family and local activity | `Diagnostics.kt`, `ActivityPanel.kt`, `ActivityLog.kt` | Explicit version check, optional private event history. No access policy derived from family labels. |
| Installer | `Installer.kt`, `InstallImage.kt`, `ImageReview.kt`, `ImageBackup.kt` | Root installer screen. Raw boot image inspection (headers v0 to 4), private content-addressed copies, reference and storage checks, verified export and portable backup restore. No patching or flashing in the standard build. |
| OTA import | `OtaImage.kt`, `FirmwareCheck.kt` | Full payload.bin v2 extraction for one partition with hash checks and size caps. Optional build comparison against OTA metadata. |
| Kernel checks | `ImageKernel.kt`, `KernelCheck.kt` | Kernel banner and KMI target hints for KernelSU LKM, read-only ELF section checks for a staged module. |
| Magisk-V preview | `MagiskPreview.kt`, `tools/build-magisk-v.sh`, `.github/workflows/magisk-v.yml` | Opt-in ARM64 build that creates a test image offline from a pinned GPLv3 fork. Output is verified, never flashed. |
| Providers | `Providers.kt`, `ProviderChecks.kt` | Managers grouped by root method and a bounded configuration file review. |
| Local approvals | `VictorPolicy.kt`, `VictorControls.kt` | One-time or 15-minute approvals per local diagnostic action, persistent blocks, 60-second prompt expiry. Approvals stay in memory. |
| App identity | `Identity.kt`, `IdentityPanel.kt` | Package, UID and signer set lookups and saved references that can gate the two diagnostics. |
| Toolbox | `Toolbox.kt`, `ToolboxPanel.kt` | PATH and command discovery with conflicting targets, unprivileged. |
| Module ZIP review | `ModuleArchive.kt`, `ArchivePanel.kt`, `WebPreview.kt` | Offline ZIP inspection with name checks, module.prop metadata, per-file hashes and a static WebUI outline (jsoup, no WebView). |
| Checkpoints and Discover | `Checkpoint.kt` | Stable module checkpoint comparison and an offline list of reference guides. |
| Modification guide | `ModificationAdvice.kt` | Route guidance by API level. See MODIFICATION-ROADMAP.md. |
| Extensions | `ExtensionDashboard.kt`, `com/victorious/extensions/*` | VictorExtensions manifest review with dependency and cycle checks, publisher key verification per session. |
| Readiness check | `Doctor.kt` | Pure findings from the manager scan, health readings, the installer's private image folder and the checkpoint file. Four levels: attention, blocked, unknown, clear. Tests in `DoctorTest.kt`. |
| Root evidence | `Evidence.kt` | Separate in-memory observations per kind with source and time. Root check, client check and module scan report through callbacks. Stale when the visible root manager set changes. Tests in `EvidenceTest.kt`. |
| Module catalog | `Catalog.kt`, `CatalogPanel.kt` | Signed listing fetch, verification and artifact digest checks over HTTPS. Only network code in the app. Tests in `CatalogTest.kt`. |
| Module release comparison | `ModuleUpdate.kt`, `ArchivePanel.kt` | Per-file SHA-256 of two reviewed ZIPs (256 MiB inflated cap each), added/removed/changed lists, versionCode direction and new feature labels. In memory only. Tests in `ModuleUpdateTest.kt`. |
| Module recovery | `ModulePlan.kt`, `ModulePlanPanel.kt` | Single private recovery baseline. The owner can switch one module through their manager or the confirmed marker action in MarkerChange.kt. Explicit readback checks all markers independently of dashboard history. |
| Diagnostics | `app/src/main/kotlin/Diagnostics.kt` | Unprivileged SELinux status and a separately requested module folder snapshot. No privileged scan on resume. |
| System health | `app/src/main/kotlin/SystemHealth.kt` | Independent Android readings on the scan worker. Unit coverage in `SystemHealthTest.kt`. Device verification pending. |
| Manager list and scan logic | `app/src/main/kotlin/Inventory.kt` | Known package IDs, `Status` (`Visible`, `Unseen`, `Restricted`), `inventory(lookup)` which isolates `SecurityException` per package |
| Optional access check | `app/src/main/kotlin/RootCheck.kt` | Single fixed UID probe, bounded output, timed wait and process cleanup |
| UI | `app/src/main/kotlin/MainActivity.kt` | Single Compose screen; rescans on every resume and on "Scan again"; live readings kept in memory unless explicitly saved |
| Package visibility | `app/src/main/AndroidManifest.xml` | `<queries>` lists only the known manager IDs (no `QUERY_ALL_PACKAGES`) |
| Tests | `app/src/test/kotlin/*Test.kt` | JUnit 5, one test file per area, JVM only. Synthetic images, ZIPs and simulated processes; no device or host `su`. InventoryTest also checks the manifest declares no permissions. |
| CI | `.github/workflows/android.yml`, `.github/workflows/magisk-v.yml` | JDK 17, SDK package `platforms;android-37.0` / build tools 37.0.0, Gradle 9.8.2; runs unit tests and builds the debug APK. The preview job builds the Magisk-V variant. |

## Decisions

- **No permissions, no network, no `su` in v0.1.** The scan only asks PackageManager about a fixed list of IDs. A visible package does not prove root works.
- **INTERNET for the optional catalog only (2026-12-24).** Added at the owner's request. Used only after a tap in Discover. Cleartext is off, and InventoryTest pins INTERNET as the only permission.
- **Fixed package list via `<queries>`** instead of `QUERY_ALL_PACKAGES`, so the app needs no broad visibility permission and the test fails if a permission or extra package slips in.
- **No Gradle wrapper yet.** The README tells builders to use Gradle 9.8.2 directly; CI pins the same version. Adding a wrapper later is fine if a builder wants one.

## Status

| Date | Change | State |
|---|---|---|
| 2026-12-19 | First build: manager inventory and device panel (Codex branch `codex/victorroot-dashboard`) | Merged in PR #1 |
| 2026-12-19 | CI workflow and this guide | Merged in PR #1 |
| 2026-12-19 | Optional root check and simulated process tests | Merged in PR #2 (0.2.0). Device validation pending |
| 2026-12-21 | System health, module scans, local history and diagnostic review | Merged in PR #3 and #4 |
| 2026-12-21 | 0.3.0 dashboard navigation and boot diagnostics | Merged in PR #5 |
| 2026-12-21 | Root installer preparation, OTA import, 0.4.0 image export and comparison | Merged in PR #6, #7, #8 |
| 2026-12-21 | Opt-in ARM64 Magisk-V offline preview | Merged in PR #9 |
| 2026-12-21 | KernelSU-V module checks, 0.5.0 preflight and test signing, kernel image comparison | Merged in PR #10, #11, #12 |
| 2026-12-21 | 0.6.0 OTA build match, confirmed module toggle | Merged in PR #13, #14 |
| 2026-12-22 | 0.7.0 providers, module ZIP review, 0.8.0 approvals and toolbox | Merged in PR #15 to #18 |
| 2026-12-22 | 0.9.0 superuser dashboard, 0.10.0 extensions and manager identity | Merged in PR #19, #20, #21 |
| 2026-12-24 | Module checkpoints and Discover, Modification Center plan, extension publisher review | Merged in PR #22, #23, #24 |
| 2026-12-24 | 0.11.0 diagnostic guard, 0.12.0 per-diagnostic rules | Merged in PR #25, #26 |
| 2026-12-24 | WebUI static outline, publisher-gated summaries | Merged in PR #27, #28 |
| 2026-12-24 | Module release comparison | Merged in PR #29 |
| 2026-12-24 | Guide refresh, checkpoint export and import | Merged in PR #30, #31 |
| 2026-12-24 | Readiness check (Toolbox roadmap 0.9) | Merged in PR #32 |
| 2026-12-24 | Root evidence panel (Modification roadmap step 2, first part) | Merged in PR #34 |
| 2026-12-24 | Optional module catalog (Toolbox roadmap 0.13), first INTERNET permission | Merged in PR #35 |
| 2026-12-24 | Catalog download compared with a local ZIP | Merged in PR #36 |
| 2026-12-24 | Device test handoff for an agent or person with a phone | docs/DEVICE-TEST-HANDOFF.md, merged in PR #37 |

Every row above passed CI (unit tests and debug APK). None has been run on a phone yet. The device checklists in this guide are the outstanding verification. [DEVICE-TEST-HANDOFF.md](DEVICE-TEST-HANDOFF.md) orders them into tiers and says how to record results.

## Access check behavior

Only the dedicated button starts the check. An interruptible worker waits up to 20 seconds for the su client. Leaving the composition cancels the worker. The UID response is limited to 512 bytes and raw output is never displayed or logged. The last outcome stays in memory on this screen. No access decision is reused.

Missing executable, explicit denial, nonzero UID, timeout and ambiguous failures cannot produce a successful check. Provider-specific messages may be reported as inconclusive. RootCheckTest uses simulated processes without invoking host su.

## Device test checklist

1. Install the debug APK on an unrooted device; the dashboard opens with no superuser prompt.
2. On a device with a known manager, check it shows as Visible with a version.
3. Switch away and back; the scan refreshes.
4. With su absent, tap Check root access and verify no success is reported.
5. On a rooted test device, deny the prompt, then use the provider to allow one check. Confirm only a clean UID 0 response shows success.
6. Leave a prompt unanswered and verify the button recovers. The provider may deny first. Rotating the screen must never start another request.

7. Check battery and available memory against Android settings. Plug in power, tap Scan again and confirm the charging state refreshes without a root prompt. Verify the thermal fallback on Android 8–9 and the storage label on a second device.

8. Compare SELinux with the device report. Confirm a missing executable shows Unavailable.
9. Deny the module request and check that no empty inventory is claimed. Grant once on a spare device, compare marker files, clear the list, rotate and resume. Neither privileged action should repeat.

10. Save health and module scans independently. Restart, select an older scan and check that history opens without su. Confirm a partial module scan cannot produce removal claims. Cancel deletion, then delete one history and verify the other survives restart. Device validation pending.

11. Preview a report, cancel, then open the chooser and select DroidCommand-AI. Compare received text with the preview and verify no model or root request starts. Repeat with missing readings. Cross-app validation pending.

12. Verify Copy report is explicit and copies only the preview. Test paste and category review with DroidCommand-AI PR #513 on a spare phone. Clear the clipboard afterward.

13. Verify Open in DroidCommand-AI leaves the preview open if the receiver is missing. With both apps installed, confirm the clipboard is unchanged and that revealing, continuing and selecting a GGUF model do not trigger generation. Verify only Explain locally starts inference.

14. Confirm startup and resume never run su -v. Check a missing client, a denied request and each available family. KernelSU Next must remain a family-level result.
15. Confirm logging is initially off. Enable it, run checks, reopen and inspect newest-first ordering. Verify cancellation of clear, clear while enabled and erase on disable. Confirm report previews exclude the log. Physical validation pending.

16. On a spare device with a recovery path, use a disposable test module to check both directions. Restart VictorRoot after planning and verify the baseline survives. Deny the verification request and check that no success is claimed. Confirm unrelated changes block a match. Restore in the manager, verify again and forget the plan. Device validation pending.

17. Interrupt verification and reopen the app. Verify no successful result is assumed. Check expected versus observed differences for another changed module. Test damaged-plan reset, cancellation and preservation of a valid replacement. JVM tests cover storage and comparison. Android UI testing pending.

The module scan uses a fixed command, a 20-second wait and a 4096-byte output limit. It validates a framed list with restricted folder names. The UID test and module listing are independent observations. Provider identity and loaded state remain unknown. Physical testing is pending.

## System Center roadmap (planned)

Prioritize the diagnostic workflow inspired by [ObsidianBox Modern](https://github.com/canuk40/ObsidianBox-Modern), then the per-app profiles inspired by [RedFox Prism](https://play.google.com/store/apps/details?id=com.redfoxlab.prism). These are design references. Diagnostics stay offline. Module marker edits require a separate confirmation. A successful UID probe grants no ongoing authority.

### Delivery order

1. **Root and system health.** Finish the device checklist above. Add a permission-aware view of provider capabilities, module inventory, kernel, SELinux, storage, memory, battery and thermal readings. Explain unavailable data. With consent, save a local baseline and compare changes since a known-good boot. Verify denial and missing providers never produce a healthy result by default.
2. **Diagnostics and activity log.** Show observations separately from likely causes. Start with overheating, overnight battery drain and module conflicts. Let the owner preview and redact a report for DroidCommand. Keep a bounded, deletable local history of approvals, outcomes and verification results. Exclude raw command output and secrets. Test offline use and report cancellation.
3. **Applications, modules and recovery.** Preview app freeze/unfreeze, backup and restore, and supported module install, disable, enable and removal operations. Require a compatible provider, a recovery plan and explicit approval for each change. Start with one reversible operation on a spare device. Verify the result, restore the previous state and test interruption before expanding support. Track boot slot and image compatibility separately. Keep boot writes unavailable until recovery has been demonstrated for the exact target.
4. **Performance and battery profiles.** Compare Balanced, Battery Saver, Gaming and Local AI workloads against a baseline. Show foreground time, measured battery change, temperatures and available FPS data. Label estimates and avoid attributing all drain to the foreground app. Evaluate touch boost and scheduler clamps only on supported kernels. Honor thermal limits, pause on overheating and verify restoration on exit, crash and reboot. Avoid competing writers by assigning Android settings to DroidCommand and supported kernel controls to VictorRoot.
5. **Fleet recommendations.** Opt in per device to share a minimal, timestamped summary through the existing paired controller. Compare model fit, memory, battery, temperature and queue depth before suggesting a phone. Validate offline, stale, revoked and overloaded devices before allowing scheduling. Preserve local-only use throughout.

### Related implementation plans

- [VictorSuite](https://github.com/Victorious93/VictorSuite/blob/main/ROADMAP.md) — terminal explanations and editable suggestions.
- [VictorFiles](https://github.com/Victorious93/VictorFiles/blob/main/docs/POWER_TOOLS.md) — verified backup and permission review.
- [DreamOS-Victorious](https://github.com/Victorious93/DreamOS-Victorious/blob/main/docs/ROADMAP.md) — guest resource limits.
- [VictorBots](https://github.com/Victorious93/VictorBots/blob/main/docs/ROADMAP.md) — job scheduling and duplicate prevention.
- [VictorLinux](https://github.com/Victorious93/VictorLinux/blob/main/docs/FLEET_INTEGRATION_PLAN.md) — paired-device health and model placement.
- [droidcommand-AI](https://github.com/Victorious93/droidcommand-AI/blob/main/docs/SYSTEM_SETTINGS.md) — per-app settings triggers.
- [droidcommand-AI](https://github.com/Victorious93/droidcommand-AI/blob/main/docs/FLEET_CONTROL.md) — AI diagnostics and approval.

## 0.3.0 dashboard checks

- On a narrow screen, navigate from Access to Device and back after expanding a history panel. The scroll shortcuts keep the existing panels mounted.
- Compare the reported lock, Verified Boot color and slot against the test device. Each fixed, unprivileged getprop call waits at most one second. Missing properties do not imply a locked bootloader.
- Compare an old baseline against a current scan. New readings with no previous sample must say Cannot compare. Check that shared summaries omit boot fields and exact battery temperature.
- Check client and version must run only on request. A known family with a custom version string shows its family and an unavailable numeric version. Never persist this result.


## Installer and provider roadmap

1. **Preparation implemented, hardware test pending.** Installer.kt and InstallImage.kt handle a user-selected raw image, validate basic structure and retain a verified private copy. Test on avicii with the exact Project Infinity X release. Check the model, build, kernel, original partition layout and independent recovery copy. A custom ROM can change identity strings.
2. **Patching engine integration.** Maintain separate versioned adapters for [Magisk-V](https://github.com/Victorious93/Magisk-V), [KernelSU-V](https://github.com/Victorious93/KernelSU-V) and a planned APatch variant. Keep upstream and modified builds separate. Record pinned source, licensing, signing identity, native ABI and compatibility. Only the separate ARM64 preview packages Magisk-V. Do not guess the partition from the Android version.
3. **Device-specific checks pending.** Magisk needs the correct ramdisk target. Check KernelSU LKM support and kernel KMI separately from GKI and custom-kernel builds. APatch requires boot.img and compatible kernel features. Retain the original image and verify a distinct patched output offline before any device test.
4. **Installation pending.** Support documented unlocked-device paths with a separate PC or second-phone host where necessary. Require user-confirmed target, explicit approval and tested recovery. No unattended unlock or flash.
5. **Superuser pending.** Provider builds must authorize VictorRoot as the manager through supported integration. Bind requests to actual caller identity, default to deny, support one-time and timed permissions, revocation and decision logs. The current UID check does not confer authority over other apps.

## 0.4.0 · Offline image review

The installer hashes the file and both unpadded payloads in a single streaming pass. Revalidation checks the content-addressed private original. Export reopens the saved document and compares every digest and size before reporting success. External files may remain after cancellation. The app never deletes an external document.

Synthetic tests cover short reads, legacy 2 KiB pages, padding, changed targets, layout mismatches, corrupted originals and incorrect readback. On the Nord, test cancellation and a write-only destination before trusting any export. Hardware and provider integration remain pending. Do not infer bootability from a payload difference.
## Full OTA image import

In **Root installer**, choose the method and the partition confirmed for your exact ROM build. Select a full OTA ZIP with a top-level payload.bin, or the payload file itself. APatch offers boot only. A raw image remains an alternative. Files are read on the phone without a root request. Keep the installer open and allow space for two partition images.

Supports version 2 full payloads with one destination extent per operation and REPLACE, REPLACE_BZ, REPLACE_XZ or ZERO data. The extractor rejects unsupported operations, incremental updates, overlapping or incomplete layouts, missing partitions and mismatched partition hashes. It limits manifests to 16 MiB and output to 512 MiB. A matching manifest hash does not verify the ROM publisher, device or build. This stage does not patch images or flash partitions.

Tests use synthetic fixtures. A full Project Infinity X release for avicii still needs validation against an independent extraction. Format reference: [Android update metadata](https://android.googlesource.com/platform/system/update_engine/+/refs/heads/main/update_metadata.proto).

## Offline Magisk-V preview

The standard APK remains independent. The Magisk-V workflow checks out a fixed source revision and builds an ARM64-only preview. The integration uses private temporary paths, fixed arguments and the APK’s native library directory. Recheck the original and export backups first. A simulated patcher tests file handling. The native smoke test uses a synthetic kernel, a host shell and a fixture preinit placeholder. It cannot validate Android execution, manager signing or bootability.

Remaining tests include on-device process launch and cancellation, low-storage handling, real unmodified ROM fixtures, authorization of the correct manager and recovery testing. No flashing is implemented.

## 0.5.0 · Preview and signing checks

- Check a matching raw image reference, invalid input, a mismatch and an empty field. The optional reference is never written to history. Switch methods after comparing two images and confirm the earlier comparison disappears.
- Verify the low-space response before the native preview starts. Separately test an external destination that runs out of space. A failed export can leave a partial file.
- Use tools/sign-test-apk.sh from a trusted checkout on Ubuntu. Test two consecutive APKs with a disposable key, compare the certificates and reject an existing destination or a changed pin. Keep all keys outside the repository and CI. Physical upgrade testing remains pending.

## 0.6.0 · OTA build comparison

See [Android OTA metadata fields](https://source.android.com/docs/core/ota/tools). The optional gate compares pre-device, post-build and post-build-incremental, including pipe-separated alternatives. It never uses pre-build as the target. Only ZIP text metadata encountered before the payload is considered. Duplicate metadata entries before the payload and entries exceeding 64 KiB abort import.

The installer keeps the result in memory for the last imported image digest. It never stores or shares the phone fingerprint. Strict mode applies to OTA import only. Raw images and restored copies do not establish ROM provenance. Verify on a real Nord with a matching build, a different ROM build and a missing metadata file. Synthetic tests cover these cases and check no file is staged after rejection.

## 0.7.0 · Provider review

Providers.kt groups known package IDs by method. Shizuku remains in System Center. The client version probe runs only when explicitly selected. ProviderChecks.kt limits configuration input to 2 MiB and rejects binary, invalid UTF-8 and conflicting settings. The result is an observation about a selected file, never permission to modify the device.

On a test phone, open each method, rotate and return with Back. Check cancellation, inaccessible documents and missing settings. Confirm no superuser prompt appears during navigation or configuration inspection. The module marker actions introduced in PR #14 are separate privileged operations requiring a recovery plan and confirmation.

## 0.8.0 · Local approval scope

VictorPolicy.kt consumes each in-memory request at most once and scopes timed approvals to a single local action. LocalConsent in VictorControls.kt dispatches the exact UI callback after approval. Prompts expire after 60 seconds. Elapsed time includes sleep. The provider still enforces superuser access. No external IPC or persistent grants are exposed.

Check denial, Back dismissal, rotation, tab changes and independent expiry on a test phone. Verify no root prompt after denial, no automatic rerun on resume, and independent confirmations for marker changes. Unit tests cover replay, competing responses, timeout, expiry and revocation. Device validation remains pending.

## Vector folder evidence

The optional module scan highlights the exact `zygisk_vector` folder used by Vector-V. A disable marker or pending removal is shown separately. A partial scan can miss the folder. This check cannot verify the module publisher, Zygisk activity or runtime activation.

## 0.8.0 · Toolbox and module inventory

Toolbox.kt and ToolboxPanel.kt inspect the app environment on an IO worker. ModuleArchive.kt and ArchivePanel.kt review a local ZIP. For device QA, open Toolbox without root, expand Toybox, filter unseen commands and rescan. Inspect a module ZIP with over 20 files, page forward, then narrow the filter and confirm the page resets. Check that no root or network request occurs. Compare with the [roadmap](TOOLBOX-ROADMAP.md).

## 0.9.0 · Superuser dashboard

Only blocked action names and boolean values are persisted in private local_blocks preferences. Approvals and callbacks stay in memory. Opening Superuser keeps System Center mounted. Switching tabs clears approvals. Disabled buttons send no commands. Provider decisions are independent.

Verify each block across a restart, then unblock and confirm the next tap prompts. Check rotation during a request and denial without a provider prompt. Enable logging, test a timed approval and revocation, and verify that clearing Local activity removes the filtered history. Physical validation remains pending.

## 0.10.0 · Identity review boundary

IdentityPanel queries the current profile for the app itself and the existing inventory only. On API 28+ it uses the last certificate in a single signing lineage or the complete current set for multiple signers. Older versions use legacy package signatures. Rotation compatibility is not evaluated. Shared UIDs cannot be saved as unique app references. The optional private reference is separate from approval history. Only package name, UID, shared UID flag and sorted certificate hashes are stored.

The archive picker copies one document into private cache with a 128 MiB limit. Normal completion, errors and cancellation attempt cleanup in finally. Process death can interrupt cleanup. Test hidden packages, rotation, changed UID, malformed APKs and both build variants on device. A future privileged service must resolve the actual caller independently at request time.

## Extensions dashboard

SDK source and examples are pinned to [victorious-fleet 200929f](https://github.com/Victorious93/victorious-fleet/tree/200929f1ce9b6a08691ab892005e4f73fe5b3115/victor-extensions). Keep the reader synchronized with VictorFiles. Android tests should cover the demo on an unrooted phone, missing and wrong-host dependencies, blocked module diagnostics, switching tabs, picking inaccessible files, and clearing the review. Only schema-validated data is displayed. Native module ZIP handling stays separate.

## 0.11.0 · Diagnostic identity check and review tools

The optional requirement in Superuser stores one package name separately from the reference. Both buttons recheck the package, UID, shared UID status and exact current signer set after approval and on reuse. Version changes alone are allowed. Changing the requirement or its reference clears both timed approvals. An unavailable package, shared UID or missing reference prevents dispatch. This local check does not cover other operations or grant system privileges.

Device test on a test profile with no provider grants

1. Save VictorRoot’s verified reference and require it. Cancel a UID prompt. Confirm no provider prompt appears.
2. Forget the required reference, reopen System Center and approve each diagnostic once. Expect cancellation before any provider prompt. Check approval history if logging is enabled.
3. Restart, verify the requirement remains and save the identity again. Confirm both buttons still ask. Disable the requirement and ensure a manually blocked button remains blocked.

A complete scan can also be compared to a saved stable checkpoint. Discover lists offline references with optional external links. The modification guide compares routes without changing the device. Extensions can verify publishers with explicitly reviewed session keys. None of those features changes diagnostic consent.

## 0.12.0 · Separate diagnostic rules

Under System Center → Superuser, choose **Limit to one-time approvals** for either action to revoke its timer and disable 15-minute approvals for that action. Enabling the timer option again requires a fresh approval. Blocks remain in force.

In App identity, save an independently verified reference and choose which action requires it. Clear an existing requirement before assigning a different package. Previous shared requirements carry over to both actions when upgrading in place. Changing requirements or failing a check clears both timers. Forgetting a reference leaves linked actions locked. These rules apply only to VictorRoot’s two local diagnostics.

To check persistence, assign different packages, limit one action to single use, restart and check both rows. Forget one reference and verify that only the linked action fails its identity check. Clear that requirement and verify the other remains after restarting.

## Module release comparison

Toolbox roadmap item 0.10, first part. `inspectArchive` now also hashes every file entry and records a numeric `versionCode` when module.prop has one. Entry bytes must match the ZIP directory's size and CRC, so a tampered or damaged entry fails the whole review as unreadable. Hashing stops once 256 MiB of inflated content has been read; the review still shows, but file comparison is reported as unavailable. `compareModules` only compares archives with the same module ID.

Not done: dependency and conflict checks. module.prop has no common dependency field across Magisk, KernelSU and APatch that I could confirm, so nothing is guessed. Duplicate IDs across installed modules are already impossible within one modules folder.

Device test

1. Review a module ZIP, then compare it with itself. Expect identical contents.
2. Compare with a newer release of the same module. Check the added, removed and changed counts against a desktop unzip and `sha256sum`. Changed scripts should be listed first.
3. Compare with an older release and confirm the downgrade note. Compare with a different module and confirm files are not compared.
4. Cancel during a large comparison, rotate the screen and clear the review. Confirm no root prompt appears and the app cache holds no leftover module-review files.

## Checkpoint export and import

Toolbox roadmap item 0.11, without naming. `CheckpointFile.kt` writes one checkpoint as UTF-8 text: a fixed header, the scan time and one sorted `id<TAB>state` line per folder. Decoding accepts only the header, a positive time, at most 32 module IDs in the scan's own character set and the three marker states, with no duplicates, in at most 8 KiB. Export writes through the document picker and reads the file back; any difference is reported as a failed export. Import saves the snapshot through `History.save`, so the five-entry limit and atomic replacement still apply. The panel can now step through all saved checkpoints instead of only the newest.

Not done: names for recovery points and a retention setting. The binary History format would need a version change for names.

Device test

1. Mark a scan stable, export it, and open the file in a text editor. Expect only the time, folder names and states.
2. Cancel the export picker, then export to a cloud provider. Confirm the read-back message.
3. Clear app data, reinstall, import the file and compare against a new scan. Confirm no root prompt appears during import or export.
4. Edit one state in the file and import it. Expect rejection and no new checkpoint.

## Readiness check

Toolbox roadmap item 0.9. `doctorFindings` combines what the dashboard already has: the manager inventory, the health readings, a count of `stock-<sha256>.img` files in the installer's private folder and `History.read` of the checkpoint file. Findings are sorted attention, blocked, unknown, clear. A denied package query or an "Access blocked" reading is **Check blocked**, never a failure. More than one visible root manager app is flagged because leftover apps are common, without claiming a conflict. Shizuku is not counted as a root provider. The panel rereads the two files after each scan. It does not reuse the root check result, which stays in its own panel, so root access is never implied.

Device test

1. On an unrooted phone, expect Root provider Unknown, Original boot image and Module checkpoint Needs attention, and no root prompt.
2. Save an original image in Root installer, mark a module scan stable, return and tap Scan again. Both should turn to No issue seen.
3. Install two manager apps and confirm the attention finding names both.
4. Check storage below 1 GiB and battery at 20% or less unplugged against the findings.

## Root evidence

**Framework manager apps** under Root evidence lists Vector and LSPatch package visibility and version in the current profile. Use **Scan again** after changing apps. These checks run without root and stay in memory. Neither package counts as a root provider. A hidden or embedded manager can be missing, and a matching package ID cannot verify the publisher, framework activation or patched apps.

Modification roadmap step 2, first part. `RootPanel`, `ClientPanel` and `ModulePanel` report their results to the dashboard through callbacks, and `observe` stores each with its time and the visible root manager set at that moment. `evidenceRows` shows Observed, Stale (the visible root manager set has changed since) or Unknown. Shizuku is not counted as a root provider. Nothing is written to storage, which keeps the earlier rule that the client version check is never persisted, and process death on reboot clears it.

Not done: Zygisk, framework activation and module scope have no checks, so their rows are permanently Unknown. Provider version comes only from the client's self-report.

Device test

1. Open the app on a rooted phone. Expect manager apps Observed and all other rows Unknown, with no root prompt.
2. Run Check root access, Check client and version, and Scan modules with root. Each row should show its result and time.
3. Uninstall or hide the manager app, return and Scan again. The three rows should turn Stale.
4. Force-stop the app and reopen it. All checked rows should be Unknown again.

## Module catalog

Toolbox roadmap item 0.13. The owner approved adding network access for it on 2026-12-24.

Listing format, `victorroot-catalog` schema 1, UTF-8 strict JSON:

```json
{"schema":1,"publisher":"Example","issued":1766540000,"expires":1767144800,
 "modules":[{"id":"demo","name":"Demo","version":"1.2","versionCode":12,
   "url":"https://example.org/demo.zip","sha256":"<64 lowercase hex>","size":12345,"changelog":"Text"}]}
```

Rules: exactly these fields; times in Unix seconds; `issued` at most 5 minutes ahead of the phone clock; `expires` in the future and at most 90 days after `issued`; at most 200 modules with unique IDs; HTTPS module URLs without user info; sizes up to 64 MiB; listing up to 1 MiB. The signature at `<listing URL>.sig` is a DER ECDSA P-256 SHA-256 signature over `VictorRootCatalog/v1`, one NUL byte, then the listing bytes. The context string keeps a VictorExtensions signature from being reused here. The newest accepted `issued` is stored per key fingerprint in private preferences to reject rollbacks.

Publishing a listing with OpenSSL:

```sh
openssl ecparam -name prime256v1 -genkey -noout -out catalog-key.pem
openssl ec -in catalog-key.pem -pubout -outform DER | base64 -w0   # paste into VictorRoot
{ printf 'VictorRootCatalog/v1\0'; cat index.json; } > signed-input
openssl dgst -sha256 -sign catalog-key.pem -out index.json.sig signed-input
```

Keep the private key off the phone and out of any repository.

Network: `HttpsURLConnection`, no caches, 15-second connect and read timeouts, at most three redirects, each rechecked as HTTPS, and byte limits enforced while streaming. Artifacts go to a temporary cache file, are checked for exact size and SHA-256, reviewed with `inspectArchive` and deleted in `finally`.

After a reviewed download, the panel can compare it with a ZIP picked on the phone through `ComparisonResult`, which `ArchivePanel` now shares.

Not done: mirrors, update notices for installed modules, MMRL repository import (unsigned) and installation.

Device test

1. Without a key, confirm Download listing stays disabled and no network request happens on opening Discover.
2. Host a signed listing, enter its address and key, compare the fingerprint, download and check the dates and modules.
3. Edit one byte of the listing, keep the old signature, and confirm rejection. Then try an expired listing and an older listing after a newer one.
4. Download and review one module. Change its listed SHA-256 and confirm rejection. Check the app cache holds no `catalog-` files afterwards.
5. Try an `http://` address and confirm it is refused. Turn on airplane mode and confirm a clear error.

## 0.14.0 preview · VictorSU rule backups

Victorious <Victorious93@users.noreply.github.com>

In System Center → Superuser, use **Export rules** before a clean install. Save the plain text document outside app storage. It contains diagnostic blocks, one-time limits and required package names. It excludes approvals, certificate references, logs, images and module state. Older builds without this feature cannot export these rules.

On the new installation, choose **Review backup**, check both resulting rows and tap **Apply restrictions**. Import can only add restrictions. Conflicting packages reject the whole import. Applying changes clears both timers. Recheck missing identities independently in App identity before saving references. Import never calls su.

Fleet Guide handoff for Victorious · Test a blocked UID check and a single-use module scan. Export, review on a fresh installation and dismiss first. Confirm nothing changed. Review again, apply, restart and verify both rules. Check that a conflicting package blocks the import and an absent reference still cancels a diagnostic.

## 0.14.0-preview · Combined diagnostics and image review

This preview combines #43, #44 and #45. On a selected boot image, the installer reads raw, gzip, XZ and framed LZ4 kernel data. APatch displays embedded settings separately from the manually selected configuration. KernelSU distinguishes exact release differences and accepts a SHA-256 reference for the uncompressed module.

Exporting or comparing the same image preserves earlier checks. A fresh import or restore starts a separate review, even for identical bytes. Close image review keeps private files intact. Manager changes invalidate pending local approvals and timers for both diagnostics. Saved restrictions stay in place.

No new install engine or partition writes are included. Follow the [device test handoff](DEVICE-TEST-HANDOFF.md) before drawing conclusions about a physical phone.

### Block both diagnostics

In System Center → Superuser, **Block both diagnostics** clears both local timers and pending approvals and saves both blocks together. Unblock the UID check and module scan independently. Each returns to asking, with existing one-time limits and identity rules preserved. This does not interrupt a running operation or change another app’s root grants.

### Recovery self-test

Choose **Run recovery self-test** in Root installer. VictorRoot generates a temporary synthetic image, checks its embedded kernel data, compares sample payload changes, verifies a backup against matching and different images and restores it to an isolated directory. No user files, root grants or partition access are required. A passing result covers local file handling only.

### Verify a rules backup

Choose **Export rules** under Superuser and save a new copy. Wait for **Saved and verified the exported rules.** VictorRoot closes and reopens the document to check its exact contents. If the provider cannot read it back or the contents differ, keep your previous copy and try another location. This check covers the saved snapshot only. Review the rules again before importing.

## 0.15.0 preview · Check a download before local signing

Victorious <Victorious93@users.noreply.github.com>

Under System Center → Superuser → Check downloaded APK, select the APK and paste the 64-character file SHA-256 from a trusted source. Compare the exact APK before re-signing it. The certificate fingerprint identifies the signer and differs from the file checksum. A matching file hash alone cannot establish who published it or guarantee an in-place update.

On Ubuntu the existing helper also accepts an optional third argument. Use `bash tools/sign-test-apk.sh input.apk output.apk "$EXPECTED_SHA256"` with the independently obtained checksum. A mismatch stops signing. Re-signing changes the file digest. Keep using your original private test key for subsequent builds.

Fleet Guide handoff · Verify a published digest, change one digit, try a truncated value and cancel the next picker. Confirm there is no stale match. Compare a second file with the original expected value. Check that the Ubuntu helper creates no output on mismatch. This review never installs or requests root.
