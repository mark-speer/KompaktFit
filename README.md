# KompaktFit

KompaktFit is an offline-first Android run recorder designed for the Mudita Kompakt's E-Ink display. It records GPS runs on the phone, can consume standard Bluetooth heart-rate and running-speed/cadence sensors, and writes Garmin FIT activities to a visible device folder.

The app does not use Google Play services, analytics, accounts, or Strava OAuth. Recording remains network-independent. The pre-start and history maps may fetch OpenStreetMap tiles, and visible areas can be explicitly cached over Wi-Fi for later use. Recorded routes stay local.

## MVP features

- Start, pause, resume, auto-pause, finish, and confirmed discard.
- Select road run, trail run, road bike, mountain bike, gravel bike, walk, or hike before each activity.
- GPS track, distance, duration, moving time, pace, ascent/descent, and kilometer splits.
- Optional BLE heart-rate (Heart Rate Service) and running cadence (Running Speed and Cadence Service).
- Foreground tracking service with a persistent Android notification.
- Room-backed recovery and local run history.
- Re-export and deletion of completed runs.
- Automatic/history-button recovery of existing app history from FIT files in `Documents/KompaktFit`.
- Versioned ZIP backups in `Documents/KompaktFit/Backups`, with validated transactional restore from the Android file picker.
- A persistent Settings-selected FIT folder used consistently for export, backup, delete, reconciliation, and manual selection.

Backups contain `manifest.json` and `history.json` with finished activities, GPS points, manual laps, and preferences. Restore validates counts and activity state before importing, and uses fresh local IDs to avoid overwriting existing history.
- Monochrome OpenStreetMap basemaps, a pre-start GPS location confirmation, bounded visible-area tile downloads, and low-redraw route thumbnails in history.
- Per-activity analysis with pace/speed, elevation, and heart-rate charts.
- Local dashboard totals, weekly trend comparison, and per-activity personal records.
- Overview metrics, GPS quality, pause time, elevation gain/loss, and detailed splits.
- Metric and imperial display units.
- Garmin FIT SDK output for running/street activities.
- Garmin FIT sport/sub-sport metadata matching the selected activity.
- Exports in `Documents/KompaktFit`.

## Build

Requirements:

- JDK 17
- Android SDK platform 36
- Gradle 8.14 wrapper included in this repository

On PowerShell:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
.\gradlew.bat clean testDebugUnitTest lintDebug assembleDebug assembleUpdate
```

The APK is produced at:

```text
app\build\outputs\apk\debug\KompaktFit-0.1.17-debug.apk
app\build\outputs\apk\update\KompaktFit-0.1.17-update.apk
```

The Gradle project intentionally contains no signing keys.

## Automated APK builds

GitHub Actions builds the release and update variants for pull requests and
pushes to `main`. Both APKs are retained as a workflow artifact for 14 days.
Pushing a `v*` tag also creates or updates the corresponding GitHub Release and
attaches both APKs. A run can also be started manually from the Actions tab.

Trusted `main`, tag, and manual builds require these repository Actions
secrets:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | The existing compatibility keystore encoded as one Base64 string |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Signing key alias |
| `ANDROID_KEY_PASSWORD` | Signing key password |

The keystore is decoded into the runner's temporary directory and is never
committed. Use the existing compatibility keystore for these secrets: changing
the signer makes Android reject an in-place update of an installed KompaktFit
build.

GitHub does not expose repository secrets to workflows from forked pull
requests. Those pull-request runs still compile and upload APKs for validation,
but the release APK is unsigned and the update APK uses the runner-generated
debug key. Do not install those APKs as production updates.

On PowerShell, encode the existing keystore for the secret with:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('C:\path\to\kompaktfit.jks'))
```

After enabling the workflow, publish a build with a version tag:

```powershell
git tag v0.1.17
git push origin v0.1.17
```

Before installing a tagged APK, confirm that its signer still matches the
compatibility fingerprint documented below. Trusted workflows perform this
check automatically and fail before uploading or publishing a mismatched APK.

### Update-compatible builds

Use the dedicated update build for Kompakt installations:

```powershell
.\gradlew.bat assembleUpdate
```

This produces:

```text
app\build\outputs\apk\update\KompaktFit-0.1.17-update.apk
```

The update APK uses the same application ID and signing certificate as the previous local KompaktFit builds. Its Gradle `versionCode` must always increase. Install it with **Install/Update** in Mudita Center, or:

