# OBD Auto Pro AI — follow-up repair notes

## Changes in this package

1. **Prevented blind Mode 01 polling when ECU PID discovery is empty or failed.**
   - `ObdPollingService.startPolling()` now schedules only PIDs positively advertised by the ECU bitmap.
   - An empty bitmap is no longer interpreted as “every PID is supported”. This avoids sending dozens of unverified requests and presenting resulting timeouts as sensor availability.
   - `scanAllSupportedOnce()` now scans only explicitly supported PIDs and returns an empty result when no PID support has been confirmed.
2. **Added a regression test** for a failed/empty `0100` bitmap. It verifies that discovery sends only the bitmap probe and that background polling / an empty supported-PID sweep send no extra commands.
3. **Added the debug signing keystore** referenced by `app/build.gradle.kts` (`debug.keystore`, standard Android debug alias/password), which was absent from the supplied archive.

## Verification status

- The supplied archive contains an older prebuilt `OBDAutoProAI-debug.apk`. It was not rebuilt or relabelled as a repaired APK.
- The project cannot be built in this environment: Gradle is not installed, the archive does not include `gradlew` or `gradle-wrapper.jar`, and no Android SDK / API 36 platform is configured.
- The added regression test has been written but could not be executed here. The 62 passing tests listed in `TEST_RESULTS.md` are the archive's pre-existing test report, not a result for this follow-up patch.
- Real Bluetooth Classic / BLE / Wi-Fi adapter and vehicle tests remain required. No software-only test can certify every ELM327 clone or Chevrolet Sirius D42 ECU.

## Known non-real / incomplete capability

- `PlaceholderAiAnalysisRepository` is an offline rule-assisted analyzer, not a live Gemini/AI service. The UI should be treated accordingly.
- OEM Sirius D42 signals marked `DEFINITION REQUIRED` remain intentionally disabled until verified ECU definitions are available.
