# ApexDrive architecture notes

Start with [HANDOFF.md](HANDOFF.md) for current build and installation guidance. This is a historical architecture reference.

> **Target Audience:** AI Coding Agents (Claude Code, Antigravity, Cursor, Copilot) and Human Developers onboarding onto the **ApexDrive** project.

---

## 1. Project Overview & Mission

**ApexDrive** is a custom, automotive-grade Android launcher tailored specifically for aftermarket car head units (tested on a 2015 Hyundai Santa Fe running an Allwinner T3L / Topway head unit).

* **Display Target:** Fixed horizontal landscape orientation (`1024×600` or `1280×720`).
* **Design System:** Day and Night palettes (`colors_ad.xml` / `values-night/colors_ad.xml`), bundled **Atkinson Hyperlegible Next** font family (20sp minimum floor, `tabular-nums` for gauges), Material Symbols vector icons, and live runtime skinning (`Skin` + `Look`) across 5 styles (**Default, OLED, Glass, Contrast, Warm**), 9 accents, 7 built-in gradient wallpapers + custom image wallpaper, and reorderable Home tiles.
* **Core Philosophy:** High performance (see release notes for APK size, zero heavy UI libraries, lazy screen inflation), instant boot without double-loading or hijacking the screen, truthful per-device Bluetooth/CarPlay link detection, offline sunrise/sunset Day/Night switching, and seamless handoff to CarPlay / Android Auto bridge apps and offline navigation.

---

## 2. Technical Stack & Build Environment

| Component | Specification | Notes |
| :--- | :--- | :--- |
| **Language** | Java 8 / Java 17 | Native Android views (`findViewById`), no ViewBinding |
| **Target OS** | Android (API 21 to 33) | `minSdk 21`, `targetSdk 28`, `compileSdk 33` |
| **UI Framework** | Native Android XML + `Skin` (`LayoutInflater.Factory2`) | AppCompat 1.4.2 only; live Look re-skinning without restart |
| **Build System** | Gradle 8.2 & AGP 7.4.2 | Included wrapper (`./gradlew` / `gradlew.bat`), R8 release build |
| **Tests** | JUnit 4 (`app/src/test/`) | Contrast matrix, Solar Day/Night, BluetoothEvidence, TripAccumulator, GeoFormat, etc. |
| **CI / CD Pipeline** | GitHub Actions (`.github/workflows/build.yml`) | Runs `lintDebug`, `testDebugUnitTest`, `assembleDebug`, `assembleRelease` & publishes rolling APK |
| **Repository** | `https://github.com/yvs1n/ApexDrive` | Public GitHub repo |

---

## 3. Architecture & File Structure

```
ApexDrive/
├── .github/workflows/
│   └── build.yml               # CI: lint, unit tests, debug/release APKs, rolling GitHub release
├── audits/                     # Production readiness, UI/UX, and feature roadmap audits
├── docs/screenshots/           # Emulator screenshots of Day/Night/Glass/OLED screens
├── app/
│   ├── build.gradle            # App-level build configs (minSdk 21, targetSdk 28, compileSdk 33, R8)
│   ├── proguard-rules.pro      # ProGuard rules (framework reflection only)
│   ├── src/test/               # JVM unit tests (./gradlew testDebugUnitTest)
│   └── src/main/
│       ├── AndroidManifest.xml # Single launcher activity (HOME) + MediaSyncService + BootReceiver
│       ├── java/com/apexdrive/launcher/
│       │   ├── MainActivity.java           # Central shell: rail, status bar, screens, sheets, live Look
│       │   ├── adapters/AppsGridAdapter.java
│       │   ├── models/AppInfo.java
│       │   ├── services/
│       │   │   ├── BluetoothEvidence.java      # Pure per-device connection signal logic (unit tested)
│       │   │   ├── BluetoothWatcher.java       # Worker-thread BT monitor + diagnostics
│       │   │   ├── BootReceiver.java           # Passive boot listener (no UI hijacking)
│       │   │   ├── BtHiddenApi.java            # Cached reflection for @hide BT & SystemProperties
│       │   │   ├── CarPlayLink.java            # Topway/TLINK5 link state (rw.cp.link.state, zj.phonelink.type)
│       │   │   ├── CarThermometerWatcher.java  # Prioritized Manual / Vehicle CAN / Sensor / Open-Meteo weather
│       │   │   ├── GpsTelemetryManager.java    # GPS-only speed, heading, GnssStatus satellites, Trip A
│       │   │   ├── MediaStateHolder.java       # In-process now-playing state + 256px album art
│       │   │   ├── MediaSyncService.java       # NotificationListenerService + single-path transport controls
│       │   │   ├── NotificationAccess.java     # Notification listener grant check + settings/ADB helpers
│       │   │   └── TwCarData.java              # Topway TWUtil CAN capture tool for HeadUnitReport
│       │   ├── ui/
│       │   │   ├── CenteredIconButton.java     # Keeps start icon centered alongside button label
│       │   │   └── Skin.java                   # LayoutInflater.Factory2 live runtime Look painter
│       │   └── utils/
│       │       ├── AboutInfo.java              # Hardware, module, CAN, and car-app inspection
│       │       ├── GeoFormat.java              # N/S and E/W hemisphere coordinate formatter
│       │       ├── HeadUnitReport.java         # Redacted car diagnostics + vendor APK exporter
│       │       ├── HomeTiles.java              # Home tile order & visibility serializer
│       │       ├── Look.java                   # 5 styles × Day/Night × 9 accents contrast-checked palette
│       │       ├── Notifier.java               # 8s floating notification capsule replacing Toasts
│       │       ├── PreferenceHelper.java       # SharedPreferences persistence
│       │       ├── SunTimes.java               # Offline NOAA sunrise/sunset calculator
│       │       ├── TripAccumulator.java        # Monotonic trip distance/moving-time logic
│       │       ├── UnitMath.java               # Speed/temp math & bounds
│       │       └── WallpaperStore.java         # Scaled/cropped custom wallpaper store
│       └── res/
│           ├── font/                           # atkinson_next_{regular,medium,semibold}.ttf
│           ├── layout/                         # activity_main, view_dashboard, view_carplay, view_maps, view_audio, view_apps, view_setup, view_setup_look, view_notification, dialog_device_selector, item_*
│           └── values/ & values-night/         # colors_ad.xml, dimens_ad.xml, styles_ad*.xml, look.xml
```

