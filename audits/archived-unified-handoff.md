# ApexDrive Unified Build Handoff & Verification Guide

**Branch:** `fix/car-test-feedback` (HEAD `64ff535` + uncommitted improvements)
**Status:** **Unified single build** — the old **Fast** vs **Standard** split is retired. `fix/car-test-feedback` already contains all of `main` (`9226856`), all of `perf/phase-2` (`db8cea5`, all speedups/cleanup/Phase 4 refactors), all car-test fixes (`74a7b39..64ff535`), and the current uncommitted polish/bug/lint/privacy/test pass.
**Target hardware:** 2015 Hyundai Santa Fe / Allwinner T3L (quad Cortex-A7 class), 2 GB RAM, Mali-400 GPU, `1024×600` (`160 dpi`), Android 8.1.1 (API 27) Topway head unit.

> **Legacy side-by-side artifacts:** Branch `std/with-car-fixes` (`b107bee`) and `usb-apks/ApexDrive-Fast.apk` / `usb-apks/ApexDrive-Standard.apk` are older pre-unification builds (`03:17` / `03:20`). This archived record predates the current build. See [HANDOFF](../HANDOFF.md).

---

## 1. Current Unified APK & Checksums

| Artifact | Location | Size (B) | Built | SHA-256 |
| :--- | :--- | ---: | :--- | :--- |
| **Unified Release APK** *(historical)* | `app/build/outputs/apk/release/app-release.apk` *(gitignored)* | `987,241` | `2027-01-02 04:01:02` | `78130E0FB263005A44947245F0D853F52517D10C8D5C345677DE1E37A66505D1` |
| **Unified Debug APK** | `app/build/outputs/apk/debug/app-debug.apk` *(gitignored)* | `2,190,345` | `2027-01-02 03:59:40` | `C169DE5812E11C615DA3D11A280658DBB746A84465BB03E92186341B9B50BF2E` |
| **Old Phase 1 Baseline** *(for A/B rollback)* | `perf-baseline/baseline-phase1-app-release.apk` *(gitignored)* | `1,093,070` | — | `884ACF7FC7E6D0A05B109F955FD346FD74EDCBDA7C4CC4153034964CFF6DCDB9` |

- **vs Phase 1 Baseline:** `-105,829 B` (`-103.3 KB`, **`-9.68%`**)
- **Signing:** local debug key (same signing key as the USB builds, different package IDs).
- **Build lineage check:**
  - `git merge-base --is-ancestor main HEAD` → exit `0`
  - `git merge-base --is-ancestor perf/phase-2 HEAD` → exit `0`
  - `std/with-car-fixes` contains no unique feature commits missing from `fix/car-test-feedback` (`5b3f668` only removed a `perf/phase-2` reference).

---

## 2. What Is Inside This Unified Build

### A. Committed Speedups & Cleanup (`9226856..db8cea5`, `perf/phase-2`)
- **Off-main-thread work & caching:** `ApexTempScan` CAN/Settings scan with stale-result guard (`a82680d`), typed `R.id` cache removing `getIdentifier()` (`c064fdf`), lazy `72dp` icon `LruCache` + precomputed `lowerLabel` + debounced `packageReceiver` (`8c659b9`), cached package labels / worker-thread `bondedNameCache` / single `AboutInfo` package scan (`c0206a5`).
- **Allocation & layout wins:** static `Look.STYLE_OVERRIDES`, cached Atkinson `Typeface`s, reused AC HUD drawables & Look swatches, `Skin` `ConstantState` cache, arity-indexed `TWUtil` `write()` cache (`66b089f`, `c56e2f3`), `VISIBLE`/`GONE` tab switching with nested weight spacers removed (`9c8f228`).
- **APK/startup/network trims:** `resConfigs "en"`, deferred post-first-frame `EmojiCompatInitializer` (`092d99c`), parallel Open-Meteo + BigDataCloud fetches with `64K` cap and ETag/Last-Modified, silent `carPlayLinkPoll`, paused `GnssStatus` behind other apps (`6571ee1`), release `Log.d` stripping (`9bea5b5`), dead-code cleanup (`036f831..fad2b62`), `clearIconCache()` on memory trim (`a0d4abe`).
- **Shared refactors & tests:** `skinBackground`/`isMph` (`41175b1`), `AcState` formatters & `FAN_BAR_IDS` (`89c0dda`), `parseTempString` reuse (`14c54ca`), characterization tests (`00f345c`).

