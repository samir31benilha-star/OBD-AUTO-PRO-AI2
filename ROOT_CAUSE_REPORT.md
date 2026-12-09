# Root Cause Audit Report — OBD Auto Pro AI

## Scope
Source-code audit of the ELM327 transport layer, `Elm327Parser`, `Elm327Engine`, `IsoTpAssembler`, `ObdPidDecoder`, `SmartPIDDiscoveryEngine`, `ObdPollingService`, `UniversalVehicleIdentificationEngine`, `AutoOEMProfileSelector`, and `OEMFullSystemScanner`.

---

## Identified Root Causes & Repairs

### 1. Transport Timeouts Silently Returned Partial Buffers as Valid Responses
- **Affected Files:**
  - `app/src/main/java/com/obdautopro/ai/data/bluetooth/BluetoothClassicConnection.kt`
  - `app/src/main/java/com/obdautopro/ai/data/bluetooth/BluetoothLeConnection.kt`
  - `app/src/main/java/com/obdautopro/ai/data/wifi/WifiConnection.kt`
- **Affected Function:** `readResponse(timeoutMs: Long)`
- **Incorrect Behavior:** When `timeoutMs` elapsed without receiving the ELM327 `'>'` prompt, if any partial bytes or echoed command characters were present in the receive buffer, `readResponse` returned `Result.success(partialBuffer)` instead of a timeout failure. Subsequent parsing misclassified partial command echoes or empty tails as `Empty` or `NO_RESPONSE`, or collapsed them into `UNSUPPORTED_BY_ECU`.
- **Correct Behavior:** When the deadline expires without detecting the ELM327 `'>'` prompt, `readResponse` now always returns `Result.failure(SocketTimeoutException(...))` containing diagnostic details, and `Elm327Engine.executeCommandParsed()` maps transport timeouts deterministically to `ElmResponseParseResult.Timeout` -> `SensorAvailability.TIMEOUT`.

---

### 2. Incomplete `NO DATA`, Timeout, Guillemet (`«»`), and Command Echo Parsing
- **Affected File:** `app/src/main/java/com/obdautopro/ai/data/obd/Elm327Parser.kt`
- **Affected Functions:** `parseResponse`, `stripCommandEcho`, `parseTimeout`
- **Incorrect Behavior:**
  1. `ElmResponseParseResult` had no dedicated `Timeout` variant; timeout responses or `TIMEOUT` / `TIMED OUT` adapter strings were conflated with errors or empty payloads.
  2. Guillemets (`«`, `»`), null bytes (`\u0000`), and command echoes formatted with internal spaces (e.g., `"01 0C"` vs `"010C"`) or trailing echoes on separate lines were not consistently stripped before hex/frame parsing.
  3. Flow-control frames (`30 00 00` / `7E0 30 00 00`) could leak into payload lines if echoed back on the bus.
- **Correct Behavior:**
  - Added `ElmResponseParseResult.Timeout(timeoutMs, partialResponse)` and `parseTimeout(...)`.
  - Strips `\u0000`, `«`, `»`, prompt `'>'`, spaced/unspaced command echoes, `SEARCHING...`, and `BUS INIT: ...OK` banners while preserving genuine `AT+` diagnostics.
  - Added `isFlowControlLine()` and `groupLinesByEcu()` for clean multi-ECU separation and ISO-TP flow-control filtering.

---

### 3. ISO-TP Consecutive Frame Modulo-16 Wrap Re-Ordering Bug
- **Affected File:** `app/src/main/java/com/obdautopro/ai/data/obd/IsoTpAssembler.kt`
- **Affected Function:** `assembleCanIsoTpFrames(ecu: String, frames: List<List<Int>>)`
- **Incorrect Behavior:** Consecutive Frames (CF, `0x20..0x2F`) were collected and then sorted by `(frame[0] and 0x0F)`. For any ISO-TP multi-frame payload exceeding 15 consecutive frames (>111 bytes, e.g., long Calibration IDs `09 04` or ECU Names `09 0A`), the 16th CF wraps sequence nibble back to `0x20`, `0x21`, etc. Sorting by `frame[0] and 0x0F` moved tail frames to the front of the payload, corrupting the assembled byte stream.
- **Correct Behavior:** Removed `.sortedBy { it[0] and 0x0F }`. Consecutive frames are now validated sequentially in stream order by tracking `expectedSeq = (expectedSeq + 1) and 0x0F` and verifying `totalLen == finalData.size`.

