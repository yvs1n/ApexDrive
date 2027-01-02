# ApexDrive project and release audit

**2 January 2027 · Android HOME launcher · Hyundai Santa Fe 2015 · Topway Allwinner T3L · API 27 · 1024 × 600 · 2 GB RAM**

**Decision — hold public promotion of the working tree.** The local candidate builds and passes its JVM tests. The largest immediate risks are misleading GPS status, sensitive data in diagnostic reports, and incompatible installation instructions. The downloaded release, README preview and local build are three different products from an installer's perspective. Keep the stock launcher and recovery access available during parked testing.

**Immediate actions**

1. Warn build 58 users to review existing reports privately before sharing. The Bluetooth section can contain the pairing PIN. Keep raw vehicle captures and vendor archives private.
2. Send new users to one clearly identified release. Preserve the signing identity of build 58. Do not advise uninstalling a working HOME app to resolve a signature mismatch.
3. Preserve the complete candidate, including the untracked Java files. Correct the GPS and report paths, verify media routing, and run the parked hardware checks below before recommending an upgrade.

[Problems](#problems) · [Install compatibility](#install-compatibility) · [Verification](#verification) · [Release gates](#release-gates) · [File inventory](04-file-inventory.csv)

## What was audited

I read [HANDOFF.md](../HANDOFF.md), [AGENT_HANDOFF.md](../AGENT_HANDOFF.md) and [IMPROVE-STATE.md](../IMPROVE-STATE.md). The unified handoff describes the developer's working directory. The public repository still has the earlier agent guide. I used the current source, build output, Git objects and downloaded APK metadata to distinguish shipped behavior from work in progress.

| Snapshot | Evidence | Meaning |
|---|---|---|
| [Public main](https://github.com/yvs1n/ApexDrive/tree/9226856fb25df6c5c6c0bc1900400efaec1b06fd) | `9226856fb25df6c5c6c0bc1900400efaec1b06fd`, 257 files, 191 reachable commits | Matches local main, origin/main and tag latest. [GitHub Actions run 58](https://github.com/yvs1n/ApexDrive/actions/runs/52948859779) succeeded. Its lint configuration allows errors. |
| [Preview](https://github.com/yvs1n/ApexDrive/releases/tag/preview) | `c9a991f`, integration/preview, run 44 | README download on both main and local points here. The companion site points to [latest](https://github.com/yvs1n/ApexDrive/releases/tag/latest). |
| Local fix/car-test-feedback | `64ff5357de6cff3204fc74abdecb44a2e55841a4`, 245 tracked files | Contains main and perf/phase-2. 34 additional commits, 54 changed paths, +2,327 / −1,456 lines against main. No matching remote branch in the snapshot. |
| Working tree before this audit | 40 modified tracked files, +907 / −385 lines, 8 untracked files | 253 present source, documentation, asset and configuration files. 73 tracked paths differ from main, plus 8 new files. The two audit deliverables are excluded. |

The [CSV](04-file-inventory.csv) covers the union of 266 paths. It records Git blob IDs for both commits, working status relative to HEAD, actual byte size and SHA-256 of each present file. Empty blob columns mean absence from that revision. The 13 absent paths are removed drawables and task-switcher layouts. Git blob IDs and raw working-file hashes use different formats and line endings may differ.

GitHub returned 35 branches, two rolling tags, no open issues or PRs, and two closed PRs ([#1](https://github.com/yvs1n/ApexDrive/pull/1), [#2](https://github.com/yvs1n/ApexDrive/pull/2)). The review covers public main, the available local history, remote refs, workflow and published artifacts. Historical branch heads were inventoried, not each independently rebuilt. Repository secrets, branch rules and deployed website configuration were outside the evidence collected.

## Problems

**High** means address before broad distribution or relying on the affected feature. **Medium** means a reproducible code path or credible operational risk requiring a targeted fix. **Low** covers maintenance and clarity. Source findings describe reachable behavior. Hardware-dependent outcomes remain explicitly unverified. Line numbers below refer to the pre-audit working tree unless a revision is named. Java paths are relative to [the launcher package](../app/src/main/java/com/apexdrive/launcher/).

### High priority

| ID | Problem and evidence | Impact, correction and acceptance test |
|---|---|---|
| H1 | **Speed remains visible after GPS loss.** In `services/GpsTelemetryManager.java:84–87,155–164,277–285,336–345`, the eight-second timeout changes state but retains the last fix. Resume sends status and then republishes cached coordinates whenever present. `MainActivity.java:3522–3567,3602–3614` leaves the speed untouched on loss and turns the GPS dot green on coordinates. | A stale speed can look current. Resume can overwrite “GPS none” with “GPS good” while still searching. Gate speed, bearing, coordinates and the green indicator on one fresh FIX state. Show an unavailable value on loss and preserve trip totals separately. Feed a moving fix, hide, wait past both 8 and 10 seconds, resume, switch units, disable the provider and recover. No stale live indicator should return before a new fix. |
| H2 | **Published diagnostics can disclose the Bluetooth PIN and phone name.** [Build 58 source, line 414](https://github.com/yvs1n/ApexDrive/blob/9226856fb25df6c5c6c0bc1900400efaec1b06fd/app/src/main/java/com/apexdrive/launcher/services/TopwayBtManager.java#L414) appends the actual PIN when populated. BluetoothWatcher includes it and main's HeadUnitReport inserts the text directly. Local `TopwayBtManager.java:497–507` changes this to a presence flag. | A user who shares a report can share credentials. No evidence of automatic upload or an actual disclosure was found. Publish the redaction fix with H3, warn about old files and test both the saved and shared text with synthetic PIN, name and address markers. |
| H3 | **Local report redaction is incomplete.** `utils/HeadUnitReport.java:40–49,67–99,210–228` accepts almost every readable System/Global setting except matching key names. The common mask requires separators. A value such as `AABBCCDDEEFF` or a phone name in `bt_device_name` survives that filter. `MainActivity.java:1698–1724` prepends capture/session text outside that filter. `TwBus.java:129–153` and `TwCarData.java:204–225` retain payload values. | Actual payload content varies by firmware. Separate a small allowlisted shareable summary from local raw capture. Omit identifying values by default, sanitize the complete output before saving and sharing, and offer deletion. Test compact, colon, dash and spaced addresses, names, PIN variants and nested vendor objects. Current HeadUnitReportTest only exercises individual helpers. |
| H4 | **The upgrade instructions cross incompatible installation identities.** README lines 6 and 52–73 direct users to preview or a renamed debug APK. HANDOFF §1 says the unified build installs over both USB builds. The binary checks below disprove that. | An install can fail or a separate launcher can appear with empty preferences. Align download links and explain package, signer, version and migration separately. Verify a same-signer upgrade retaining HOME, phone selection and trip data on a spare device. |
| H5 | **Release signing is available to the general build job.** [Workflow](../.github/workflows/build.yml) prepares signing material before Gradle for all events where secrets are available, grants job-wide contents write and uploads debug and release. [app/build.gradle](../app/build.gradle) applies the CI key to debug too and falls back to debug signing for release if the key is absent. | A debuggable artifact can share the production identity. A missing key can silently publish an incompatible update. This is a configuration finding, not proof that a private key leaked. Keep verification read-only and secret-free. Use a distinct debug application ID and debug key. Sign only approved release builds in a restricted job, fail publication on missing or unexpected signer and verify package/version/certificate before upload. |
| H6 | **The working candidate cannot be reconstructed from the remote or a tracked-only patch.** `utils/ThemeMode.java` is untracked while both MainActivity and AcOverlayService reference it. Six new test classes and IMPROVE-STATE are also untracked. | A tracked-only commit of these edits would omit a required class. Preserve all eight paths, review the diff and run the suite from a fresh checkout of the exact proposed commit. Existing HEAD alone is a different, earlier state. |

### Medium priority

| ID | Problem and evidence | Recommended fix and verification |
|---|---|---|
| M1 | **FM and phone controls can disagree.** `MainActivity.java:533–557,985–1013,4302–4356` clears lastMediaWasRadio and sets track text and play state for any titled snapshot, including a paused one. Only a playing snapshot clears isRadioPlaying. | Start FM, deliver paused phone metadata, then press Home pause and resume. Keep the FM title, art, state and transport owner together until a confirmed source change. Test both event orders and a playing session with missing title. |
| M2 | **A paused Android session can receive a Topway command.** `MediaSyncService.java:148–180,207–221,427–480` retains a paused controller, accepts vendor metadata while it is paused, then sends controls to the controller first. With no controller it can issue both a bridge command and a system key. | Resolve display and transport from the same source. Test paused Spotify plus active BT, and count commands per tap. Verify whether the T3L handles both paths before enabling a fallback. The toggle helper test alone cannot prove routing. |
| M3 | **“Radio playing” can mean only that a request was sent.** `MainActivity.java:985–1001,2628–2691` ignores TopwayRadio.play's boolean result and sends multiple vendor families on fallback. `TopwayRadio.java:174–200` also ignores focus changes. | Surface unavailable or pending state on failure, select one supported backend and reconcile against tuner events. Test failed mux writes, absent TWUtil, audio focus loss and restoration. |
| M4 | **Bluetooth retry budget can expire early.** `MainActivity.java:2240–2285` calls maybeAutoConnectPriorityPhone on each manager update. Attempts are counted immediately. The six-second scheduled retry does not gate new callbacks. `TopwayBtManager.java:395–443` cancels pending switch work on another command. | Bursts may consume all three attempts or interrupt the 700 ms disconnect interval. Add a per-target pending state and retry deadline. Replay ten rapid updates and a manual selection. Only one automatic command should run per interval and manual choice should win. |
| M5 | **Weather opt-out does not invalidate pending results.** `MainActivity.java:1331–1344` changes preferences. `CarThermometerWatcher.java:500–523,878–905` checks stopped and age, leaving a late result eligible for up to 45 minutes. `PreferenceHelper.java:270–298` retains the saved cell. | Cancel queued work where possible, invalidate late callbacks, remove weather from source selection immediately and define location retention. Disable during a delayed response and confirm no weather reading returns. Future scheduled requests already check consent. |
| M6 | **Travel can bypass weather retry limits.** `CarThermometerWatcher.java:335–379` calls fetch directly after moving more than 0.03° on either axis from the last success. After failure the comparison remains true. | With repeated fixes and fast failures a request may start after each completion. Apply backoff to movement as well as timed refreshes. Test success in cell A, move to B, fail repeatedly and verify 30 s then 60 s spacing. |
| M7 | **“Listen to car” also exports vendor APKs.** `MainActivity.java:1699–1718` reuses any archive over 1 MiB. `HeadUnitReport.java:106–180` includes SystemUI, explicit packages and installed com.tw.* packages. The 25 MiB check applies per file. | An old or partial archive can be reused and total storage can exceed the apparent cap. Separate this from listening, show scope and estimate first, cap total bytes, write atomically and validate versions and archive integrity. The Share action sends text only. |
| M8 | **Report completion can outlive its Activity.** `MainActivity.java:1694–1763` starts an unmanaged thread, catches all failures silently and checks isFinishing only before showing a dialog. A configuration recreation can destroy an Activity without finishing it. | Cancel or transfer work and check lifecycle before displaying. Show explicit save and capture failures. Indicate truncation beyond 90,000 characters. Recreate during the 20-second capture and simulate storage failure. |
| M9 | **Climate service can report running after foreground setup fails.** `AcOverlayService.java:158–184,205–234` catches foreground setup errors, then marks running and registers the listener regardless. | Return setup success explicitly, stop on failure, expose the reason and keep in-app HUD available. Test denied overlay, failed service promotion, permission revocation and restart. |
| M10 | **Release replacement has a failure window.** The workflow deletes the rolling release and tag before creating a new one, with no per-channel ordering guard. | A failed or out-of-order job can leave a broken or stale link. Publish a verified immutable build first, serialize updates, reject obsolete SHAs and retain a last-known-good download. Test interrupted publication. |
| M11 | **UI configuration changes lack a complete refresh path.** AndroidManifest.xml:40 claims fontScale, density, locale and layoutDirection changes. No app onConfigurationChanged handler was found. There are 44 image-description warnings and 291 string-related warnings. | Test live scale changes separately from cold start, plus RTL and rotary navigation. Reinflate affected views or let Android recreate them with saved state. Label functional icons, mark decorative icons appropriately and prioritize driving-facing text. |
| M12 | **Integration coverage is missing for the highest-risk paths.** 23 JVM test files, no app/src/androidTest suite and no emulator or website job in CI. | Add deterministic source-transition, weather, GPS and report fixtures first. Add an API 27 smoke test for HOME startup, recovery, permissions, screen changes and Settings detach. Keep vendor hardware tests separate. |

### Lower priority and maintenance

| ID | Finding | Action |
|---|---|---|
| L1 | `GpsTelemetryManager.java:139–150` resets prevFix. Undo in `MainActivity.java:1650–1670` replaces totals with an old snapshot. Motion during the undo interval can be lost. Average speed also divides by truncated whole minutes at lines 3572–3589. | Preserve distance and moving time accumulated during Undo and calculate averages from milliseconds. Test a reset between consecutive moving fixes. |
| L2 | `WallpaperStore.save` ignores the boolean from Bitmap.compress before renaming the temporary file. Extreme aspect ratios can also force a large decode. | Require successful compression and valid output before replacing a good wallpaper. Test a failed write, panorama, portrait EXIF and low memory. |
| L3 | The 4,664-line MainActivity owns navigation, dialogs, radio, GPS rendering, diagnostics and vendor coordination. Error handling includes silent catch blocks. | Extract the playback decision and report lifecycle first, with tests. Follow with calibration and device selection. Keep broad redesign separate from reliability fixes. |
| L4 | README and site advertise an under-1 MB build. Both downloaded APKs exceed 1 MiB. AGENT_HANDOFF still references roughly 800 KB and 512 px artwork. Local MediaStateHolder limits art to 256 px. | Generate release size and links from verified metadata, distinguish development screenshots, and replace old guidance with one handoff index. Refresh the 11 screenshots together. |
| L5 | Gradle wrapper pins 8.2 without distributionSha256Sum. Workflow actions use mutable major tags. No automated website check appears in the workflow. | Verify and pin wrapper distribution and action revisions, automate updates, and add JS syntax, asset, link and keyboard checks. Test Android tooling upgrades independently of the deliberate target SDK choice. |

## Install compatibility

I downloaded the two public assets to temporary storage without installing them. Their SHA-256 hashes matched the GitHub release API. Android SDK Build Tools 34.0.0 aapt and apksigner identified the following packages and signers. All seven report version name 1.0.0. The version name alone is insufficient to identify a build.

| Artifact | Package under com.apexdrive.launcher | Version code | Certificate SHA-256 prefix | APK SHA-256 prefix |
|---|---|---:|---|---|
| GitHub latest, 1,093,150 B | base | 58 | `7d66d624deba` | `174dd64320bd` |
| GitHub preview, 1,059,832 B | base | 44 | `6d77c9fcdd73` (debug) | `12da2b96c294` |
| Local unified release, 987,241 B | base | 1 | `a2fb66e894e7` (debug) | `78130e0fb263` |
| Local debug, 2,190,345 B | base | 1 | `a2fb66e894e7` | `c169de5812e1` |
| Local Phase 1 baseline, 1,093,070 B | base | 1 | `a2fb66e894e7` | `884acf7fc7e6` |
| USB Fast | .fast | 1000 | `a2fb66e894e7` | `4648e3331b53` |
| USB Standard | .std | 1000 | `a2fb66e894e7` | `94716a179f4d` |

**Practical implications for API 27** follow [Android's app update requirements](https://developer.android.com/google/play/app-updates).

- **From build 58**, use a newer base-package release signed with its original key. Neither the local build nor preview is a compatible in-place replacement.
- **From build 44**, build 58 has a higher code but a different signer. A settings-preserving upgrade needs the original compatible signer or a separately designed migration. Renaming an APK makes no difference.
- **From Fast or Standard**, the unified app is a separate installation. Existing preferences remain with their original package. Explicitly confirm which app handles HOME.
- **From the local baseline**, the local unified release matches package, signer and code. This is a plausible replace/rollback pair. Preference compatibility, recovery and actual installation remain untested. The baseline cannot serve as a general rollback for GitHub installs.

The recommended release signer for continuity with build 58 has certificate SHA-256 `7d66d624deba82dcc279eeb4ce58242c4559e6733e9585aec0eb5757af0dc20f`. Verify the certificate separately from the APK digest. Rolling tags can move after this audit.

## Verification

### Repeated during the audit

| Check | Result |
|---|---|
| Clean local source copy in a new temporary directory | JDK 17, Android SDK platform 33, AGP 7.4.2, Gradle 8.2. Offline build succeeded in 1 min 55 s, 77 tasks. Existing workspace outputs were preserved. |
| Unit test XML | **64 passed**, zero failures, errors or skips. JVM-only. Coverage includes formulae, decoders, preference defaults, boot decisions, palette contrast, address handling and selected helpers. No line coverage percentage measured. |
| Debug lint | **0 errors, 377 warnings** offline. Existing handoff report has 378. The extra historical warning is GradleDependency. No source fix is inferred from that difference. Local abortOnError is true. |
| Artifact comparison | Local debug, release and baseline hashes matched HANDOFF. Fresh release was also 987,241 B, 105,829 B smaller than Phase 1 (9.68%). Fresh debug was 2,024,216 B. Both complete APK hashes changed. Comparing uncompressed ZIP entry names and SHA-256 hashes found no differences for either variant. Byte-for-byte reproducibility is unproven. |
| Site | `node --check site/app.js` passed. 74 HTML IDs were unique, all 25 local src/href/data-shot references resolved, CSS asset paths and all three manifest icons resolved. All 11 screenshot copies and three font copies matched their Android or docs originals byte-for-byte. |
| Git | Connectivity check passed. Wrapper executable bit is tracked. No .jks, .keystore, .apk, .pem or .env paths surfaced in the local reachable commit name scan. This is a filename check only. Git diff whitespace check flagged Markdown hard breaks in HANDOFF. |

The clean build used a copy of the wrapper, Gradle configuration, app/src, app/build.gradle and ProGuard rules with empty build directories. To repeat with JDK 17 and ANDROID_HOME set and dependencies cached, use a fresh copy of the full candidate.

```powershell
.\gradlew.bat --offline --no-daemon testDebugUnitTest lintDebug assembleDebug assembleRelease
node --check site/app.js
Get-FileHash app/build/outputs/apk/*/*.apk -Algorithm SHA256
git diff --check
git ls-files --others --exclude-standard
```

**Warning breakdown** — 210 HardcodedText, 81 SetTextI18n, 44 ContentDescription, 11 DisableBaselineAlignment, 7 NestedWeights, 7 VectorPath, 6 PrivateApi, 4 UseCompoundDrawables, 3 ApplySharedPref, 2 TooManyViews, 1 InflateParams and 1 Overdraw. Review each in context. Synchronous BootGuard persistence has a crash-recovery purpose. The layout warnings alone do not measure frame time.

### Directory and subsystem coverage

| Area | Review and conclusions |
|---|---|
| Android shell and resources | 36 production Java files, 129 resource XML files including 17 layouts, three bundled fonts, manifest and shrink rules. AppCompat 1.4.2, Java 8 source, minimum API 21, target 28, compile 33. HOME and LAUNCHER share a singleTask activity. BootGuard counts failed starts and resets Look and wallpaper on recovery. Its decor-view post deserves a real first-draw failure test. |
| Boot and climate | BootReceiver leaves HOME selection to Android and conditionally starts the overlay. The overlay service is private. Permission, feature preference and TWUtil availability are checked. Shared ThemeMode and generation-based fade cancellation improve consistency. Verify AC frames 0x0509 and outside-temperature query 0x0508 with the vehicle. |
| Connectivity and media | BluetoothEvidence, BluetoothWatcher, BtHiddenApi, TopwayBtManager and CarPlayLink separate per-device evidence, MCU state and phone projection. Android and vendor signals can disagree. Test stale callbacks and independent phone-link state. Notification access is protected by the system listener permission. Vendor broadcasts remain separate inputs. |
| Privacy and network | Backup is disabled. Broad package visibility supports the app grid and inspection. Document its scope alongside overlay, location and notification access. Online weather defaults off. Forecast and reverse-geocoding requests send coordinates rounded to two decimals over HTTPS to Open-Meteo and BigDataCloud. Solar calculations run locally. The app can retain a coarse weather cell. See H2–H3 and M5–M7. |
| UI, performance and storage | Lazy icon loading, bounded cache, trim handling, Settings detach, off-thread scans, 256 px art and RGB_565 wallpaper address the target's memory limits. Skin, Look, HomeTiles and the XML palettes underpin customization. Measure frame times before further caching or redesign. |
| Companion site and preview | Static HTML, CSS, JS, manifest, icons, headers and assets. Search empty-state text uses textContent. Other markup templates use built-in data and need review if connected to external content. The standalone launcher_preview.html is a different prototype. Label it historical or assign one maintained simulator. No live deployment was inferred from site/_headers. |
| Documentation and licensing | README, contributors, contributing guide, MIT license, font OFL, docs/screenshots, two anti-slop reviews and the three previous audits were included in inventory and historical review. Earlier claims about missing tests, wrapper, license and weather opt-in are superseded. Recheck feature proposals against today's build before scheduling them. |
| Generated and local-only material | Ignored areas consisted of .gradle, app/build, perf-baseline and usb-apks. Generated intermediates and Git internals were inventoried by category. Reports and APKs were inspected separately. No need to commit these caches or local signed binaries. |

### Evidence still missing

The previous handoff reports API 27 emulator checks, a reduction from 565 to 266 retained views, PSS from 22,685 to 22,464 KB, and SwiftShader jank from 14.29% of 63 frames to 31.94% of 72. The view count improved substantially. The PSS difference is 221 KB and the small software-rendered samples cannot establish a device performance trend.

This audit did not rerun the emulator, browser rendering, physical head unit, hardware bus, real phone pairing, live weather requests, installer migration or rollback. The website checks were static. No private signing configuration, deployed HTTP headers, device logs or real personal data were needed. Source risks are distinct from observed vehicle failures.

## Release gates

| Order | Owner | Required evidence |
|---|---|---|
| 1. Preserve the candidate | Maintainer | Review the 48 existing changes including eight untracked paths. Record an exact revision and build from a clean checkout. Confirm all tests are discovered and lint has no errors. |
| 2. Correct published guidance and diagnostics | Release and Android | Consistent links and upgrade matrix. Synthetic report fixtures prove no test PIN, name or address reaches saved or shared summaries. Vendor archive requires a separate decision. |
| 3. Fix stale state | Android | Automated GPS loss/resume, FM/BT/paused session, rapid priority callbacks, weather opt-out and retry tests. Verify failures and permission denial as well as successful paths. |
| 4. Exercise recovery while parked | Device QA | Record current HOME package, version and signer. Keep stock HOME and working ADB. Verify boot, repeated startup failure recovery, overlay denial, restart, settings retention and a compatible rollback on a test unit. |
| 5. Verify T3L integrations | Device QA | Stationary test of ignition wake, two phones and priority override, disconnect/unpair, TLINK5, tuner step/seek/RDS, BT play/pause and media handoff. Confirm single actions and correct status. Compare daylight/night overlay to launcher, adjust AC over CarPlay and check against physical readings. |
| 6. Verify usability and performance | QA | API 21, 27 and a newer supported device. Exercise 1024 × 600 and 1280 × 720, 1.0× and 1.3× text, true RTL, rotary/D-pad, low memory and repeated Settings visits. Compare cold/warm launch, PSS and frame percentiles under the same route, device and thermal conditions. Use simulated GPS for loss and movement tests. |
| 7. Publish and verify | Release | Restrict signing, verify expected certificate and increasing version code, publish an immutable recovery asset and checksum, then promote the rolling link. Download it again and compare digest, package and signer. Confirm README and site name the same tested build. |

**Scope of changes** — only this report and the companion file inventory were added to the project. No application or workflow edits, commits, pushes, releases, device installations or messages to third parties were made.

