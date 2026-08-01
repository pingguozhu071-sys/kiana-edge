package com.asmrplayer.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmrplayer.data.repository.SettingsRepository
import com.asmrplayer.ui.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UI state exposed to the Settings screen. Every field mirrors a value persisted
 * in [SettingsRepository] so the screen can render synchronously from a single source.
 */
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val privacyLock: Boolean = true,
    val continuePlayback: Boolean = true,
    val defaultSpeed: Float = 1.0f,
    val equalizerPreset: Int = 0,
    val fadeDuration: Int = 2000,
    val seekIncrement: Int = 10000,
    val error: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // Intermediate holders let us combine more than the five-arg overload supports
    // while keeping everything fully type-safe (no Array<Any?> casting).
    private data class SettingsGroupA(
        val themeMode: ThemeMode,
        val dynamicColor: Boolean,
        val privacyLock: Boolean,
        val continuePlayback: Boolean
    )

    private data class SettingsGroupB(
        val defaultSpeed: Float,
        val equalizerPreset: Int,
        val fadeDuration: Int,
        val seekIncrement: Int
    )

    private val settingsData = combine(
        settingsRepository.themeMode,
        settingsRepository.dynamicColor,
        settingsRepository.privacyLock,
        settingsRepository.continuePlayback
    ) { themeMode, dynamicColor, privacyLock, continuePlayback ->
        SettingsGroupA(themeMode, dynamicColor, privacyLock, continuePlayback)
    }.combine(
        combine(
            settingsRepository.defaultSpeed,
            settingsRepository.equalizerPreset,
            settingsRepository.fadeDuration,
            settingsRepository.seekIncrement
        ) { defaultSpeed, equalizerPreset, fadeDuration, seekIncrement ->
            SettingsGroupB(defaultSpeed, equalizerPreset, fadeDuration, seekIncrement)
        }
    ) { groupA, groupB ->
        SettingsUiState(
            themeMode = groupA.themeMode,
            dynamicColor = groupA.dynamicColor,
            privacyLock = groupA.privacyLock,
            continuePlayback = groupA.continuePlayback,
            defaultSpeed = groupB.defaultSpeed,
            equalizerPreset = groupB.equalizerPreset,
            fadeDuration = groupB.fadeDuration,
            seekIncrement = groupB.seekIncrement
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(settingsData, _error) { data, error ->
        data.copy(error = error)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun setThemeMode(mode: ThemeMode) =
        launchSetting({ settingsRepository.setThemeMode(mode) }, "テーマの変更に失敗しました")

    fun setDynamicColor(enabled: Boolean) =
        launchSetting({ settingsRepository.setDynamicColor(enabled) }, "設定の変更に失敗しました")

    fun setPrivacyLock(enabled: Boolean) =
        launchSetting({ settingsRepository.setPrivacyLock(enabled) }, "設定の変更に失敗しました")

    fun setContinuePlayback(enabled: Boolean) =
        launchSetting({ settingsRepository.setContinuePlayback(enabled) }, "設定の変更に失敗しました")

    fun setDefaultSpeed(speed: Float) =
        launchSetting({ settingsRepository.setDefaultSpeed(speed) }, "再生速度の変更に失敗しました")

    fun setEqualizerPreset(preset: Int) =
        launchSetting({ settingsRepository.setEqualizerPreset(preset) }, "イコライザーの変更に失敗しました")

    fun setFadeDuration(durationMs: Int) =
        launchSetting({ settingsRepository.setFadeDuration(durationMs) }, "フェード時間の変更に失敗しました")

    fun setSeekIncrement(ms: Int) =
        launchSetting({ settingsRepository.setSeekIncrement(ms) }, "シーク間隔の変更に失敗しました")

    fun clearError() {
        _error.value = null
    }

    private fun launchSetting(block: suspend () -> Unit, errorMessage: String) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _error.value = e.localizedMessage ?: errorMessage
            }
        }
    }
}
