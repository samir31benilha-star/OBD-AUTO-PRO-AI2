# OBD Auto Pro AI 2

Native Android OBD-II diagnostic application built with Kotlin and Jetpack Compose.

## Project source

The repaired source archive is stored in this repository as `OBD-Auto-Pro-AI-repaired-source.zip`. It includes the Android project, root-cause report, patch notes, and tests.

## Build locally

1. Extract `OBD-Auto-Pro-AI-repaired-source.zip`.
2. Open the folder containing `settings.gradle.kts` in Android Studio.
3. Ensure Android SDK 36 / extension level 1 and JDK 17 are installed.
4. Run:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK should be generated under `app/build/outputs/apk/debug/`.

## GitHub Actions

The workflow at `.github/workflows/import-and-build.yml` is configured to extract the source archive, generate a missing Gradle wrapper, run JVM unit tests, assemble the debug APK, and upload the APK as a workflow artifact. If no workflow run appears, enable Actions for this repository in GitHub and push a new commit or run the workflow manually.

## Important verification limits

A successful JVM test or Android build does not certify communication with a physical ELM327 adapter or a particular vehicle. Bluetooth Classic, BLE, Wi-Fi, DTC clearing, live sensor availability, and Chevrolet Sirius D42 behavior still require real hardware testing.

OEM/KWP2000 signals marked `DEFINITION REQUIRED` must remain disabled until their definitions are verified. The offline placeholder analyzer must not be represented as a connected Gemini AI service.
