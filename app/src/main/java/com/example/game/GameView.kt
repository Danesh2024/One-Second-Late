package com.example.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.abs

class GameView(
    context: Context,
    private val engine: GameEngine,
    private val onHudUpdated: (HudState) -> Unit
) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private val engineLock = Any()
    private var gameThread: Thread? = null
    @Volatile private var isRunning = false
    @Volatile private var isSurfaceReady = false
    @Volatile private var isLifecycleActive = true

    private var lastHudDispatchMs = 0L
    private var lastTouchY = 0f

    // Pre-allocated Paints for 60fps zero-GC rendering
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2200F0FF
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }
    private val lanePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x3800F0FF
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }
    private val laneActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55A855F7
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val playerGlowOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x3300F0FF
        style = Paint.Style.FILL
    }
    private val playerGlowMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x7700F0FF
        style = Paint.Style.FILL
    }
    private val playerCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00F0FF.toInt()
        style = Paint.Style.FILL
    }
    private val playerInnerHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFDDFEFF.toInt()
        style = Paint.Style.FILL
    }
    private val playerFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFA855F7.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val obstacleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val obstacleBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val obstacleCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rewindTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x26A855F7
        style = Paint.Style.FILL
    }
    private val rewindRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAA00F0FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val scanlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1E00F0FF
        strokeWidth = 2f
    }

    private val tempRect = RectF()
    private val diamondPath = Path()
    private var bgWidth = 0f
    private var bgHeight = 0f

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        isSurfaceReady = true
        startLoopIfReady()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        synchronized(engineLock) {
            engine.configureViewport(width.toFloat(), height.toFloat())
        }
        updateBackgroundShader(width.toFloat(), height.toFloat())
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        isSurfaceReady = false
        stopLoop()
    }

    fun onHostResume() {
        isLifecycleActive = true
        synchronized(engineLock) {
            engine.resume()
        }
        startLoopIfReady()
    }

    fun onHostPause() {
        isLifecycleActive = false
        synchronized(engineLock) {
            engine.pause()
            dispatchHudImmediate()
        }
        stopLoop()
    }

    fun startNewRun() {
        synchronized(engineLock) {
            if (width > 0 && height > 0) {
                engine.configureViewport(width.toFloat(), height.toFloat())
            }
            engine.startNewGame()
            dispatchHudImmediate()
        }
    }

    fun syncBestScore(bestScore: Int) {
        synchronized(engineLock) {
            engine.setBestScore(bestScore)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchY = event.y
                synchronized(engineLock) {
                    engine.onTouchDown()
                    dispatchHudImmediate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = event.y - lastTouchY
                lastTouchY = event.y
                synchronized(engineLock) {
                    engine.onTouchDrag(dy)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                synchronized(engineLock) {
                    engine.onTouchUp()
                    dispatchHudImmediate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startLoopIfReady() {
        if (!isSurfaceReady || !isLifecycleActive || isRunning) return
        isRunning = true
        gameThread = Thread(this, "OneSecondLateLoop").apply { start() }
    }

    private fun stopLoop() {
        isRunning = false
        val thread = gameThread
        gameThread = null
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(400)
            } catch (_: InterruptedException) {
            }
        }
    }

    override fun run() {
        var lastTimeNs = System.nanoTime()
        val targetFrameMs = 16L

        while (isRunning && isSurfaceReady) {
            val frameStartNs = System.nanoTime()
            val dt = (frameStartNs - lastTimeNs) / 1_000_000_000f
            lastTimeNs = frameStartNs

            synchronized(engineLock) {
                engine.step(dt)
            }

            renderFrame()

            val nowMs = System.currentTimeMillis()
            if (nowMs - lastHudDispatchMs >= 45L) {
                lastHudDispatchMs = nowMs
                val hud = synchronized(engineLock) { engine.getHudState() }
                post { onHudUpdated(hud) }
            }

            val elapsedMs = (System.nanoTime() - frameStartNs) / 1_000_000L
            val sleepMs = targetFrameMs - elapsedMs
            if (sleepMs > 1L) {
                try {
                    Thread.sleep(sleepMs)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun dispatchHudImmediate() {
        val hud = engine.getHudState()
        post { onHudUpdated(hud) }
    }

    private fun updateBackgroundShader(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        if (w == bgWidth && h == bgHeight) return
        bgWidth = w
        bgHeight = h
        bgPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h,
            intArrayOf(0xFF030712.toInt(), 0xFF091229.toInt(), 0xFF040816.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun renderFrame() {
        val surfaceHolder = holder
        if (!surfaceHolder.surface.isValid) return

        var canvas: Canvas? = null
        try {
            canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                surfaceHolder.lockHardwareCanvas()
            } else {
                surfaceHolder.lockCanvas()
            }
            if (canvas != null) {
                synchronized(engineLock) {
                    drawScene(canvas)
                }
            }
        } catch (_: Throwable) {
            // Surface may be tearing down during rotation/navigation
        } finally {
            if (canvas != null) {
                try {
                    surfaceHolder.unlockCanvasAndPost(canvas)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun drawScene(canvas: Canvas) {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        if (w <= 0f || h <= 0f) return
        updateBackgroundShader(w, h)

        canvas.save()

        // Screen shake on collision
        if (engine.screenShake > 0.2f) {
            val sx = ((Math.random().toFloat() - 0.5f) * 2f) * engine.screenShake
            val sy = ((Math.random().toFloat() - 0.5f) * 2f) * engine.screenShake
            canvas.translate(sx, sy)
        }

        // 1. Deep dark space background
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 2. Parallax starfield & cyber grid
        drawBackgroundGridAndStars(canvas, w, h)

        // 3. Neon 3-lane track rails
        val laneYs = engine.getLaneYs()
        for (i in laneYs.indices) {
            val y = laneYs[i]
            val paint = if (i == engine.player.lane && engine.status == GameStatus.REWINDING) {
                laneActivePaint
            } else {
                lanePaint
            }
            canvas.drawLine(0f, y, w, y, paint)
        }

        // 4. Particles (behind player/obstacles)
        drawParticles(canvas)

        // 5. Obstacles
        for (obs in engine.obstacles) {
            drawObstacle(canvas, obs)
        }

        // 6. Player trail & glowing square
        if (engine.status != GameStatus.GAME_OVER) {
            drawPlayer(canvas)
        }

        // 7. Rewind visual overlay (tint, concentric time rings, scanlines)
        if (engine.status == GameStatus.REWINDING || engine.rewindFlash > 0.05f) {
            drawRewindOverlay(canvas, w, h)
        }

        canvas.restore()
    }

    private fun drawBackgroundGridAndStars(canvas: Canvas, w: Float, h: Float) {
        val scroll = engine.backgroundScroll
        val cellSize = minOf(w, h) * 0.12f
        if (cellSize > 10f) {
            val offsetX = ((scroll * 0.35f) % cellSize + cellSize) % cellSize
            var x = -offsetX
            while (x < w) {
                canvas.drawLine(x, h * 0.2f, x, h * 0.84f, gridPaint)
                x += cellSize
            }
        }

        // Deterministic star particles scrolling at slow parallax
        for (i in 0 until 24) {
            val seedX = ((i * 197 + 43) % 1000) / 1000f
            val seedY = ((i * 353 + 71) % 1000) / 1000f
            val parallax = 0.08f + (i % 4) * 0.04f
            val sx = ((seedX * w - scroll * parallax) % w + w) % w
            val sy = seedY * h
            starPaint.color = if (i % 5 == 0) 0x55A855F7 else 0x4400F0FF
            canvas.drawCircle(sx, sy, 1.5f + (i % 3), starPaint)
        }
    }

    private fun drawPlayer(canvas: Canvas) {
        val p = engine.player
        val isRewind = engine.status == GameStatus.REWINDING
        val isPhase = p.phaseGlowTimer > 0f

        // Trail squares fading behind player
        for (i in p.trailCount - 1 downTo 1) {
            val frac = 1f - (i.toFloat() / p.trailCount.toFloat())
            val alpha = (frac * 115f).toInt().coerceIn(0, 255)
            val baseRgb = if (isRewind || isPhase) 0x00A855F7 else 0x0000F0FF
            trailPaint.color = (alpha shl 24) or baseRgb
            val tHalf = p.size * 0.42f * frac
            tempRect.set(
                p.trailX[i] - tHalf,
                p.trailY[i] - tHalf,
                p.trailX[i] + tHalf,
                p.trailY[i] + tHalf
            )
            canvas.drawRoundRect(tempRect, tHalf * 0.35f, tHalf * 0.35f, trailPaint)
        }

        canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.rotation)

        val half = p.size * 0.5f
        val corner = p.size * 0.22f

        // Outer neon halo
        playerGlowOuterPaint.color = if (isRewind || isPhase) 0x3AA855F7 else 0x3300F0FF
        tempRect.set(-half * 1.58f, -half * 1.58f, half * 1.58f, half * 1.58f)
        canvas.drawRoundRect(tempRect, corner * 1.6f, corner * 1.6f, playerGlowOuterPaint)

        // Mid glow
        playerGlowMidPaint.color = if (isRewind || isPhase) 0x77A855F7 else 0x7700F0FF
        tempRect.set(-half * 1.24f, -half * 1.24f, half * 1.24f, half * 1.24f)
        canvas.drawRoundRect(tempRect, corner * 1.2f, corner * 1.2f, playerGlowMidPaint)

        // Main neon square body
        playerCorePaint.color = if (isRewind) 0xFF38BDF8.toInt() else 0xFF00F0FF.toInt()
        tempRect.set(-half, -half, half, half)
        canvas.drawRoundRect(tempRect, corner, corner, playerCorePaint)

        // Bright inner core
        tempRect.set(-half * 0.46f, -half * 0.46f, half * 0.46f, half * 0.46f)
        canvas.drawRoundRect(tempRect, corner * 0.5f, corner * 0.5f, playerInnerHighlightPaint)

        // Temporal accent ring when phase-shifting or rewinding
        if (isRewind || isPhase) {
            tempRect.set(-half * 1.35f, -half * 1.35f, half * 1.35f, half * 1.35f)
            canvas.drawRoundRect(tempRect, corner * 1.4f, corner * 1.4f, playerFramePaint)
        }

        canvas.restore()
    }

    private fun drawObstacle(canvas: Canvas, obs: Obstacle) {
        val hw = obs.width * 0.5f
        val hh = obs.height * 0.5f
        val radius = minOf(hw, hh) * 0.28f

        when (obs.type) {
            ObstacleType.RED_CUBE -> {
                obstacleGlowPaint.color = 0x3AFF3366
                tempRect.set(obs.x - hw * 1.38f, obs.y - hh * 1.38f, obs.x + hw * 1.38f, obs.y + hh * 1.38f)
                canvas.drawRoundRect(tempRect, radius * 1.4f, radius * 1.4f, obstacleGlowPaint)

                obstacleBodyPaint.color = 0xFFFF3366.toInt()
                tempRect.set(obs.x - hw, obs.y - hh, obs.x + hw, obs.y + hh)
                canvas.drawRoundRect(tempRect, radius, radius, obstacleBodyPaint)

                tempRect.set(obs.x - hw * 0.4f, obs.y - hh * 0.4f, obs.x + hw * 0.4f, obs.y + hh * 0.4f)
                canvas.drawRoundRect(tempRect, radius * 0.5f, radius * 0.5f, obstacleCorePaint)
            }
            ObstacleType.VIOLET_SWEEPER -> {
                // Draw glowing diamond
                obstacleGlowPaint.color = 0x44C026D3
                drawDiamond(canvas, obs.x, obs.y, hw * 1.42f, hh * 1.42f, obstacleGlowPaint)

                obstacleBodyPaint.color = 0xFFC026D3.toInt()
                drawDiamond(canvas, obs.x, obs.y, hw * 1.05f, hh * 1.05f, obstacleBodyPaint)

                drawDiamond(canvas, obs.x, obs.y, hw * 0.42f, hh * 0.42f, obstacleCorePaint)
            }
            ObstacleType.ORANGE_PILLAR -> {
                obstacleGlowPaint.color = 0x3DFF7A00
                tempRect.set(obs.x - hw * 1.45f, obs.y - hh * 1.08f, obs.x + hw * 1.45f, obs.y + hh * 1.08f)
                canvas.drawRoundRect(tempRect, radius * 1.3f, radius * 1.3f, obstacleGlowPaint)

                obstacleBodyPaint.color = 0xFFFF7A00.toInt()
                tempRect.set(obs.x - hw, obs.y - hh, obs.x + hw, obs.y + hh)
                canvas.drawRoundRect(tempRect, radius, radius, obstacleBodyPaint)

                // Bright energy beam inside pillar
                tempRect.set(obs.x - hw * 0.28f, obs.y - hh * 0.85f, obs.x + hw * 0.28f, obs.y + hh * 0.85f)
                canvas.drawRoundRect(tempRect, radius * 0.4f, radius * 0.4f, obstacleCorePaint)
            }
        }
    }

    private fun drawDiamond(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, paint: Paint) {
        diamondPath.reset()
        diamondPath.moveTo(cx, cy - ry)
        diamondPath.lineTo(cx + rx, cy)
        diamondPath.lineTo(cx, cy + ry)
        diamondPath.lineTo(cx - rx, cy)
        diamondPath.close()
        canvas.drawPath(diamondPath, paint)
    }

    private fun drawParticles(canvas: Canvas) {
        for (p in engine.particles.items) {
            if (!p.active) continue
            val alpha = (p.alphaFraction * 255f).toInt().coerceIn(0, 255)
            particlePaint.color = (alpha shl 24) or (p.color and 0x00FFFFFF)
            canvas.drawCircle(p.x, p.y, p.size * (0.4f + 0.6f * p.alphaFraction), particlePaint)
        }
    }

    private fun drawRewindOverlay(canvas: Canvas, w: Float, h: Float) {
        val intensity = if (engine.status == GameStatus.REWINDING) 1f else engine.rewindFlash
        val tintAlpha = (intensity * 42f).toInt().coerceIn(0, 255)
        rewindTintPaint.color = (tintAlpha shl 24) or 0x00A855F7
        canvas.drawRect(0f, 0f, w, h, rewindTintPaint)

        // Subtle scanlines during rewind
        val lineAlpha = (intensity * 45f).toInt().coerceIn(0, 255)
        scanlinePaint.color = (lineAlpha shl 24) or 0x0000F0FF
        val step = 18f
        val shift = abs(engine.backgroundScroll * 0.25f) % step
        var y = shift
        while (y < h) {
            canvas.drawLine(0f, y, w, y, scanlinePaint)
            y += step
        }

        // Expanding temporal ring around player
        val pulse = (1f - engine.getHistoryFillFraction()) * 90f
        val radius = engine.player.size * 1.15f + (pulse % 55f)
        val ringAlpha = (intensity * 190f).toInt().coerceIn(0, 255)
        rewindRingPaint.color = (ringAlpha shl 24) or 0x0000F0FF
        canvas.drawCircle(engine.player.x, engine.player.y, radius, rewindRingPaint)
    }
}
