package com.example.liangyiliang.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "liang_settings")

/**
 * 偏好设置：分贝校准偏移、主题、磁偏角。
 */
class PrefsRepository(private val context: Context) {

    private object Keys {
        val DB_OFFSET = intPreferencesKey("db_offset")
        val FAVORITES = stringPreferencesKey("favorite_tools")
        val MONITORS = stringSetPreferencesKey("monitor_sets")
        val THEME = stringPreferencesKey("theme")
        val DECLINATION = floatPreferencesKey("declination")
    }

    val dbOffset: Flow<Int> = context.settingsStore.data.map { it[Keys.DB_OFFSET] ?: DEFAULT_DB_OFFSET }

    val favoriteTools: Flow<String?> = context.settingsStore.data.map { it[Keys.FAVORITES] }

    suspend fun setFavoriteTools(value: String?) {
        context.settingsStore.edit { prefs ->
            if (value == null) prefs.remove(Keys.FAVORITES) else prefs[Keys.FAVORITES] = value
        }
    }

    val monitorSets = context.settingsStore.data.map { it[Keys.MONITORS].orEmpty() }

    suspend fun changeMonitorSet(code: String, remove: Boolean) {
        context.settingsStore.edit {
            val sets = it[Keys.MONITORS].orEmpty()
            it[Keys.MONITORS] = if (remove) sets - code else sets + code
        }
    }

    val theme: Flow<String> = context.settingsStore.data.map { it[Keys.THEME] ?: THEME_DARK }

    val configuredDeclination: Flow<Float?> = context.settingsStore.data.map { it[Keys.DECLINATION] }
    val declination: Flow<Float> = configuredDeclination.map { it ?: 0f }

    suspend fun themeOnce(): String = theme.first()

    suspend fun dbOffsetOnce(): Int = dbOffset.first()

    suspend fun declinationOnce(): Float = declination.first()

    suspend fun setDbOffset(offset: Int) {
        context.settingsStore.edit { it[Keys.DB_OFFSET] = offset.coerceIn(MIN_DB_OFFSET, MAX_DB_OFFSET) }
    }

    suspend fun setTheme(value: String) {
        context.settingsStore.edit { it[Keys.THEME] = value }
    }

    suspend fun clearDeclination() {
        context.settingsStore.edit { it.remove(Keys.DECLINATION) }
    }

    suspend fun setDeclination(value: Float) {
        context.settingsStore.edit { it[Keys.DECLINATION] = value.coerceIn(-30f, 30f) }
    }

    companion object {
        const val DEFAULT_DB_OFFSET = 94
        const val MIN_DB_OFFSET = 70
        const val MAX_DB_OFFSET = 115

        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val THEME_SYSTEM = "system"
    }
}
