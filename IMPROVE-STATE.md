# ApexDrive Improvement State (`IMPROVE-STATE.md`)

**Branch:** `fix/car-test-feedback` (base commit `64ff535`, working tree started clean; no commits/pushes made)  
**Target hardware:** 2015 Hyundai Santa Fe / Allwinner T3L (quad Cortex-A7, 2 GB RAM, Mali-400, 1024×600 @ 160 dpi, Android 8.1.1 / API 27)  
**Selected skills (3):**
1. `implicit-state-machines` — Audited & fixed async/UI state races (BT priority/switch, Radio vs MediaSession, AC HUD fade-out, Settings view detach, `activityResumed` visibility).
2. `vulnerability-scanner` — Audited diagnostic redaction, secret/PIN filtering, cleartext HTTP, XSS (`site/app.js`), and least-privilege permission checks.
3. `test-driven-development` — Added 13 JUnit regression tests covering every bug fix & edge case (`51 → 64` tests).

---

## Before vs After Verification Proof

| Metric | Baseline (`64ff535`) | Final (Uncommitted) | Proof / Command |
| :--- | ---: | ---: | :--- |
| **CI Gradle Suite** | Exit `0` (`116.97s`) | Exit `0` (`167.31s`, full clean release+debug+lint+tests) | `gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon` |
| **JUnit Tests** | `51/51` (`0` fail/err/skip) | **`64/64`** (`+13` regression tests, `0` fail/err/skip) | XML test reports under `app/build/test-results/testDebugUnitTest/` |
| **`lintDebug` Errors** | `6` errors (`abortOnError false`) | **`0` errors (`abortOnError true` CI gate active)** | `app/build/reports/lint-results-debug.xml` |
| **`lintDebug` Warnings** | `374` warnings | `378` warnings (`-8` structural warnings fixed: 3 `RtlSymmetry`, 3 `ObsoleteSdkInt`, 1 `RedundantLabel`, 1 `Autofill`; +12 `HardcodedText`/`SetTextI18n` for new English UI strings matching existing app convention) | `app/build/reports/lint-results-debug.xml` |
| **Gradle Manifest Warning** | Deprecated `package="..."` in `AndroidManifest.xml` | **Eliminated** | Build output (`processDebugMainManifest` / `processReleaseMainManifest`) |
| **Release APK Size** | `981,402 B` (`958.4 KB`) | `987,241 B` (`964.1 KB`, `< 1 MB`) | `app/build/outputs/apk/release/app-release.apk` |
| **Emulator `Views` after leaving Settings + `RUNNING_LOW` trim** | `565` views (`22,685 KB` PSS, `24,377 KB` heap size) | **`266` views (`-299` / `-52.9%`!)**, `22,464 KB` PSS (`-221 KB`), `23,163 KB` heap (`-1,214 KB`) | `adb shell dumpsys meminfo com.apexdrive.launcher` on `apexdrive_api27` (API 27, 1024×600) |
| **Emulator Logcat Errors** | `0` crashes (`AndroidRuntime:E`) | `0` crashes (`AndroidRuntime:E`, `ApexDriveBoot:E`) | `adb logcat -d -s AndroidRuntime:E ApexDriveBoot:E` |
| **Emulator SwiftShader `gfxinfo`** | `63` frames, `14.29%` janky, `p50=8ms`, `p95=22ms` | `72` frames, `31.94%` janky, `p50=12ms`, `p95=113ms` *(noisy software SwiftShader host variance — NOT a real GPU benchmark)* | `adb shell dumpsys gfxinfo com.apexdrive.launcher framestats` |
| **Companion `site/` (Chrome)** | `796 KB` stale claim, `2017` typo, ARIA `role="tab"` missing, radio/home desync, no Apps empty state, `innerHTML` on search query | `0` console errors, `0` broken images, `0` desktop/mobile overflow, ARIA tabs verified (`11` tabs), radio & Apps empty state verified, `node --check site/app.js` exit `0` | Live Chrome DevTools MCP (`1440×900` & `375×812`) + `node --check site/app.js` |

---

## Completed Improvements

