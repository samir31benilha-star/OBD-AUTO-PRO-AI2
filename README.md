# OBD Auto Pro AI (Phase 1)

Native Android automotive diagnostics and real-time ELM327 telemetry application built with Kotlin, Jetpack Compose, Material 3, MVVM, and Coroutines/StateFlow.

## Implemented Code Paths (hardware validation still required)

- **Multi-Transport Adapter Connection Manager (`ObdConnection`)**
  - **Bluetooth Classic (SPP):** RFCOMM serial connection (`00001101-0000-1000-8000-00805F9B34FB`) to paired ELM327 adapters.
  - **Bluetooth Low Energy (BLE):** GATT service discovery, configurable service/write/notify UUIDs (with auto-discovery for `FFF0`, `FFE0`, Nordic UART, and custom peripherals), MTU negotiation, and chunked I/O.
  - **Wi-Fi TCP Adapter:** Configurable IP/host (`192.168.0.10`) and port (`35000`) socket transport.
  - **Lifecycle & Reliability:** Connection timeouts, manual retry, optional auto-reconnect, and live connection/ELM327 logs.
- **ELM327 Communication Engine (`Elm327Engine`)**
  - Mutex-serialized command queue ensuring one active command at a time.
  - Exact initialization sequence: `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`, adapter identification (`ATI`), ECU handshake (`0100`), and protocol discovery (`ATDP`).
  - Strict separation between physical **Adapter Connection** and **Vehicle ECU Communication** across 7 distinct UI states.
- **OBD-II SAE J1979 Live Telemetry (`ObdPidDecoder` & `ObdPollingService`)**
  - Standard PIDs: `010C` RPM, `010D` Speed, `0105` Coolant Temp, `010F` Intake Air Temp, `0111` Throttle Position, `0104` Engine Load, `010B` MAP, and `0142` Control Module Voltage.
  - Configurable polling interval (`100ms`–`2000ms`), unsupported PID detection, timeout handling, and Metric/Imperial unit conversion.
- **Isolated Demo Mode**
  - Dedicated simulated telemetry generator clearly labeled **DEMO MODE** in the UI without mixing simulated readings into real adapter sessions.
- **Diagnostic code paths present in source:** DTC read/clear coordination, freeze-frame parsing, I/M readiness, Mode 06 parsing, ECU/module scan screens, and rule-assisted diagnostic summaries. Availability and results depend on ECU support; these paths have not been validated against a physical vehicle in this environment.
- **AI limitation:** the current `PlaceholderAiAnalysisRepository` is an offline rule-assisted analyzer, not a live Gemini connection.

## Requirements & Permissions

- **Minimum SDK:** Android 8.0 (API 26)
- **Target SDK:** Android 16 (API 36)
- **Runtime Permissions:**
  - Android 12+ (API 31+): `BLUETOOTH_SCAN` (`neverForLocation`) and `BLUETOOTH_CONNECT`.
  - Android 8.0–11 (API 26–30): `ACCESS_FINE_LOCATION` (required by Android for BLE scanning only).
  - Wi-Fi TCP: `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`.

## Build & Installation Instructions

**Build prerequisites:** JDK 17 or newer, Gradle 9.3.1, Android SDK Platform 36 (API 36.1 as configured), and Android build-tools installed. This archive does not contain the Gradle wrapper scripts/JAR; use a configured Gradle installation or add the official Gradle wrapper before building.

1. **Build Debug APK (with R8 shrinking & ABI filtering) and copy to project root:**
   ```bash
   gradle assembleDebug
   ```
   Running `assembleDebug` automatically invokes the `copyDebugApk` Gradle task, copying the APK to:
   ```
   ./OBDAutoProAI-debug.apk
   ```
   You can also invoke the copy task directly after a build:
   ```bash
   gradle copyDebugApk
   ```
   Both `debug` and `release` builds use R8 code/resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`) and `ndk.abiFilters` (`arm64-v8a`, `x86_64`) to keep the APK compact.

2. **Run Unit & Robolectric Tests:**
   ```bash
   gradle :app:testDebugUnitTest
   ```

3. **Install onto an Android device:**
   ```bash
   adb install -r OBDAutoProAI-debug.apk
   ```
   Or transfer `OBDAutoProAI-debug.apk` to your Android phone and open it to install.

## Connecting to a Vehicle Adapter

- **Bluetooth Classic:** Pair your ELM327 adapter in Android Bluetooth Settings, open **Connect Adapter → BT Classic**, grant Bluetooth permission, and select the adapter.
- **Bluetooth LE:** Turn on Bluetooth, open **Connect Adapter → BLE**, tap **Scan BLE**, and select your BLE dongle. Custom GATT UUIDs can be adjusted in **Settings**.
- **Wi-Fi:** Connect your phone to the adapter's Wi-Fi network, open **Connect Adapter → Wi-Fi**, verify the IP/Port (default `192.168.0.10:35000`), and tap **Connect via Wi-Fi TCP**.
- **No Hardware Handy?** Toggle **Demo Mode** from the Dashboard or Settings to preview the live gauges, sensor grid, and trip computer with simulated driving data.


## Repair follow-up
See [PATCH_NOTES.md](PATCH_NOTES.md) for the additional empty-bitmap polling fix, the debug keystore, and the exact verification limitations.
