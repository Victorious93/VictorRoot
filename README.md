# VictorRoot

**0.14.0-preview** reopens exported diagnostic rules and compares every byte before reporting success. It adds **Block both diagnostics** under Superuser and **Run recovery self-test** under Root installer. The self-test checks a synthetic image, payload differences and ZIP recovery offline in a temporary folder. It cannot verify a phone's recovery path. Unblock each local diagnostic separately after using the joint block. [Device checks](docs/DEVICE-TEST-HANDOFF.md) remain pending.

An Android root manager and installer in development, with an offline System Center. The goal is to install and manage a user-selected root implementation on supported hardware. The standard installer prepares images. An experimental ARM64 build also creates Magisk-V test files. VictorRoot inventories manager apps in the current Android profile and displays device, OS, kernel, security patch and ABI details.

## Deep checks (root)

Under System Center → Health, **Run deep checks** runs one fixed, read-only root scan. It reports the verified boot state (green, yellow, orange or red), whether dm-verity is enforcing, any system partition mounted writable, setuid files in `/system`, `/vendor`, `/product` and `/system_ext` (first 50), `su` copies in system paths, root scripts in `/data/adb/post-fs-data.d`, `service.d` and `boot-completed.d`, and the hosts file's line count. It changes nothing. File names with unusual characters are counted and not shown. Results stay in memory. An orange state or a root manager's `su` is expected on a rooted phone; the card says what each finding means. Not yet run on a phone.

## Firewall (root)

The **Firewall** tab blocks the internet for the apps you tick. Tap **Load apps**: VictorRoot asks root for `cmd package list packages -3 -U`, so it needs no see-all-apps permission and lists package names with their UIDs. Tick apps, then **Apply**. VictorRoot puts one DROP rule per app UID in its own chain, `victorroot_fw`, hooked at the top of OUTPUT in both iptables and ip6tables. **Remove all rules** takes the hook and the chain away. **Check rules** shows what is active now. Each step runs only on a tap and goes through your root manager's prompt. Only fixed command text and checked app UIDs (10000 to 19999 in each user) are ever passed to `su`.

Rules live in the kernel, so a restart clears them. Your ticks stay saved, so tap Load apps and Apply again after a restart. Blocked apps can still look up names through Android's DNS service but cannot connect. Android's own network rules may change on some ROMs; check the result with Check rules. Not yet run on a phone.

## Root installer · preparation

The initial test target is the original OnePlus Nord 5G (avicii, AC2001 or AC2003) running Project Infinity X. Compare the displayed build and kernel with the ROM release. Use the unmodified image from the identical build. Keep the original elsewhere before considering installation. Unlocking can erase user data.

Choose Magisk, KernelSU or APatch to inspect a raw image. The app checks Android boot headers v0–4 and minimum payload sizes, then rereads its local copy for a SHA-256 comparison. A matching checksum only verifies the copy. Device hints never establish compatibility. The standard build contains no patch engine. Neither build can unlock a bootloader, flash partitions or manage other apps’ root grants.

Choose **Compare all three methods** after inspecting an image. The cards show payload availability and the limits of this build. Use **Compare a patched image** to see how the same pair differs for each method. Switching methods retains the pair. The observed changes cannot identify the patcher.

## How to read a scan

- **Visible** means Android returned package metadata for a known app ID. The version comes from that package. This does not verify its signature, running service or privileges.
- **Not visible** covers missing, hidden, renamed and otherwise unavailable packages.
- **Check blocked** means Android denied the query.

