package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.audio.SoundManager
import com.example.data.AppLanguage
import com.example.data.AppSettings
import com.example.data.SettingsManager
import com.example.game.AppScreen
import com.example.game.GameEngine
import com.example.game.GameEventListener
import com.example.game.HudState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GameViewModel(application: Application) : AndroidViewModel(application), GameEventListener {

    val settingsManager = SettingsManager(application)
    val soundManager = SoundManager(application, settingsManager)

    val settings: StateFlow<AppSettings> = settingsManager.settings

    val engine: GameEngine = GameEngine(
        bestScore = settingsManager.settings.value.bestScore,
        listener = this
    )

    private val _currentScreen = MutableStateFlow(AppScreen.HOME)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _hudState = MutableStateFlow(engine.getHudState())
    val hudState: StateFlow<HudState> = _hudState.asStateFlow()

    fun navigateTo(screen: AppScreen) {
        if (screen == AppScreen.PLAYING) {
            engine.setBestScore(settingsManager.settings.value.bestScore)
        }
        _currentScreen.value = screen
    }

    fun updateHud(state: HudState) {
        _hudState.value = state
    }

    fun setSoundEnabled(enabled: Boolean) {
        settingsManager.setSoundEnabled(enabled)
    }

    fun setVibrationEnabled(enabled: Boolean) {
        settingsManager.setVibrationEnabled(enabled)
    }

    fun setLanguage(language: AppLanguage) {
        settingsManager.setLanguage(language)
    }

    override fun onGameStarted() {
        soundManager.playStart()
    }

    override fun onRewindStarted() {
        soundManager.playRewind()
    }

    override fun onRewindEnded() {
        // Rewind completed cleanly
    }

    override fun onCollisionGameOver(finalScore: Int, isNewRecord: Boolean) {
        soundManager.playCollision()
        settingsManager.updateBestScoreIfHigher(finalScore)
    }

    override fun onNewRecordDuringRun() {
        soundManager.playNewRecord()
    }

    override fun onCleared() {
        super.onCleared()
        soundManager.release()
    }
}
