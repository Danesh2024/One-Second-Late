package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppLanguage
import com.example.data.SettingsManager
import com.example.data.stringsFor
import com.example.game.GameEngine
import com.example.game.GameStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches One Second Late`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("One Second Late", appName)
    }

    @Test
    fun `persian localization returns rtl strings and creator info`() {
        val faStrings = stringsFor(AppLanguage.PERSIAN)
        assertEquals("یک ثانیه دیرتر", faStrings.gameTitle)
        assertEquals("Danesh Bezdoodeh", faStrings.aboutCreatorValue)
        assertEquals("902", faStrings.aboutClassValue)
        assertEquals("1.0", faStrings.aboutVersionValue)
        assertTrue(AppLanguage.PERSIAN.isRtl)
        assertFalse(AppLanguage.ENGLISH.isRtl)
    }

    @Test
    fun `settings manager persists high score sound vibration and language`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager1 = SettingsManager(context)
        manager1.setSoundEnabled(false)
        manager1.setVibrationEnabled(false)
        manager1.setLanguage(AppLanguage.PERSIAN)
        manager1.updateBestScoreIfHigher(250)

        val manager2 = SettingsManager(context)
        val loaded = manager2.settings.value
        assertEquals(250, loaded.bestScore)
        assertFalse(loaded.soundEnabled)
        assertFalse(loaded.vibrationEnabled)
        assertEquals(AppLanguage.PERSIAN, loaded.language)
    }

    @Test
    fun `game engine rewinds time and shifts lane cleanly on release`() {
        val engine = GameEngine(bestScore = 0)
        engine.configureViewport(1080f, 1920f)
        engine.startNewGame()
        assertEquals(GameStatus.RUNNING, engine.status)

        // Simulate 1.0s forward
        repeat(60) {
            engine.step(GameEngine.FIXED_DT)
        }
        val scoreBeforeRewind = engine.score
        val distBeforeRewind = engine.distance
        val initialLane = engine.player.lane
        assertTrue(scoreBeforeRewind > 0)
        assertTrue(distBeforeRewind > 0f)

        // Hold touch for ~0.5s to rewind
        engine.onTouchDown()
        assertEquals(GameStatus.REWINDING, engine.status)
        repeat(30) {
            engine.step(GameEngine.FIXED_DT)
        }
        assertTrue(engine.distance < distBeforeRewind)

        // Release touch -> resumes RUNNING and shifts lane to dodge
        engine.onTouchUp()
        assertEquals(GameStatus.RUNNING, engine.status)
        assertTrue(engine.player.lane != initialLane)

        // Retry resets state cleanly
        engine.startNewGame()
        assertEquals(GameStatus.RUNNING, engine.status)
        assertEquals(0, engine.score)
        assertEquals(0f, engine.distance, 0.01f)
    }
}
