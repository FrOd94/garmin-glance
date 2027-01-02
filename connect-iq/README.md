# Garmin Glance Bridge (Connect IQ Watch App)

Standalone Monkey C companion watch app (`v1.0.0`, `minApiLevel="4.1.0"`) available on the [**Garmin Connect IQ Store**](https://apps.garmin.com/apps/c0950781-31f0-4972-9c1e-d1230dbc55ce) that transmits live watch-only metrics over Bluetooth to the **Garmin Glance** Android app:

- Watch battery % & charging state
- Time to Recovery (`hours`)
- Move Bar level (`0–5`)
- Floors climbed & goal
- Active / Intensity minutes (day & week)
- Respiration rate (`br/min`) & SpO2
- Downsampled intraday curves for **Body Battery**, **Stress**, and **Heart Rate**
- Steps, distance, calories

## Supported Devices (14 Product Families / 18 Hardware Targets)
- **fēnix 8:** `fenix843mm`, `fenix847mm`, `fenix8solar47mm`, `fenix8solar51mm`
- **fēnix 7:** `fenix7`, `fenix7pro`, `fenix7xpro`
- **epix Gen 2:** `epix2`, `epix2pro47mm`
- **Forerunner:** `fr265`, `fr965`, `fr970`
- **Venu & vívoactive:** `venu3`, `vivoactive5`

## Store Assets (`store-assets/`)
| File | Dimensions | Size | Store Slot |
| :--- | :--- | :--- | :--- |
| `hero_1440x720.jpg` | 1440 × 720 | 93.5 KB | Hero Image (max 2048 KB) |
| `cover_500x500.jpg` | 500 × 500 | 27.7 KB | Cover Image Web/Mobile (max 300 KB) |
| `device_icon_128x128.png` | 128 × 128 | 21.4 KB | Device Store Icon (optional) |
| `screen_1_watch_ui.jpg` | 600 × 600 | 36.8 KB | Screen Image 1 (max 150 KB) |
| `screen_2_features.jpg` | 800 × 500 | 45.7 KB | Screen Image 2 (max 150 KB) |

## Outputs (after running `.\build.ps1`)
- **`build/GarminGlanceBridge-fenix847mm.prg`** — direct USB sideload into your watch's `GARMIN/APPS/` folder (via MTP/USB). Pass `-Device <id>` to build a `.prg` for another target.
- **`build/GarminGlanceBridge.iq`** — release-signed multi-device `.iq` export for the Connect IQ Store.

## Rebuild
```powershell
cd connect-iq
.\build.ps1
```

## Pairing With the Android App
1. Install **Glance Bridge** from the Connect IQ Store (or sideload `GarminGlanceBridge-fenix847mm.prg` into `GARMIN/APPS/` over USB).
2. Open **Glance Bridge** once on your watch to register the 5-minute background sync and trigger the first **Sync Now**.
3. On your phone, open **Garmin Glance → Settings → Connect IQ Watch Bridge** and confirm it shows connected & synced.

> **Security:** Keep `keys/developer_key.der` private (excluded via `.gitignore`).
