package com.example.game

import kotlin.math.abs
import kotlin.random.Random

interface GameEventListener {
    fun onGameStarted()
    fun onRewindStarted()
    fun onRewindEnded()
    fun onCollisionGameOver(finalScore: Int, isNewRecord: Boolean)
    fun onNewRecordDuringRun()
}

class GameEngine(
    private var bestScore: Int = 0,
    private val listener: GameEventListener? = null
) {
    companion object {
        const val FIXED_DT = 1f / 60f
        const val MAX_HISTORY_FRAMES = 68 // ~1.13s of rewindable history at 60fps
        const val REWIND_RECHARGE_SECONDS = 2.4f
        const val MIN_REWIND_FRAMES_TO_TRIGGER = 3
        const val LANE_COUNT = 3
    }

    var worldWidth: Float = 1080f
        private set
    var worldHeight: Float = 1920f
        private set

    val player = Player()
    val obstacles = mutableListOf<Obstacle>()
    val particles = ParticlePool(180)

    var status: GameStatus = GameStatus.READY
        private set
    var score: Int = 0
        private set
    var isNewRecord: Boolean = false
        private set
    var gameSpeed: Float = 420f
        private set
    var baseSpeed: Float = 420f
        private set
    var distance: Float = 0f
        private set
    var elapsedTime: Float = 0f
        private set
    var rewindEnergy: Float = 1f
        private set
    var screenShake: Float = 0f
        private set
    var rewindFlash: Float = 0f
        private set
    var backgroundScroll: Float = 0f
        private set

    private var spawnTimer: Float = 0.8f
    private var nextObstacleId: Int = 1
    private var touchHeld: Boolean = false
    private var touchDragDeltaY: Float = 0f
    private var accumulator: Float = 0f
    private var hintTimer: Float = 3.5f
    private var newRecordNotified: Boolean = false

    // Fixed-capacity circular ring buffer for Time Rewind snapshots
    private val historyBuffer = arrayOfNulls<GameSnapshot>(MAX_HISTORY_FRAMES)
    private var historyHead: Int = 0
    private var historyCount: Int = 0

    // Lane Y coordinates computed from worldHeight
    private val laneYs = FloatArray(LANE_COUNT)
    private var laneSpread: Float = 140f
    private var hasMeasuredViewport: Boolean = false

    init {
        computeLanesAndMetrics(1080f, 1920f)
        player.reset(worldWidth * 0.22f, laneYs[1], 54f)
    }

    private fun computeLanesAndMetrics(width: Float, height: Float) {
        val centerY = height * 0.52f
        laneSpread = (minOf(width, height) * 0.16f).coerceIn(95f, 190f)
        laneYs[0] = centerY - laneSpread
        laneYs[1] = centerY
        laneYs[2] = centerY + laneSpread
    }

    fun configureViewport(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        val oldWidth = worldWidth
        val oldHeight = worldHeight

        worldWidth = width
        worldHeight = height
        computeLanesAndMetrics(width, height)

        val pSize = (minOf(width, height) * 0.062f).coerceIn(34f, 64f)
        val pX = width * 0.22f
        baseSpeed = (width * 0.56f).coerceIn(380f, 760f)

        if (!hasMeasuredViewport || status == GameStatus.READY) {
            hasMeasuredViewport = true
            val currentLane = player.lane.coerceIn(0, LANE_COUNT - 1)
            player.reset(pX, laneYs[currentLane], pSize)
            gameSpeed = baseSpeed
        } else {
            val sx = width / oldWidth
            val sy = height / oldHeight
            player.x = pX
            player.size = pSize
            player.y *= sy
            player.targetY = laneYs[player.lane.coerceIn(0, LANE_COUNT - 1)]
            for (obs in obstacles) {
                obs.x *= sx
                obs.y *= sy
            }
        }
    }

    fun startNewGame() {
        obstacles.clear()
        particles.clear()
        clearHistory()

        val pSize = (minOf(worldWidth, worldHeight) * 0.062f).coerceIn(34f, 64f)
        val pX = worldWidth * 0.22f
        baseSpeed = (worldWidth * 0.56f).coerceIn(380f, 760f)

        player.reset(pX, laneYs[1], pSize)
        gameSpeed = baseSpeed
        distance = 0f
        elapsedTime = 0f
        score = 0
        isNewRecord = false
        newRecordNotified = false
        rewindEnergy = 1f
        spawnTimer = 0.75f
        screenShake = 0f
        rewindFlash = 0f
        touchHeld = false
        touchDragDeltaY = 0f
        accumulator = 0f
        hintTimer = 3.5f
        status = GameStatus.RUNNING

        // Pre-seed one snapshot so immediate tap has state
        pushHistorySnapshot(isCollided = false)
        listener?.onGameStarted()
    }

    fun setBestScore(savedBest: Int) {
        bestScore = maxOf(bestScore, savedBest)
    }

    fun getBestScore(): Int = bestScore

    fun pause() {
        if (status == GameStatus.RUNNING || status == GameStatus.REWINDING) {
            touchHeld = false
            status = GameStatus.PAUSED
        }
    }

    fun resume() {
        if (status == GameStatus.PAUSED) {
            status = GameStatus.RUNNING
        }
    }

    fun onTouchDown() {
        if (status != GameStatus.RUNNING && status != GameStatus.REWINDING) return
        touchHeld = true
        touchDragDeltaY = 0f
        if (historyCount >= MIN_REWIND_FRAMES_TO_TRIGGER && rewindEnergy > 0.05f) {
            if (status != GameStatus.REWINDING) {
                status = GameStatus.REWINDING
                rewindFlash = 1f
                listener?.onRewindStarted()
            }
        }
    }

    fun onTouchDrag(deltaY: Float) {
        touchDragDeltaY += deltaY
    }

    fun onTouchUp() {
        val wasRewinding = status == GameStatus.REWINDING
        touchHeld = false
        if (wasRewinding) {
            finishRewindAndShiftLane()
        }
    }

    fun step(rawDt: Float) {
        val clampedDt = rawDt.coerceIn(0f, 0.05f)
        if (screenShake > 0f) {
            screenShake = maxOf(0f, screenShake - clampedDt * 28f)
        }
        if (rewindFlash > 0f) {
            rewindFlash = maxOf(0f, rewindFlash - clampedDt * 3.5f)
        }

        if (status == GameStatus.GAME_OVER) {
            particles.update(clampedDt)
            return
        }
        if (status == GameStatus.READY || status == GameStatus.PAUSED) {
            return
        }

        accumulator += clampedDt
        while (accumulator >= FIXED_DT) {
            accumulator -= FIXED_DT
            if (status == GameStatus.REWINDING) {
                stepRewindFrame()
            } else if (status == GameStatus.RUNNING) {
                stepForwardFrame()
            }
        }
    }

    private fun stepForwardFrame() {
        if (hintTimer > 0f) {
            hintTimer = maxOf(0f, hintTimer - FIXED_DT)
        }

        elapsedTime += FIXED_DT
        // Speed scales smoothly upward the longer the player survives
        val speedBoost = minOf(baseSpeed * 1.45f, elapsedTime * (baseSpeed * 0.026f))
        gameSpeed = baseSpeed + speedBoost

        val dx = gameSpeed * FIXED_DT
        distance += dx
        backgroundScroll += dx

        // Score from survival time & distance
        val newScore = (elapsedTime * 12f + distance / (worldWidth * 0.08f)).toInt()
        if (newScore > score) {
            score = newScore
            if (bestScore > 0 && score > bestScore && !newRecordNotified) {
                newRecordNotified = true
                isNewRecord = true
                listener?.onNewRecordDuringRun()
            }
        }

        // Recharge rewind energy
        rewindEnergy = minOf(1f, rewindEnergy + FIXED_DT / REWIND_RECHARGE_SECONDS)

        player.updateForward(FIXED_DT, gameSpeed, isRewinding = false)
        player.shiftTrailOnScroll(dx * 0.55f)

        if (Random.nextFloat() < 0.48f) {
            val trailColor = if (player.phaseGlowTimer > 0f) 0xFFA855F7.toInt() else 0xFF00F0FF.toInt()
            particles.emitTrail(player.x - player.size * 0.45f, player.y, gameSpeed, trailColor)
        }

        // Update obstacles
        val iterator = obstacles.iterator()
        while (iterator.hasNext()) {
            val obs = iterator.next()
            obs.update(FIXED_DT, gameSpeed, laneSpread)
            if (obs.x + obs.width < -worldWidth * 0.15f) {
                iterator.remove()
            }
        }

        // Spawn obstacles from right edge
        spawnTimer -= FIXED_DT
        if (spawnTimer <= 0f) {
            spawnObstaclePattern()
            val difficultyFactor = (gameSpeed / baseSpeed).coerceIn(1f, 2.45f)
            val minGap = 0.62f / difficultyFactor
            val maxGap = 1.25f / difficultyFactor
            spawnTimer = minGap + Random.nextFloat() * (maxGap - minGap)
        }

        particles.update(FIXED_DT)

        // Check collision
        val collided = checkCollision()
        pushHistorySnapshot(isCollided = collided)

        if (collided) {
            triggerGameOver()
        }
    }

    private fun stepRewindFrame() {
        val snap = popHistorySnapshot()
        if (snap == null || rewindEnergy <= 0.01f) {
            finishRewindAndShiftLane()
            return
        }

        rewindEnergy = maxOf(0f, rewindEnergy - (1f / MAX_HISTORY_FRAMES))
        rewindFlash = 0.75f

        player.lane = snap.playerLane
        player.y = snap.playerY
        player.targetY = snap.playerTargetY
        player.rotation = snap.playerRotation
        gameSpeed = snap.gameSpeed
        distance = snap.distance
        elapsedTime = snap.elapsedTime
        score = snap.score
        spawnTimer = snap.spawnTimer
        backgroundScroll -= gameSpeed * FIXED_DT

        obstacles.clear()
        for (obsSnap in snap.obstacles) {
            obstacles.add(Obstacle.fromSnapshot(obsSnap))
        }

        player.updateForward(FIXED_DT, gameSpeed, isRewinding = true)
        if (Random.nextFloat() < 0.65f) {
            particles.emitRewindSpark(player.x, player.y, 0xFFA855F7.toInt())
        }
        particles.update(FIXED_DT)

        if (!touchHeld || historyCount == 0 || rewindEnergy <= 0.01f) {
            finishRewindAndShiftLane()
        }
    }

    private fun finishRewindAndShiftLane() {
        if (status != GameStatus.REWINDING) return
        status = GameStatus.RUNNING

        // Shift lane away from incoming obstacle or follow player's vertical nudge
        val desiredLane = chooseSafeLaneAfterRewind()
        player.lane = desiredLane
        player.targetY = laneYs[desiredLane]
        player.phaseGlowTimer = 0.35f

        for (i in 0 until 8) {
            particles.emitRewindSpark(player.x, player.y, 0xFF00F0FF.toInt())
        }
        listener?.onRewindEnded()
    }

    private fun chooseSafeLaneAfterRewind(): Int {
        // Explicit vertical swipe nudge while holding rewind
        if (touchDragDeltaY < -36f && player.lane > 0) {
            return player.lane - 1
        }
        if (touchDragDeltaY > 36f && player.lane < LANE_COUNT - 1) {
            return player.lane + 1
        }

        // Otherwise pick the safest lane from upcoming obstacles near player
        val lookAheadX = player.x + worldWidth * 0.55f
        val blocked = BooleanArray(LANE_COUNT)
        for (obs in obstacles) {
            if (obs.x + obs.width >= player.x - player.size && obs.x <= lookAheadX) {
                if (obs.type == ObstacleType.ORANGE_PILLAR) {
                    // Pillar covers two adjacent lanes (top-center or center-bottom)
                    if (obs.y < laneYs[1]) {
                        blocked[0] = true
                        blocked[1] = true
                    } else {
                        blocked[1] = true
                        blocked[2] = true
                    }
                } else {
                    blocked[obs.lane.coerceIn(0, LANE_COUNT - 1)] = true
                }
            }
        }

        // Prefer switching to a different lane that isn't blocked
        val candidates = (0 until LANE_COUNT).filter { it != player.lane && !blocked[it] }
        if (candidates.isNotEmpty()) {
            return candidates.minByOrNull { abs(it - player.lane) } ?: candidates.first()
        }

        // Fallback: cycle to next lane
        return (player.lane + 1) % LANE_COUNT
    }

    private fun spawnObstaclePattern() {
        val spawnX = worldWidth + player.size * 2.2f
        val roll = Random.nextFloat()
        val unitSize = player.size * 1.15f

        when {
            elapsedTime > 6f && roll < 0.24f -> {
                // Tall orange pillar blocking 2 lanes (top+center or center+bottom), leaving 1 clear lane
                val coverTopPair = Random.nextBoolean()
                val pillarCenterY = if (coverTopPair) {
                    (laneYs[0] + laneYs[1]) * 0.5f
                } else {
                    (laneYs[1] + laneYs[2]) * 0.5f
                }
                val pillarHeight = laneSpread + unitSize * 1.05f
                obstacles.add(
                    Obstacle(
                        id = nextObstacleId++,
                        x = spawnX,
                        y = pillarCenterY,
                        baseY = pillarCenterY,
                        width = unitSize * 0.85f,
                        height = pillarHeight,
                        lane = if (coverTopPair) 0 else 2,
                        type = ObstacleType.ORANGE_PILLAR
                    )
                )
            }
            elapsedTime > 3f && roll < 0.56f -> {
                // Violet oscillating sweeper
                val startLane = 1
                obstacles.add(
                    Obstacle(
                        id = nextObstacleId++,
                        x = spawnX,
                        y = laneYs[startLane],
                        baseY = laneYs[startLane],
                        width = unitSize * 1.05f,
                        height = unitSize * 1.05f,
                        lane = startLane,
                        type = ObstacleType.VIOLET_SWEEPER,
                        phase = Random.nextFloat() * 6.28f
                    )
                )
            }
            else -> {
                // Red neon cube on a single lane (bias toward player's current lane to encourage exciting rewinds)
                val targetLane = if (Random.nextFloat() < 0.62f) {
                    player.lane
                } else {
                    Random.nextInt(LANE_COUNT)
                }
                obstacles.add(
                    Obstacle(
                        id = nextObstacleId++,
                        x = spawnX,
                        y = laneYs[targetLane],
                        baseY = laneYs[targetLane],
                        width = unitSize * 1.05f,
                        height = unitSize * 1.05f,
                        lane = targetLane,
                        type = ObstacleType.RED_CUBE
                    )
                )
            }
        }
    }

    private fun checkCollision(): Boolean {
        val pHalf = player.size * 0.40f // slightly forgiving arcade hitbox
        val pLeft = player.x - pHalf
        val pRight = player.x + pHalf
        val pTop = player.y - pHalf
        val pBottom = player.y + pHalf

        for (obs in obstacles) {
            val oHalfW = obs.width * 0.43f
            val oHalfH = obs.height * 0.43f
            val oLeft = obs.x - oHalfW
            val oRight = obs.x + oHalfW
            val oTop = obs.y - oHalfH
            val oBottom = obs.y + oHalfH

            if (pRight > oLeft && pLeft < oRight && pBottom > oTop && pTop < oBottom) {
                return true
            }
        }
        return false
    }

    private fun triggerGameOver() {
        status = GameStatus.GAME_OVER
        touchHeld = false
        screenShake = 18f

        if (score > bestScore) {
            bestScore = score
            isNewRecord = true
        }

        particles.emitExplosion(
            x = player.x,
            y = player.y,
            primaryColor = 0xFF00F0FF.toInt(),
            accentColor = 0xFFFF3366.toInt()
        )
        listener?.onCollisionGameOver(score, isNewRecord)
    }

    private fun pushHistorySnapshot(isCollided: Boolean) {
        val snap = GameSnapshot(
            playerLane = player.lane,
            playerY = player.y,
            playerTargetY = player.targetY,
            playerRotation = player.rotation,
            gameSpeed = gameSpeed,
            distance = distance,
            elapsedTime = elapsedTime,
            score = score,
            spawnTimer = spawnTimer,
            isCollided = isCollided,
            obstacles = obstacles.map { it.toSnapshot() }
        )
        historyBuffer[historyHead] = snap
        historyHead = (historyHead + 1) % MAX_HISTORY_FRAMES
        if (historyCount < MAX_HISTORY_FRAMES) {
            historyCount++
        }
    }

    private fun popHistorySnapshot(): GameSnapshot? {
        if (historyCount <= 0) return null
        historyHead = (historyHead - 1 + MAX_HISTORY_FRAMES) % MAX_HISTORY_FRAMES
        val snap = historyBuffer[historyHead]
        historyBuffer[historyHead] = null
        historyCount--
        return snap
    }

    private fun clearHistory() {
        for (i in historyBuffer.indices) {
            historyBuffer[i] = null
        }
        historyHead = 0
        historyCount = 0
    }

    fun getLaneYs(): FloatArray = laneYs

    fun getHistoryFillFraction(): Float = historyCount.toFloat() / MAX_HISTORY_FRAMES.toFloat()

    fun getHudState(): HudState {
        return HudState(
            status = status,
            score = score,
            bestScore = maxOf(bestScore, score),
            isNewRecord = isNewRecord,
            rewindEnergy = rewindEnergy,
            isRewinding = status == GameStatus.REWINDING,
            speedMultiplier = gameSpeed / maxOf(1f, baseSpeed),
            showHint = hintTimer > 0f
        )
    }
}
