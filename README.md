# Garmin Glance — Personal Android App, Widgets & Connect IQ Bridge

A personal-use Android app (**Kotlin, Jetpack Compose, Jetpack Glance, WorkManager, Health Connect**) plus a standalone **Garmin Connect IQ companion watch app** (**[Glance Bridge](https://apps.garmin.com/apps/c0950781-31f0-4972-9c1e-d1230dbc55ce)** in `connect-iq/`, supporting **14 Garmin watch families**). Connect directly from your phone via **Watch Bridge (Bluetooth)**, the official **Garmin Connect Personal API**, and **Health Connect (Garmin-only)** — no backend server, no Garmin password, and no subscriptions.

---

## Screenshots

| Home Screen Widget | Home Tab (3 Rings & Stress) | Health Tab (Signal Index) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home-widget.png" alt="Garmin Glance Home Screen Widget" width="240" /> | <img src="docs/screenshots/tab-home.png" alt="Garmin Glance Home Tab" width="240" /> | <img src="docs/screenshots/tab-health.png" alt="Garmin Glance Health Tab" width="240" /> |

| Widgets Gallery & Custom Grid | Settings (Preferences) | Settings (Sources & Bridge) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/tab-widgets.png" alt="Garmin Glance Widgets Gallery" width="240" /> | <img src="docs/screenshots/tab-settings-1.png" alt="Garmin Glance Settings Top" width="240" /> | <img src="docs/screenshots/tab-settings-2.png" alt="Garmin Glance Settings Data Sources" width="240" /> |

---

## Download & Install APK (GitHub Releases)

1. Open the [**Releases**](https://github.com/FrOd94/garmin-glance/releases/latest) page on GitHub.
2. Under **Assets**, download:
   - **`garmin-glance-v2.1.0.apk`** (Android app — Android 8.0+ / API 26+)
   - *(Companion watch app)* Install [**Glance Bridge** on the Connect IQ Store](https://apps.garmin.com/apps/c0950781-31f0-4972-9c1e-d1230dbc55ce) (or optionally sideload **`GarminGlanceBridge-fenix847mm.prg`** into `GARMIN/APPS/` over USB).
3. Verify download integrity (optional):
   - **Windows (PowerShell):** `Get-FileHash .\garmin-glance-v2.1.0.apk -Algorithm SHA256`
   - **macOS / Linux:** `sha256sum garmin-glance-v2.1.0.apk`
   - Compare with the SHA-256 checksum listed in the GitHub Release notes.
4. Transfer or tap the `.apk` on your phone to install.
   - If prompted, allow **Install unknown apps** for your browser or Files app.
   - *Upgrading from a debug build?* Uninstall the old debug build once before installing the signed release APK (Android requires matching signatures for in-place updates).

---

## Key Features

### Triple-Source Data Pipeline
Choose **Hybrid (Watch + API + Health Connect)**, **Watch Only (no API key needed)**, or **API Only** inside **Settings → Data Sources**:
1. **Connect IQ Watch Bridge (`connect-iq/`)** — pushes live watch metrics every **5 minutes** over Bluetooth: **Watch Battery %**, **Time to Recovery (hrs)**, **Move Bar**, **Floors**, **Active Minutes (day/week)**, **Respiration**, **SpO2**, **Steps/Distance/Calories**, and intraday **Body Battery / Stress / HR** curves.
2. **Garmin Connect Personal API** — **Sleep Score & Stages**, **Overnight HRV / Status**, **VO2 Max**, **Fitness Age**, **Weight & Goal**, **Nutrition**, **Women's Health**, **Hydration**, and multi-day **Activity History** (filterable by type like Running, Cycling, Strength).
3. **Health Connect (Garmin Connect only)** — supplements sleep stage timelines, workouts, steps, distance, calories, floors, and heart rate.

- **Smart "Newest Wins" priority:** prefers live Watch Bridge whenever newer than (or within 30 min of) the last Personal API sync, falling back to fresher cloud data if the watch packet is stale.
- **Source badges:** widget headers display **`⌚`** (watch) or **`☁`** (cloud) beside the updated timestamp.
- **Auto-refresh:** updates instantly on incoming watch push, throttled on phone unlock (`ACTION_USER_PRESENT`), on midnight/timezone rollover, and on your configured WorkManager interval (`15m / 30m / 1h / 3h / Manual`).
- **54 curated metrics** across 7 categories — missing data always shows **`--`**, never `0`.

### 15 Widget Styles (Home & Lock Screen)
- **Custom Grid Builder** — independent per-widget config (`appWidgetId`), per-tile time frame/aggregation/activity filter, and automatic scrolling `LazyColumn` when tiles overflow.
- **10 Visual Home Widgets** — Triple Halo Rings, Body Battery & Curve, Sleep & Stages, Sleep Clock & Debt, Stress Timeline, Recovery & Readiness, Activity Pulse, Watch Battery & Move, Morning Brief, Daily Motion.
- **4 Lock Screen Compact Widgets** — Body Battery, Steps & Goal, Sleep & Recovery, Stress & Watch.
- **Material You Wallpaper Colors** toggle + **Android Quick Settings Tile** (Body Battery at a glance, tap to sync) + **Watch Data Alerts** (low battery, stale sync, recovery ready, morning brief).

---

## Setup Guide

### 1. (Optional) Garmin Personal API Key
1. Sign in at <https://connect.garmin.com/app/settings/personalApiToken> and click **Create Key**.
2. Paste it in **Garmin Glance → Settings → Device & sync**.
   - Stored encrypted with **Android Keystore (AES-256-GCM)**.
   - Backups, analytics, and secret logging are disabled (`allowBackup="false"`).
3. *(Skip this step if using **Watch Only** mode!)*

### 2. Install the Watch Bridge (Connect IQ Store — 14 Watch Families)
- Install [**Glance Bridge** from the Garmin Connect IQ Store](https://apps.garmin.com/apps/c0950781-31f0-4972-9c1e-d1230dbc55ce) (supports fēnix 8, fēnix 7, epix Gen 2, Forerunner 265/965/970, Venu 3, and vívoactive 5).
- *Manual USB alternative (`fenix 8 47mm`):* copy `GarminGlanceBridge-fenix847mm.prg` into your watch's `GARMIN/APPS/` folder over USB (or rebuild via `connect-iq\build.ps1`).
- Open **Glance Bridge** once on your watch to register the 5-minute background sync and send your first packet.
- See [connect-iq/README.md](connect-iq/README.md) for the full supported device list and details.

### 3. Create a Custom Widget
1. Open **Garmin Glance → Widgets** and tap **Add** on **Custom Grid Builder** (or any visual Home/Lock widget).
   - *Manual alternative:* long-press your home screen → **Widgets** → **Garmin Glance**.
2. For **Custom Grid Builder**:
   - Set an optional **Widget label** (e.g. `Sleep` or `Running`) and **Default Time Frame** (`Today`, `Yesterday`, `Mon–Today`, `Last 7d`, `This month`, `Last 30d`, `This year`, or rolling `Custom N` days).
   - Tap **+ Add Metric** and choose from all 54 metrics (filtered by active Data Source Mode, with **Show unavailable** toggle).
   - Tap any tile to override its **label**, **time frame**, **aggregation** (`Sum / Avg / Min / Max / Latest`), or **activity type filter**.
   - Tap **Save & Sync Widget**.
3. **Samsung One UI tip:** Open **Settings → Battery optimization → Garmin Glance → Unrestricted** for reliable background refreshes.

---

## Building from Source

```powershell
# Android debug build & unit tests
.\gradlew.bat testDebugUnitTest assembleDebug

# Install directly to USB-connected phone
.\gradlew.bat installDebug

# Android release build (R8/ProGuard enabled)
.\gradlew.bat assembleRelease

# Rebuild Connect IQ watch app (.prg + .iq)
.\connect-iq\build.ps1
```

### Release Signing (Never Commit Keys!)
Set these environment variables (or add to gitignored `local.properties`):
- `RELEASE_STORE_FILE`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

---

## Project Structure

```text
garmin-glance/
├── app/                                  # Android app (Kotlin, Compose, Glance, WorkManager, Health Connect)
│   └── src/main/java/com/personal/garminglance/
│       ├── bridge/ConnectIqBridge.kt     # Connect IQ Mobile SDK receiver
│       ├── data/                         # MetricCatalog (54), FetchPlanner, API, Health Connect, Merger
│       ├── notifications/                # Watch data alerts
│       ├── security/                     # Android Keystore AES-256-GCM storage
│       ├── tile/                         # Quick Settings Body Battery tile
│       ├── ui/                           # Home, Health, Widgets, Settings, Explorer, WidgetEditor
│       ├── widget/                       # Custom Grid + 10 visual Home + 4 Lock widgets + Canvas charts
│       └── worker/                       # Configurable periodic + immediate sync worker
├── connect-iq/                           # Standalone Monkey C watch app (14 Garmin watch families)
│   ├── source/                           # DataCollector, Background ServiceDelegate, View, Delegate
│   ├── build.ps1                         # Builds .prg & release-signed .iq
│   └── README.md
└── docs/screenshots/                     # App & widget screenshots
```
