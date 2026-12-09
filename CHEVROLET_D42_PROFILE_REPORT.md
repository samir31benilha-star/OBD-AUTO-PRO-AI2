# Chevrolet ECU Sirius D42 (EN) Profile Report

## 1. Profile Identity & Target Vehicles
- **Profile ID:** `CHEVROLET_SIRIUS_D42_EN`
- **Display Name:** `Chevrolet ECU Sirius D42 (EN)`
- **Manufacturer:** `Chevrolet / GM Daewoo`
- **Supported Protocols:** `ISO 14230-4 KWP2000` (primary), `ISO 9141-2` (legacy EOBD fallback)
- **Target Vehicle Groups:**
  - Chevrolet Lacetti
  - Chevrolet Aveo
  - Chevrolet Rezzo
  - Chevrolet Tacuma
  - Chevrolet Spark
  - Daewoo Nexia *(only when Sirius D42 ECU is confirmed)*
  - Daewoo Matiz *(only when Sirius D42 ECU is confirmed)*

---

## 2. Multi-Factor Selection & Anti-False-Positive Policy
Implemented in `ChevroletSiriusD42Profile.evaluateMatch(...)` and `AutoOEMProfileSelector.selectProfile(...)`:
- **Never** auto-selects `CHEVROLET_SIRIUS_D42_EN` solely from the `"Chevrolet"` brand name or a `"KL1"` / GM Daewoo WMI prefix.
- **Confirmed Auto-Selection:** Requires positive ECU identification (`SIRIUS D42` / `SIEMENS` / `CONTINENTAL` / documented Sirius D42 HW/SW/Calibration prefixes such as `96417`, `96802`, `96940`, `S110140`, `5WY1`, `1BSP`, `1BSN`, `1BHL`, `3BSN`) paired with compatible KWP/vehicle evidence.
- **Uncertain Match Handling:** When a candidate model (`Lacetti`, `Aveo`, `Rezzo`, `Tacuma`, `Spark`, `Nexia`, `Matiz`) or `KL1` VIN is detected on KWP2000 without confirmed ECU HW/SW IDs, `AutoOEMProfileSelector` retains the safe fallback profile, sets `requiresManualConfirmation = true` and `confirmationCandidateProfileId = "CHEVROLET_SIRIUS_D42_EN"`, and displays a confirmation prompt on the Dashboard (`Confirm Chevrolet ECU Sirius D42 (EN)` / `Select Manually`).
- **Manual Selection:** Users can select `Chevrolet ECU Sirius D42 (EN)` directly at any time from the OEM Profile Picker.

---

## 3. Enhanced Signal Registry (56 Signals Across 6 Categories)
`ChevroletSiriusD42Profile.ALL_ENHANCED_SIGNALS` registers **56 signals** across 6 categories:
- **ENGINE:** 18 signals (6 verified SAE J1979 Mode 01 + 12 `DEFINITION REQUIRED`)
- **AIR:** 10 signals (4 verified SAE J1979 Mode 01 + 6 `DEFINITION REQUIRED`)
- **FUEL:** 10 signals (4 verified SAE J1979 Mode 01 + 6 `DEFINITION REQUIRED`)
- **CHASSIS:** 6 signals (1 verified SAE J1979 Mode 01 + 5 `DEFINITION REQUIRED`)
- **TRANSMISSION:** 6 signals (all 6 `DEFINITION REQUIRED`)
- **THERMAL:** 6 signals (all 6 `DEFINITION REQUIRED`)

