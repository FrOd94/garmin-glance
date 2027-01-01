# Privacy Policy — Garmin Glance & Glance Bridge

**Effective date:** January 1, 2027  
**Developer:** FrOd94 (`https://github.com/FrOd94/garmin-glance`)

## Overview
**Garmin Glance** (Android companion app) and **Glance Bridge** (Garmin Connect IQ watch app) are built with a **strict local-first, zero-server** architecture. Neither app collects, stores, sells, or shares your personal or health data with the developer or any third party.

## What Data Is Accessed
### Glance Bridge (Garmin Watch App)
Reads on-watch metrics strictly from your Garmin device via standard Connect IQ APIs (`ActivityMonitor`, `SensorHistory`, `System`):
- Watch battery level and charging state
- Time to recovery, move bar level, floors climbed, active minutes, respiration rate, and SpO2
- Daily steps, distance, calories, and short intraday series for Body Battery, stress, and heart rate

These readings are transmitted **directly from your Garmin watch to your own paired smartphone** over Bluetooth using Garmin's Connect IQ Mobile SDK (`Communications.transmit`).

### Garmin Glance (Android Companion App)
- Receives the Bluetooth payload from Glance Bridge and displays it in your home screen widgets and in-app dashboard.
- Optionally connects **directly from your phone** to Garmin's official Personal API (`https://personal.connectapi.garmin.com`) using your own Personal API key, encrypted locally via **Android Keystore (AES-256-GCM)**.
- Optionally reads Garmin-origin records from Android **Health Connect** strictly filtered to `com.garmin.android.apps.connectmobile`.

## Data Storage & Sharing
- All health data, settings, and encrypted credentials remain **exclusively on your own devices**.
- No developer backend server exists.
- No analytics, advertising SDKs, crash telemetry, or third-party trackers are included.
- Android cloud backup is disabled (`android:allowBackup="false"`).

## Data Deletion
- Uninstalling **Glance Bridge** from your watch removes its watch-side state immediately.
- Clearing app storage or uninstalling **Garmin Glance** on Android permanently deletes all cached metrics, widget configurations, and encrypted API keys.

## Contact
Questions or issues: open an issue at <https://github.com/FrOd94/garmin-glance/issues>.