### B. Committed Car-Test Feedback Fixes (`db8cea5..64ff535`)
- `74a7b39` Center AC HUD overlay and log/report overlay failures.
- `fe7ed41` Log Topway `TWUtil(8)` open and write failures with `Log.w`.
- `ed19fda` Detach Settings on leave; shrink album art (`256px`), wallpaper (`RGB_565`), and icon cache RAM.
- `a5717e3` Built-in Topway BT manager priority and visible delete/unpair buttons.
- `72d29a6` Log ignored raw `TWUtil 0x0508` frames for offline diagnostics.
- `9592fb2` Optional `APPLICATION_ID` / `APP_LABEL` env overrides for side-by-side testing.
- `b84b603` `MissingPermission` annotation on `renderTopwayDeviceList`.
- `a165bd6` Scrollable `Other phones` list in `view_carplay.xml` (no overlap at `font_scale=1.1`).
- `bc86562` Query `TWUtil 0x0508, 0xff` matching `SystemUI StatusBar`.
- `64ff535` Canonical MAC dedup, Topway BT only when open, block head-unit self-name (`SantafemR`), step FM via `0x0401`.

### C. Current Uncommitted Improvements (Compiled Into `app-release.apk`)
Full details and diff map live in [IMPROVE-STATE.md](../IMPROVE-STATE.md). Summary:
- **Memory & correctness:** fixed 302-view Settings detach leak (nulled `btnSelect*` fields on detach, `565 → 266` views after leaving Settings); fixed `°F` calibration step (`5/9 °C`), clamping (`[-40°C, +60°C]`), and offset unit formatting; added `TopwayBtManager.sameMac()` across all dialogs/lookups and `pendingSwitchRunnable` cancellation; extracted shared `ThemeMode` so `AcOverlayService` honors Automatic Day/Night mode; added generation-guarded AC HUD fade-out cancel + width clamp; fixed Radio vs MediaSession split-brain (`lastMediaWasRadio`) and `com.tw.bt` Play/Pause toggle; cleared stale `twBtName`/`twBtAddress` on disconnect; synchronized `CarButtonMonitor.appendEvent`; guarded `TripAccumulator` NaN/Infinity + added **Trip Reset Undo**; guarded `WallpaperStore` zero/negative targets + `.tmp` cleanup; null-safe `AboutInfo` `WindowManager` + Topway local BT name; `Notifier` `isDestroyed()` guard + `onDestroy()` dismiss; `volatile activityResumed`; `refreshAbout`/`showHeadUnitReport` guards; replaced leaked `new Handler().postDelayed` with `clockHandler`.
- **UI, focus & a11y:** fixed `"Settings"` rail wrap (`autoSizeTextType="uniform"` `12..20dp` + `Skin` guard), `"Phone & CarPlay"` sidebar truncation + scrollable sidebar + scroll-to-top on switch, Look Style wrapping at `font_scale=1.3`, `"Phone or radio"` Home empty state, centered `580dp` `"Choose a phone"` sheet, `×` Close button on temp calibration dialog, Apps search clear `×` button + empty state, `26dp` delete `×` icons (`padding="11dp"`), visible focus rings on primary/close/list/segment drawables + `Skin.java`, `RtlSymmetry`, and disabled search autofill.
- **Perf, lint & privacy:** dropped `windowBackground` after first paint (eliminates 1× full-screen Mali-400 overdraw); cached `TwCarData.isAvailable()` and `Skin` `Token.values()`; fixed all 6 `lintDebug` errors (`6 → 0`) and enabled **`abortOnError true`**; removed deprecated manifest `package` & `RedundantLabel`; masked colon/colonless MACs, redacted BT PIN (`pin=set`), and omitted phone names in `TopwayBtManager` diagnostics; filtered PIN keys and masked BT/temp sections in `HeadUnitReport`.
- **Tests, `site/` & docs:** +13 JUnit regression tests (`51 → 64`), fixed `site/` copy/ARIA tabs/radio sync/Apps empty state/DOM XSS (`site/app.js`, `site/index.html`, `site/tokens.css`), updated `README.md`.

