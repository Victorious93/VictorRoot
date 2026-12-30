# VictorRoot device test handoff

Victorious Framework · for whichever agent or person can drive a real Android phone (for example ChatGPT through a device connector). Written 2026-12-24 by Claude, which has no phone access.

Everything merged up to PR #45 passed CI (unit tests and debug APK, plus the Magisk-V preview job). **None of it has run on a phone.** This file says what to test first, how to record it, and what must never be done during testing.

## Ground rules

- Test the build, not the description. A step counts as passed only when it was run on a device and the observed result is written down. If a step was skipped or could not run, say so.
- Rooted steps go on a **spare** device with a working recovery path and a copy of the unmodified boot image kept off the phone.
- Never flash anything. Do not flash Magisk-V preview output. Do not unlock a bootloader as part of these tests.
- Choose one-time grants in the root manager when it offers them.
- Do not change code while testing. Record failures; fixes go in their own PRs afterwards.

## Get the build

1. Open the latest successful **Android CI** run on `main` and download the `victorroot-debug-apk` artifact.
2. Note the commit SHA of that run. Every result row needs it.
3. Install: `adb install -r app-debug.apk`

## Devices

From docs/MODIFICATION-ROADMAP.md: the rooted target is the original OnePlus Nord 5G (avicii) on Project Infinity X, and the rootless target is a Moto G Play. Record the exact OS build, API level and ABI before testing either. If a different phone is used, record that instead.

## Order of tests

Work down the list. Stop a tier if something earlier in it fails badly, and record why.

### Tier 1 · unrooted phone, no root prompts expected

| # | Area | Steps (details in docs/GUIDE.md) |
|---|---|---|
| 1.1 | Dashboard | Device test checklist items 1, 3, 4, 7, 8. No superuser prompt at any point. |
| 1.2 | Readiness check | GUIDE "Readiness check" step 1. |
| 1.3 | Root evidence | Rows start Unknown except Manager apps. Force-stop and reopen. |
| 1.4 | Module ZIP review and release comparison | GUIDE "Module release comparison" steps 1 to 4, using two real releases of one public module. |
| 1.5 | Checkpoints | GUIDE "Checkpoint export and import" steps 2 to 4 need a saved checkpoint, so on an unrooted phone only check that import of an edited file is rejected. |
| 1.6 | Activity log | Device test checklist item 15. |
| 1.7 | Catalog, offline paths | GUIDE "Module catalog" steps 1 and 5. |
| 1.8 | Image review (PRs #38, #40, #43, #45) | In Root installer, inspect a trusted unmodified boot image. Run **Compare all three methods**, **Check backup against this image** with a matching, a different valid and a corrupt backup, and **Compare with boot from ROM** with the full OTA. Then follow docs/MODIFICATION-ROADMAP.md "Root and recovery checks", "Image kernel diagnostics" and "Image review lifetime". Nothing should request root or write a partition. |
| 1.9 | FolkPatch (PR #39) | With FolkPatch installed, confirm the manager list shows FolkPatch, not APatch. |

### Tier 2 · rooted spare phone, read-only

| # | Area | Steps |
|---|---|---|
| 2.1 | Root check | Device test checklist items 2, 5, 6 and 14. |
| 2.2 | Module scan | Item 9 and item 10. |
| 2.3 | Readiness and evidence | GUIDE "Readiness check" steps 2 and 3, "Root evidence" steps 2 to 4. |
| 2.4 | Checkpoint round trip | GUIDE "Checkpoint export and import" steps 1 to 4. |
| 2.5 | Local approvals | GUIDE sections 0.8.0 approval scope, 0.9.0, 0.11.0 and 0.12.0. |
| 2.6 | Manager change (PRs #41, #44) | Run the root, client and module checks, then update or reinstall the manager app and tap Scan again. Earlier results should turn stale and stay stale after going back, pending prompts should close, both timers should reset, and saved blocks should stay. README "Manager changes and local approvals". |
| 2.7 | Checkpoint import review (PR #42) | Import a checkpoint file and confirm its contents and the warning about pushing out the oldest saved checkpoint show before anything is saved. |
| 2.8 | Deep checks | System Center → Run deep checks (one-time grant). Record each finding. On a rooted phone expect Verified boot orange and an su line from the manager. Confirm nothing changed afterwards (Scan again shows the same health). |

### Tier 3 · rooted spare phone, one reversible change

| # | Area | Steps |
|---|---|---|
| 3.1 | Module marker change | Device test checklist items 16 and 17 with a disposable test module only. |
| 3.2 | Change drafted from a checkpoint (PR #42) | With a disposable test module, build a disable draft from a checkpoint. Confirm it needs a fresh module scan first and still asks for plan confirmation and execution approval separately. |
| 3.3 | Firewall | Firewall → Load apps (one-time grant). Tick one test app, Apply, Check rules: it shows "Blocking 1 app" and that app can't load a page over Wi-Fi or mobile data, while others can. Remove all rules, Check rules: "No VictorRoot firewall rules are active." Restart and confirm no rule is left. Record whether ip6tables exists on the ROM. |

### Tier 4 · catalog online

Needs a test listing on any HTTPS host. Make one with a throwaway key:

```sh
openssl ecparam -name prime256v1 -genkey -noout -out test-key.pem
openssl ec -in test-key.pem -pubout -outform DER | base64 -w0   # paste into VictorRoot
# index.json: see "Module catalog" in docs/GUIDE.md for the exact format
{ printf 'VictorRootCatalog/v1\0'; cat index.json; } > signed-input
openssl dgst -sha256 -sign test-key.pem -out index.json.sig signed-input
```

Upload `index.json` and `index.json.sig` next to each other, point VictorRoot at the `index.json` address, then run GUIDE "Module catalog" steps 2 to 4 and the compare-with-a-local-ZIP step. Delete the throwaway key afterwards and never commit it.

Not in scope here: Magisk-V preview output and Extensions. They have their own GUIDE sections and should be a separate pass.

## How to report

Add one row per test to a new file `docs/DEVICE-RESULTS.md` in a PR:

| Date | Commit | Device and OS build | Provider and version | Test # | Result | Notes |
|---|---|---|---|---|---|---|
| | | | none, or the manager and version shown | 1.1 | pass / fail / skipped | what was seen |

Use pass only for what was observed. Link screenshots if the connector can attach them. When every row of a tier passes, update the matching "Device validation pending" notes in docs/GUIDE.md in the same PR.

## Combined preview checks · 0.14.0-preview

Use the artifact from the integration PR for this section. Record the commit, APK variant and device details with every result. Physical results are pending.

1. Inspect a trusted boot image and compare it against its full OTA and backup. Export to a fresh destination and check that the two earlier results remain. Close the review, recheck the private copy and confirm those results have cleared.
2. Inspect the same image under APatch and KernelSU. Record missing or unreadable settings as unknown. Compare a supplied module with a deliberately different digest, then clear the reference and confirm that the comparison returns.
3. On the spare test device, confirm a manager package change resets local diagnostic timers and dismisses a pending approval. Verify that a saved block remains. Skip this case if no controlled test package change is available.

### Rootless block and restart test

Use a disposable install. Block both diagnostics, close Superuser and verify the UID button is disabled. Force-stop and reopen. Unblock only Check root access. Verify the module row remains blocked and the UID check prompts again. Choose Deny and confirm VictorRoot reports that it sent no command. The CI navigation test covers this sequence.

### Synthetic recovery test

Choose Root installer → Run recovery self-test on a rootless device. Verify the pass result and repeat with a private copy selected. Its review must remain unchanged. Never treat this as a physical boot or partition restore test.
