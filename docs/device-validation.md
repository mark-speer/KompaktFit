# Mudita Kompakt device validation

KompaktFit is built for MuditaOS K 2.0.0 and Mudita's AOSP-12 platform baseline. The exact installed Android API, ABI, sensor behavior, and runtime policies must be captured from the physical phone.

## Update installation

Before every update:

- Confirm the APK version code is greater than the installed version.
- Verify the update signer has SHA-256 `165f68f6f21b6398cea7ae6ab65aa6fced74094dcc1e0313b024888c97e854b2`.
- Create a portable backup.
- Install with `adb install -r` or the Mudita Center update path; never uninstall first.
- Confirm run history, settings, selected FIT folder, and permissions survive the update.

## Read-only platform probe

Connect the Kompakt with USB debugging authorized, then run:

```powershell
.\tools\probe-kompakt.ps1
```

The probe reads properties and sensor/service capabilities; it does not change device settings. Archive its report with the tested firmware and APK version.

Verify:

- API level and Android release are supported by `minSdk`.
- The ABI is compatible with a normal, native-library-free APK.
- GPS, pressure, and BLE-related system features are present.
- The app's package installs, its notification is visible, and background tracking is not suspended.

## Physical acceptance checklist

### Installation and permissions

- Install the debug APK through Mudita Center.
- Deny fine location, then start a run and confirm no location collection occurs.
- Grant precise location and notification permission.
- Confirm the app opens and fits at 800×480 without clipped controls at normal and enlarged font settings.

### GPS and controls

- In an open outdoor area, record GPS acquisition time from cold and warm start.
- Start, pause manually, resume, finish, and export.
- Export at least one road run, trail run, road bike, mountain bike, walk, and hike; verify the expected Strava activity type.
- Confirm finish prevents duplicate taps and that discard requires confirmation.
- Walk and stop to exercise auto-pause hysteresis; verify distance does not spike through repeated stops.
- Walk through a known distance and compare GPS distance within an agreed device tolerance.
- Lose GPS briefly; verify the last reliable track continues without an implausible line jump.
- Turn the screen off for at least ten minutes; verify a persistent run notification and subsequent samples.

### Recovery

- Force-stop KompaktFit during a running and a paused run.
- Relaunch and choose **Continue run**; verify points keep monotonically increasing sequence numbers.
- Force-stop again and choose **Save available data**; decode and inspect the partial activity.
- Recover once through device reboot if the operating system preserves the app's state.

### Storage

- Finish a run and confirm the FIT file is visible in `Documents/KompaktFit` from the Mudita file manager and Mudita Center.
- Re-export; confirm the run uses the same deterministic file rather than producing duplicates.
- Delete the run and confirm its database row and export are removed.
- Verify failed exports show an explicit error and remain retryable from history.
- Select `Documents/kompaktfit` in **Settings > Default FIT file location**, then verify export, restore, backup, and deletion use that same SAF tree after app restart.

### Route map

- Open a completed run on Wi-Fi and verify OpenStreetMap attribution, the route, and start/finish markers.
- Zoom in, zoom out, and recenter with explicit buttons.
- Open the same route with Wi-Fi disabled; confirm the route remains visible and the map explains that tiles are unavailable.
- Check history thumbnails at normal and enlarged font settings and verify an E-Ink screen refresh leaves no unusable ghosting.

### Pre-start and offline maps

- Before starting an activity, confirm the current-position marker appears after GPS acquisition and the accuracy text follows fix quality.
- Confirm the location map updates discretely without visible animation, repeated panning, or continuous E-Ink redraws.
- Open **Download visible map area** and verify pan, zoom, and recenter work with explicit buttons at normal and enlarged font settings.
- With Wi-Fi unavailable, confirm the download action is disabled and the reason is explicit.
- With validated Wi-Fi, verify the tile estimate, storage estimate, and confirmation appear before downloading.
- Select an area over the tile-count cap and confirm download is refused with clear guidance.
- Start a small download, cancel it, and confirm controls recover and the partial-cache message is shown.
- Complete a small download, disable networking, and reopen the same area; verify cached tiles render offline.
- Interrupt the screen during a download and verify the task is cancelled without a completed-success indication.
- Complete and name an offline region, reopen **Manage offline maps**, refresh it, and confirm its timestamp and tile estimate update.
- Delete a unique region and confirm its tiles are removed. Delete one of two overlapping regions and confirm the other region still displays.
- Start an activity while on the capture screen and confirm tile requests stop until the screen is idle again.
- Observe storage, redraw frequency, and ghosting on the physical Kompakt; do not infer these results from an emulator screenshot.

### Activity analysis

- Open Overview, Charts, and Splits pages using explicit buttons.
- Compare summary values against the raw run and Strava import.
- Verify charts render without clipping or redraw animation.
- Confirm split time, pace, and optional sensor fields, including partial final splits.
- Confirm missing altitude or sensor data displays unavailable values rather than zeroes.

### BLE sensors

- Pair/connect each intended standard HRM.
- Verify BLE permission-denial handling, stable reading, stale-data omission after disconnect, reconnect, and sensor cancellation.
- For each running-speed/cadence sensor, validate recorded cadence and speed independently.
- Confirm runs with no sensor omit those FIT fields instead of emitting zero values.

### FIT and Strava

- Decode the file with an independent FIT reader in addition to the project's official Garmin SDK test.
- Confirm FIT CRC/integrity, file ID, sport `running`, sub-sport `street`, records, laps, session, elapsed/timer time, distance, positions, altitude, HR, and cadence.
- Copy one short and one split-boundary run to a computer and upload each through Strava's web interface.
- Verify Strava displays the expected activity type, route, distance, duration, pace, splits, elevation, heart rate, and cadence.

## Tested-device matrix

Add a row only after all relevant checks are completed.

| MuditaOS K | Android/API | ABI | APK version | GPS/screen-off | FIT/Strava | BLE HR/RSC | Notes |
|---|---:|---|---|---|---|---|---|
| 2.0.0 | Unverified | Unverified | 0.1.0 | Unverified | Unverified | Unverified | Initial planned target |
