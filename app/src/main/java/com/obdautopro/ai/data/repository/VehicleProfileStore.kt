package com.obdautopro.ai.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.obdautopro.ai.domain.models.VehicleProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.vehicleProfileDataStore: DataStore<Preferences> by preferencesDataStore(name = "obd_vehicle_profiles")

/**
 * Stores identified and manually entered vehicle profiles locally on-device.
 */
class VehicleProfileStore(private val context: Context) {

    private val PROFILES_JSON = stringPreferencesKey("saved_profiles_json")
    private val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")

    val savedProfiles: Flow<List<VehicleProfile>> = context.vehicleProfileDataStore.data.map { prefs ->
        parseProfiles(prefs[PROFILES_JSON])
    }

    val activeProfileId: Flow<String?> = context.vehicleProfileDataStore.data.map { prefs ->
        prefs[ACTIVE_PROFILE_ID]
    }

    suspend fun saveProfile(profile: VehicleProfile, makeActive: Boolean = true) {
        context.vehicleProfileDataStore.edit { prefs ->
            val current = parseProfiles(prefs[PROFILES_JSON]).toMutableList()
            val key = if (profile.vin.isNotBlank()) profile.vin else profile.id
            val normalized = profile.copy(id = key)
            val idx = current.indexOfFirst { it.id == key || (normalized.vin.isNotBlank() && it.vin == normalized.vin) }
            if (idx >= 0) {
                current[idx] = normalized
            } else {
                current.add(0, normalized)
            }
            prefs[PROFILES_JSON] = serializeProfiles(current.take(15))
            if (makeActive) {
                prefs[ACTIVE_PROFILE_ID] = normalized.id
            }
        }
    }

    suspend fun deleteProfile(profileId: String) {
        context.vehicleProfileDataStore.edit { prefs ->
            val filtered = parseProfiles(prefs[PROFILES_JSON]).filterNot { it.id == profileId }
            prefs[PROFILES_JSON] = serializeProfiles(filtered)
        }
    }

    private fun serializeProfiles(profiles: List<VehicleProfile>): String {
        val arr = JSONArray()
        profiles.forEach { p ->
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("vin", p.vin)
                put("manufacturer", p.manufacturer)
                put("modelYear", p.modelYear)
                put("makeModelYear", p.makeModelYear)
                put("engineInfo", p.engineInfo)
                put("fuelType", p.fuelType)
                put("ecuName", p.ecuName)
                put("protocolName", p.protocolName)
                put("isManualOverride", p.isManualOverride)
                put("lastIdentifiedMs", p.lastIdentifiedMs)
                put("calibrationIds", JSONArray(p.calibrationIds))
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseProfiles(raw: String?): List<VehicleProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<VehicleProfile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val calArr = o.optJSONArray("calibrationIds")
                val cals = buildList {
                    if (calArr != null) {
                        for (j in 0 until calArr.length()) {
                            add(calArr.optString(j))
                        }
                    }
                }
                list.add(
                    VehicleProfile(
                        id = o.optString("id", "default"),
                        name = o.optString("name", "Vehicle"),
                        vin = o.optString("vin", ""),
                        manufacturer = o.optString("manufacturer", "Not identified"),
                        modelYear = o.optString("modelYear", "Not identified"),
                        makeModelYear = o.optString("makeModelYear", "OBD-II Vehicle"),
                        engineInfo = o.optString("engineInfo", "Not identified"),
                        fuelType = o.optString("fuelType", "Not identified"),
                        calibrationIds = cals,
                        ecuName = o.optString("ecuName", "Not identified"),
                        protocolName = o.optString("protocolName", "Not detected"),
                        isManualOverride = o.optBoolean("isManualOverride", false),
                        lastIdentifiedMs = o.optLong("lastIdentifiedMs", 0L)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}
