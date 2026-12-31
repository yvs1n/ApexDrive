# ApexDrive `perf/phase-2` Handoff & Head-Unit Verification Guide

**Branch:** `perf/phase-2` (branched from `main` at `9226856`)  
**Status:** **FROZEN** pending real head-unit verification (no push, no merge, no `MainActivity` extractions, no `R8 fullMode`, no further cleanup until T3L results are in).  
**Target hardware:** 2015 Hyundai Santa Fe / Allwinner T3L (quad Cortex-A7 class), 2 GB RAM, Mali-400 GPU, `1024×600` (`160 dpi`), Android 8.1.1 (API 27) Topway head unit.

---

## 1. APKs & Checksums

| Artifact | Location | Size (B) | SHA-256 |
| :--- | :--- | ---: | :--- |
| **Baseline ("before", Phase 1)** | `perf-baseline/baseline-phase1-app-release.apk` *(gitignored)* | `1,093,070` | `884ACF7FC7E6D0A05B109F955FD346FD74EDCBDA7C4CC4153034964CFF6DCDB9` |
| **Current ("after", frozen branch)** | `app/build/outputs/apk/release/app-release.apk` *(gitignored)* | `977,732` | `B120E729BB9147ABF2DA4E6274BF4009DBE04F8FD0125969F90C43C96B8B6C1C` |

- **Total APK delta:** `-115,338` B (`-112.63` KB, **`-10.55%`**)
- **`resources.arsc`:** `274,472` B → `158,336` B (`-116,136` B, **`-42.3%`**)
- **`classes.dex`:** `897,008` B → `903,416` B (`+6,408` B)

---

## 2. Commit List (`9226856..HEAD`, in order)

| Commit | Phase | Summary |
| :--- | :--- | :--- |
| `a82680d` | P2 #1 | Move `Settings.System`/`Global` CAN scan & sysprop check off main thread (`ApexTempScan` executor + `vehicleBroadcastGen` stale-result guard + `foundKey` invalidation) |
| `c064fdf` | P2 #2 | Replace `getResources().getIdentifier()` with typed `R.id` arrays + `SparseArray<View>` cache (`getIdentifier`: `1 → 0`) |
| `8c659b9` | P2 #4 | Lazy `72dp` `Bitmap` `LruCache` (capped at `min(4 MiB, maxMemory/16)`), precomputed `lowerLabel`, stable IDs, debounced `packageReceiver`, defer `SCREEN_APPS` from idle pre-warm |
| `c0206a5` | P2 #5 | Cache package labels (`appLabelCache` invalidated on package changes), worker-thread `bondedNameCache` in `BluetoothWatcher`, single `getInstalledPackages(0)` scan in `AboutInfo` |
| `66b089f` | P2 #6 | Static `Look.STYLE_OVERRIDES`, cached Atkinson `Typeface`s, cached AC HUD views + 8 reused `GradientDrawable`s, reused Look swatch views, cached reflected `write()` `Method`s with sentinel, `Skin` `ConstantState` cache (`.mutate()`) |
| `092d99c` | P2 #7 | Add `resConfigs "en"` (drops 85 unused AppCompat locale configs); defer `EmojiCompatInitializer` from startup provider to post-first-frame idle (`ProcessLifecycleInitializer`, `BootGuard.commit()`, `minSdk 21`, `targetSdk 28` untouched) |
| `6571ee1` | P2 #8 | Parallel Open-Meteo + BigDataCloud fetches on bounded 2-thread pool, `disconnect()` in `finally`, `64K` char cap, per-cell ETag/Last-Modified; silent unchanged `carPlayLinkPoll`; pause `GnssStatus` while hidden (Trip A GPS stays active) |
| `9bea5b5` | P2 #9 | Guard redundant `setImageBitmap()` on unchanged bitmap ref; strip `Log.d` only via R8 (`Log.i`/`Log.w`/`Log.e` kept) |
| `9c8f228` | P2 #3 | Keep inflated screens attached & toggle `VISIBLE`/`GONE` in `showView()`; replace spacer `<View layout_weight="1">` with `FrameLayout` top/bottom anchoring (nested weights `20 → 11`) |
| `036f831` | P3 T1 | Remove unused imports (`Method`, `Settings`) and unused `TILE_KEYS` field |
| `9ee57f3` | P3 T1 | Remove unused `dialog_task_switcher.xml` and `item_task_card.xml` |
| `e49ee3b` | P3 T1 | Remove 11 unused vector drawables (`0` refs, `reachable=false`) |
| `b3da867` | P3 T1 | Remove 4 unused `strings.xml` entries and 13 unused `dimens_ad.xml` entries |
| `00f345c` | P4 test | Add characterization tests for `SantaFeAcDecoder.AcState.activeBadges()` and `CarThermometerWatcher.parseTempString()` |
| `41175b1` | P4 S1 | Extract `skinBackground(int)` and null-safe `isMph()` in `MainActivity` |
| `89c0dda` | P4 S2 | Share API-21-safe `SantaFeAcDecoder.AcState.formatModes()` / `formatAirflowAndFan()` and `AcOverlayService.FAN_BAR_IDS` |
| `c56e2f3` | P4 S3 | Replace `mWrite1..5` reflection ladders in `TwBus` and `TopwayBtManager` with synchronized arity-indexed `Object[] cachedWrites` |
| `14c54ca` | P4 S4 | Reuse `parseTempString()` inside `CarThermometerWatcher.parseAndSetTemp()` |
| `e1ce265` | Freeze | Add `perf-baseline/` to `.gitignore` |
| `a0d4abe` | Freeze | Keep `AppsGridAdapter.clearIconCache()` and wire it to `MainActivity.onTrimMemory()` and `onLowMemory()` |
| `bfe3c21` | Freeze | Remove approved Tier 2 unused public/package APIs (`UnitMath.kmToMiles`, `PreferenceHelper` recent-apps methods keeping `KEY_RECENT_APPS`, `BluetoothWatcher`, `CarThermometerWatcher`, `TopwayRadio.step` keeping `getLastFreq10kHz`, `MediaStateHolder`/`MediaSyncService`, `GpsTelemetryManager.StateListener`, `NotificationAccess.isSettingsPageAvailable`) |
| `fad2b62` | Freeze | Remove 15 proven-dead `strings.xml` entries (including unused `"SantafemR"`) |
| `fbe5045` | Freeze | Narrowly suppress lint `MissingClass` false positive on `InitializationProvider` (verified present in release `classes.dex`) |

