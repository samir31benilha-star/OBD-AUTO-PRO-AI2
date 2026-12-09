package com.obdautopro.ai.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.obdautopro.ai.domain.models.AdapterType
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.BleAdapterConfig
import com.obdautopro.ai.domain.models.ManufacturerProfile
import com.obdautopro.ai.domain.models.TrustedAdapterRecord
import com.obdautopro.ai.domain.models.VehicleProfile
import com.obdautopro.ai.domain.models.WifiConfig
import com.obdautopro.ai.utils.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "obd_auto_pro_settings")

data class AppSettings(
    val wifiConfig: WifiConfig = WifiConfig(),
    val bleConfig: BleAdapterConfig = BleAdapterConfig(),
    val pollingIntervalMs: Long = 500L,
    val ecuTimeoutMs: Long = 2500L,
    val autoReconnect: Boolean = true,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val manufacturerProfile: ManufacturerProfile = ManufacturerProfile.GENERIC_OBD,
    val matchedOemProfileId: String? = null,
    val trustedAdapter: TrustedAdapterRecord? = null,
    val favoritePids: Set<String> = setOf("010C", "010D", "0105", "0142"),
    val dashboardPids: Set<String> = DEFAULT_DASHBOARD_PIDS,
    val compactLiveLayout: Boolean = false,
    val aiLanguage: AiLanguage = AiLanguage.ENGLISH,
    val vehicleProfile: VehicleProfile = VehicleProfile()
) {
    companion object {
        val DEFAULT_DASHBOARD_PIDS: Set<String> = linkedSetOf(
            "010C", "010D", "0105", "0111", "0104", "0142", "012F"
        )
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val WIFI_HOST = stringPreferencesKey("wifi_host")
        val WIFI_PORT = intPreferencesKey("wifi_port")
        val BLE_SERVICE_UUID = stringPreferencesKey("ble_service_uuid")
        val BLE_WRITE_UUID = stringPreferencesKey("ble_write_uuid")
        val BLE_NOTIFY_UUID = stringPreferencesKey("ble_notify_uuid")
        val BLE_AUTO_DISCOVER = booleanPreferencesKey("ble_auto_discover")
        val POLLING_INTERVAL_MS = longPreferencesKey("polling_interval_ms")
        val ECU_TIMEOUT_MS = longPreferencesKey("ecu_timeout_ms")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val MANUFACTURER_PROFILE = stringPreferencesKey("manufacturer_profile")
        val MATCHED_OEM_PROFILE_ID = stringPreferencesKey("matched_oem_profile_id")
        val TRUSTED_ADAPTER_ID = stringPreferencesKey("trusted_adapter_id")
        val TRUSTED_ADAPTER_NAME = stringPreferencesKey("trusted_adapter_name")
        val TRUSTED_ADAPTER_ADDRESS = stringPreferencesKey("trusted_adapter_address")
        val TRUSTED_ADAPTER_TYPE = stringPreferencesKey("trusted_adapter_type")
        val TRUSTED_ADAPTER_LAST_MS = longPreferencesKey("trusted_adapter_last_ms")
        val FAVORITE_PIDS = stringPreferencesKey("favorite_pids")
        val DASHBOARD_PIDS = stringPreferencesKey("dashboard_pids")
        val COMPACT_LIVE_LAYOUT = booleanPreferencesKey("compact_live_layout")
        val AI_LANGUAGE = stringPreferencesKey("ai_language")
        val VEHICLE_NAME = stringPreferencesKey("vehicle_name")
        val VEHICLE_MODEL = stringPreferencesKey("vehicle_model")
        val VEHICLE_FUEL = stringPreferencesKey("vehicle_fuel")
        val VEHICLE_VIN = stringPreferencesKey("vehicle_vin")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val favRaw = prefs[Keys.FAVORITE_PIDS]
        val favSet = if (favRaw.isNullOrBlank()) {
            setOf("010C", "010D", "0105", "0142")
        } else {
            favRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }

        val trustedAddr = prefs[Keys.TRUSTED_ADAPTER_ADDRESS]
        val trustedTypeStr = prefs[Keys.TRUSTED_ADAPTER_TYPE]
        val trustedRecord = if (!trustedAddr.isNullOrBlank() && !trustedTypeStr.isNullOrBlank()) {
            runCatching {
                TrustedAdapterRecord(
                    id = prefs[Keys.TRUSTED_ADAPTER_ID] ?: trustedAddr,
                    name = prefs[Keys.TRUSTED_ADAPTER_NAME] ?: "Trusted OBD Adapter",
                    address = trustedAddr,
                    type = AdapterType.valueOf(trustedTypeStr),
                    lastConnectedMs = prefs[Keys.TRUSTED_ADAPTER_LAST_MS] ?: 0L
                )
            }.getOrNull()
        } else {
            null
        }

        val dashRaw = prefs[Keys.DASHBOARD_PIDS]
        val dashSet = if (dashRaw.isNullOrBlank()) {
            AppSettings.DEFAULT_DASHBOARD_PIDS
        } else {
            dashRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }

        AppSettings(
            wifiConfig = WifiConfig(
                host = prefs[Keys.WIFI_HOST] ?: WifiConfig.DEFAULT_HOST,
                port = prefs[Keys.WIFI_PORT] ?: WifiConfig.DEFAULT_PORT
            ),
            bleConfig = BleAdapterConfig(
                serviceUuid = prefs[Keys.BLE_SERVICE_UUID] ?: BleAdapterConfig.DEFAULT_SERVICE_UUID,
                writeCharacteristicUuid = prefs[Keys.BLE_WRITE_UUID] ?: BleAdapterConfig.DEFAULT_WRITE_UUID,
                notifyCharacteristicUuid = prefs[Keys.BLE_NOTIFY_UUID] ?: BleAdapterConfig.DEFAULT_NOTIFY_UUID,
                autoDiscoverCharacteristics = prefs[Keys.BLE_AUTO_DISCOVER] ?: true
            ),
            pollingIntervalMs = prefs[Keys.POLLING_INTERVAL_MS] ?: 500L,
            ecuTimeoutMs = prefs[Keys.ECU_TIMEOUT_MS] ?: 2500L,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            unitSystem = runCatching {
                UnitSystem.valueOf(prefs[Keys.UNIT_SYSTEM] ?: UnitSystem.METRIC.name)
            }.getOrDefault(UnitSystem.METRIC),
            manufacturerProfile = runCatching {
                ManufacturerProfile.valueOf(prefs[Keys.MANUFACTURER_PROFILE] ?: ManufacturerProfile.GENERIC_OBD.name)
            }.getOrDefault(ManufacturerProfile.GENERIC_OBD),
            matchedOemProfileId = prefs[Keys.MATCHED_OEM_PROFILE_ID],
            trustedAdapter = trustedRecord,
            favoritePids = favSet,
            dashboardPids = dashSet,
            compactLiveLayout = prefs[Keys.COMPACT_LIVE_LAYOUT] ?: false,
            aiLanguage = runCatching {
                AiLanguage.valueOf(prefs[Keys.AI_LANGUAGE] ?: AiLanguage.ENGLISH.name)
            }.getOrDefault(AiLanguage.ENGLISH),
            vehicleProfile = VehicleProfile(
                name = prefs[Keys.VEHICLE_NAME] ?: "Primary Vehicle",
                vin = prefs[Keys.VEHICLE_VIN] ?: "",
                makeModelYear = prefs[Keys.VEHICLE_MODEL] ?: "OBD-II Compliant Vehicle",
                fuelType = prefs[Keys.VEHICLE_FUEL] ?: "Gasoline / Hybrid",
                matchedOemProfileId = prefs[Keys.MATCHED_OEM_PROFILE_ID],
                isManualOverride = true
            )
        )
    }

    suspend fun saveTrustedAdapter(record: TrustedAdapterRecord) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TRUSTED_ADAPTER_ID] = record.id
            prefs[Keys.TRUSTED_ADAPTER_NAME] = record.name
            prefs[Keys.TRUSTED_ADAPTER_ADDRESS] = record.address
            prefs[Keys.TRUSTED_ADAPTER_TYPE] = record.type.name
            prefs[Keys.TRUSTED_ADAPTER_LAST_MS] = record.lastConnectedMs
        }
    }

    suspend fun clearTrustedAdapter() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.TRUSTED_ADAPTER_ID)
            prefs.remove(Keys.TRUSTED_ADAPTER_NAME)
            prefs.remove(Keys.TRUSTED_ADAPTER_ADDRESS)
            prefs.remove(Keys.TRUSTED_ADAPTER_TYPE)
            prefs.remove(Keys.TRUSTED_ADAPTER_LAST_MS)
        }
    }

    suspend fun updateMatchedOemProfileId(profileId: String?) {
        context.settingsDataStore.edit { prefs ->
            if (profileId.isNullOrBlank()) {
                prefs.remove(Keys.MATCHED_OEM_PROFILE_ID)
            } else {
                prefs[Keys.MATCHED_OEM_PROFILE_ID] = profileId
            }
        }
    }

    suspend fun updateWifiConfig(host: String, port: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.WIFI_HOST] = host.trim()
            prefs[Keys.WIFI_PORT] = port
        }
    }

    suspend fun updateBleConfig(config: BleAdapterConfig) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.BLE_SERVICE_UUID] = config.serviceUuid.trim()
            prefs[Keys.BLE_WRITE_UUID] = config.writeCharacteristicUuid.trim()
            prefs[Keys.BLE_NOTIFY_UUID] = config.notifyCharacteristicUuid.trim()
            prefs[Keys.BLE_AUTO_DISCOVER] = config.autoDiscoverCharacteristics
        }
    }

    suspend fun updatePollingInterval(intervalMs: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.POLLING_INTERVAL_MS] = intervalMs.coerceIn(100L, 5000L)
        }
    }

    suspend fun updateEcuTimeout(timeoutMs: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ECU_TIMEOUT_MS] = timeoutMs.coerceIn(800L, 8000L)
        }
    }

    suspend fun updateAutoReconnect(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = enabled
        }
    }

    suspend fun updateUnitSystem(unitSystem: UnitSystem) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.UNIT_SYSTEM] = unitSystem.name
        }
    }

    suspend fun updateManufacturerProfile(profile: ManufacturerProfile) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MANUFACTURER_PROFILE] = profile.name
        }
    }

    suspend fun toggleFavoritePid(pidCode: String) {
        context.settingsDataStore.edit { prefs ->
            val current = (prefs[Keys.FAVORITE_PIDS] ?: "010C,010D,0105,0142")
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()
            if (!current.add(pidCode)) {
                current.remove(pidCode)
            }
            prefs[Keys.FAVORITE_PIDS] = current.joinToString(",")
        }
    }

    suspend fun toggleDashboardPid(pidCode: String) {
        context.settingsDataStore.edit { prefs ->
            val current = (prefs[Keys.DASHBOARD_PIDS] ?: AppSettings.DEFAULT_DASHBOARD_PIDS.joinToString(","))
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toMutableSet()
            if (!current.add(pidCode)) {
                current.remove(pidCode)
            }
            prefs[Keys.DASHBOARD_PIDS] = current.joinToString(",")
        }
    }

    suspend fun updateCompactLiveLayout(compact: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.COMPACT_LIVE_LAYOUT] = compact
        }
    }

    suspend fun updateAiLanguage(language: AiLanguage) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AI_LANGUAGE] = language.name
        }
    }

    suspend fun updateVehicleProfile(name: String, makeModelYear: String, fuelType: String, vin: String = "") {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.VEHICLE_NAME] = name.ifBlank { "Primary Vehicle" }
            prefs[Keys.VEHICLE_MODEL] = makeModelYear.ifBlank { "OBD-II Compliant Vehicle" }
            prefs[Keys.VEHICLE_FUEL] = fuelType.ifBlank { "Gasoline / Hybrid" }
            if (vin.isNotBlank()) {
                prefs[Keys.VEHICLE_VIN] = vin.trim().uppercase()
            }
        }
    }
}
