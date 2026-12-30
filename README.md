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


## Screen reading and local files

Version 1.2 adds a **開始畫面讀取 / 停止畫面讀取** toggle. The first start opens Android's system screen-sharing consent prompt. While enabled, the foreground service performs on-device Chinese OCR and writes recognized text to:

`Android/data/com.samwong.touchbridge/files/TouchBridge/screen_text_log.txt`

The app also creates `learned_actions.json` in the same folder for future user-confirmed action notes. Press the same button again, or use the persistent notification's Stop action, to stop capture. Screen capture is never started silently.


## Local operation learning data

Touch Bridge creates its private app folder:
`Android/data/com.samwong.touchbridge/files/TouchBridge/`

- `training_examples.jsonl`: appends one record only after a user-confirmed accessibility click succeeds.
- `learned_actions.json`: a compact count/index grouped by app package and visible label.
- `screen_text_log.txt`: OCR text log.

These are transparent example memories, not neural-network weights. They do not train a general AI model or infer arbitrary workflows. They are intended as a safe first step toward supervised learning. The app still asks for confirmation before each click and does not automatically replay actions.