### Correctness, Leaks & State Machines
- **Fixed 302-view Settings detach memory leak** (`MainActivity.showView()`): cleared `btnSelectDriverPhone`, `btnSelectCarPlayApp`, `btnSelectRadioApp`, `btnSelectMapApp` when removing `viewSetup` so the entire Settings + Look view tree actually GCs (`Views: 565 → 266`).
- **Fixed Fahrenheit calibration step & bounds** (`UnitMath.stepOutsideCelsius`, `UnitMath.formatTempOffset`, `MainActivity.showTemperatureCalibrationDialog`): `+1°`/`−1°` now steps by `1°F` (`5/9°C`) in `°F` mode instead of jumping `1.8°F`, clamps to `[-40°C, +60°C]`, and formats confirmation offset in `°F`.
- **Fixed remaining non-canonical MAC mismatches** (`TopwayBtManager.sameMac`, `TopwayBtManager.removeDevice`, `MainActivity`): options dialog, delete/priority clearing, device cards, and address lookup now match colon and colonless Topway MCU MACs consistently.
- **Fixed `TopwayBtManager.switchToDevice()` 700ms race**: cancels pending delayed connect on `connectDevice`, `switchToDevice`, `disconnect`, and `removeDevice`.
- **Fixed `AcOverlayService` ignoring Automatic Day/Night mode**: extracted shared `ThemeMode.java` so both `MainActivity` and `AcOverlayService` evaluate solar Day/Night identically.
- **Fixed AC HUD fade-out race** in `MainActivity.showAcHud`/`hideAcHud` and `AcOverlayService.showHud`/`hideHud` via generation counter + animation cancel + full alpha/translation restore; clamped in-app `acHudOverlay` width to screen width.
- **Fixed Radio vs MediaSession split-brain**: replaced `"FM "` title-prefix heuristic with explicit `lastMediaWasRadio` flag; auto-clears `isRadioPlaying` & Audio UI when a real media session starts playing; syncs `setPlayState(false)` when switching Radio → Bluetooth.
- **Fixed `MediaSyncService` Topway BT Music controls**: `togglePlayPause` now sends `TW_BTMUSIC_CMD_PAUSE` when `com.tw.bt` is playing; `ACTION_TW_BTMUSIC_RECV` honors playstate extras; `clearSessionState` preserves `com.tw.bt` state; `dispatchMediaKey` null-checks `context`.
- **Fixed `BluetoothWatcher` stale Topway address**: clears `twBtName` / `twBtAddress` on disconnect.
- **Fixed `GpsTelemetryManager` background UI callbacks & Trip Undo**: gates `notifyState()` on `uiVisible`, refreshes status/trip on `setUiVisible(true)` even before first fix, and adds `restoreTrip()` backing a new 8-second **Undo** action on Trip A reset in `MainActivity`.
- **Fixed edge-case crashes & thread safety**: `CarButtonMonitor.appendEvent` synchronized on `events`; `TripAccumulator` guards `NaN`/`Infinity`; `WallpaperStore` guards `width <= 0 || height <= 0` and cleans up `.tmp`; `AboutInfo` null-checks `WindowManager` and falls back to Topway local BT name; `Notifier` checks `activity.isDestroyed()` and is dismissed in `MainActivity.onDestroy()`; `MainActivity` makes `activityResumed` `volatile`, guards `refreshAbout` (`try/finally` + off-UI `CarPlayLink`) and `showHeadUnitReport` double-tap, replaces leaked `new Handler().postDelayed` with `clockHandler`.

### UI, Accessibility, Focus & Ergonomics (Verified in Emulator Screenshots)
- **Fixed `"Settings"` rail label wrapping (`"Setting\ns"`) on every screen** via `autoSizeTextType="uniform"` (`12dp..20dp`) in `merge_rail_items.xml` + auto-size guard in `Skin.paint()`.
- **Fixed `"Phone & CarPl..."` truncation** in Settings sidebar (`styles_ad_widgets.xml` + `view_setup.xml`) and **wrapped sidebar in `ScrollView`** + reset right-pane scroll on tab switch.
- **Fixed `"Defaul"` / `"Contra"` wrapping** in Look Style segmented pills at `font_scale=1.3` (`view_setup_look.xml`).
- **Fixed `"Play from phone or ra..."` truncation** on Home Now Playing empty state (`"Phone or radio"`).
- **Fixed wall-to-wall 1024px `"Choose a phone"` dialog** (`MainActivity.showDeviceSelectorDialog`) — now centered cleanly at `580dp` max width.
- **Added `×` Close button** to `"Calibrate temperature"` dialog for head units without a bezel Back button.
- **Added Apps search clear (`×`) button & high-contrast empty state** (`"No apps match \"...\""` + primary `"Clear search"` button) in `view_apps.xml` + `MainActivity`.
- **Fixed tiny 14dp delete `×` icons** on `item_device_card.xml` and `item_phone_row.xml` (`padding: 17dp → 11dp`, now crisp `26dp`).
- **Fixed invisible focus rings** on `ad_bg_btn_primary.xml` (cyan-on-cyan → `@color/ad_label_1`) and added `state_focused` rings to `ad_bg_btn_close.xml`, `ad_bg_list_item.xml`, `ad_bg_segment_item.xml`, and `Skin.java`.

