# AI Launcher

A native Android home-screen launcher built with Kotlin, Jetpack Compose and Material 3.

## Current stage: local AI integration

- Registers as an Android HOME launcher.
- Shows installed launchable apps and opens them.
- Includes app search and a configurable 3-, 4- or 5-column app grid.
- Material You dynamic colors on Android 12+.
- System, light and dark themes.
- Wallpaper selection, quick notes, favorite apps and app folders.
- Assistant chat with locally handled launcher commands.
- On-device AI assistant **Звезда** using LiteRT-LM and Qwen3 0.6B.
- Chat history is stored locally with DataStore.

## Local AI model

The AI model is **not bundled into the APK**. This keeps the application package smaller.

1. Install the APK.
2. Open the assistant **Звезда** and open its settings.
3. Download the Qwen3 0.6B model (about 614 MB), or import the original model file from device storage.
4. Wait for the model to initialize. The first initialization may take some time.

The model is stored in the app's private files directory. Once it is installed, text generation runs on the device and does not require an internet connection or a paid API.

The built-in download uses the official Hugging Face model host. Availability depends on the user's network; importing a previously downloaded model is an alternative.

The importer checks the expected file size and SHA-256 checksum before accepting the model. The expected model file is `Qwen3-0.6B.litertlm`.

### Device requirements and performance

- Android 8.0 (API 26) minimum for the launcher.
- Local inference uses the LiteRT-LM CPU backend.
- The model requires substantial free storage and memory. Performance and compatibility depend on the Android device.
- The current model is a compact 0.6B-parameter model; response quality and speed are not equivalent to large cloud assistants.

## Build

Open the project in Android Studio and run the `app` configuration, or trigger the **Android APK** workflow in GitHub Actions.

## Development status

A successful GitHub Actions build confirms that the APK compiles. It does **not** by itself confirm that the model initializes or generates answers on every device. Real-device testing is still required for model import, startup, offline generation and launcher behavior.
