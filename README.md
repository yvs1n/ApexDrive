# ApexDrive — Minimalist Car Launcher
*Custom Cockpit Interface for 2015 Hyundai Santa Fe & Allwinner T3L Head Units*

![ApexDrive Home screen at night](docs/screenshots/home-night.png)

**[Download the public release](https://github.com/yvs1n/ApexDrive/releases/download/latest/ApexDrive.apk)** · [Build details](https://github.com/yvs1n/ApexDrive/releases/tag/latest)

**Privacy notice for build 58 and older builds** — inspect any existing diagnostic report privately. It may include the Bluetooth PIN, device names or addresses. Delete obsolete copies and do not post raw captures. The fixes below describe this source revision and may postdate the public binary. Screenshots show this development build on the API 27 emulator.

## Screenshots

The screenshots were taken on a 1024×600 emulator set up like the head unit. The car data (29°C, CarPlay connected) is simulated.

| | |
|:---:|:---:|
| ![Home in the Day theme](docs/screenshots/home-day.png) | ![Phone screen with CarPlay connected](docs/screenshots/phone-night.png) |
| **Home, Day theme.** Drive shortcuts, live speed and trip, now playing, and the phone. | **Phone.** Connection state, one-tap CarPlay, and help when it doesn't start. |
| ![Maps screen](docs/screenshots/maps-night.png) | ![Audio screen with the radio](docs/screenshots/audio-night.png) |
| **Maps.** Quick destinations, heading, GPS state and trip; opens OsmAnd or your map app. | **Audio.** Now playing, sources, and the head unit's FM radio. |
| ![Apps grid](docs/screenshots/apps-day.png) | ![Settings, Look page](docs/screenshots/settings-look-day.png) |
| **Apps.** Every installed app, with search. | **Settings › Look.** Styles, accent colours, wallpapers and Home tiles, with a live preview. |
| ![Home in the Glass style](docs/screenshots/home-glass.png) | ![Home in the OLED style](docs/screenshots/home-oled.png) |
| **Glass style** over a wallpaper. | **OLED style**, true black for night driving. |
| ![Settings, Display page](docs/screenshots/settings-display-night.png) | ![Settings, About page](docs/screenshots/settings-about-day.png) |
| **Settings › Display.** Automatic Day and Night from sunset and sunrise, units and clock. | **Settings › About.** Version, Home app status, licence, car and head unit details. |

---

## 1. Project Overview

ApexDrive is a lightweight, zero-lag Android automotive launcher engineered specifically for aftermarket **Allwinner T3L** head units (ARMv7-a quad-core, 2GB RAM).

### Key Features:
* **True Android Home Activity:** Uses `<category android:name="android.intent.category.HOME" />` so it resumes instantly upon car ignition.
* **1-Touch Apple CarPlay (Configurable Launcher):** Direct intent launcher with live connection status. You can switch between **Zlink 5.3**, **AutoKit / Carlinkit**, **TLink**, **SpeedPlay**, or any installed app directly inside **Settings › Phone & CarPlay**.
* **Real GPS Speedometer & Telemetry:** Uses native Android `LocationManager.GPS_PROVIDER` (not heavy widget daemons). Shows live km/h or mph, 16-point compass heading, and Trip A distance with one-tap Undo on reset.
* **Live Media Controller & Topway FM Radio:** Hooks into Android `MediaSessionManager` for Spotify, Apple Music, YouTube Music, or CarPlay audio, and controls Topway FM radio hardware directly over `TWUtil`.
* **Built-in Bluetooth Priority Manager:** Manages Topway MCU paired phones with priority auto-connect, exclusive lock, scan/pair, unpair, and live status.
* **Driver Ergonomics:** Left-hand drive navigation rail with touch targets ≥ 52 dp, glanceable Atkinson Hyperlegible Next typography, and customizable accent colors.
* **Your Look:** Styles (Default, OLED, Glass, Contrast, Warm), accent colours, wallpapers and Home tile order in **Settings › Look**, applied live.
* **Automatic Day and Night:** Switches theme (including the floating A/C climate HUD) at sunset and sunrise, worked out on the head unit from the GPS position. No internet needed.
* **Head Unit Report:** **Settings › Advanced › Head unit report** collects redacted car diagnostics without a computer.
* **Low Memory Footprint:** Built with lightweight native Android views (AppCompat only, releases Settings views and trims app icon cache on leave/memory pressure).

---

## 2. How to Build the APK

### Option A: Via Android Studio (Recommended)
1. Open **Android Studio**.
2. Select **Open** and choose the cloned repository folder.
3. Wait for Gradle sync to complete.
4. Go to **Build** $\rightarrow$ **Build Bundle(s) / APK(s)** $\rightarrow$ **Build APK(s)**.
5. Once compiled, Android Studio will show a popup with a link to `app-debug.apk` (located in `app/build/outputs/apk/debug/`).

### Option B: Via Command Line (Gradle)
Needs JDK 17 and the Android SDK. Run in a shell:
```bash
./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug
```
The compiled APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

---

## 3. How to Install on Your Hyundai Santa Fe

1. **Copy to USB Thumb Drive:**
   * Use the public release linked above for normal installs. Park first and retain the stock HOME app and recovery access.
   * Build 58 users need the same release signer and an equal or higher version code. Preview 44 and local builds use different keys. Do not uninstall to force an upgrade.
   * Fast, Standard and Debug have separate IDs and preferences. A local release uses the base ID and a local debug key. Only install over a matching local build. See [HANDOFF.md](HANDOFF.md).
   * Copy it to a FAT32-formatted USB flash drive.
2. **Plug into the Car:**
   * Insert the USB drive into your Santa Fe's center console or glove box USB port.
3. **Install via Head Unit File Manager:**
   * Open the head unit's **File Manager** (or **ApkInstaller**).
   * Tap on **USB Storage**, select `ApexDrive.apk`, and tap **Install**.
4. **Set as Default Launcher:**
   * Press the capacitive **Home** icon on the left bezel of your head unit.
   * When Android prompts *"Select a Home app"*, choose **ApexDrive** and select **Always**.

---

## 4. First-Time Setup Permissions

* **Location Permission (Speedometer):**  
  When prompted on first run, grant location access as offered by your version of Android so the GPS speedometer functions properly.
* **Music Sync (Notification Access):**  
  To allow the dashboard to display live Spotify / Apple Music track titles and album art:  
  Open **Head Unit Settings** $\rightarrow$ **Special App Access** $\rightarrow$ **Notification Access** $\rightarrow$ Toggle **ApexDrive** to **ON**.

---

## 5. Steering Wheel Controls Note (Simple Soft XP)

Your Santa Fe's head unit is configured with:
* **CAN Decoder:** `03: Simple Soft (XP)`
* **Vehicle Profile:** `61: Hyundai Kia / 01: 13 All new Santafe`
* **Factory Settings Code:** `123456` (or `7890`)

The built-in Android "SWC Study" app will not detect buttons because your buttons speak digital CAN packets to the MCU. To verify your steering buttons:
1. Open **Settings** $\rightarrow$ **Car Settings** $\rightarrow$ **Factory Settings** (`123456`).
2. Verify **Canbus** is set to `Simple Soft (XP) -> Hyundai Kia -> 13 All new Santafe`.
3. Check the CAN RX packet monitor when pressing the steering wheel Volume button.

---

## 6. Why targetSdk 28

`compileSdk` is 33 but `targetSdk` is deliberately **28**. On a head unit this keeps the legacy
permission and background rules the app relies on, and the vendor ROMs (Allwinner T3L and similar,
mostly Android 8 to 10) behave as the app expects. Raising it is a project of its own. Before you bump
`targetSdk`, plan for each of these:

| targetSdk | What changes | Impact on ApexDrive |
| :--- | :--- | :--- |
| 29 | Background location needs `ACCESS_BACKGROUND_LOCATION` as a separate runtime grant | GPS speedometer and trip data stop when the launcher is not in front |
| 30 | Package visibility filtering: `getInstalledApplications`, `queryIntentActivities` and `getLaunchIntentForPackage` only see packages declared in `<queries>` | App drawer, CarPlay dongle detection and map pickers come back empty unless `<queries>` is added (or `QUERY_ALL_PACKAGES`, which Play restricts) |
| 31 | `BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` runtime permissions replace `BLUETOOTH`; every component with an intent filter needs an explicit `android:exported` | Bluetooth detection fails without the grant; the manifest does not build until `exported` is set on the launcher activity and receivers |
| 33 | `POST_NOTIFICATIONS` runtime permission | Any notification the app posts is dropped until granted |

Also re-check `MediaSessionManager` notification-listener access and reflection on `@hide`
Bluetooth methods, which later API levels restrict.

---

## 7. Signing and releases

Debug uses a separate .debug package. Local release builds use the developer debug key for testing. CI verifies an unsigned release without signing credentials. Only the main push production job signs, checks the certificate against build 58 and publishes. Restrict the production environment to main, configure reviewers and keep the original signing secrets there. A replacement key would break installed upgrades.

| Secret | Value |
| :--- | :--- |
| `SIGNING_KEYSTORE_BASE64` | the keystore file, base64-encoded (`base64 -w0 release.jks`) |
| `SIGNING_KEYSTORE_PASSWORD` | keystore password |
| `SIGNING_KEY_ALIAS` | key alias |
| `SIGNING_KEY_PASSWORD` | key password |

CI uses the run number as the version code. Find exact bytes and SHA-256 in new build release notes. Verify the download before installation.

## 8. License

MIT. See [LICENSE](LICENSE).