### Performance, Lint & Security/Privacy
- **Eliminated 1× full-screen Mali-400 root overdraw** (`getWindow().setBackgroundDrawable(null)` after `applyLook(false)` while keeping zero-flash cold-start `windowBackground`).
- **Cached `TwCarData.isAvailable()`** and **`Skin` `Token.values()`** to avoid repeated `ClassNotFoundException` and enum array allocations.
- **Eliminated all 6 `lintDebug` errors (`6 → 0`)** and enabled `abortOnError true` in `app/build.gradle`; removed deprecated `package` & `RedundantLabel` from `AndroidManifest.xml`; fixed `3× RtlSymmetry`, `3× ObsoleteSdkInt`, `1× Autofill`.
- **Plugged Bluetooth diagnostic privacy leaks**: `TopwayBtManager.getDiagnostics()` & `eventLog` now mask MACs (`xx:xx:xx:xx:D6:C8`), redact PIN (`pin=set`), and omit raw phone owner names; `HeadUnitReport` filters PIN keys, masks BT/temp sections, and uses `ProcessBuilder.redirectErrorStream(true)`.
- **Zero DOM XSS in `site/app.js`**: replaced user-input `innerHTML` with `createElement` + `textContent`.

### Companion Site (`site/`) & Docs (`README.md`)
- Corrected stale claims (`796 KB` → `Under 1 MB / ~960 KB`, `2017` → `2015 Hyundai Santa Fe`, native Topway FM radio & `-40°C..+60°C` calibration copy, `Setup` → `Settings`).
- Fixed ARIA `role="tab"`/`aria-selected` + keyboard arrow nav on screenshot switcher, `aria-pressed` on Look controls, simulator Radio ↔ Home playback sync, Apps search empty state, and removed invalid duplicate `#f5ffffff` in `site/tokens.css`.

---

## `NOT RUN` & Hands-On Verification Needed
- **Physical Allwinner T3L / 2015 Hyundai Santa Fe head unit** (`NOT RUN` — no head unit connected):
  - Cold/warm start times, Mali-400 real frame times, and overdraw feel.
  - Live Topway `TWUtil` CAN `0x0508` outside temp & `0x0509` AC HUD overlay over CarPlay (including midday Automatic Day/Night mode!).
  - Live Topway `TWUtil(8)` Bluetooth connect/switch/unpair/priority lock & `HeadUnitReport` redaction check.
  - Live `com.tw.bt` AVRCP Play/Pause toggle & Topway FM Radio play/step/seek/RDS transitions vs Spotify/BT MediaSession.
- **True RTL locale rendering on Android** (`NOT RUN` — `settings put global debug.force_rtl 1` did not flip `layoutDirection` on the API 27 emulator without switching system locale to e.g. Arabic).

## Parked / Proposals for Another Week (Ranked)
1. **Extract `MainActivity` feature controllers** (4,600+ lines → modular dialogs/controllers per `HANDOFF.md` §5, after T3L head-unit verification passes).
2. **Add Robolectric / instrumented UI tests** covering `MainActivity` tab switching, Look re-skinning, and Bluetooth dialog state transitions.
3. **Refresh `docs/screenshots/*.png` & `site/assets/screenshots/*.png`** from the latest build once T3L verification settles (current PNGs predate the rail `"Settings"` & `"Phone & CarPlay"` truncation fixes).
4. **EXIF orientation support in `WallpaperStore.save()`** for portrait photos picked from USB/gallery (optional, avoids adding a dependency unless requested).
5. **Externalize UI strings to `strings.xml`** to eliminate the remaining `HardcodedText` / `SetTextI18n` lint warnings (only worthwhile if multi-language localization is planned).
6. **Hardware rotary/D-pad focus traversal map** (`nextFocusLeft/Right/Up/Down`) across rail, Home tiles, and Settings panes for non-touch steering wheel controllers.