---

## 3. Verified vs `NOT RUN`

### Verified This Session
- **Full CI Gradle build:** `gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon` → exit **`0`** (`167.31s`).
- **Unit tests:** **`64/64` passed** (`0` failures, `0` errors, `0` skipped).
- **Lint (`lintDebug`):** **`0` errors, `378` warnings** (`abortOnError true` now enforced).
- **API 27 `1024×600` emulator (`apexdrive_api27`, SwiftShader):**
  - After leaving Settings + `RUNNING_LOW` trim: **`266` views** (down from `565`, **`-52.9%`**), **`22,464 KB` PSS** (down from `22,685 KB`), **`23,163 KB` heap** (down from `24,377 KB`).
  - Logcat errors: **`0`** (`AndroidRuntime:E`, `ApexDriveBoot:E`).
  - Visual checks passed on Home (Day/Night), Apps empty state, Settings (1.0× & 1.3× `font_scale`), About, Temp calibration dialog (`×` close), and Choose a phone dialog (`580dp` sheet).
  - SwiftShader `gfxinfo`: `72` frames, `31.94%` janky, `p50=12ms`, `p95=113ms` (vs baseline `63` frames, `14.29%` janky — noisy software GL variance, NOT representative of Mali-400).
- **Companion `site/`:** `0` console errors, `0` broken images, `0` overflow at `1440×900` & `375×812`, `node --check site/app.js` exit `0`.

### `NOT RUN` (Real T3L Head Unit Required)
- Cold/warm/hot startup, real Mali-400 frame times/jank %, real RAM/PSS, and thermal/battery behavior on the 2015 Santa Fe Allwinner T3L.
- Live `TWUtil 0x0508` outside temperature and `0x0509` AC HUD overlay over CarPlay (including **Automatic Day/Night** at midday and night).
- Live `TWUtil(8)` Bluetooth priority lock, connect/switch/unpair, and redacted `HeadUnitReport` output.
- Live `com.tw.bt` AVRCP Play/Pause toggle and Topway FM Radio (`0x0401`) play/step/seek/RDS transitions vs Spotify/BT MediaSession.
- True RTL locale mirroring on Android (requires switching device locale to e.g. Arabic; `debug.force_rtl 1` did not flip API 27 emulator layout).

### AGP 7.4.2 Incremental Quirk
If `mergeReleaseResources` fails with missing `abc_btn_colored_material.xml`, delete `app/build/intermediates/merged-not-compiled-resources/release` and re-run Gradle.

---

### In-Car Checklist
1. **Automatic Day/Night AC HUD:** enable **Settings › Display › Automatic Day and Night** and twist an A/C dial over CarPlay in daylight and at night.
2. **Bluetooth manager:** verify no duplicate phones, no head-unit self-name (`SantafemR`), working priority lock/delete/switch, and masked MACs + `pin=set` in **Head unit report**.
3. **FM Radio vs MediaSession:** play FM radio, step `<` / `>`, then start Spotify/BT audio (confirm Radio switches to Standby and Prev/Next skips tracks); test Play/Pause on `com.tw.bt`.
4. **°F calibration & Trip Undo:** check `1°F` steps + `×` close button; tap Trip to reset and verify **Undo**.
5. **Emoji in app labels, Trip A behind CarPlay, weather opt-in, boot to Home, and Apps icon reload after memory pressure.**

---
