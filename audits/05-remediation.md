# ApexDrive audit follow-up · 2 January 2027

This record maps the [original 23 findings](04-project-audit.md) to the local candidate. The earlier inventory is a before-change snapshot. No changes have been pushed or published. Existing public builds and historic reports retain their old behavior.

## Candidate and checks

The optimized local release is **994,033 bytes**, version 1.0.0 (1), package `com.apexdrive.launcher`. APK SHA-256 is `639a9fa9045548ae361f3838d66fae30a7f6e5d8304fb7ebb2cfd6e786a4c4bd`. Android Build Tools verified v1 and v2 signatures with the same local development certificate as the handoff release. This cannot replace a GitHub build signed by another key. Keep the stock HOME app and ADB available during parked testing.

- The full offline Gradle run executed 77 tasks, including both APK variants, lint and 72 successful tests. Lint reported 0 errors and 109 warnings, down from 377 on the original offline run. There are no remaining HardcodedText or ContentDescription findings in this run.
- The API 27 read-only emulator passed the debug navigation, permission denial, permission restoration, seeded BootGuard recovery and subsequent normal launch checks. A live 1.3× font-scale change retained Settings. The saved diagnostic summary was inspected. All 11 screenshots were refreshed from this development build.
- The release installed over the matching local emulator package. With Android Settings in front, disabling GPS for 11 seconds then returning to Home produced a grey dot and unavailable speed. Re-enabling GPS restored green and a live stationary reading. This simulation did not measure road speed.
- Node syntax, local references, duplicate IDs, download consistency, screenshot equality and dimensions, and screenshot tab keyboard tests passed. Workflow YAML was parsed locally. Hosted signing and publication have not run.

## Findings and implementation

| ID | Change | Evidence or remaining acceptance work |
|---|---|---|
| H1 | Unified GPS freshness check for resume, units and telemetry. Cleared stale speed, heading, coordinates and status. | StateTransitionsTest and API 27 provider loss/recovery. |
| H2 | PIN and identity fields removed from shareable diagnostics. Added legacy report warnings. | Verify old copies are treated as sensitive. Build 58 remains unchanged until publication. |
| H3 | Only typed flags and counts enter the summary. Capture stays private. Added report deletion and removed the settings/property dump. | HeadUnitReportTest, saved summary and dialog reviewed. |
| H4 | README and site point to latest. Handoff distinguishes package IDs, versions, keys and rollback. | Local emulator upgrade passed. Production upgrade still needs the original key. |
| H5 | Verification builds unsigned release and separate .debug. Main-only production job verifies the signed artifact before publication. | Restrict the production environment to main and keep signing secrets there. Hosted environment policy and credentials were not changed. |
| H6 | Created a complete source ZIP including new classes, tests and CI files. | The archive is independent of the Git index. Local edits are uncommitted. Use the complete tree when submitting. |
| M1 | FM display, art and controls survive paused phone metadata. Playing sessions can take over without a title. | Playback policy tests. Check tuner event timing in car. |
| M2 | One transport route per tap. Active Topway bridge wins over unrelated paused sessions. | PlaybackPolicy route tests. Check physical AVRCP. |
| M3 | Radio checks focus, mux and gate results and handles focus loss. Unsupported hardware opens the selected radio app instead of broadcasting to unrelated vendors. | Verify vendor responses, RDS, focus loss and seek on T3L. |
| M4 | Per-device deadlines, cancellation and three-attempt budget. | Burst, reset and target-change tests. |
| M5 | Opt-out clears saved weather coordinates, stops queued work and invalidates late callbacks and readings. | Generation tests. Requests already transmitted cannot be recalled. |
| M6 | Fetch checks the same exponential retry limit for movement and timed refresh. | Delay boundary and maximum tests. |
| M7 | Local capture and vendor export are separate. Export shows size, caps total at 25 MiB, validates CRC and package update times, then renames a fresh file. | Test on a unit with readable vendor APKs. Old archives are never silently reused. |
| M8 | ReportController owns cancellation, lifecycle checks, dialogs and error feedback. Short summary never requires truncation. | Emulator summary checked. Exercise interruption during real vehicle capture. |
| M9 | Failed foreground promotion stops the service before bus registration. Revoked access stops overlay processing. | Verify OEM service policy and in-app fallback. |
| M10 | Versioned download is verified first. Promotion is serialized, rejects obsolete revisions and retains a rollback copy. | Hosted interruption testing pending. Replacing a rolling asset is not atomic. Versioned builds provide recovery. |
| M11 | Android handles font, locale, density and layout-direction recreation. Active tab is saved. Extracted XML text and marked decorative imagery. | Font scale and lint checked. True RTL and physical rotary controls remain device checks. |
| M12 | Added state tests, CI emulator smoke script and site checks. | Run ci/smoke.sh only against a disposable emulator. |
| L1 | Undo merges post-reset movement and average speed uses moving milliseconds. | TripAccumulatorTest. |
| L2 | Bounded panorama sampling, checked JPEG compression, sync and output dimensions before replacement. | WallpaperStoreTest. Physical storage failure injection remains untested. |
| L3 | Extracted PlaybackPolicy, PriorityRetry and ReportController from mixed UI responsibilities. | MainActivity remains large. Future feature extraction can proceed separately. |
| L4 | Removed stale size claims, documented development screenshots and labeled the historical prototype. New release metadata includes bytes and digest. | Both screenshot directories match. |
| L5 | Verified Gradle 8.2 distribution checksum, pinned actions to commit IDs, added Dependabot and site checks. | GitHub must run the updated workflow after review. |

## Remaining release checks

Before production promotion, test the physical Topway Bluetooth module, two-phone handover, FM seek/step and phone audio, climate overlay and recovery, read-only vendor permissions, cold boot and an actual same-key upgrade with settings retained. Keep raw vehicle logs and vendor archives private. The API 27 emulator cannot establish those results.
