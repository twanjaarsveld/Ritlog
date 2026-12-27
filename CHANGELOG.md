# Changelog

## 2.0.1 — Backup and restore

- Automatic checksummed JSON backup in the existing private Excel folder.
- Keep the previous valid copy and retry interrupted/offline sync.
- Restore missing trips without overwriting local edits; restore vehicle, odometer and theme on a fresh install.
- Protect a backup made by another installation from accidental overwrite.
- Reuse identical Excel exports after restoring; preserve differing files.

## 2.0.0 — First public release

- First GitHub-ready release, building on Ritlog 1.4.2.
- Built-in GitHub Releases update checking, with matching stable APK validation.
- Sanitised Excel template; no internal printer or author metadata.
- Public source without official signing keys, credentials or private Drive identifiers.
- Bluetooth-based trip logging, odometer corrections, resume, widget, monthly Excel export and light/dark themes retained.
- Official APK uses the same package and signing certificate as the previous releases, with an increased version code.