```powershell
.\tools\install-update.ps1
```

Do not uninstall first. Android preserves Room data, settings, and persisted folder permissions when the package name and certificate match.

If Android reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, `INSTALL_FAILED_VERSION_DOWNGRADE`, or a signature error:

1. Do not continue uninstalling.
2. Create a portable backup from Run history.
3. Copy the backup and FIT folder to the computer.
4. Compare the existing and new signer certificates.
5. Uninstall only as a last resort after confirming the backup.

The current compatibility certificate fingerprint is:

```text
SHA-256: 165f68f6f21b6398cea7ae6ab65aa6fced74094dcc1e0313b024888c97e854b2
```

That fingerprint depends on the local Android debug keystore. Keep this keystore backed up securely if continuing to distribute personal builds, and never commit it to Git. A new independent production key can only become the upgrade key after an Android-unavoidable one-time uninstall/migration.

## Install on Mudita Kompakt

Mudita supports sideloading with Mudita Center:

1. Connect Kompakt to the computer.
2. Open **Mudita Center > Manage Files > App installers**.
3. Add `KompaktFit-0.1.17-debug.apk` and approve the installation.
4. Start KompaktFit from the device application list.

See [device validation](docs/device-validation.md) before treating a build as Kompakt-compatible. The application is configured for AOSP 12/API 31 as its minimum.

## Recording

Grant precise location and the tracking notification permission. Keep system GPS enabled, remain outdoors for the initial fix, and wait for GPS to become good or fair before starting.

Select the activity type above **Start activity**. The selected type is stored with that activity and remains unchanged for exports and history.

The location map confirms the current GPS position before Start. To prepare tiles for later offline use, choose **Download visible map area**, use the explicit pan and zoom controls, and confirm the estimated Wi-Fi download. Downloads are intentionally limited to a small visible area and bounded zoom levels. A download can be cancelled at any time; cancelled or interrupted tiles are not presented as a completed offline region.

Completed downloads can be named, listed, refreshed, and deleted through **Manage offline maps**. Deleting a region removes its unique tile area; tiles shared with another completed region are retained so one deletion cannot break the other region's coverage.

Optional sensor connection:

1. Turn on Bluetooth.
2. Put a standard BLE HRM or running-speed/cadence sensor into pairing mode.
3. Open **Settings > Connect BLE sensor**.
4. Select the device after scanning.

The app records valid runs when an optional sensor is absent or disconnects. Sensor fields are omitted rather than fabricated.

## Export and Strava upload

Finishing a run writes:

```text
Documents/KompaktFit/KompaktFit_<date>_<time>_run_<id>.fit
```

The folder is exposed through Android MediaStore/`Documents`, not an internet upload. Re-exporting replaces the same run's FIT file.

If the app is uninstalled/reinstalled, open **Run history**. KompaktFit reconciles its local history with every surviving FIT file from earlier app versions, including files with legacy metadata. **Restore FIT history** can repeat this without creating duplicates.

Completed-run maps use OpenStreetMap tiles. The route itself and its start/finish markers remain available without map tiles, while tiles cached through **Download visible map area** remain usable without a connection. Run recording never downloads map data.

To upload manually:

1. Copy the FIT file from Kompakt to a computer using Mudita Center or another approved file-transfer method.
2. Open the Strava website and choose **Upload > File**.
3. Select the `.fit` file and review sport, track, distance, time, pace, heart rate, and cadence.
4. Save the activity.

## Privacy and limitations

- Location and sensor data remain local to Kompakt. The app's network use is requesting OpenStreetMap tiles for the pre-start/completed-run maps and explicitly approved, Wi-Fi-only visible-area downloads. Active recording does not request tiles or upload data.
- The app does not upload to Strava or depend on a smartwatch companion app.
- Compatible BLE devices are those implementing standard GATT Heart Rate or Running Speed and Cadence measurement characteristics.
- GPS, screen-off tracking, storage visibility, BLE reconnect, and Strava import still require physical-device validation.
- Android/OS-specific compatibility is not inferred from compiling successfully. Record it in the tested-device matrix after running the physical tests.

## Validation

Core unit tests cover state transitions, auto-pause hysteresis, distance/pace formatting, BLE payload parsing, split calculation, and FIT output integrity/message shape.

Android lint and APK assembly are part of the standard build command. Instrument the actual Kompakt with [docs/device-validation.md](docs/device-validation.md) for acceptance testing.
