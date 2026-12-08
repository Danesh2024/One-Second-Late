package com.example.game

import kotlin.math.sin

enum class ObstacleType {
    RED_CUBE,
    VIOLET_SWEEPER,
    ORANGE_PILLAR
}

class Obstacle(
    val id: Int,
    var x: Float,
    var y: Float,
    val baseY: Float,
    val width: Float,
    val height: Float,
    val lane: Int,
    val type: ObstacleType,
    var phase: Float = 0f
) {
    fun update(dt: Float, speed: Float, laneSpread: Float) {
        x -= speed * dt
        if (type == ObstacleType.VIOLET_SWEEPER) {
            phase += dt * 3.2f
            y = baseY + sin(phase) * (laneSpread * 0.72f)
        }
    }

    fun toSnapshot(): ObstacleSnapshot {
        return ObstacleSnapshot(
            id = id,
            x = x,
            y = y,
            baseY = baseY,
            width = width,
            height = height,
            lane = lane,
            type = type,
            phase = phase
        )
    }

    companion object {
        fun fromSnapshot(snap: ObstacleSnapshot): Obstacle {
            return Obstacle(
                id = snap.id,
                x = snap.x,
                y = snap.y,
                baseY = snap.baseY,
                width = snap.width,
                height = snap.height,
                lane = snap.lane,
                type = snap.type,
                phase = snap.phase
            )
        }
    }
}
