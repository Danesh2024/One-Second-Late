package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AppLanguage(val code: String) {
    ENGLISH("en"),
    PERSIAN("fa");

    val isRtl: Boolean
        get() = this == PERSIAN

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code == code } ?: ENGLISH
        }
    }
}

data class AppSettings(
    val bestScore: Int = 0,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val language: AppLanguage = AppLanguage.ENGLISH
)

class SettingsManager(context: Context) {
    companion object {
        private const val PREFS_NAME = "one_second_late_prefs"
        private const val KEY_BEST_SCORE = "best_score"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
        private const val KEY_LANGUAGE = "language"
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadSettings(): AppSettings {
        return AppSettings(
            bestScore = prefs.getInt(KEY_BEST_SCORE, 0),
            soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
            language = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code))
        )
    }

    fun setSoundEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
        _settings.update { it.copy(soundEnabled = enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIBRATION_ENABLED, enabled).apply()
        _settings.update { it.copy(vibrationEnabled = enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
        _settings.update { it.copy(language = language) }
    }

    fun updateBestScoreIfHigher(score: Int): Boolean {
        val currentBest = _settings.value.bestScore
        if (score > currentBest) {
            prefs.edit().putInt(KEY_BEST_SCORE, score).apply()
            _settings.update { it.copy(bestScore = score) }
            return true
        }
        return false
    }
}
