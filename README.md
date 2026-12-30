# Mikasa Android

Native Kotlin + Jetpack Compose rewrite of the Mikasa AI voice and chat assistant.

## Key Features
- **Chat Screen**: Multi-turn chat with quick prompts, Talk / Code / Navigate modes, multimodal image attachments (Photo Picker & Camera via `FileProvider`), and live status header.
- **Live Voice Call**: Continuous Android `SpeechRecognizer` + `TextToSpeech` (with cloud TTS fallback) call loop featuring an animated waveform, mute toggle, and English/Hindi voice commands.
- **Interactive Settings**:
  - Quick provider presets (**xAI Grok**, **OpenAI**, **OpenRouter**, **Groq**, **Gemini**) plus manual typing and selection for **Model ID**, **Fallback Model**, **Base URL**, and **API Key** (encrypted at rest using Android Keystore AES-GCM).
  - Configurable timeouts, retries, connection test button, cloud/device TTS voices, speech rate, and Skydive agent probing.
  - Sanitized diagnostics log with copy, clear, and two-tap reset controls.
- **Accessibility Service (`MikasaAccessibilityService`)**:
  - Live connection status indicator, prominent in-app disclosure dialog, and direct launcher for Android Accessibility Settings.
  - Android 13+ **Restricted Fix** shortcut to App Info so users can tap *Allow restricted settings* smoothly.
  - Safe screen-control mapping and inspection with `Map` / `Select` toolbar controls and voice navigation commands.

## Build Release APK
This repository includes a GitHub Actions workflow (`.github/workflows/build.yml`) that builds, verifies, and uploads `app-release.apk` (R8-minified, resource-shrunk) on every push to `main`/`master` or manual dispatch.

Optional GitHub Secrets for production signing:
- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

If those secrets are omitted, the workflow safely falls back to `debug.keystore` so the release APK remains installable for testing.

## Local Build
```bash
gradle assembleDebug
gradle assembleRelease
```
Output APK: `app/build/outputs/apk/release/app-release.apk`
