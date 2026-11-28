package com.record.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.record.app.ui.theme.AppTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    companion object {
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_HAPTICS = booleanPreferencesKey("haptics")
        val KEY_FASTER_SHOOTING = booleanPreferencesKey("faster_shooting")
        val KEY_FLASH_MODE = stringPreferencesKey("flash_mode")
        val KEY_CAMERA_LENS = stringPreferencesKey("camera_lens")
    }

    val themeFlow: Flow<AppTheme> = context.dataStore.data.map { prefs ->
        when (prefs[KEY_THEME]) {
            "Light" -> AppTheme.Light
            "Dark" -> AppTheme.Dark
            else -> AppTheme.System
        }
    }

    val hapticsFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_HAPTICS] ?: true
    }

    val fasterShootingFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_FASTER_SHOOTING] ?: false
    }

    val flashModeFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_FLASH_MODE] ?: "AUTO"
    }

    val cameraLensFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_CAMERA_LENS] ?: "BACK"
    }

    suspend fun setTheme(theme: AppTheme) {
        context.dataStore.edit { it[KEY_THEME] = theme.name }
    }

    suspend fun setHaptics(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HAPTICS] = enabled }
    }

    suspend fun setFasterShooting(enabled: Boolean) {
        context.dataStore.edit { it[KEY_FASTER_SHOOTING] = enabled }
    }

    suspend fun setFlashMode(mode: String) {
        context.dataStore.edit { it[KEY_FLASH_MODE] = mode }
    }

    suspend fun setCameraLens(lens: String) {
        context.dataStore.edit { it[KEY_CAMERA_LENS] = lens }
    }

    suspend fun clearAll() {
        context.dataStore.edit { it.clear() }
    }
}
