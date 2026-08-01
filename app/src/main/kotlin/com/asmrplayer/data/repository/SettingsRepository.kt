package com.asmrplayer.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.asmrplayer.ui.theme.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "asmr_settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val PRIVACY_LOCK = booleanPreferencesKey("privacy_lock")
        val CONTINUE_PLAYBACK = booleanPreferencesKey("continue_playback")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val EQUALIZER_PRESET = intPreferencesKey("equalizer_preset")
        val DEFAULT_REPEAT_MODE = intPreferencesKey("default_repeat_mode")
        val LAST_FOLDER_URI = stringPreferencesKey("last_folder_uri")
        val FADE_DURATION = intPreferencesKey("fade_duration")
        val SEEK_INCREMENT = intPreferencesKey("seek_increment")
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE]?.let { ThemeMode.valueOf(it) } ?: ThemeMode.SYSTEM
    }

    val dynamicColor: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DYNAMIC_COLOR] ?: false
    }

    val privacyLock: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.PRIVACY_LOCK] ?: true
    }

    val continuePlayback: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.CONTINUE_PLAYBACK] ?: true
    }

    val defaultSpeed: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEFAULT_SPEED] ?: 1.0f
    }

    val equalizerPreset: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.EQUALIZER_PRESET] ?: 0
    }

    val defaultRepeatMode: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.DEFAULT_REPEAT_MODE] ?: 0
    }

    val lastFolderUri: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.LAST_FOLDER_URI]
    }

    val fadeDuration: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.FADE_DURATION] ?: 2000
    }

    val seekIncrement: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.SEEK_INCREMENT] ?: 10000
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setPrivacyLock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRIVACY_LOCK] = enabled }
    }

    suspend fun setContinuePlayback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CONTINUE_PLAYBACK] = enabled }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_SPEED] = speed }
    }

    suspend fun setEqualizerPreset(preset: Int) {
        context.dataStore.edit { it[Keys.EQUALIZER_PRESET] = preset }
    }

    suspend fun setDefaultRepeatMode(mode: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_REPEAT_MODE] = mode }
    }

    suspend fun setLastFolderUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri != null) {
                prefs[Keys.LAST_FOLDER_URI] = uri
            } else {
                prefs.remove(Keys.LAST_FOLDER_URI)
            }
        }
    }

    suspend fun setFadeDuration(durationMs: Int) {
        context.dataStore.edit { it[Keys.FADE_DURATION] = durationMs }
    }

    suspend fun setSeekIncrement(ms: Int) {
        context.dataStore.edit { it[Keys.SEEK_INCREMENT] = ms }
    }
}
