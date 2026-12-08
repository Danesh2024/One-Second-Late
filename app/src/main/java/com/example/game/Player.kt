package com.example.game

import kotlin.math.abs

class Player {
    var x: Float = 0f
    var y: Float = 0f
    var targetY: Float = 0f
    var size: Float = 44f
    var lane: Int = 1 // 0 = Top, 1 = Center, 2 = Bottom
    var rotation: Float = 0f
    var phaseGlowTimer: Float = 0f

    // Trail positions for glowing neon tail
    private val trailCapacity = 14
    val trailX = FloatArray(trailCapacity)
    val trailY = FloatArray(trailCapacity)
    var trailCount: Int = 0

    fun reset(startX: Float, laneY: Float, playerSize: Float) {
        x = startX
        y = laneY
        targetY = laneY
        size = playerSize
        lane = 1
        rotation = 0f
        phaseGlowTimer = 0f
        trailCount = 0
        for (i in 0 until trailCapacity) {
            trailX[i] = startX
            trailY[i] = laneY
        }
    }

    fun updateForward(dt: Float, speed: Float, isRewinding: Boolean) {
        if (!isRewinding) {
            val dy = targetY - y
            if (abs(dy) > 0.5f) {
                y += dy * minOf(1f, dt * 18f)
            } else {
                y = targetY
            }
            rotation = (rotation + dt * (110f + speed * 0.08f)) % 360f
            if (phaseGlowTimer > 0f) {
                phaseGlowTimer = maxOf(0f, phaseGlowTimer - dt)
            }
        }
        recordTrailPoint(x, y)
    }

    fun shiftTrailOnScroll(dx: Float) {
        for (i in 0 until trailCount) {
            trailX[i] -= dx
        }
    }

    private fun recordTrailPoint(px: Float, py: Float) {
        for (i in minOf(trailCount, trailCapacity - 1) downTo 1) {
            trailX[i] = trailX[i - 1]
            trailY[i] = trailY[i - 1]
        }
        trailX[0] = px
        trailY[0] = py
        if (trailCount < trailCapacity) {
            trailCount++
        }
    }
}
