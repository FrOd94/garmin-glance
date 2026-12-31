# Garmin Glance — Personal Android App & Customizable Widgets

A personal-use Android app (Kotlin, Jetpack Compose, Jetpack Glance, WorkManager) built for your **Samsung Galaxy S24 Ultra**. It connects **directly from your phone** to the official **Garmin Connect Personal API**—no backend server, no Garmin password, and no unofficial libraries.

---

## Screenshots

| Home Screen Widget | Configure Widget Screen |
| :---: | :---: |
| <img src="docs/screenshots/widget.png" alt="Garmin Glance Home Screen Widget" width="300" /> | <img src="docs/screenshots/app-screen.png" alt="Garmin Glance Configure Widget Screen" width="300" /> |

---

## What It Offers

Build **multiple independent home screen widgets** with custom data fields and custom time frames across **7 official Garmin Personal API categories**:

1. **Daily & Wellness** — Steps (+ goal progress), distance, total/active calories, stress (avg/max), Body Battery (latest/charged/drained), heart rate (resting/min/max), SpO2, hydration
2. **Sleep** — Sleep score, duration, and stages (deep, light, REM, awake)
3. **Recovery & Fitness** — Overnight HRV, HRV status, VO2 Max, fitness age *(note: Training Readiness is not exposed by Garmin's Personal API)*
4. **Activities** — Count, distance, duration, elevation gain, and calories — **filterable by activity type** (Running, Cycling, Walking, Swimming, Hiking, Strength, etc.)
5. **Weight & Body** — Weight, body fat %, BMI, and weight-to-goal
6. **Nutrition** — Logged calories, protein, carbs, fat, and entry count
7. **Women's Health** — Cycle day, phase, cycle length, and days until next period

Also includes:
- **3 App Tabs:** **Widgets** (manage/edit placed widgets), **Explorer** (fetch any metric on demand with custom start/end dates), and **Settings** (API key, Metric/Imperial units, sync interval, redacted diagnostics)
- **Flexible scrollable grid:** 2-column grid that scrolls automatically when tiles exceed the widget height
- **Independent configs:** each placed widget stores its own label, default time frame, tiles, and cached values—so one widget never affects another
- **Smart sync & offline cache:** deduplicates overlapping API requests, keeps last saved values marked **`Old • HH:mm`** when offline, and shows **`--`** (never `0`) for missing data

---

## Step 1: Create Your Garmin Personal API Key

1. Open a web browser on your computer or phone and sign in to **Garmin Connect Web**:
   <https://connect.garmin.com/app/settings/personalApiToken>
   *(You can also find it via **Garmin Connect Web → Profile → Account Settings → Personal API Key**, or from <https://developer.garmin.com/gc-developer-program/personal/personal-api/>.)*
2. Click **Create Key**.
3. Read and accept Garmin's Terms & Conditions.
4. Pick an expiration period (`30`, `90`, `180`, or `365` days). Garmin emails you about a week before it expires.
5. Click **Create** and **copy the key immediately** — Garmin only shows it **once**. Treat it like a password and never paste it into chats or screenshots.

---

## Step 2: Prepare Your Computer (Pick One)

### Option A — Android SDK Command-Line Tools Only (No Android Studio Needed)

You only need **JDK 17** and the **Android SDK command-line tools** (~150 MB instead of the full Android Studio IDE).

1. **Install JDK 17:**
   - **Windows (PowerShell):** `winget install EclipseAdoptium.Temurin.17.JDK`
   - **macOS (Homebrew):** `brew install --cask temurin@17`
   - **Ubuntu/Debian Linux:** `sudo apt update && sudo apt install openjdk-17-jdk`

   Verify with `java -version` (should show `17`).

2. **Install Android Command-Line Tools:**
   - **macOS (Homebrew):**
     ```bash
     brew install --cask android-commandlinetools
     export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
     export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
     ```
   - **Windows / Linux:** Download **"Command line tools only"** from <https://developer.android.com/studio#command-tools> and extract it so the folder layout is:
     - **Windows:** `C:\Android\Sdk\cmdline-tools\latest\bin\sdkmanager.bat`
     - **Linux:** `$HOME/Android/Sdk/cmdline-tools/latest/bin/sdkmanager`
     *(Important: rename the extracted `cmdline-tools` inner folder to `latest` inside a parent `cmdline-tools` folder, otherwise `sdkmanager` will complain.)*

     Then set environment variables (in your current terminal, or permanently in System Environment Variables / `~/.bashrc`):
     - **Windows (PowerShell):**
       ```powershell
       $env:ANDROID_HOME = "C:\Android\Sdk"
       $env:PATH = "$env:ANDROID_HOME\cmdline-tools\latest\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"
       ```
     - **Linux (bash):**
       ```bash
       export ANDROID_HOME="$HOME/Android/Sdk"
       export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
       ```

3. **Accept licenses and install SDK 35 + Build-Tools + `adb`:**
   ```bash
   sdkmanager --licenses
   sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
   ```
   *(On Windows, use `sdkmanager.bat` if `sdkmanager` isn't resolved.)*

### Option B — Android Studio
1. Install [Android Studio](https://developer.android.com/studio).
2. Open Android Studio → click **Open** → select this folder: **`GarminGlance`**.
3. Wait 1–3 minutes for **Gradle Sync** to finish (bottom progress bar).
4. *(If prompted about the Android SDK, click **Install** to download Android SDK 35.)*

---

## Step 3: Build & Install on Your Samsung Galaxy S24 Ultra

First, enable **USB debugging** on your S24 Ultra (needed for Options A & B):
1. **Settings → About phone → Software information → tap "Build number" 7 times** to unlock Developer options.
2. **Settings → Developer options → enable "USB debugging"**.
3. Plug your S24 Ultra into your computer with a USB cable and tap **Allow** on the phone prompt.

### Option A — Build & Install Using the Android SDK CLI (No Android Studio)
1. Confirm your phone is detected:
   ```bash
   adb devices
   ```
   You should see your device ID followed by **`device`** (if it says `unauthorized`, unlock your phone and tap **Allow**).
2. From inside the **`GarminGlance`** folder, build **and** install directly to your phone:
   - **macOS / Linux:**
     ```bash
     ./gradlew installDebug
     ```
   - **Windows (PowerShell / CMD):**
     ```powershell
     .\gradlew.bat installDebug
     ```
   *(First run downloads Gradle 8.8 and project dependencies automatically and takes a few minutes. Gradle automatically reads `ANDROID_HOME` — no `local.properties` file required.)*
3. *(Optional)* Launch the app from your terminal:
   ```bash
   adb shell am start -n com.personal.garminglance/.MainActivity
   ```
4. **Updating later:** Just run `./gradlew installDebug` (or `.\gradlew.bat installDebug`) again — it updates in place and keeps your encrypted API key.

### Option B — Directly from Android Studio
1. Pick your Galaxy S24 Ultra in the top device dropdown.
2. Press the green **Run (▶)** button.

### Option C — Build an APK and Install Manually (No USB Needed)
1. Build the APK:
   - **CLI:** `./gradlew assembleDebug` (Windows: `.\gradlew.bat assembleDebug`)
   - **Android Studio:** **Build → Build Bundle(s) / APK(s) → Build APK(s)**
2. The APK is saved at:
   `app/build/outputs/apk/debug/app-debug.apk`
3. Copy `app-debug.apk` to your phone (e.g. via Quick Share, cloud drive, or USB) and tap it to open.
4. If Samsung asks, allow **Install unknown apps** for your Files app, then tap **Install**.

> **Tip:** If you already built the APK, you can also install it via `adb` anytime with:
> `adb install -r app/build/outputs/apk/debug/app-debug.apk`

---

## Step 4: Connect to Garmin & Verify Your Data

1. Open **Garmin Glance** from your app drawer.
2. Go to the **Settings** tab and paste your **Personal API Key**.
   - Your key is encrypted using **Android Keystore (AES-256-GCM)** on your device.
   - Backups and cloud transfers are disabled (`allowBackup="false"`).
   - Keys, bearer tokens, and raw health values are **never logged**.
3. Choose your preferred **Units** (**Metric** or **Imperial**) and **Background Sync Interval** (`15 min`, `30 min`, `1 hour`, `3 hours`, or `Manual only`).
4. Tap **Save Key & Test Connection**.
5. Expand **Connection & Field Diagnostics** to verify HTTP status codes and matched JSON field names (no secrets or raw values are shown).

---

## Step 5: Create a Custom Widget

Each widget you add is configured independently (so you can place, for example, one widget for **Today's Sleep Score** and another for **This Week's Running Distance** without their time frames affecting each other). New widgets start empty until you choose their tiles.

1. In the **Widgets** tab, tap **+ Add New Widget to Home Screen** (or long-press your home screen → **Widgets** → **Garmin Glance** → drag **Garmin Custom Grid**).
2. In **Configure Widget**:
   - **Widget label (optional):** give it a short name (e.g. `Sleep` or `Running`).
   - **Default Time Frame:** choose a preset (**Today**, **Yesterday**, **Mon–Today**, **Last 7d**, **This month**, **Last 30d**, **This year**) or rolling **Custom N** days (`1–365`).
   - Tap **+ Add Metric** (or **Add 4 starters** for a quick 4-tile setup) and pick metrics from any of the 7 categories.
   - Tap any added metric to set optional overrides: **Custom tile label**, **Custom time frame**, **Multi-day aggregation** (`Sum` / `Average` / `Min` / `Max` / `Latest`), or **Activity type filter** (e.g. `Running` for Activity metrics).
   - Reorder tiles with **↑** / **↓** or remove with **✕**.
3. Tap **Save & Sync Widget**.
4. **Edit later:** tap the **edit icon** on the widget or open the **Widgets** tab and tap **Configure** on that widget.
5. **Samsung S24 Ultra tip** (for reliable background refreshes):
   - Open **Settings → Apps → Garmin Glance → Battery → choose "Unrestricted"**.

---

## API Endpoints & Verified Fields Used

All calls go directly over HTTPS to `https://personal.connectapi.garmin.com`:

| Purpose | Request | Fields Used |
|---|---|---|
| Bearer token (24h JWT) | `POST /personalapitoken-service/personal-api/personal-api-key/token` with `Authorization: ApiKey <key>` | Plain-text JWT response (JSON `access_token` fallback supported) |
| Last night's sleep | `GET /sleep-service/sleep/dailySleep?date=YYYY-MM-DD` | `sleepScores.overall.value`, `sleepTimeSeconds` |
| Weekly distance & Body Battery | `GET /usersummary-service/v2/dailysummaries?startDate=MON&endDate=TODAY` | `data[].movement.steps.distanceInMeters`, `data[].movement.steps.value`, `data[].bodyBattery.latestValue` (plus `minValue`, `maxValue`) |
| Daily steps & step goal | `GET /usersummary-service/stats/steps/daily/MON/TODAY` | `totalSteps`, `totalDistance`, `stepGoal` |

- Cached bearer tokens are automatically reused while > 1 hour remains before the JWT `exp` claim.
- If a data call returns HTTP `401`, the app obtains a fresh bearer token and retries once.
- If Garmin rejects your API key (`401`/`403` at token exchange, or `401` after refresh), the app asks you to add a new key.
- If offline, timed out, or rate-limited (`429`), existing metrics stay visible marked **`Old • HH:mm`**.

---

## Troubleshooting

- **Shows `--` for a metric:** Your watch may not have synced yet today, or didn't record that metric (e.g. didn't wear it overnight). Sync your watch in the Garmin Connect app, then tap the refresh icon on the widget.
- **"Key rejected" / HTTP 401 or 403:** Your Personal API key expired, was revoked, or was copied with a missing character. Create a new key on Garmin Connect Web and paste it in the app.
- **Shows `Old • HH:mm`:** Your phone was offline or Garmin was temporarily unavailable/rate-limited. Previous values are kept until the next successful refresh.
- **Widget isn't updating every 30 minutes:** Make sure **Battery → Unrestricted** is enabled for Garmin Glance (see Step 5). Note that Android's WorkManager also requires an internet connection to run background refreshes.
- **A field shows "no target fields present" in Connection check details:** Garmin occasionally evolves Personal API schemas. Share the redacted lines from **Connection check details** (never your key or token!) to adjust parsing.

---

## Project Structure

```text
GarminGlance/
├── app/src/main/java/com/personal/garminglance/
│   ├── GarminGlanceApp.kt                # Schedules background WorkManager sync
│   ├── MainActivity.kt                   # Hosts 3-tab dark AMOLED Compose UI
│   ├── security/SecureCredentialStore.kt # Android Keystore AES-256-GCM storage
│   ├── data/
│   │   ├── MetricCatalog.kt              # 7 categories, 42 metrics, time frames & unit formatters
│   │   ├── AppConfigModels.kt            # Settings, per-widget configs & tile states
│   │   ├── GarminParsedData.kt           # Normalized records & aggregation engine
│   │   ├── FetchPlanner.kt               # Request deduplication & range merging
│   │   ├── GarminApiClient.kt            # Direct OkHttp client for Personal API
│   │   ├── AppStateStore.kt              # DataStore persistence for widgets & settings
│   │   └── GarminRepository.kt           # Coordinates encryption, API sync & Explorer
│   ├── worker/GarminSyncWorker.kt        # Configurable periodic & manual sync
│   ├── widget/
│   │   ├── GarminGlanceWidget.kt         # Independent resizable/scrollable Glance widget
│   │   ├── GarminGlanceWidgetReceiver.kt # Lifecycle receiver & deleted-widget cleanup
│   │   ├── WidgetConfigActivity.kt       # Android APPWIDGET_CONFIGURE setup screen
│   │   └── MetricIconMapper.kt           # Category/metric icon mapping
│   └── ui/
│       ├── GarminTheme.kt                # Dark AMOLED Material 3 palette
│       ├── CommonUi.kt                   # Shared time-frame picker, tile preview & diagnostics
│       ├── WidgetEditorScreen.kt         # Custom metric & per-tile config editor
│       ├── ExplorerTab.kt                # On-demand query tab (with custom date range)
│       ├── SettingsTab.kt                # Key, units, sync interval & diagnostics
│       ├── MainViewModel.kt              # App UI state & actions
│       └── MainScreen.kt                 # Widgets, Explorer & Settings tabs
└── app/src/test/java/.../                # Unit tests for catalog, planner & API client
```

## Running Unit Tests

```bash
./gradlew testDebugUnitTest
```