*(Plus this `HANDOFF.md` commit.)*

---

## 3. What Was Proven (Static, Build, Tests, API 27 Emulator)

- **Unit tests:** `48/48` passed (`0` failures, `0` errors, `0` skipped) via `gradlew.bat testDebugUnitTest assembleRelease lintDebug --quiet` (`GRADLE_EXIT=0`).
- **Lint (`lintDebug`):** **`6 errors, 370 warnings`** vs base `9226856` **`8 errors, 440 warnings`** (`0` introduced errors, `2` pre-existing `BLUETOOTH_CONNECT` errors eliminated by Phase 2 #5, `-70` warnings). Remaining 6 errors are all pre-existing (`CarThermometerWatcher.java:288-290` `MissingPermission`, `activity_main.xml:76,109,141` `UseAppTint`). `lint.abortOnError false` is unchanged.
- **DEX verification:** `InitializationProvider`, `AppInitializer`, `EmojiCompatInitializer`, and `ProcessLifecycleInitializer` are all present in release `classes.dex` and resolve cleanly in the merged manifest. `Log.d` call count in release DEX is `0`; `Log.w` count is `46`.
- **Static counts:** `getIdentifier()` `1 → 0`; `resources.txt` `"matches string pool"` `474 → 348`; nested `layout_weight` `20 → 11`; AC HUD per CAN `0x0509` frame `15 findViewById + 8–9 new GradientDrawable → 0 + 0`; main-thread `Settings.System`/`Global` scans `2 → 0`; `getBondedDevices()` on UI thread `1 → 0`; `AboutInfo` `getInstalledPackages(0)` `2 → 1`.
- **API 27 `1024×600` emulator pixel parity (Phase 2 #3 vs Phase 1 baseline, clock region masked):** `11/12` screens exact **`0` non-clock pixel diff**; `05_apps.png` `95` px max delta `3/765` (≤1/channel bitmap antialiasing); `0` crash/error lines in logcat (`AndroidRuntime:E ApexDriveBoot:E EmojiCompat:E`).

---

## 4. What Is `NOT RUN` & Emulator Caveats

- **`NOT RUN` (all real T3L head-unit runtime metrics):** cold/warm/hot startup, TTID/TTFD, real Mali-400 frame times/jank %, 500–5,000 item Apps scroll, live Open-Meteo/BigDataCloud HTTP timing, live `Settings.System`/`Global` IPC timing, real head-unit RAM/PSS, background wake-ups/battery, and CAN/BT/GPS hardware feel.
- **Emulator-only caveats (software `swiftshader_indirect` GL, NOT head unit):**
  - Cold start ×5: Baseline median `2,094 ms` / p95 `2,151 ms` (`1856–2151 ms`) vs Phase 2 median `2,299 ms` / p95 `2,841 ms` (`1653–2841 ms` — noisy host variance).
  - Gfxinfo across 12-screen tour: Baseline `54.14%` janky (`p50=17ms / p95=42ms / p99=200ms`) vs Phase 2 `70.50%` janky (`p50=19ms / p95=65ms / p99=150ms`).
  - Meminfo after visiting all 12 screens: Baseline `23,682 KB` PSS (`714` Views) vs Phase 2 `25,941 KB` PSS (`720` Views, **`+2.2 MB`** from the `72dp` icon `LruCache` + retaining attached screens in `viewContainer`).
  - **Watch item:** If head-unit tab switches aren't measurably faster, the **first revert candidate** is detaching the Settings (`view_setup`, 151 views) screen when leaving Settings instead of retaining it attached as `View.GONE`.
- **AGP 7.4.2 incremental quirk:** After `resConfigs "en"` or resource deletions, `mergeReleaseResources` can fail with missing `abc_btn_colored_material.xml`; deleting `app/build/intermediates/merged-not-compiled-resources/release` resolves it.

---

## 5. Deferred `MainActivity` Extractions (After Head-Unit Verification)

Ranked by size × extraction safety (do NOT start until T3L verification passes):
1. `showTemperatureCalibrationDialog` (~155 lines)
2. `setupAudioWidgets` (~206 lines) + radio broadcast helpers
3. `showButtonTestDialog` (~87 lines)
4. `buildAccentSwatches` + `buildWallpaperSwatches` + `swatch` (~135 lines)
5. `setupDashWidgets` (~134 lines) / `setupSetupWidgets` (~127 lines)
6. `showSafeModeScreen` (~70 lines)
7. `renderDeviceCards` + `populateDeviceListWithLoader` + `renderTopwayDeviceList` (~251 lines)

---

## 6. Head-Unit Before/After Verification Protocol

> **HOME-launcher safety warning:** Keep USB/Wi-Fi **ADB access connected** and keep the **stock head-unit launcher installed** (do not disable it) before installing, in case of a crash loop or broken HOME intent.  
> **Rollback:** `adb install -r -d "perf-baseline\baseline-phase1-app-release.apk"` (note: verify signing key matches before downgrading; both local builds use the debug key unless CI secrets signed the installed copy).

Run **baseline first**, then **after** with `install -r` (preserving data), repeating identically; interleave A/B runs if thermal throttling or order effects show up:

```powershell
# --- Run A: Baseline ("before") ---
adb install -r "perf-baseline\baseline-phase1-app-release.apk"
# Cold start x10 (record TotalTime & WaitTime median / p95)
1..10 | ForEach-Object {
  adb shell am force-stop com.apexdrive.launcher
  Start-Sleep -Milliseconds 500
  adb shell am start -W -n com.apexdrive.launcher/.MainActivity | Select-String "TotalTime|WaitTime"
}
# Warm/hot start (press Home, return from another app, relaunch)
adb shell input keyevent KEYCODE_HOME
adb shell am start -W -n com.apexdrive.launcher/.MainActivity | Select-String "TotalTime|WaitTime"
# Frame stats & scripted tour (1024x600 rail coordinates)
adb shell dumpsys gfxinfo com.apexdrive.launcher reset
adb shell input tap 56 134; Start-Sleep -Milliseconds 600   # Phone
adb shell input tap 56 214; Start-Sleep -Milliseconds 600   # Maps
adb shell input tap 56 294; Start-Sleep -Milliseconds 600   # Audio
adb shell input tap 56 374; Start-Sleep -Milliseconds 900   # Apps
adb shell input swipe 512 480 512 160 250; Start-Sleep -Milliseconds 400
adb shell input tap 56 546; Start-Sleep -Milliseconds 700   # Settings
adb shell input tap 260 392; Start-Sleep -Milliseconds 600  # Look
adb shell input tap 56 54; Start-Sleep -Milliseconds 500    # Home
adb shell dumpsys gfxinfo com.apexdrive.launcher framestats | Select-String "Total frames|Janky|50th|90th|95th|99th"
adb shell dumpsys meminfo com.apexdrive.launcher | Select-String "TOTAL|Java Heap|Native Heap|Views:"
adb shell top -m 10 -n 3 -b
adb shell dumpsys alarm | findstr apexdrive

# --- Run B: After (preserving app data) ---
adb install -r "app\build\outputs\apk\release\app-release.apk"
# Repeat the exact commands above, comparing medians & p95s.
```

### Required Functional Checks on the Car
1. **Emoji in app labels** render properly on API 27 (confirms deferred `EmojiCompatInitializer`).
2. **AC dial twist HUD** pops smoothly over Home and CarPlay with accurate temps, modes, airflow, and 8 fan bars.
3. **Bluetooth device names** display accurately on header chip, Home tile, Phone tab, and selector sheet (and priority auto-connect still works).
4. **Trip A counting behind CarPlay/Maps** keeps incrementing distance & moving time while `GnssStatus` is paused.
5. **Weather opt-in fetch** updates temperature + city name quickly when enabled (and stays off when disabled).
6. **Boot to Home** lands cleanly on ApexDrive with no crash loop, no Safe Mode trigger, and no screen hijacking.
7. **Memory pressure / long drive:** returning to Apps after heavy Maps/CarPlay use re-populates icons cleanly without stutter or leaks.
