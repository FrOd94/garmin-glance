# Garmin Glance — Personal Android App & 4×2 Widget

A personal-use Android app (Kotlin, Jetpack Compose, Jetpack Glance, WorkManager) built for your **Samsung Galaxy S24 Ultra**. It connects **directly from your phone** to the official **Garmin Connect Personal API**—no backend server, no Garmin password, and no unofficial libraries.

---

## What It Shows (4×2 Resizable Dark Widget)

1. **Sleep** — Last night's sleep score (`0–100`) and duration (e.g. `7h 24m`)
2. **Week Distance** — Total daily movement distance from **Monday to today** in `km` (1 decimal place)
3. **Steps** — Today's steps with progress bar and `%` towards your Garmin daily step goal
4. **Recovery** — Current **Body Battery** (`0–100`) with color indicator

Also includes:
- **"Updated HH:mm"** status line (turns amber **`Old • HH:mm`** when offline or a request fails—keeps your last saved values)
- **Refresh button** directly on the widget
- **Missing data** (watch not synced yet) shows **`--`**, never `0`
- **Expired / rejected key** shows a clear red alert prompting you to paste a new key
- **Tap anywhere on the widget** to open the app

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

## Step 2: Open the Project in Android Studio

1. Install [Android Studio](https://developer.android.com/studio) (if you don't have it yet).
2. Open Android Studio → click **Open** → select this folder: **`GarminGlance`**.
3. Wait 1–3 minutes for **Gradle Sync** to finish (bottom progress bar).
4. *(If prompted about the Android SDK, click **Install** to download Android SDK 35.)*

---

## Step 3: Install on Your Samsung Galaxy S24 Ultra

### Option A — Directly from Android Studio (Recommended)
1. On your S24 Ultra: **Settings → About phone → Software information → tap "Build number" 7 times** to unlock Developer options.
2. Go to **Settings → Developer options → enable "USB debugging"**.
3. Plug your S24 Ultra into your computer with a USB cable and tap **Allow** on the phone prompt.
4. In Android Studio, pick your Galaxy S24 Ultra in the top device dropdown and press the green **Run (▶)** button.

### Option B — Build an APK and Install Manually
1. In Android Studio: **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   *(Or via terminal: `./gradlew assembleDebug` — the APK is saved at `app/build/outputs/apk/debug/app-debug.apk`.)*
2. Copy `app-debug.apk` to your phone (e.g. via USB or Quick Share) and open it.
3. If Samsung asks, allow **Install unknown apps** for your Files app, then tap **Install**.

---

## Step 4: Connect to Garmin & Verify Your Data

1. Open **Garmin Glance** on your phone.
2. Paste your **Personal API Key** into the **Personal API Key** field.
   - Your key is encrypted using **Android Keystore (AES-256-GCM)** on your device.
   - Backups and cloud transfers are disabled (`allowBackup="false"`).
   - Keys, bearer tokens, and raw health payloads are **never logged**.
3. Tap **Save Key & Test Connection**.
4. You should see **"Connected to Garmin! Metrics updated."** and the 4-metric preview card populate.
5. *(Optional)* Tap **Show** on **Connection check details** to verify the HTTP status codes and matched JSON field names for each endpoint (no secrets or raw values are displayed).

---

## Step 5: Add the Widget & Keep Refreshes Reliable on Samsung One UI

1. In the app, tap **Add Widget to Home Screen** → confirm **Add**.
   - *Manual alternative:* Long-press an empty area on your home screen → **Widgets** → **Garmin Glance** → drag **Garmin Metrics (4×2)** onto your screen. Long-press the widget to resize it anytime.
2. **Important Samsung S24 Ultra setting** (so the 30-minute refresh isn't delayed by One UI battery optimization):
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
│   ├── GarminGlanceApp.kt                # Schedules 30-min WorkManager refresh
│   ├── MainActivity.kt                   # Hosts dark edge-to-edge Compose UI
│   ├── security/SecureCredentialStore.kt # Android Keystore AES-256-GCM storage
│   ├── data/
│   │   ├── JwtUtils.kt                   # JWT exp claim parser for token caching
│   │   ├── GarminModels.kt               # Snapshot model, formatters ("--"), diagnostics
│   │   ├── GarminApiClient.kt            # Direct OkHttp client for Personal API
│   │   ├── SnapshotStore.kt              # DataStore cache for widget & preview
│   │   └── GarminRepository.kt           # Ties encryption, API & offline cache together
│   ├── worker/GarminSyncWorker.kt        # Periodic (30m) & expedited manual refresh
│   ├── widget/
│   │   ├── GarminGlanceWidget.kt         # Resizable 4×2 Jetpack Glance dark widget
│   │   └── GarminGlanceWidgetReceiver.kt # Widget lifecycle receiver
│   └── ui/
│       ├── GarminTheme.kt                # Dark AMOLED Material 3 palette
│       ├── MainViewModel.kt              # App UI state & actions
│       └── MainScreen.kt                 # Key input, test button, preview, pin widget
└── app/src/test/java/.../GarminApiClientTest.kt # MockWebServer unit tests
```

## Running Unit Tests

```bash
./gradlew testDebugUnitTest
```