---

### 4. ISO-TP Flow Control Filtering, `ATH1` Indexed Multiline, and Single-Frame Length Validation
- **Affected File:** `app/src/main/java/com/obdautopro/ai/data/obd/IsoTpAssembler.kt`
- **Affected Functions:** `assemble`, `assembleCanIsoTpFrames`
- **Incorrect Behavior:**
  1. ISO-TP Flow Control frames (`0x3N`, e.g., `7E0 30 00 00` or `7E8 30 00 0A`) were treated as malformed payloads or corrupted multi-frame assembly.
  2. Single-frame (`0x0N`) responses did not fail `isComplete` cleanly when actual payload bytes were fewer than declared PCI length `N` (e.g., `7E8 04 41 05 7B`).
  3. `ATH1` header-prefixed indexed multiline lines (`7E8 0: ...`, `7E8 1: ...`) were not matched by `INDEXED_LINE_REGEX`.
- **Correct Behavior:**
  - Flow-control (`0x3N`) frames are tagged `isFlowControl = true` and excluded from `FF + CF` payload assembly.
  - Single Frames strictly verify `len in 1..7 && firstFrame.size - 1 >= len`; truncated SF or incomplete MF frames return `isComplete = false`.
  - Updated `INDEXED_LINE_REGEX` and `HEX_HEADER_LENGTH_REGEX` to parse optional 11-bit/29-bit CAN ECU IDs before indexed multiline payloads.

---

### 5. Incomplete Frame Decoding, Multi-ECU Overwrite, and Nibble-Unaligned Negative Check
- **Affected File:** `app/src/main/java/com/obdautopro/ai/data/obd/ObdPidDecoder.kt`
- **Affected Functions:** `decode`, `decodePerEcu`, `decodeHexLines`, `decodeOemUdsSensor`
- **Incorrect Behavior:**
  1. `decodeHexLines` did not check `frame.isComplete`, allowing truncated CAN/ISO-TP frames to produce partial numeric readings instead of `INVALID_RESPONSE`.
  2. Multi-ECU replies (e.g., `7E8` Engine + `7E9` Transmission) returned only the first ECU's value and discarded the secondary ECU value instead of retaining per-ECU separation.
  3. UDS/OBD negative response detection used `norm.contains("7F01")` / `norm.contains("7F22")` on stripped hex strings, which can false-trigger across adjacent byte boundaries (nibble-unaligned match, e.g., `...7 F0 1...`).
  4. Unverified OEM sensor definitions were not gated at decoder level (`DEFINITION_REQUIRED`).
- **Correct Behavior:**
  - Rejects `!frame.isComplete` frames as `SensorAvailability.INVALID_RESPONSE`.
  - Records every responding ECU's decoded value in `SensorReading.ecuResponses: Map<String, Double>` and provides `ObdPidDecoder.decodePerEcu(...)`.
  - Uses byte-aligned `findSubsequence(bytes, listOf(0x7F, 0x01))` and `findSubsequence(bytes, listOf(0x7F, 0x22))`.
  - Returns `SensorAvailability.DEFINITION_REQUIRED` immediately for any definition with `isDefinitionVerified == false`.

---

### 6. `NO DATA` and Timeout Misclassified Upper PIDs as `UNSUPPORTED_BY_ECU`
- **Affected Files:**
  - `app/src/main/java/com/obdautopro/ai/data/obd/SmartPIDDiscoveryEngine.kt`
  - `app/src/main/java/com/obdautopro/ai/data/obd/ObdPollingService.kt`
- **Affected Functions:**
  - `SmartPIDDiscoveryEngine.discoverLayerAStandardPids`
  - `SmartPIDDiscoveryEngine.discoverLayerBOemSensors`
  - `ObdPollingService.startPolling`
- **Incorrect Behavior:**
  1. When an intermediate support bitmap (e.g., `0120`) returned `NO DATA` or timed out, `discoverLayerAStandardPids` exited the bitmap loop and marked every PID outside `maskResult.supportedCodes` (including all upper PIDs `0121..01A4`) as `SensorAvailability.UNSUPPORTED_BY_ECU`.
  2. In `ObdPollingService.startPolling`, `NOT_YET_TESTED` / `NO_RESPONSE` / `TIMEOUT` / `UNKNOWN_SUPPORT_PENDING_VERIFICATION` entries were overwritten with `UNSUPPORTED_BY_ECU` when polling failed or skipped them.
  3. Speculative OEM PIDs without verified definitions could be transmitted on the bus.
