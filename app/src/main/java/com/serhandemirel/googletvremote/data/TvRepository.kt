package com.serhandemirel.googletvremote.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.tvRemoteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "google_tv_remote_prefs"
)

data class SavedTv(
    val id: String,
    val name: String,
    val host: String,
    val remotePort: Int = 6466,
    val pairingPort: Int = 6467,
    val lastConnectedAt: Long = 0L,
    val bluetoothMac: String? = null
)

data class UserPreferences(
    val hapticsEnabled: Boolean = true,
    val hardwareVolumeEnabled: Boolean = true,
    val preferTouchpad: Boolean = false,
    val irFallbackEnabled: Boolean = false,
    val selectedIrPresetName: String? = null,
    val themePaletteName: String = DEFAULT_THEME_PALETTE
) {
    companion object {
        const val DEFAULT_THEME_PALETTE = "OCEAN_BLUE"
    }
}

/**
 * Persists paired/saved TVs, last-connected TV, and user preferences via DataStore Preferences.
 */
class TvRepository(context: Context) {

    private val dataStore = context.applicationContext.tvRemoteDataStore

    val savedTvs: Flow<List<SavedTv>> = dataStore.data.map { prefs ->
        decodeSavedTvs(prefs[KEY_SAVED_TVS])
            .sortedByDescending { it.lastConnectedAt }
    }

