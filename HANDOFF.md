# ApexDrive handoff

Use [README](README.md) for installation and [the audit](audits/04-project-audit.md) for the original findings. This file describes the local development build. The previous verification log is archived separately.

- Production users should use [latest](https://github.com/yvs1n/ApexDrive/releases/tag/latest) with the build 58 signing identity. Never share legacy reports without checking for PINs and names.
- Local release is com.apexdrive.launcher signed with the local debug key, code 1 by default. It can replace the matching local baseline. It cannot update preview 44 or public build 58.
- Debug, Fast and Standard use .debug, .fast and .std. They install separately. Keep the stock launcher and working ADB. Verify package, version and signer before replacement. Never uninstall a working HOME app as an upgrade workaround.
- The summary contains numeric and boolean values only. Local tools separate vehicle capture, vendor export and deletion. Private vehicle data must stay local.
- Release checks include the API 27 smoke script and site/check.cjs. Confirm steering input, GPS, phone handover, FM, climate and recovery on a parked head unit before release.

## Current verified local candidate · 2 January 2027

Branch fix/car-test-feedback, base 64ff535 plus local changes. Read [the remediation log](audits/05-remediation.md) for all 23 findings and the [archived pre-audit handoff](audits/archived-unified-handoff.md) only for historical context. The provisional Senda redesign remains separate in `concepts/senda/Senda.html`.

- Release at app/build/outputs/apk/release/app-release.apk, 997,324 bytes, version 1.0.0 (1). SHA-256 `E4A0D9E3D8242D37BF707D59EA5738F70B8ABDD68D17714DEE1CE62C17978E63`. Local debug certificate (`a2fb66e894e7...`), v1 and v2 verified. Do not use this artifact for public signing.
- Adaptive layout support (`resizeableActivity="true"`, `LauncherFrame`, `LauncherPage`, `WindowFit`, `WindowFitTest`, `CenteredIconButton`) preserves the existing ApexDrive visual design and `1024×600` baseline while moving the rail to the bottom, stacking tiles/panels, and scaling app columns (`1–10`) across portrait, compact landscape, narrow high-DPI, and ultrawide screens without losing the active tab on rotation or resize.
- JDK 17, platform 33, Gradle 8.2. Run `gradlew.bat --offline testDebugUnitTest lintDebug assembleDebug assembleRelease`. Latest run passed **75/75** unit tests with zero lint errors and 109 warnings. CI signing and publication have not run.
- API 27 emulator (`emulator-5572`) release APK verification passed with zero crashes (`logcat -b crash`): installed over the previous local release and verified `1024×600` @ 160 dpi baseline, real screen rotation (`user_rotation` `0 → 1 → 0`, `600×1024` portrait preserving the active Audio tab with bottom rail, stacked Home tiles and full status-bar phone label), `720×1200` @ 160 dpi (all four Home tiles stacked above bottom rail, plus Settings, Audio and Maps), `720×1200` @ 320 dpi (`360×600` dp), `800×480` @ 160 dpi compact landscape, `1900×720` @ 160 dpi ultrawide (10-column Apps grid), and restore to `1024×600`. `ci/smoke.sh` also passed on `emulator-5572` (all six tabs, permission deny/restore, seeded Safe Mode, and clean restart). Use `ci/smoke.sh` only on a disposable emulator.
- Still pending on the parked Santa Fe T3L are TWUtil 0x0508 and 0x0509, AC over CarPlay, phone switching, AVRCP, FM focus and seek, boot and frame timings, physical controls and matching production-key upgrades. Verify the summary contains no names, addresses or PIN.
- The local build/audit/ApexDrive-source.zip captures the Android audit fixes before the website rebuild and adaptive layout work. Preserve untracked classes, tests and web files when preparing a commit.

## Browser launcher

Serve site/ as a static directory. The page pairs a six-chapter scrollable guided drive (`journey.js`, `journey.css`) with the standalone interactive launcher simulation (no access to car hardware). The rail opens Home, Phone, Maps, Audio, Apps and Settings. Use Settings for Look and Display. Desktop dials support scrolling, dragging and keyboard arrows. Portrait mode moves navigation below the launcher. Demo media is silent. Audio files selected by the visitor stay in their browser.

Run `node --check site/app.js`, `node --check site/journey.js`, and `node site/check.cjs`. Keep the public APK link aligned with README. The native Android screenshots in docs/ and site/assets/ are reference material. The root launcher_preview.html is historical.

### Website verification · 2 January 2027

- Open site/index.html directly (`file://`) or serve site/ at the web root. The interactive stage combines a canvas road/sky backdrop, six chapter stops (`Home`, `Phone`, `Maps`, `Audio`, `Apps`, `Look`) with per-chapter try-it actions and persistent target highlights (`data-cue` in `journey.css`), a **Play tour** auto-drive mode (`demonstrate()` that steps through chapters and pauses on user interaction), a full-screen toggle (`F` / `Escape`), and the public release APK link. Motion respects `prefers-reduced-motion`.
- Headless Chromium checks passed with zero console/page errors and zero horizontal or timeline overflow at `1440×900`, `1024×768`, `844×390`, `390×844`, and `320×568`: verified all six chapters, actions and persistent non-pulsing target highlights (staying visible across re-renders and hiding in expanded mode), `#advance` loop, expand/Escape (including `F` hotkey at `844×390`), Play tour auto-demonstration (`state.speed` update, scroll advance, and clean pause on user input), reduced-motion toggle, and direct `file://` load. Node checks (`node --check site/app.js`, `node --check site/journey.js`, `node site/check.cjs`) validate syntax, assets (including `journey.css`), and launcher logic.
- Rebuilt deployable archive at `build/audit/ApexDrive-site.zip` (145,076 bytes, SHA-256 `A0DCCD51FB898F0343047C62712FAFD2C341AD541414B810D4EA7755B4315D40`) with `index.html`, `journey.js`, and `journey.css` at the root. Development-only legacy screenshot copies and `check.cjs` are excluded. Public APK links still point to GitHub latest.
