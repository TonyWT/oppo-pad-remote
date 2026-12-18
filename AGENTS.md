# Contributor and agent guide

See [README.md](README.md) for user setup and [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for the code map, verification steps, and troubleshooting.

- Build and check with `./gradlew :app:testDebugUnitTest :app:assembleDebug`. Use JDK 17, Android SDK Platform 35, and Python 3.10+. The runtime and model are downloaded and hash-checked by `tools/prepare_voice.py`.
- App code is Java under `app/src/main/java/dev/codex/padremote/`. `RemoteProfile` holds the supported remote ID and scan codes; `RemoteService` handles gestures; `RemoteVoice` and `AtvvLink` own speech capture and input focus.
- In a chat, keep dictation and submission as independent actions. Text goes only to the editor selected at the start of a successful capture. Do not submit messages or prompts as an automated smoke test; use the bundled local test screen.
- Preserve exact local-app confirmation for system search, foreground media-session scoping, and one delivery path per physical confirm press. Changes to view IDs or Bluetooth routing need an on-device smoke test.
- Keep signing keys, APK build outputs, model binaries, device traces, recordings, chat content, and personal data outside Git. Record the device, build, and verification status in change summaries without exposing personal identifiers.
