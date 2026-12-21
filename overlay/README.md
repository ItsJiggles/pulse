# Pulse Overlay Injector

Inject a standalone, draggable **Pulse** haptic & Xbox Series S|X USB-C controller overlay into another Android APK (works cleanly on Flutter and native apps alike).

## What it injects
- `PulseOverlay` (`classesN.dex`, zero external dependencies):
  - Draggable glowing **P** floating button
  - Compact dark control bar with **START/STOP**, **Phone / Xbox / Both** target chips
  - All 10 built-in Pulse patterns, **Intensity** (5%–100%), and **Speed** (0.5x–2.5x) sliders
  - Direct USB-C **Xbox Series S|X GIP** 4-motor rumble driver + **Grant USB** / **Test** buttons
- Adds `android.permission.VIBRATE` and optional `android.hardware.usb.host` to `AndroidManifest.xml`
- Hooks the launcher `Activity`'s `onCreate` and `onDestroy`

## Requirements
- `apktool`, `python3`, `javac`, `keytool`
- Android SDK (`build-tools` with `d8`, `zipalign`, `apksigner`, plus `platforms/android-*/android.jar`)
- `ANDROID_HOME` set (defaults to `~/Android/Sdk`)

## Usage
```bash
./overlay/inject.sh path/to/app.apk path/to/app_pulse.apk
adb install -r path/to/app_pulse.apk
```

You can optionally pass a third argument for a specific activity smali path (relative to `smali*/`):
```bash
./overlay/inject.sh app.apk app_pulse.apk com/example/MainActivity.smali
```

> **Note:** Do not commit third-party APKs to git (`*.apk` is gitignored). Only use this script on APKs you own or have permission to modify.
