# MELOFY Installation Wizard (Windows)

A clean, minimalist PC wizard that installs MELOFY onto an Android phone
connected by USB. The user never touches the Android SDK: the wizard bundles
`adb.exe` (with its DLLs) and the release-signed MELOFY APK, detects the phone,
streams the install live, and can launch the app when finished.

## User flow

1. **Welcome** — what will happen, MELOFY version bundled in this wizard.
2. **Connect your phone** — plug in USB, enable USB debugging; the wizard
   auto-detects the device (model + Android version) and polls until it is
   authorized. No cable? It can save the bundled APK to the Desktop for a
   manual install instead.
3. **Install** — one tap runs `adb install -r` (keeps existing app data) with
   a live log. Signature/storage/downgrade failures are translated into plain
   actions, including "uninstall the old signing key and retry".
4. **Done** — launch MELOFY straight from the wizard.

## Build

    powershell -ExecutionPolicy Bypass -File installer\build_wizard.ps1 `
        -ApkPath app\build\outputs\apk\debug\app-debug.apk `
        -Version 2.0.16

Needs Python 3.11+ with PyInstaller and CustomTkinter, and an Android SDK
`platform-tools` folder for `adb.exe` (`-AdbDir`, defaults to
`%ANDROID_HOME%\platform-tools`). Output: `dist\MELOFY-Setup-<version>.exe`
(single file, windowed). Smoke-check any build (source or frozen) with
`MELOFY-Setup.exe --check` — it prints the bundled APK/ADB paths it resolved
and exits.

## Releases

`melofy-release.yml` has a `wizard` job (windows-latest) that rebuilds the
wizard on every push to `main` from that push's APK and attaches
`MELOFY-Setup-<version>.exe` to the same GitHub Release, so the wizard version
always matches the APK version and signer. The APK a wizard bundles is the
CI-built, stable-key-signed release APK — never a local-only build.
