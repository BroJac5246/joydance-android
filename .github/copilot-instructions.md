# Copilot instructions

## Start here

- Always read the repository-root `PROGRESS.md` before inspecting or changing any other project files. It is the quick record of current implementation status and next work.
- Keep `PROGRESS.md` current when a task materially changes project status, validated behavior, or next steps.

## Project map

### Android app

- `android/app/src/main/java/com/brojac5246/joydance/MainActivity.kt` — Compose UI, controller diagnostics, console IP field, HID/local-network permission flows, pairing controls, and Software Credits screen.
- `android/app/src/main/java/com/brojac5246/joydance/AndroidHidAccess.kt` — Android raw-HID permission check, multi-Joy-Con enumeration and lifecycle, report subscriptions, and sensor-report setup.
- `android/app/src/main/java/com/brojac5246/joydance/JoyConReportParser.kt` — Decodes Joy-Con report `0x30` into three acceleration/gyroscope samples and applies left/right acceleration-axis conventions.
- `android/app/src/main/java/com/brojac5246/joydance/FastPairingClient.kt` — Per-controller Fast-mode WebSocket connection, Just Dance v2 handshake, game scoring enable/disable handling, and scoring-data transmission.
- `android/app/src/main/java/com/brojac5246/joydance/ScoringDataBuffer.kt` — Buffers accelerometer samples and emits batches with per-session sample timestamps.
- `android/app/src/main/AndroidManifest.xml` — Declared Android permissions and launcher activity.
- `android/app/src/main/java/com/brojac5246/joydance/ui/theme/` — Compose color, typography, and theme definitions.
- `android/app/src/main/res/` — App icons, labels, themes, and backup/data-extraction resources.
- `android/app/src/test/java/com/brojac5246/joydance/` — Unit tests for pairing address validation, Joy-Con report decoding, and scoring batching.
- `android/app/src/androidTest/java/com/brojac5246/joydance/` — Instrumented Android tests.
- `android/app/build.gradle.kts` — App SDK levels, compile options, and app dependencies.
- `android/gradle/libs.versions.toml` — Android Gradle Plugin, Kotlin, AndroidX, Compose, and library versions.
- `android/gradle/wrapper/gradle-wrapper.properties` — Gradle wrapper version used by the Android project.
- `android/settings.gradle.kts`, `android/build.gradle.kts`, and `android/gradle.properties` — Gradle project setup and shared build configuration.

### Python reference implementation

- `dance.py` — Original Python app entry point, web server, controller discovery, and pairing configuration.
- `joydance/__init__.py` — Reference Just Dance session, protocol handshake, input commands, and scoring-message flow.
- `joydance/constants.py` — Reference protocol, scoring, and controller mapping constants.
- `pycon/joycon.py` — Reference Joy-Con HID report setup, sensor decoding, and calibration.
- `pycon/event.py`, `pycon/wrappers.py`, and `pycon/constants.py` — Python controller event adapters, convenience accessors, and device constants.
- `static/index.html`, `static/js/app.js`, and `static/css/` — Browser UI for the Python reference app. `static/js/htm.module.js`, `static/js/mitt.umd.js`, and `static/js/preact.module.js` are vendored frontend libraries.
- `requirements.txt` — Python reference app dependencies.

### Project documentation

- `README.md` — User-facing overview, setup, and current Android prototype instructions.
- `LICENSE.md` — Repository MIT license and copyright notice.

When implementing Android behavior, use the Python files as protocol references, but keep the Android implementation native Kotlin and preserve separate state for every Joy-Con.
