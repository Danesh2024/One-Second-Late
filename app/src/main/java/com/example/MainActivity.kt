package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.stringsFor
import com.example.game.AppScreen
import com.example.ui.AboutScreen
import com.example.ui.GameScreen
import com.example.ui.GameViewModel
import com.example.ui.HomeScreen
import com.example.ui.SettingsScreen
import com.example.ui.theme.OneSecondLateTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
            val hudState by viewModel.hudState.collectAsStateWithLifecycle()

            val isRtl = settings.language.isRtl
            val strings = stringsFor(settings.language)
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            OneSecondLateTheme(isRtl = isRtl) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    if (currentScreen != AppScreen.HOME) {
                        BackHandler {
                            viewModel.navigateTo(AppScreen.HOME)
                        }
                    }

                    Crossfade(
                        targetState = currentScreen,
                        animationSpec = tween(durationMillis = 220),
                        label = "screen_crossfade"
                    ) { screen ->
                        when (screen) {
                            AppScreen.HOME -> HomeScreen(
                                strings = strings,
                                bestScore = settings.bestScore,
                                onPlayClick = { viewModel.navigateTo(AppScreen.PLAYING) },
                                onSettingsClick = { viewModel.navigateTo(AppScreen.SETTINGS) },
                                onAboutClick = { viewModel.navigateTo(AppScreen.ABOUT) }
                            )
                            AppScreen.PLAYING -> GameScreen(
                                engine = viewModel.engine,
                                hudState = hudState,
                                strings = strings,
                                onHudUpdated = { viewModel.updateHud(it) },
                                onHomeClick = { viewModel.navigateTo(AppScreen.HOME) }
                            )
                            AppScreen.SETTINGS -> SettingsScreen(
                                strings = strings,
                                settings = settings,
                                onSoundChanged = { viewModel.setSoundEnabled(it) },
                                onVibrationChanged = { viewModel.setVibrationEnabled(it) },
                                onLanguageSelected = { viewModel.setLanguage(it) },
                                onBackClick = { viewModel.navigateTo(AppScreen.HOME) }
                            )
                            AppScreen.ABOUT -> AboutScreen(
                                strings = strings,
                                onBackClick = { viewModel.navigateTo(AppScreen.HOME) }
                            )
                        }
                    }
                }
            }
        }
    }
}