VictorRoot checks common IDs for Magisk, KernelSU, KernelSU Next, APatch, [FolkPatch](https://github.com/Victorious93/FolkPatch/blob/0f3f42ba02d6441dbbeb247f34c0f5eabc14e393/app/build.gradle.kts), SukiSU Nova and Shizuku. Shizuku can run through ADB. Multiple matches are shown independently. FolkPatch uses the installed ID `me.yuki.folk` even though its source namespace is `me.bmax.apatch`. Visibility does not select an installer route. The scan runs on resume or when you tap Scan again. Results stay in memory.

When a scan detects a change in root manager visibility, version, or Android's package update timestamp, earlier root, client and module observations become stale. Returning to the previous package set does not revive them. Repeat the relevant check to refresh it. Extensions lose the previous module count. Shizuku changes alone do not invalidate these results. This comparison cannot identify the active provider or detect every package replacement.

## System health

Each scan checks SELinux with unprivileged `/system/bin/getenforce` and refreshes battery level and charging state, system RAM, space on the app’s storage volume and Android’s thermal status (Android 10+). These readings stay in memory unless you save them. A blocked or missing reading says nothing about device health. Scanning never requests root.

## Readiness check

Below the health readings, **Readiness check** lists findings for the root provider, the saved original boot image, the module checkpoint, storage, battery, thermal stress and SELinux, most pressing first. Each finding says **Needs attention**, **Check blocked**, **Unknown** or **No issue seen**, with a suggested next step. Blocked and unknown are kept apart from real problems: a hidden manager app or a denied reading is not a failure. The check uses only the current scan and the app's own saved files. It requests no root, changes nothing and fixes nothing automatically.

## Check root access

Only **Check root access** runs `su -c "/system/bin/id -u"`. A provider may display a prompt or apply a saved policy. Choose a one-time grant when available. VictorRoot closes the child process after the check and stores no grant. The optional activity log can record the outcome. Provider policies may persist separately.

A successful result requires exit code zero and only UID 0 in the trimmed output. This is evidence for that one command. It cannot authenticate a provider, identify which manager answered, or predict future access. The app does not install modules, manage other apps' grants or modify boot images.

## Identify the superuser client

**Check client and version** explicitly runs `su -v` with a five-second wait. A manager may prompt. VictorRoot recognizes version suffixes from [Magisk](https://github.com/topjohnwu/Magisk/blob/master/native/src/core/su/su.cpp), [KernelSU](https://github.com/tiann/KernelSU/blob/main/userspace/ksud/src/su.rs), [KernelSU Next](https://github.com/KernelSU-Next/KernelSU-Next/blob/dev/userspace/ksud/src/su.rs) and [APatch](https://github.com/bmax121/APatch/blob/main/apd/src/apd.rs). The panel also shows a numeric client version when recognized. Both KernelSU variants can report the same family. An unavailable or unfamiliar response stays unverified. This does not authenticate the executable, establish root access or authorize module changes.

## Root evidence

**Framework manager apps** under Root evidence lists Vector and LSPatch package visibility and version in the current profile. Use **Scan again** after changing apps. These checks run without root and stay in memory. Neither package counts as a root provider. A hidden or embedded manager can be missing, and a matching package ID cannot verify the publisher, framework activation or patched apps.

**Root evidence**, below the superuser client panel, keeps six kinds of evidence apart: manager apps, actual privilege, the superuser client's self-report, module folders, Zygisk activity and framework activation. Each row shows its source, the result and the time, or **Unknown** when nothing has been checked. A result turns **Stale** when the set of visible root manager apps changes, because it may describe a different provider. VictorRoot has no Zygisk or framework check yet, so those rows always say Unknown. Results stay in memory only and clear when the app closes or the phone restarts. The panel starts no checks of its own.

## Local activity

Enable logging on the dashboard to keep the latest 40 events in private app preferences. Only timestamps and predefined event codes are stored. These cover completed dashboard scans, check requests and outcomes, report previews, clipboard copies and sharing attempts. A request may have no outcome if interrupted. A launch cannot establish delivery or model execution. The log does not track external manager prompts, contain report content or appear in shared reports. Clear it while keeping logging enabled, or disable logging to erase it. Saved snapshots are independent.

## Review a module ZIP

Open System Center → Modules → Inspect module ZIP. This works without root. VictorRoot temporarily copies up to 64 MiB to private cache and reads the ZIP directory and a root-level module.prop (up to 16 KiB). The inspector accepts up to 4,096 entries. It rejects duplicate or unsafe names and shows recognized file paths, the archive SHA-256 and metadata supplied by the author. Compare the digest with an independent trusted reference. A path listing cannot detect all code or establish safety.

An existing complete module scan allows an exact ID comparison. A matching ID can also be used by an unrelated publisher. Review does not initiate a root scan, execute scripts, install files or send the ZIP anywhere.

## Compare two module releases

After reviewing a ZIP, tap **Compare with another ZIP** and pick a second release of the same module, such as an update. VictorRoot hashes every file in both archives on the phone (up to 256 MiB of uncompressed content each) and lists added, removed and changed files. Scripts, native code, DEX and APK files, SELinux rules, system properties and module.prop that were added or changed are listed first. It also compares the numeric `versionCode` and flags a downgrade, and names newly recognized features such as boot scripts or Zygisk files.

A ZIP whose file contents disagree with its own size or CRC listing is rejected as unreadable. A different module ID stops the comparison. A file list cannot show what changed code does or whether an update is safe. Nothing is installed, extracted to storage or run, and neither ZIP leaves the phone.

## Module catalog (optional, online)

Open **Discover** → **Module catalog**. Enter a listing address and the publisher's P-256 public key, compare the shown key fingerprint with one the publisher gave you another way, then tap **Download listing**. VictorRoot fetches `<address>` and `<address>.sig` over HTTPS only. It accepts the listing only if the signature matches the key, it has not expired, it covers at most 90 days and it is not older than a listing already accepted for that key. It then shows the publisher, origin, dates, modules and changelogs.

**Download and review** fetches one module ZIP, checks its size and SHA-256 against the signed listing, runs the same offline ZIP review as a local file, compares the module.prop ID with the listing and deletes the file. Nothing is installed or run. After a download, **Compare with a ZIP on this phone** lists what the new release adds, removes or changes against the version you have, using the same release comparison as the ZIP review. A valid signature only shows the listing came from whoever holds that key.

This is the only feature that uses the network, and only after a tap. Cleartext HTTP is refused. **Forget catalog source** erases the saved address, key and accepted dates.

## Inspect module folders

The optional module scan highlights the exact `zygisk_vector` folder used by Vector-V. A disable marker or pending removal is shown separately. A partial scan can miss the folder. This check cannot verify the module publisher, Zygisk activity or runtime activation.

**Scan modules with root** makes a separate, optional superuser request. Choose a one-time grant where supported. The fixed scan checks UID 0, reads up to 32 non-hidden directory entries under `/data/adb/modules` and checks for `disable` and `remove` files. It skips symbolic links and does not run module scripts. The list cannot confirm which manager provided access or which modules loaded. A failed scan leaves access unverified.

Unsaved results stay on the current screen until cleared, rescanned or the activity is recreated. Returning to the app never repeats a privileged scan.

## Plan a module change and check restoration

1. Run **Scan modules with root**. Within two minutes, choose one module from a complete list with no pending removals. Save the plan to retain the original folder names and markers in private, backup-excluded storage across restarts.
2. Verify the folder identity in your trusted manager. Choose **Disable with root** or **Enable with root** and confirm. VictorRoot requires an existing superuser provider. It checks the saved plan and folder markers before changing one empty disable file. Pending removals, update markers, unexpected visible entries and linked module folders block the change.
3. A separate root scan verifies the expected state. After any interruption or timeout, select **Verify markers with root** before retrying. You can also make the change manually in the provider manager and verify here.
4. Use **Plan restoration** and confirm the reverse change separately. Forgetting a plan does not reverse a change. No reboot is initiated. Enabling a module may allow privileged code at startup. Only use trusted modules and avoid concurrent changes. Provider-specific hooks are not invoked.

Verification lists differences against the expected inventory. A failed or interrupted check never counts as a match. Run verification again after returning to the app. If the plan file is damaged, **Reset damaged plan** asks for confirmation and checks the file again before removing it. It preserves readable plans and separate scan histories.

A marker comparison cannot detect replacement of a module with the same folder name, confirm activation or recover a device that fails to boot. Keep a separate device recovery method. This is not a backup of module files.

## Compare saved scans

Use **Save health scan** to keep the displayed readings, kernel and patch date. **Save module scan** separately stores folder names and markers from a complete scan. Neither action starts a scan. Each history keeps five manually saved snapshots in private, backup-excluded storage. Saved entries can be viewed after reopening the app without another root request.

Select a date to compare against the current scan. Missing readings are marked **Cannot compare**. Newly listed or missing folders describe visibility changes only. Partial scans cannot establish a change. Clearing the live module list leaves saved scans intact. Use **Clear module history** or **Clear health history** to delete the corresponding saved data.

## Review and share a diagnostic report

Local review uses fixed rules for battery level (20% or less), thermal stress, Android's low-memory flag, app storage below 1 GiB and SELinux mode. These are prompts to investigate. They cannot establish the cause of a problem or certify device health.

**Preview diagnostic report** shows the UTC scan time, five broad categories and applicable suggestions. No device identifiers, exact capacities, manager or module names, root results, logs or history are included. Cancel to keep it local. **Choose app** opens Android sharing. The selected recipient gets the previewed text and controls how it is used. DroidCommand-AI's shared text entry point is a display-only preview. Sharing does not request an AI analysis or run repairs.

For a clipboard-free handoff, tap **Open in DroidCommand-AI**. This sends the previewed text to the installed Android component in `ai.droidcommand.app`. It does not authenticate the app's signing key. If unavailable, the preview stays open. In a compatible build, reveal the text, tap **Continue to local review**, select a GGUF model and tap **Explain locally**. The model receives only the five categories.

For manual transfer, tap **Copy report**. The clipboard may retain this text. In DroidCommand-AI Chat options, select an imported GGUF model, open **Explain a VictorRoot report**, paste the report and review the categories before tapping **Explain locally**. Clear the clipboard after use. This is a manual handoff. Cross-app testing is pending.

## Build and test

Use JDK 17, Gradle 9.8.2 and Android SDK platform 37 with build tools 37.0.0. Set ANDROID_HOME to the SDK directory. From the repository root run

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Android 8.0 or newer is required. On an unrooted device, confirm that the dashboard opens without a superuser prompt. Try a device with a known manager, then switch back to VictorRoot and check that the version refreshes. Root access should stay unverified in both cases.

Tap **Check root access** separately to test the provider. The app waits up to 20 seconds for the child process. Unknown errors remain unverified.

Architecture, decisions and progress are tracked in [docs/GUIDE.md](docs/GUIDE.md). The ordered phone test plan, for whoever can drive a device, is [docs/DEVICE-TEST-HANDOFF.md](docs/DEVICE-TEST-HANDOFF.md).

## Dashboard shortcuts in 0.3.0

Swipe the top row to reach Access, Health, Managers, Modules, Activity and Device. Selecting a section scrolls to it without issuing a new privileged request.

Health includes battery temperature, bootloader lock, Verified Boot color and active slot when Android exposes them. The battery sensor and overall thermal stress measure different things. Boot properties are local observations and cannot attest to device integrity. Missing or unexpected values remain unavailable. Saving a health baseline includes these readings. The shared summary still omits them.

## 0.4.0 · Preserve and compare images

1. In Root installer, inspect an unmodified raw image from the exact installed firmware, or recheck a private copy. VictorRoot cannot establish the source or authenticity of that image.
2. Select **Export original image** and choose a trusted destination outside app storage. Wait for readback verification. Keep a second copy off the phone before clearing app data. A failed or interrupted export may leave a partial document.
3. Choose the method, then **Compare a patched image**. Select a separate raw image produced elsewhere. VictorRoot reads that file without retaining it. The comparison looks for ramdisk changes for Magisk and KernelSU LKM, or kernel changes for APatch. It flags unexpected changes and layout differences.

A matching change pattern is only an observation. It cannot prove which program modified an image, that it will boot, or that it fits a particular partition. This version never patches or flashes an image.

## Full OTA image import

In **Root installer**, choose the method and the partition confirmed for your exact ROM build. Select a full OTA ZIP with a top-level payload.bin, or the payload file itself. APatch offers boot only. A raw image remains an alternative. Files are read on the phone without a root request. Keep the installer open and allow space for two partition images.

Supports version 2 full payloads with one destination extent per operation and REPLACE, REPLACE_BZ, REPLACE_XZ or ZERO data. The extractor rejects unsupported operations, incremental updates, overlapping or incomplete layouts, missing partitions and mismatched partition hashes. It limits manifests to 16 MiB and output to 512 MiB. A matching manifest hash does not verify the ROM publisher, device or build. This stage does not patch images or flash partitions.

Tests use synthetic fixtures. A full Project Infinity X release for avicii still needs validation against an independent extraction. Format reference: [Android update metadata](https://android.googlesource.com/platform/system/update_engine/+/refs/heads/main/update_metadata.proto).

## Experimental Magisk-V build

The separate ARM64 preview uses [Magisk-V at abfc69364d5b](https://github.com/Victorious93/Magisk-V/tree/abfc69364d5b8b9ea39c4cd2f0b3e13c534bc3d6). It operates on trusted local firmware copies with a ramdisk. Select Magisk, recheck the original and choose **Create Magisk-V test image**. Select a new destination. A failed or interrupted operation can leave an empty or incomplete document. Delete it.

The engine runs without su, keeps verity and encryption flags enabled, and never writes a partition. The output must have a recognized Magisk ramdisk, matching kernel hash and layout, fit within the source file size and pass export readback. **Do not flash preview output.** The manager signing relationship, physical ARM64 execution and boot compatibility with the Nord’s exact Project Infinity X build remain unverified.

From a clean checkout on Linux with Android SDK, JDK 17, Python 3, Rust and Gradle as in CI, run `bash tools/build-magisk-v.sh`, then `gradle -PmagiskPreview=true :app:assembleDebug`. The preview bundles the pinned fork's native tools and scripts under its [GPLv3 license](https://github.com/Victorious93/Magisk-V/blob/abfc69364d5b8b9ea39c4cd2f0b3e13c534bc3d6/LICENSE), included under assets/magisk-v. Its complete source and submodule references are at the pinned link above. The standard APK does not include these components.

## 0.5.0 · Check the source image

Enter the SHA-256 for the exact unmodified raw partition if you have an independent reference. A ZIP or payload.bin digest covers different bytes. A missing reference is shown as unchecked. Invalid input or a mismatch disables the Magisk-V preview. The reference stays in memory. Changing the OTA partition clears the candidate. Switching methods keeps the candidate for comparison. The preview checks available private storage before creating its workspace. Its estimate of six image lengths plus 128 MiB cannot guarantee sufficient space for every compressed image or external destination.

## Keep a test signing identity on Ubuntu

CI runners use temporary signing keys. Use a dedicated local key for repeat installs of trusted VictorRoot test APKs. The helper accepts signed, debuggable VictorRoot packages. Check the source and published SHA-256 yourself before signing. Anyone with the key and password can sign an update. Never use this test key for production or grant it permanent superuser access.

Use JDK 17, Bash, GNU coreutils and Android SDK build tools 37.0.0. Set ANDROID_HOME to the SDK directory. Run from a trusted checkout. Initialize once and enter the same new password at all three prompts.

```bash
bash tools/sign-test-apk.sh init
```

Back up the private directory printed by the helper and keep its password separately. For each new build, including the first, use a new output filename.

```bash
bash tools/sign-test-apk.sh "$HOME/Downloads/VictorRoot-0.5.0-debug.apk" "$HOME/Downloads/VictorRoot-0.5.0-local.apk"
```

Install the local APK. Moving from a differently signed CI build requires removing the old installation once, which erases private app data. Export important originals first. Subsequent updates need the same key, package ID and a compatible version code. Never sign a third-party APK because it claims the same package name.

## KernelSU-V module check

Choose KernelSU in Root installer. The running kernel release is compared with the [fork’s build matrix](https://github.com/Victorious93/KernelSU-V/blob/aa2bf79f14b2ccb416f6e9cf5cc7ff3d76210e15/.github/workflows/build-lkm.yml). Android version alone cannot select a module. If the kernel omits the Android tag or the required 6.18 generation, the result stays unresolved.

**Inspect KernelSU-V module** reads an uncompressed ARM64 kernelsu.ko up to 16 MiB. It compares the ELF module's vermagic with the running phone, independently of any saved boot image. A shared target cannot establish provenance, signatures, symbol compatibility or bootability. Compare the displayed SHA-256 against an independent reference for the uncompressed .ko. Invalid or mismatched values pause the module comparison. Selecting another module clears the reference. A shared build target can still have different exact release strings. The check never loads or saves the module. Installation remains pending.

### Compare the staged boot kernel

With KernelSU selected on ARM64, inspect or recheck a boot image. VictorRoot scans only its kernel section for a Linux release banner and checks that section against its saved SHA-256. Raw, gzip, XZ and framed LZ4 scans are limited to 128 MiB of input and expanded data. Missing, conflicting or unreadable banners leave the result unresolved. A kernel-free init_boot image requires a separate matching boot image for this check.

Inspect a module to compare the three build targets. A release difference between the image and the running phone is reported even if their target labels agree. The banner is an identification hint. Verify the complete image digest separately against a trusted reference. No installation or partition writes are performed.

### Portable image backups

After inspecting an image, select **Back up original and checksum**. Save the ZIP off the phone. VictorRoot reads the complete export back and compares its SHA-256 with what it wrote. The ZIP contains SHA256SUMS and original.img. After extracting both files on Ubuntu, run `sha256sum -c SHA256SUMS` in that directory.

**Check backup against this image** reads the two backup entries without restoring files. It distinguishes an invalid checksum from a valid backup of another image. This checks image contents only. It does not test device recovery or authenticate a ROM.

**Restore private copy from ZIP** reads the two entries, checks the image layout and digest, then stores the verified image inside VictorRoot. Use backups you trust and compare against an independent ROM checksum when available. This cannot recover a phone that fails to boot. Never flash the backup ZIP.

## Compare a saved image with a ROM

Use **Recheck** on a private copy, inspect a raw image or restore a backup. Choose the intended partition under **Full ROM package**, then **Compare with boot from ROM** or **Compare with init_boot from ROM**. Select a trusted full OTA ZIP or payload.bin. VictorRoot rechecks the private image and reconstructs one temporary partition. The comparison leaves the original selected and saves no second image.

Read both results. Identical image bytes can occur in different phone builds. A matching phone build can also accompany a different image. A standalone payload has no phone metadata. The strict import option only affects imports. These checks do not authenticate the ROM.

## 0.6.0 · Match a full OTA to the running build

On the original Nord, open **Root installer** and enable **Require this phone’s build** before selecting the full Project Infinity X ZIP. The check compares the package’s device list, target fingerprint and incremental version with the phone. Strict mode stops before saving an image if any value differs or cannot be compared. Leave the option off to inspect another build or a standalone payload. It applies only to OTA imports.

The streaming reader sees text metadata only when it precedes payload.bin. A missing or later entry leaves the build unverified. An exact match cannot authenticate a download, verify a partition choice or guarantee a successful boot. Keep an independent recovery copy.

## 0.7.0 · Providers

Open **Providers** to see the available tools, visible manager apps and optional client version check. Choose a method to open its installer. Package visibility and the reported client family cannot authorize superuser requests.

With **APatch** selected, inspect a kernel-bearing boot image. The installer looks for a bounded gzip configuration between Linux IKCONFIG markers inside the checked kernel section. It shows the two symbol settings separately from any external configuration. Missing or ambiguous settings cannot confirm support. Legacy LZ4 is unsupported.

For a manual check under **APatch**, choose **Check kernel configuration** and select a plain UTF-8 kernel .config file up to 2 MiB. The check reads the two symbol settings described in the [upstream requirements](https://github.com/bmax121/APatch#requirements). The device ABI is shown separately. No root request, file retention, installation or module loading occurs during this check. A configuration file may belong to a different kernel. APatch-V patching is still pending.

## 0.8.0 · VictorSU local approvals

In System Center, **Check root access** and **Scan modules with root** now ask for local confirmation. Deny, allow once, or approve repeat taps on that same button for 15 minutes. Use **Superuser** in the section shortcuts to see remaining time or revoke. No automatic runs occur.

These two controls do not grant root to other apps, alter your provider policy or cover separate recovery scans, marker changes and client version checks. The installed provider may still prompt or remember its own decisions. Leaving System Center or recreating its screen clears local approvals. Revocation affects future taps only.

## 0.8.0 · Toolbox and module review

Open **Toolbox** for a read-only inventory of 22 named utilities, including BusyBox and Toybox. Doctor checks the app’s PATH for duplicates, missing folders, command conflicts and unresolved links. Tap a command to see observed locations. Unseen means the app could not find an executable in the checked folders. Root and terminal environments can differ. This scan does not invoke the files, identify their versions or enumerate multicall applets.

Under **System Center → Modules**, inspect a ZIP and choose **Browse ZIP files**. Search for paths such as webroot/, .apk or .dex. Choose **Preview WebUI** to inspect up to 32 static text elements from webroot/index.html (UTF-8, 64 KiB maximum). Labels may be misleading. Scripts, links and forms remain inactive. WebUI X configuration is identified by filename only. See the [development plan](docs/TOOLBOX-ROADMAP.md).

## 0.9.0 · Superuser

In System Center, open **Superuser**. Block the UID check or module scan independently. A block survives reopening VictorRoot and cancels that action’s temporary approval. Unblocking restores the prompt. The screen also shows remaining time and lets you revoke future uses. Running commands can finish.

If local activity logging is enabled, approval history shows local decisions from the shared 40-event log. Clear it under Activity. Provider responses are recorded separately from local consent. These controls cover two diagnostic buttons only. They do not grant root to other apps or block independent recovery, marker or version checks.

## 0.10.0 · Identity and update review

Open **System Center → Superuser → App identity**. Select VictorRoot or a known visible manager. Verify its certificate fingerprints independently before saving a local reference. Refresh after an update to compare the package, Android UID and full set of current signing certificates. A new UID can follow a reinstall. A signer change can reflect key rotation. Review changes before replacing a reference.

Use **Check downloaded APK** to compare a single signed APK up to 128 MiB with the installed VictorRoot, regardless of which manager is selected. The app does not install the file. A signing mismatch is a reason to pause and check your build source. Export private originals and recovery information before removing any installation. Android makes the final update decision.

These checks never grant privileges or establish the identity of an incoming caller. No extra package visibility or permissions are requested.

## 0.10.0 · VictorExtensions dashboard

Scroll the top tabs to **Extensions**. Try the built-in examples or select .vext, .vtheme and .vflow documents together with all exact dependencies. VictorRoot checks schema, host, declared capabilities, dependency order and original file digests. Each selection replaces the previous review. If any file fails, no partial list appears.

Built-in examples can show earlier scans locally while their screen stays open. For imported packages, verify the entire signed selection first. Choose **Show once** under the verified ID, version and key fingerprint for one requested summary. Close the dialog to discard the snapshot. Revoke any key to invalidate the full batch. Returning after leaving the screen requires verification again. The module count comes only from an earlier complete System Center scan in this session. Clearing that list removes the count. No extension receives data, executes steps, installs a theme or triggers root. Verify SHA-256 against a trusted source separately. Reviews stay in memory across tab changes and are discarded on activity recreation.

## Optional publisher check

After reviewing a VictorExtensions batch, choose a P-256 DER public key for each package ID. Confirm the displayed SHA-256 fingerprint using a trusted independent source. Select every original file together with its detached signature, named by appending .sig to the entire filename. For example, select health.vext and health.vext.sig. Use distinct filenames.

Verification checks all dependencies and compares the signed bytes with the digests in the open preview. Revoke any key to invalidate the batch. Keys are retained only for this review. Leaving the screen, replacing the selection or recreating the activity discards trust. This does not execute packages, verify real-world identities or grant permissions. [Publisher tooling and signature format](https://github.com/Victorious93/victorious-fleet/blob/677f93ff6d8f3fd0f23cb4ba73614c43268ef954/victor-extensions/PUBLISHERS.md).


## Recovery checkpoints and Discover

After a stable boot, run a complete scan in System Center → Modules and mark it stable. Rescan after changes. Newly present folders are leads for investigation only. The comparison cannot detect in-place updates, verify the running provider or diagnose a failed boot. Clear checkpoints separately from ordinary scan history, especially when changing ROMs or providers. No automatic intervention runs.

Up to five checkpoints are kept. Use **Newer** and **Older** to pick which one to compare against. **Export this checkpoint** writes a small text file with the scan time, folder names and marker states to a location you choose, then reads it back to confirm the copy. Keep it off the phone. After reinstalling VictorRoot, **Import a checkpoint file** brings it back as the newest checkpoint. Edited or unrecognized files are rejected. The file lists your module folder names, so treat it as private. It is not a backup of module files.

Discover filters eight offline references by name or purpose. Category links open Awesome Android Root on GitHub externally. No download or execution takes place in VictorRoot.

## 0.11.0 · Optional identity check

In System Center → Superuser → App identity, select an app, independently verify its certificates and save its reference. Choose **Require** to check that package before every UID check and module scan, including taps during a timed approval. The default is off. A failed check cancels the request and clears both timed approvals. Forgetting the required reference keeps the checks locked. To return to ordinary prompts, choose **Stop requiring identity**.

This checks a visible Android package at request time. It cannot authenticate the process answering su or control other apps.

## Manager changes and local approvals

VictorSU checks manager package visibility, version and update time on completed dashboard scans and before reusing or accepting an approval. A change cancels pending local prompts and both diagnostic timers. Blocks, one-time-only rules and saved identity requirements stay in effect. Tap again to start a new request. Shizuku alone does not reset these timers. The scan cannot authenticate the process answering su or stop work already running.

## 0.12.0 · Separate diagnostic rules

Under System Center → Superuser, choose **Limit to one-time approvals** for either action to revoke its timer and disable 15-minute approvals for that action. Enabling the timer option again requires a fresh approval. Blocks remain in force.

In App identity, save an independently verified reference and choose which action requires it. Clear an existing requirement before assigning a different package. Previous shared requirements carry over to both actions when upgrading in place. Changing requirements or failing a check clears both timers. Forgetting a reference leaves linked actions locked. These rules apply only to VictorRoot’s two local diagnostics.

To check persistence, assign different packages, limit one action to single use, restart and check both rows. Forget one reference and verify that only the linked action fails its identity check. Clear that requirement and verify the other remains after restarting.

## Security checks

`.github/workflows/security-scan.yml` scans for committed secrets (gitleaks, full git history) and known-vulnerable dependencies (osv-scanner, plus direct Gradle dependencies) on every pull request, on pushes to `main` and weekly. It is report-only: findings show as warnings and in the run summary, with secret values redacted, and never block a merge.

## 0.14.0 preview · VictorSU rule backups

Victorious <Victorious93@users.noreply.github.com>

In System Center → Superuser, use **Export rules** before a clean install. Save the plain text document outside app storage. It contains diagnostic blocks, one-time limits and required package names. It excludes approvals, certificate references, logs, images and module state. Older builds without this feature cannot export these rules.

On the new installation, choose **Review backup**, check both resulting rows and tap **Apply restrictions**. Import can only add restrictions. Conflicting packages reject the whole import. Applying changes clears both timers. Recheck missing identities independently in App identity before saving references. Import never calls su.

## 0.15.0 preview · Check a download before local signing

Victorious <Victorious93@users.noreply.github.com>

Under System Center → Superuser → Check downloaded APK, select the APK and paste the 64-character file SHA-256 from a trusted source. Compare the exact APK before re-signing it. The certificate fingerprint identifies the signer and differs from the file checksum. A matching file hash alone cannot establish who published it or guarantee an in-place update.

On Ubuntu the existing helper also accepts an optional third argument. Use `bash tools/sign-test-apk.sh input.apk output.apk "$EXPECTED_SHA256"` with the independently obtained checksum. A mismatch stops signing. Re-signing changes the file digest. Keep using your original private test key for subsequent builds.
