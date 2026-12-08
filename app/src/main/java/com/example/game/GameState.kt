package com.example.game

enum class AppScreen {
    HOME,
    PLAYING,
    SETTINGS,
    ABOUT
}

enum class GameStatus {
    READY,
    RUNNING,
    REWINDING,
    PAUSED,
    GAME_OVER
}

data class HudState(
    val status: GameStatus = GameStatus.READY,
    val score: Int = 0,
    val bestScore: Int = 0,
    val isNewRecord: Boolean = false,
    val rewindEnergy: Float = 1f, // 0f..1f
    val isRewinding: Boolean = false,
    val speedMultiplier: Float = 1f,
    val showHint: Boolean = true
)

data class ObstacleSnapshot(
    val id: Int,
    val x: Float,
    val y: Float,
    val baseY: Float,
    val width: Float,
    val height: Float,
    val lane: Int,
    val type: ObstacleType,
    val phase: Float
)

data class GameSnapshot(
    val playerLane: Int,
    val playerY: Float,
    val playerTargetY: Float,
    val playerRotation: Float,
    val gameSpeed: Float,
    val distance: Float,
    val elapsedTime: Float,
    val score: Int,
    val spawnTimer: Float,
    val isCollided: Boolean,
    val obstacles: List<ObstacleSnapshot>
)
