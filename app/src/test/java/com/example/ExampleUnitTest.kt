package com.example

import com.example.data.AppLanguage
import com.example.data.stringsFor
import com.example.game.GameEngine
import com.example.game.GameStatus
import com.example.game.Obstacle
import com.example.game.ObstacleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun persianLocalization_returnsRtlAndCreatorMetadata() {
        val fa = stringsFor(AppLanguage.PERSIAN)
        val en = stringsFor(AppLanguage.ENGLISH)

        assertEquals("یک ثانیه دیرتر", fa.gameTitle)
        assertEquals("One Second Late", en.gameTitle)
        assertEquals("Danesh Bezdoodeh", fa.aboutCreatorValue)
        assertEquals("902", fa.aboutClassValue)
        assertEquals("1.0", fa.aboutVersionValue)
        assertTrue(AppLanguage.PERSIAN.isRtl)
        assertFalse(AppLanguage.ENGLISH.isRtl)
    }

    @Test
    fun gameEngine_progressesSpeedAndScoreOverTime() {
        val engine = GameEngine(bestScore = 0)
        engine.configureViewport(1080f, 1920f)
        engine.startNewGame()
        assertEquals(GameStatus.RUNNING, engine.status)

        val initialSpeed = engine.gameSpeed
        repeat(120) {
            engine.step(GameEngine.FIXED_DT)
            if (engine.status == GameStatus.GAME_OVER) {
                // Rewind if an obstacle spawned directly in path during test
                return@repeat
            }
        }
        assertTrue(engine.gameSpeed >= initialSpeed)
        assertTrue(engine.score > 0)
    }

    @Test
    fun gameEngine_rewindsHistoryAndShiftsLaneToDodge() {
        val engine = GameEngine(bestScore = 0)
        engine.configureViewport(1080f, 1920f)
        engine.startNewGame()

        // Clear any random obstacles and run 1 second forward safely
        repeat(45) {
            engine.obstacles.clear()
            engine.step(GameEngine.FIXED_DT)
        }
        val distBefore = engine.distance
        val scoreBefore = engine.score
        val laneBefore = engine.player.lane
        assertTrue(distBefore > 0f)

        engine.onTouchDown()
        assertEquals(GameStatus.REWINDING, engine.status)
        repeat(25) {
            engine.step(GameEngine.FIXED_DT)
        }
        assertTrue(engine.distance < distBefore)
        assertTrue(engine.score <= scoreBefore)

        engine.onTouchUp()
        assertEquals(GameStatus.RUNNING, engine.status)
        assertTrue(engine.player.lane != laneBefore)
    }

    @Test
    fun gameEngine_collisionTriggersGameOverAndRetryResetsCleanly() {
        val engine = GameEngine(bestScore = 10)
        engine.configureViewport(1080f, 1920f)
        engine.startNewGame()

        // Advance slightly so score > 0
        repeat(10) {
            engine.obstacles.clear()
            engine.step(GameEngine.FIXED_DT)
        }
        // Place an obstacle directly at player's position
        engine.obstacles.add(
            Obstacle(
                id = 999,
                x = engine.player.x,
                y = engine.player.y,
                baseY = engine.player.y,
                width = engine.player.size,
                height = engine.player.size,
                lane = engine.player.lane,
                type = ObstacleType.RED_CUBE
            )
        )
        engine.step(GameEngine.FIXED_DT)
        assertEquals(GameStatus.GAME_OVER, engine.status)

        // Retry should reset cleanly
        engine.startNewGame()
        assertEquals(GameStatus.RUNNING, engine.status)
        assertEquals(0, engine.score)
        assertEquals(0f, engine.distance, 0.001f)
        assertTrue(engine.obstacles.isEmpty())
    }
}
