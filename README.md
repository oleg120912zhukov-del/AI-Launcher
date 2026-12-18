# AI Launcher

A native Android home-screen launcher built with Kotlin, Jetpack Compose and Material 3.

## Current stage: 0.2.0-dev

- Registers as an Android HOME launcher.
- Shows installed launchable apps and opens them.
- Includes app search.
- Material You dynamic colors on Android 12+.
- Star-themed assistant screen with deterministic local commands (no LLM connected yet).
- Launcher theme selection: system, light and dark (currently session-only).

## Build

Open the project in Android Studio and run the `app` configuration, or trigger the **Android APK** workflow in GitHub Actions.

Minimum Android version: Android 8.0 (API 26).

## Roadmap

1. Stabilize launcher and app drawer.
2. Add settings, widgets and wallpaper customization.
3. Add local AI runtime and permission-aware assistant actions.
4. Add optional cloud model providers without mandatory paid services.
