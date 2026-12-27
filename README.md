# Ritlog

Automatic mileage logging for Android. Connect your car via Bluetooth and Ritlog records your journeys, keeps track of your odometer, and creates a monthly Excel mileage log.

## Features

- Automatic trip recording on connection to the selected Bluetooth device, with no permanent idle notification.
- Manual trips and an option to resume the previous trip after a short stop.
- Whole-kilometre odometer display, manual corrections and a compact home-screen widget.
- Editable vehicle details, locations, odometer readings and private detour distance.
- Monthly Excel export and automatic updates to a chosen writable Android document folder.
- Automatic private-folder JSON backups and non-destructive restore.
- Light and dark themes.
- Notifications for new official releases on GitHub.

## Install

1. Download the signed APK from the [latest release](https://github.com/twanjaarsveld/Ritlog/releases/latest).
2. Open it on an Android 8.0+ phone. Allow installation from the selected source if Android asks.
3. Pair your car via Android Bluetooth, open Ritlog, choose the correct device and enter your actual odometer reading.
4. Grant Bluetooth, notifications and precise location permissions (including all-the-time location access for automatic background recording).
5. If your device restricts background apps, allow Ritlog to run in the background.

To update an existing official installation, install the new APK over it. Do not uninstall the app first: uninstalling deletes locally stored trips.

## Data and privacy

Trips and settings live on your phone. The app does not upload trip data to GitHub. It requests the public GitHub release metadata to check for updates. Addresses can be resolved using the Android geocoder, and Excel exports can be saved to a document provider you choose. Google Drive availability in Android's document picker varies by device/provider; direct Google OAuth authorization requires separate app registration. No Google account is required for basic trip recording.

GPS-based odometer readings are estimates; check them against the vehicle's actual odometer. If Android stops background recording, data may be incomplete. The app is not a certified tax mileage-registration system. Verify your records and retain backups.

## Back up and restore

Link your own private folder from the Excel menu. Ritlog automatically writes `ritlog-backup.json` there after a completed or changed trip, odometer correction or settings change, and retains the previous valid copy as `ritlog-backup-vorig.json`. Check the backup status under Settings; use **Nu back-up maken** to trigger a check immediately. Android's storage provider controls its actual cloud synchronization. The JSON contains private trip and vehicle data: never put it in a public folder or GitHub issue.

On a new phone use **Settings → Back-up herstellen** and select the JSON file, confirm the preview, then pair your car and link your private folder again. Missing trips are added by ID; local edits are retained, and incompatible vehicle data is rejected. A fresh installation also restores vehicle details, odometer and theme. Account credentials, Bluetooth pairing and storage permissions are intentionally not restored. A different existing backup in a linked folder is not overwritten before restore. Existing different Excel files are preserved.

## Building from source

Open the project in Android Studio (Android SDK 35, build tools 35.0.0, JDK 17+ and Android Gradle Plugin 8.7.3), allow Gradle sync and choose **Build APK(s)**. You can also use an installed compatible Gradle version (8.9) to run `gradle assembleDebug`. Debug builds have an independent signing certificate and cannot overwrite the official app.

The official release signing key and passwords are never included in the repository. A maintainer can configure a private, ignored `keystore.properties` file with their own `storeFile`, `storePassword`, `keyAlias` and `keyPassword` for official release builds, or sign an unsigned release APK locally. Never commit this file or a private signing key. Official updates must use the existing signing identity.

## Release process

- Increment both `versionName` and `versionCode` in the app Gradle configuration.
- Build and verify the release APK with the official private signing identity.
- Create a stable GitHub Release with a tag such as `v2.0.0`.
- Attach the APK with the exact name `Ritlog-2.0.0.apk` (matching the tag), then publish the release.
- The app checks the public latest-release endpoint periodically (typically every six hours, subject to Android scheduling) and on demand in Settings. It opens the official release page; installations remain user-controlled.

## Support

Report issues and feature requests through GitHub Issues. Do not include your private trip log, location history, credentials or other sensitive information in a public issue.

The public source release starts at version 2.0.0.