---

## 4. Hardware Quirks & Automotive Constraints (CRITICAL)

### A. Proprietary UART Bluetooth & TLINK5 Link State
* **The Quirk:** Chinese automotive head units (Allwinner T3 / Topway `com.tw.bt`) handle phone Bluetooth via a dedicated MCU chip over UART rather than standard Android HAL.
* **Pure Evidence Rule:** [`BluetoothWatcher.java`](app/src/main/java/com/apexdrive/launcher/services/BluetoothWatcher.java) only marks a phone connected from per-device evidence ([`BluetoothEvidence.java`](app/src/main/java/com/apexdrive/launcher/services/BluetoothEvidence.java): A2DP/HFP proxies, ACL broadcasts, `BluetoothDevice.isConnected()`). `AudioManager.isBluetoothA2dpOn()` and vendor settings are diagnostics hints only—never proof.
* **CarPlay Link Detection:** [`CarPlayLink.java`](app/src/main/java/com/apexdrive/launcher/services/CarPlayLink.java) polls `rw.cp.link.state` and `zj.phonelink.type` so TLINK5/ZLink projection status shows accurately even when Android Bluetooth sees no bonded devices.
* **Never Block Launch:** In the Phone selector sheet, if automated connect cannot confirm, the card switches to `"Open CarPlay"` so the driver is never locked out.

### B. Prohibited Hidden APIs (`@hide` / `@SystemApi`)
* Standard SDK compilation (`platforms;android-33`) fails if hidden symbols are called directly. All `@hide` Bluetooth and `android.os.SystemProperties` calls MUST live inside [`BtHiddenApi.java`](app/src/main/java/com/apexdrive/launcher/services/BtHiddenApi.java) via reflection, and public `BluetoothProfile.STATE_CONNECTED` / `STATE_DISCONNECTED` constants must be used instead of `BluetoothAdapter.STATE_*`.

### C. Boot Receiver & Launch Hijacking
* [`BootReceiver.java`](app/src/main/java/com/apexdrive/launcher/services/BootReceiver.java) must **never** call `context.startActivity()` on `ACTION_BOOT_COMPLETED`. Android launches the `HOME` activity automatically.

### D. Privacy & Offline Design
* `PreferenceHelper.isOnlineWeatherAllowed()` defaults to `false` and is opt-in via **Settings → Navigation → Online GPS weather** (or tapping **Use GPS weather** in temperature calibration). Coordinates sent to Open-Meteo / BigDataCloud are rounded to 2 decimal places (~1 km).
* `SunTimes` computes sunrise and sunset completely offline from GPS coordinates for Automatic Day/Night switching.

---

## 5. Development Workflows

* **Local Build & Tests:**
  ```bash
  ./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
  ```
* **CI/CD:** Every push to `main` runs `lintDebug`, `testDebugUnitTest`, `assembleDebug`, `assembleRelease`, and updates the rolling `ApexDrive.apk` release on GitHub.
