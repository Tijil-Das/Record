package com.record.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.record.app.ui.theme.AppTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class CompletionCriteria(
    val requireMobile: Boolean = true,
    val requireEmail: Boolean = true,
    val requirePhotos: Boolean = true,
    val requireNotes: Boolean = false
) {
    /**
     * Returns true when a student satisfies all required fields for the green tick.
     * If all fields are excluded (none required), falls back to [markedCompleted].
     */
    fun isStudentDone(
        mobile: String,
        email: String,
        photosCount: Int,
        notes: String,
        markedCompleted: Boolean
    ): Boolean {
        val anyRequired = requireMobile || requireEmail || requirePhotos || requireNotes
        if (!anyRequired) return markedCompleted
        return (!requireMobile || mobile.isNotBlank()) &&
            (!requireEmail || email.isNotBlank()) &&
            (!requirePhotos || photosCount > 0) &&
            (!requireNotes || notes.isNotBlank())
    }
}

data class AppSettings(
    val theme: AppTheme = AppTheme.System,
    val hapticsEnabled: Boolean = true,
    val fasterShooting: Boolean = false,
    val flashMode: String = "AUTO",
    val cameraLens: String = "BACK",
    val volumeShutter: Boolean = true,
    val jpegQuality: Int = 100,
    val completionCriteria: CompletionCriteria = CompletionCriteria(),
    val autoAdvanceEnabled: Boolean = true,
    val autoAdvanceDelaySeconds: Int = 3,
    val emailDomains: List<String> = SettingsRepository.DEFAULT_EMAIL_DOMAINS,
    val lowStorageMb: Int = 200,
    val keepGalleryOriginals: Boolean = false
)

class SettingsRepository(private val context: Context) {
    companion object {
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_HAPTICS = booleanPreferencesKey("haptics")
        val KEY_FASTER_SHOOTING = booleanPreferencesKey("faster_shooting")
        val KEY_FLASH_MODE = stringPreferencesKey("flash_mode")
        val KEY_CAMERA_LENS = stringPreferencesKey("camera_lens")
        val KEY_VOLUME_SHUTTER = booleanPreferencesKey("volume_shutter")
        val KEY_JPEG_QUALITY = intPreferencesKey("jpeg_quality")

        val KEY_REQUIRE_MOBILE = booleanPreferencesKey("require_mobile")
        val KEY_REQUIRE_EMAIL = booleanPreferencesKey("require_email")
        val KEY_REQUIRE_PHOTOS = booleanPreferencesKey("require_photos")
        val KEY_REQUIRE_NOTES = booleanPreferencesKey("require_notes")

        val KEY_AUTO_ADVANCE_ENABLED = booleanPreferencesKey("auto_advance_enabled")
        val KEY_AUTO_ADVANCE_DELAY_SEC = intPreferencesKey("auto_advance_delay_sec")
        val KEY_EMAIL_DOMAINS = stringPreferencesKey("email_domains")
        val KEY_LOW_STORAGE_MB = intPreferencesKey("low_storage_mb")
        val KEY_KEEP_GALLERY_ORIGINALS = booleanPreferencesKey("keep_gallery_originals")

        val DEFAULT_EMAIL_DOMAINS = listOf("@gmail.com", "@yahoo.com", "@outlook.com")

        fun parseEmailDomains(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return DEFAULT_EMAIL_DOMAINS
            val parsed = raw.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .map { if (it.startsWith("@")) it else "@$it" }
                .distinct()
            return parsed.ifEmpty { DEFAULT_EMAIL_DOMAINS }
        }
    }

    private fun Preferences.toCompletionCriteria() = CompletionCriteria(
        requireMobile = this[KEY_REQUIRE_MOBILE] ?: true,
        requireEmail = this[KEY_REQUIRE_EMAIL] ?: true,
        requirePhotos = this[KEY_REQUIRE_PHOTOS] ?: true,
        requireNotes = this[KEY_REQUIRE_NOTES] ?: false
    )

    private fun Preferences.toTheme() = when (this[KEY_THEME]) {
        "Light" -> AppTheme.Light
        "Dark" -> AppTheme.Dark
        else -> AppTheme.System
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            theme = prefs.toTheme(),
            hapticsEnabled = prefs[KEY_HAPTICS] ?: true,
            fasterShooting = prefs[KEY_FASTER_SHOOTING] ?: false,
            flashMode = prefs[KEY_FLASH_MODE] ?: "AUTO",
            cameraLens = prefs[KEY_CAMERA_LENS] ?: "BACK",
            volumeShutter = prefs[KEY_VOLUME_SHUTTER] ?: true,
            jpegQuality = prefs[KEY_JPEG_QUALITY] ?: 100,
            completionCriteria = prefs.toCompletionCriteria(),
            autoAdvanceEnabled = prefs[KEY_AUTO_ADVANCE_ENABLED] ?: true,
            autoAdvanceDelaySeconds = prefs[KEY_AUTO_ADVANCE_DELAY_SEC] ?: 3,
            emailDomains = parseEmailDomains(prefs[KEY_EMAIL_DOMAINS]),
            lowStorageMb = prefs[KEY_LOW_STORAGE_MB] ?: 200,
            keepGalleryOriginals = prefs[KEY_KEEP_GALLERY_ORIGINALS] ?: false
        )
    }

    val completionCriteriaFlow: Flow<CompletionCriteria> = context.dataStore.data.map { prefs ->
        prefs.toCompletionCriteria()
    }

    val themeFlow: Flow<AppTheme> = context.dataStore.data.map { it.toTheme() }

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

    suspend fun setVolumeShutter(enabled: Boolean) {
        context.dataStore.edit { it[KEY_VOLUME_SHUTTER] = enabled }
    }

    suspend fun setJpegQuality(quality: Int) {
        context.dataStore.edit { it[KEY_JPEG_QUALITY] = quality.coerceIn(50, 100) }
    }

    suspend fun setRequireMobile(required: Boolean) {
        context.dataStore.edit { it[KEY_REQUIRE_MOBILE] = required }
    }

    suspend fun setRequireEmail(required: Boolean) {
        context.dataStore.edit { it[KEY_REQUIRE_EMAIL] = required }
    }

    suspend fun setRequirePhotos(required: Boolean) {
        context.dataStore.edit { it[KEY_REQUIRE_PHOTOS] = required }
    }

    suspend fun setRequireNotes(required: Boolean) {
        context.dataStore.edit { it[KEY_REQUIRE_NOTES] = required }
    }

    suspend fun setAutoAdvanceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_ADVANCE_ENABLED] = enabled }
    }

    suspend fun setAutoAdvanceDelaySeconds(seconds: Int) {
        context.dataStore.edit { it[KEY_AUTO_ADVANCE_DELAY_SEC] = seconds.coerceIn(1, 10) }
    }

    suspend fun setEmailDomains(domainsRaw: String) {
        val cleaned = parseEmailDomains(domainsRaw).joinToString(", ")
        context.dataStore.edit { it[KEY_EMAIL_DOMAINS] = cleaned }
    }

    suspend fun setLowStorageMb(mb: Int) {
        context.dataStore.edit { it[KEY_LOW_STORAGE_MB] = mb.coerceAtLeast(0) }
    }

    suspend fun setKeepGalleryOriginals(keep: Boolean) {
        context.dataStore.edit { it[KEY_KEEP_GALLERY_ORIGINALS] = keep }
    }

    suspend fun clearAll() {
        context.dataStore.edit { it.clear() }
    }
}
