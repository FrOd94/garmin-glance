# Garmin Glance Bridge (Connect IQ Watch App — `fenix847mm`)

Standalone Monkey C companion watch app that transmits live watch-only metrics over Bluetooth to the **Garmin Glance** Android app:

- Watch battery % & charging state
- Time to Recovery (`hours`)
- Move Bar level (`0–5`)
- Floors climbed & goal
- Active / Intensity minutes (day & week)
- Respiration rate (`br/min`)
- Downsampled intraday curves for **Body Battery**, **Stress**, and **Heart Rate**
- Steps, distance, calories

## Outputs (after running `.\build.ps1`)
- **`build/GarminGlanceBridge-fenix847mm.prg`** — direct USB sideload into your watch's `GARMIN/APPS/` folder (via MTP/USB).
- **`build/GarminGlanceBridge.iq`** — release-signed `.iq` export for the Connect IQ Store (private beta or public).

## Rebuild
```powershell
cd connect-iq
.\build.ps1
```

## Pairing With the Android App
1. Install `GarminGlanceBridge-fenix847mm.prg` onto your **fenix 8 47mm** (copy to `GARMIN/APPS/` over USB, or upload `GarminGlanceBridge.iq` as a private beta on the Connect IQ Store).
2. Open **Glance Bridge** once on your watch to register the 5-minute background sync and trigger the first **Sync Now**.
3. On your phone, open **Garmin Glance → Settings → Connect IQ Watch Bridge (fenix 8 47mm)** and confirm it shows connected & synced.

> **Security:** Keep `keys/developer_key.der` private (excluded via `.gitignore`).
