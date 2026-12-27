# Modification Center roadmap

VictorRoot owns the user workflow. Vector-V and LSPatch-V remain independent GPLv3 builds. VictorLaunch retains standalone Mods access. Neither engine grants root. Preserve existing installer, scans and approvals.

## Delivery order

1. **Guidance** — System Center → Modules → Compare modification options. Compare one APK without root and system changes offline. Test both routes with module scans denied. API bounds filter options only.
2. **Read-only evidence** — Separate manager identity, actual privilege, provider version, Zygisk activity, framework activation and module scope. Record source and timestamp. Report missing evidence as unknown. Invalidate after reboot or provider change. Test hidden managers, stale folders and revoked grants.
   Implemented in the package scan — Vector and LSPatch manager visibility, version and scan time. Still open — authenticated runtime activation, Zygisk activity and module scope.
3. **Root and recovery** — Track Magisk-V, KernelSU-V and APatch-V separately. Require matching stock image and tested restore procedure before installation or removal. Verify grant, timed expiry and revocation per provider. Keep APatch framework support experimental until tested.
4. **Vector-V** — Verify release provenance, digest, ABI and provider combination before offering installation via the provider. Show reboot required until runtime confirmation. Support update, disable and rollback. Test a single scoped sample module before System UI. Verify safe mode and recovery with the manager unavailable.
5. **LSPatch-V** — Select an owned test APK and compatible module. Record original digest, signer and backup. Preview signing and update conflicts. Export separately, require install confirmation and keep patch history. Test cancellation, original restoration and data recovery. Never silently uninstall.
6. **Module management** — Separate root ZIPs from Xposed APKs. Show enabled state, package scope, settings, logs and conflicting targets. Require review of scope changes. Verify an unselected app stays unaffected.
7. **Discovery and WebUI** — Extend existing offline ZIP review with MMRL-style repositories, source trust, integrity checks and update diffs. Filter by provider and rootless support. Keep unknown WebUIs inert. Require origin isolation, explicit capability approvals and revocation tests before enabling a bridge.

## Fleet handoffs

| Owner | Acceptance test |
| --- | --- |
| VictorLaunch | Open relevant guide or manager after identity check. Standalone launcher works with VictorRoot absent. |
| VictorFiles | Inspect selected APK, compare signatures, export a separately signed copy and preserve original bytes. |
| DroidCommand-AI | Explain a redacted report on request. Embedded commands never execute. |
| ShizukuV | Optional supported package operations stop on revocation. Manual install remains available. |
| DreamOS | Use a disposable compatible guest for module tests. Record unsupported guest features separately. |
| Victorious Academy | Offline lesson distinguishes root grants, runtime hooks and APK signing with a recovery exercise. |

## Release evidence

Use the original Nord 5G (avicii) with exact Project Infinity X build recorded for rooted tests. Use an unrooted Moto G Play for rootless tests after confirming its API and ABI. Record OS build, provider, framework commit, module, expected result, observed result and recovery result per run. No device combination is verified by this plan.

## Root and recovery checks

Compare one original and one candidate across all three routes. Confirm a ramdisk change is ambiguous and a kernel-only image lacks both ramdisk targets. Check a matching backup, a different valid backup and a corrupt backup without restoring files. Physical recovery testing and provider-specific grant verification remain pending.

## Image kernel diagnostics

Compare the release banner and embedded configuration on the same SHA-256 checked kernel section. Test raw, gzip, XZ and framed LZ4 images, conflicting markers, missing settings and malformed streams. The external configuration remains separate. For avicii, record the exact Project Infinity X build and compare with an independent kernel configuration before drawing conclusions. No device test has been recorded here.

## Image review lifetime

Compare a ROM and a backup, then export or compare a second image. The last checks should remain visible for the same original. Reimport identical bytes as a raw file or restore from ZIP and verify that previous OTA claims disappear. Switching originals clears the independent configuration and reference. **Close image review** clears the selection without deleting private copies. These results describe past reads only.