    val lastConnectedTvId: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_CONNECTED_TV_ID]
    }

    val lastConnectedTv: Flow<SavedTv?> = dataStore.data.map { prefs ->
        val tvs = decodeSavedTvs(prefs[KEY_SAVED_TVS])
        val lastId = prefs[KEY_LAST_CONNECTED_TV_ID]
        tvs.firstOrNull { it.id == lastId }
            ?: tvs.maxByOrNull { it.lastConnectedAt }
    }

    val userPreferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            hapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: true,
            hardwareVolumeEnabled = prefs[KEY_HARDWARE_VOLUME_ENABLED] ?: true,
            preferTouchpad = prefs[KEY_PREFER_TOUCHPAD] ?: false,
            irFallbackEnabled = prefs[KEY_IR_FALLBACK_ENABLED] ?: false,
            selectedIrPresetName = prefs[KEY_SELECTED_IR_PRESET_NAME],
            themePaletteName = prefs[KEY_THEME_PALETTE_NAME] ?: UserPreferences.DEFAULT_THEME_PALETTE
        )
    }

    /**
     * Inserts or updates a paired [SavedTv] (matching by `id` or `host`) and optionally sets it
     * as the last connected TV.
     */
    suspend fun saveTv(tv: SavedTv, setAsLastConnected: Boolean = true) {
        dataStore.edit { prefs ->
            val current = decodeSavedTvs(prefs[KEY_SAVED_TVS]).toMutableList()
            val existingIndex = current.indexOfFirst { it.id == tv.id || it.host == tv.host }
            val updated = if (tv.lastConnectedAt == 0L && setAsLastConnected) {
                tv.copy(lastConnectedAt = System.currentTimeMillis())
            } else {
                tv
            }
            if (existingIndex >= 0) {
                current[existingIndex] = updated
            } else {
                current += updated
            }
            prefs[KEY_SAVED_TVS] = encodeSavedTvs(current)
            if (setAsLastConnected) {
                prefs[KEY_LAST_CONNECTED_TV_ID] = updated.id
            }
        }
    }

    suspend fun markLastConnected(tvId: String) {
        dataStore.edit { prefs ->
            val current = decodeSavedTvs(prefs[KEY_SAVED_TVS]).map { tv ->
                if (tv.id == tvId) tv.copy(lastConnectedAt = System.currentTimeMillis()) else tv
            }
            prefs[KEY_SAVED_TVS] = encodeSavedTvs(current)
            prefs[KEY_LAST_CONNECTED_TV_ID] = tvId
        }
    }

    suspend fun renameTv(tvId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeSavedTvs(prefs[KEY_SAVED_TVS]).map { tv ->
                if (tv.id == tvId) tv.copy(name = trimmed) else tv
            }
            prefs[KEY_SAVED_TVS] = encodeSavedTvs(current)
        }
    }

    suspend fun removeTv(tvId: String) {
        dataStore.edit { prefs ->
            val remaining = decodeSavedTvs(prefs[KEY_SAVED_TVS]).filterNot { it.id == tvId }
            prefs[KEY_SAVED_TVS] = encodeSavedTvs(remaining)
            if (prefs[KEY_LAST_CONNECTED_TV_ID] == tvId) {
                val nextId = remaining.maxByOrNull { it.lastConnectedAt }?.id
                if (nextId != null) {
                    prefs[KEY_LAST_CONNECTED_TV_ID] = nextId
                } else {
                    prefs.remove(KEY_LAST_CONNECTED_TV_ID)
                }
            }
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_HAPTICS_ENABLED] = enabled }
    }

    suspend fun setHardwareVolumeEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_HARDWARE_VOLUME_ENABLED] = enabled }
    }

    suspend fun setPreferTouchpad(preferTouchpad: Boolean) {
        dataStore.edit { it[KEY_PREFER_TOUCHPAD] = preferTouchpad }
    }

    suspend fun setIrFallbackEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_IR_FALLBACK_ENABLED] = enabled }
    }

    suspend fun setSelectedIrPreset(presetName: String?) {
        dataStore.edit { prefs ->
            val trimmed = presetName?.trim()
            if (trimmed.isNullOrEmpty()) {
                prefs.remove(KEY_SELECTED_IR_PRESET_NAME)
            } else {
                prefs[KEY_SELECTED_IR_PRESET_NAME] = trimmed
            }
        }
    }

    suspend fun setThemePalette(paletteName: String) {
        val trimmed = paletteName.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { it[KEY_THEME_PALETTE_NAME] = trimmed }
    }

    private fun encodeSavedTvs(tvs: List<SavedTv>): String {
        val arr = JSONArray()
        for (tv in tvs) {
            val obj = JSONObject().apply {
                put("id", tv.id)
                put("name", tv.name)
                put("host", tv.host)
                put("remotePort", tv.remotePort)
                put("pairingPort", tv.pairingPort)
                put("lastConnectedAt", tv.lastConnectedAt)
                if (tv.bluetoothMac != null) put("bluetoothMac", tv.bluetoothMac)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeSavedTvs(raw: String?): List<SavedTv> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    if (id.isBlank()) continue
                    val host = obj.optString("host", "")
                    if (host.isBlank()) continue
                    val name = obj.optString("name", host).ifBlank { host }
                    add(
                        SavedTv(
                            id = id,
                            name = name,
                            host = host,
                            remotePort = obj.optInt("remotePort", 6466),
                            pairingPort = obj.optInt("pairingPort", 6467),
                            lastConnectedAt = obj.optLong("lastConnectedAt", 0L),
                            bluetoothMac = obj.optString("bluetoothMac", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private val KEY_SAVED_TVS = stringPreferencesKey("saved_tvs_json")
        private val KEY_LAST_CONNECTED_TV_ID = stringPreferencesKey("last_connected_tv_id")
        private val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        private val KEY_HARDWARE_VOLUME_ENABLED = booleanPreferencesKey("hardware_volume_enabled")
        private val KEY_PREFER_TOUCHPAD = booleanPreferencesKey("prefer_touchpad")
        private val KEY_IR_FALLBACK_ENABLED = booleanPreferencesKey("ir_fallback_enabled")
        private val KEY_SELECTED_IR_PRESET_NAME = stringPreferencesKey("selected_ir_preset_name")
        private val KEY_THEME_PALETTE_NAME = stringPreferencesKey("theme_palette_name")
    }
}