### Verified Live Signals (15 Bitmap-Gated SAE J1979 / EOBD Signals)
Only queried when confirmed present in the ECU's Mode `0100`/`0120`/`0140` support bitmaps:
- `0104` Calculated Engine Load (`%`)
- `0105` Engine Coolant Temperature (`°C`)
- `0106` Short Term Fuel Trim Bank 1 (`%`)
- `0107` Long Term Fuel Trim Bank 1 (`%`)
- `010B` Intake Manifold Absolute Pressure (`kPa`)
- `010C` Engine RPM (`RPM`)
- `010D` Vehicle Speed Sensor (`km/h`)
- `010E` Timing Advance (`°`)
- `010F` Intake Air Temperature (`°C`)
- `0111` Throttle Position (`%`)
- `011F` Engine Run Time Since Start (`s`)
- `012E` Commanded Evaporative Purge (`%`)
- `012F` Fuel Tank Level Input (`%`)
- `0133` Barometric Pressure (`kPa`)
- `0142` Control Module / Battery Voltage (`V`)

### Unverified OEM Signals (`DEFINITION REQUIRED` — Never Transmitted)
41 OEM-specific KWP2000 / TCM / ABS signals—including **Injector Pulse Width Bank 1**, **Idle Air Control Stepper Position**, **Knock Control Ignition Retard**, **Cooling Fan High/Low Status**, **A/C Request / Clutch Relay / Pressure**, **Coolant/MAP/TPS/IAT Sensor Voltages**, **D42 Raw O2 B1S1/B1S2**, **ABS Wheel Speeds**, and **AT Torque Converter / Selected Gear / ATF Temp**—do **not** have verified Sirius D42 KWP2000 local PID numbers, byte offsets, or scaling formulas in public documentation.
- Every unverified field (`serviceIdentifier`, `pidOrDid`, `responseFormat`, `conversionFormula`) is explicitly marked **`DEFINITION REQUIRED`** (`isDefinitionVerified = false`).
- `SmartPIDDiscoveryEngine.discoverLayerBOemSensors`, `ObdPidDecoder`, and `ObdPollingService` **never** transmit speculative commands or invent hex PIDs/formulas for these signals.

---

## 4. Supported Read-Only Diagnostic Capabilities
All Sirius D42 diagnostics implemented are **strictly read-only** (no flash writing, EEPROM edits, immobilizer access, ECU programming, or emissions disabling):
1. **ECU Identification:** Standard Mode `09` (`0902` VIN, `0904` Calibration ID, `090A` ECU Name) + read-only KWP2000 Service `0x1A` (`1A80`, `1A90`, `1A9A`) populating Hardware Number, Software Number, Calibration ID, VIN, and ECU Name.
2. **Live Data:** Bitmap-verified SAE J1979 Mode `01` signals; unverified OEM PIDs display `DEFINITION REQUIRED`.
3. **DTC Reading:** Standard OBD Modes `03` (Stored), `07` (Pending), `0A` (Permanent) + read-only KWP2000 Service `0x18` (`18 00 FF 00` -> `0x58` response) enriched with `ChevroletSiriusD42Profile.OEM_DTC_DEFINITIONS`.
4. **Freeze Frame & Readiness:** Standard Mode `02` (`FreezeFrameDecoder`), Mode `0101` MIL/Readiness (`ReadinessDecoder`), and Mode `06` (`Mode06Decoder`) where supported by the ECU.

---

## 5. Adapter Compatibility & Real-Vehicle Verification Caveat
- **K-Line / KWP2000 Adapter Limitations:** Sirius D42 ECUs communicate over **ISO 14230-4 KWP2000 (K-Line pin 7)**. Low-cost ELM327 clones (e.g., some v2.1 clones) frequently lack stable KWP2000 fast/5-baud initialization (`BUS INIT`) or multi-module K-Line addressing (`0x11` ECM / `0x18` TCM / ABS). Genuine STN/ELM327 v1.3–v1.5 or OBDLink adapters are strongly recommended.
- **No Live Vehicle Test Performed:** All parser, ISO-TP, discovery, KWP2000 `0x1A`/`0x18`, and Sirius D42 profile checks were validated in **local JVM unit tests only** using scripted responses—**no physical Chevrolet Sirius D42 vehicle ECU was tested**.
