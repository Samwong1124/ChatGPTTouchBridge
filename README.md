# ChatGPT Touch Bridge

Android prototype project for an accessibility-based touch bridge.

## Build

The Android APK is built with the GitHub Actions workflow in `.github/workflows/build-apk.yml`.

## Safety

The prototype requires explicit user permission and confirmation before supported UI actions. It does not automate payments, purchases, deletion, transfers, or message sending.


## Root and Shizuku status

The app includes a permission/status panel for Shizuku:
- Open the official Shizuku download page from the app.
- Start Shizuku yourself, then return to Touch Bridge.
- Tap **申請 Shizuku 權限** and approve only if you understand the requested access.
- The app reports whether the Shizuku backend runs as shell/ADB (UID 2000) or root (UID 0).

The app does not unlock the bootloader, root the device, install a root manager, or silently elevate privileges. Shizuku permission is optional and is not required for the basic accessibility demo. Root status is only reported when Shizuku is connected and permission has been granted.