- **Correct Behavior:**
  - Tracks `unverifiedRangeStartPid` when any bitmap query returns `NO DATA`, `TIMEOUT`, or `ADAPTER_ERROR`, marking unverified upper PIDs as `UNKNOWN_SUPPORT_PENDING_VERIFICATION` or `TIMEOUT` (never `UNSUPPORTED_BY_ECU`).
  - Added `verifySinglePidSupport()` for targeted non-destructive single-PID probing (`NO DATA` -> `NO_RESPONSE`).
  - `discoverLayerBOemSensors` partitions `!def.isDefinitionVerified` into `SensorAvailability.DEFINITION_REQUIRED` *before* sending any ECU command.
  - `ObdPollingService.startPolling` preserves `UNKNOWN_SUPPORT_PENDING_VERIFICATION`, `TIMEOUT`, `NO_RESPONSE`, `DEFINITION_REQUIRED`, `INVALID_RESPONSE`, and `ADAPTER_ERROR` states cleanly.

---

### 7. Nibble-Unaligned Mode 09 Bitmask & Fuel Type Decoding; Missing KWP2000 `0x1A` ID
- **Affected File:** `app/src/main/java/com/obdautopro/ai/data/obd/UniversalVehicleIdentificationEngine.kt`
- **Affected Functions:** `identifyVehicle`, `decodeMode09Bitmask`, `parseFuelType`
- **Incorrect Behavior:** Mode `0900` bitmap and Mode `0151` fuel-type decoders used `String.indexOf("4900")` / `String.indexOf("4151")` on concatenated hex strings without ISO-TP frame assembly or byte alignment, failing on headered/multiline responses. KWP2000 vehicles without Mode 09 support could not retrieve ECU HW/SW/Calibration IDs via read-only service `0x1A`.
- **Correct Behavior:** Uses `IsoTpAssembler.assemble()` + byte-aligned `findSubsequence()` and adds read-only KWP2000 `0x1A` (`1A80`, `1A90`, `1A9A`) fallback to populate `hardwareNumber`, `softwareNumber`, `calibrationIds`, `ecuName`, and `vin`.

---

### 8. OEM Profile Matching Needed Multi-Factor Verification for Chevrolet Sirius D42
- **Affected Files:**
  - `app/src/main/java/com/obdautopro/ai/data/obd/ManufacturerProfileDatabase.kt`
  - `app/src/main/java/com/obdautopro/ai/data/obd/AutoOEMProfileSelector.kt`
- **Affected Functions:** `findByManufacturerName`, `selectProfile`
- **Incorrect Behavior:** Generic manufacturer name matching alone could confuse standard GM CAN Chevrolet vehicles with legacy GM Daewoo KWP2000 Sirius D42 ECUs, and no dedicated `CHEVROLET_SIRIUS_D42_EN` profile existed.
- **Correct Behavior:** Implemented `ChevroletSiriusD42Profile` (`CHEVROLET_SIRIUS_D42_EN`) with strict multi-factor matching requiring ECU ID / HW / SW / Calibration confirmation alongside vehicle model/VIN/protocol, prompting the user for confirmation when uncertain, and never auto-selecting `CHEVROLET_SIRIUS_D42_EN` from Chevrolet brand or `KL1` WMI alone.


## Follow-up repair — empty PID bitmap incorrectly enabled all polling
- **Affected File:** `app/src/main/java/com/obdautopro/ai/data/obd/ObdPollingService.kt`
- **Affected Functions:** `scanAllSupportedOnce`, `startPolling`
- **Incorrect Behavior:** An empty `supportedPidHints` / `supportedCodes` set was treated as a wildcard (`empty || contains`). If the ECU's Mode 01 bitmap probe failed or returned no confirmed PIDs, the app could query the entire PID registry continuously.
- **Corrected Behavior:** Polling and one-shot sweeps now include only PIDs explicitly present in the ECU's supported set. An empty set schedules no standard PID requests.
- **Regression Test Added:** `empty or failed ECU bitmap never causes blind polling of every PID` in `FixClearDtcAndDiscoveryTest`. It has not been executed in this environment.
