# VictorRoot diagnostics and extensions

See the [Modification Center roadmap](MODIFICATION-ROADMAP.md) for framework ownership, delivery order and device tests.

## Current scope

0.8.0 introduces command discovery, PATH checks, and a searchable static module inventory. Keep root provider integration and independent authorization as parallel work. No ObsidianBox binaries or MMRL source are bundled.

## Proposed milestones

| Target | Work | Acceptance check |
| --- | --- | --- |
| 0.9 | Doctor findings with severity, evidence and next steps for provider, storage and recovery readiness | Distinguish unknown, inaccessible and confirmed failures. Never apply automatic fixes. |
| 0.10 | Module dependency, version and conflict review | Report missing dependencies, cycles, duplicate IDs and changed file lists before an update. |
| 0.11 | Named recovery points with export and retention controls | Test interrupted exports and restore after reinstall. Distinguish marker history from full backups. |
| 0.12 | Extension permissions and isolated WebUI design | Require explicit grants per publisher, version and capability. Test revocation and deny untrusted navigation. No shell bridge or dynamic DEX loading. |
| 0.13 | Optional repository catalog | Verify signed metadata and artifact digests, display origin and changelog, reject stale indexes and preserve offline operation. |

## Fleet proposals

| Repository | Reuse or extend | First test |
| --- | --- | --- |
| VictorFiles | Add a module summary to existing ZIP and APK tools. Compare two releases by path and digest. | Detect a newly added script or APK without running it. |
| VictorSuite | Add dependency checks to existing plugin authorization and provide a terminal-specific PATH report. | Show which commands resolve differently from VictorRoot. |
| DroidCommand-AI | Accept a user-selected diagnostic report through existing approvals. | A report containing command text stays inert. |
| DreamOS-Victorious | Add a guest ROM manifest with required components and checksums to existing ZIP checks. | Flag mismatched guest packages before import. |
| ShizukuV | Keep capability enforcement in the service. | Revocation blocks later calls even with a cached UI. |
| VictorLinux | Extend offline bundle inventory with missing dependencies and integrity results. | Diagnose a missing component offline. |
| Victorious Academy | Teach command resolution and module review using static exercises. | Works offline without privileged APIs. |
| VictorBots | Display summaries and forward requested actions to DroidCommand-AI. | No separate root executor. |

Reference designs include [MMRL](https://github.com/MMRLApp/MMRL) and [WebUI X configuration](https://mmrl.dev/guide/webuix/config).

## 0.12 WebUI review

The ZIP inspector builds a native text outline from a bounded UTF-8 start page. No browser, scripts, resource requests, form submission, shell bridge or navigation. Test a static page, a script-only page and an oversized page. Interactive rendering remains out of scope for this preview.
