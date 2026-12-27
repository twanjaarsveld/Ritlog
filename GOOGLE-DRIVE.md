# Monthly Excel exports

Ritlog always saves finished trips on your device before attempting export.

Open the month's Excel menu to save the workbook to a document provider or to link a writable folder via the Android document picker. Select your own private folder. Ritlog can create/update each month's Excel file in this folder. If the Google Drive provider on your phone does not support writable folders through the Android picker, use a local folder or save individual files.

Direct Drive API authorisation uses Google's Android Identity Services and requires the developer to register the app's package and signing certificate with Google. The direct Google account-link UI is not exposed for new users in this release. Existing configured connections are preserved. No OAuth secrets or personal accounts are included with the app.

Always keep a private backup, and verify any sync confirmation before relying on cloud storage.

The same chosen folder also holds the automatic Ritlog JSON backup and previous valid copy (see README). Backups contain private data, not account credentials or authentication tokens. Do not select a public folder.
