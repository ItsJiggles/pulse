# Pulse

A native Android haptic massager app built with Kotlin, Jetpack Compose, and Material 3.

## Features

- **10 Built-in Patterns:** Steady, Pulse, Wave, Heartbeat, Climb, Tease, Tremor, Cascade, Thunder, and Wild (dynamically randomized).
- **Custom Pattern Recorder:** Tap-and-hold pad to compose, preview, save, and delete custom rhythms locally.
- **Live Controls:** Real-time intensity (5%–100%) and speed (0.5x–2.5x) sliders with instant waveform updates.
- **Background Playback:** Foreground service (`VibrationService`) with a discreet persistent notification and quick Stop action so patterns continue when the screen turns off.
- **Hardware Fallback:** Automatically detects `hasAmplitudeControl()` and uses PWM duty-cycle smoothing on basic motors without variable amplitude hardware.
- **Touch Guard Lock:** One-tap screen lock requiring a 1.2-second press-and-hold to unlock.
- **Auto-Stop Timer:** Off, 5m, 10m, 15m, or 30m countdown timer.
- **Keep Screen On:** Optional toggle while active.

## Build & Run

This machine does not currently have the Android SDK installed. To build and install the APK:

1. Open this folder in **Android Studio** (or install Android SDK `platforms;android-35` and `build-tools;35.0.0` and set `ANDROID_HOME`).
2. Sync Gradle (`minSdk 26`, `targetSdk 35`, Java 17).
3. Run on a physical Android device with a vibration motor (`adb install app/build/outputs/apk/debug/app-debug.apk`).

> **Note:** Android emulators do not have physical vibration hardware; the app detects this and shows a status banner without crashing.

## Overlay Injector

To inject the standalone draggable **Pulse** overlay (phone + Xbox Series S|X USB-C GIP 4-motor control) into another Android APK without modifying the original source code, see [overlay/README.md](overlay/README.md) and `overlay/inject.sh`.
