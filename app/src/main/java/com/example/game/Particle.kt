package com.example.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class Particle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var life: Float = 0f
    var maxLife: Float = 1f
    var size: Float = 4f
    var color: Int = 0xFF00F0FF.toInt()

    fun spawn(
        px: Float,
        py: Float,
        velX: Float,
        velY: Float,
        duration: Float,
        radius: Float,
        argb: Int
    ) {
        active = true
        x = px
        y = py
        vx = velX
        vy = velY
        life = duration
        maxLife = duration
        size = radius
        color = argb
    }

    fun update(dt: Float) {
        if (!active) return
        x += vx * dt
        y += vy * dt
        vx *= 0.96f
        vy *= 0.96f
        life -= dt
        if (life <= 0f) {
            active = false
        }
    }

    val alphaFraction: Float
        get() = if (maxLife > 0f) (life / maxLife).coerceIn(0f, 1f) else 0f
}

class ParticlePool(private val capacity: Int = 180) {
    val items = Array(capacity) { Particle() }
    private var cursor = 0

    fun clear() {
        for (p in items) {
            p.active = false
        }
    }

    fun emitTrail(x: Float, y: Float, speed: Float, color: Int) {
        val p = nextSlot()
        val vy = (Random.nextFloat() - 0.5f) * 60f
        p.spawn(
            px = x,
            py = y + (Random.nextFloat() - 0.5f) * 14f,
            velX = -speed * 0.35f - Random.nextFloat() * 40f,
            velY = vy,
            duration = 0.28f + Random.nextFloat() * 0.16f,
            radius = 3f + Random.nextFloat() * 3.5f,
            argb = color
        )
    }

    fun emitRewindSpark(x: Float, y: Float, color: Int) {
        val p = nextSlot()
        val angle = Random.nextFloat() * (Math.PI.toFloat() * 2f)
        val spd = 60f + Random.nextFloat() * 140f
        p.spawn(
            px = x,
            py = y,
            velX = cos(angle) * spd,
            velY = sin(angle) * spd,
            duration = 0.24f + Random.nextFloat() * 0.18f,
            radius = 3.5f + Random.nextFloat() * 3f,
            argb = color
        )
    }

    fun emitExplosion(x: Float, y: Float, primaryColor: Int, accentColor: Int) {
        for (i in 0 until 34) {
            val p = nextSlot()
            val angle = Random.nextFloat() * (Math.PI.toFloat() * 2f)
            val spd = 120f + Random.nextFloat() * 420f
            val color = if (i % 2 == 0) primaryColor else accentColor
            p.spawn(
                px = x,
                py = y,
                velX = cos(angle) * spd,
                velY = sin(angle) * spd,
                duration = 0.45f + Random.nextFloat() * 0.45f,
                radius = 4f + Random.nextFloat() * 6f,
                argb = color
            )
        }
    }

    fun update(dt: Float) {
        for (p in items) {
            if (p.active) p.update(dt)
        }
    }

    private fun nextSlot(): Particle {
        val p = items[cursor]
        cursor = (cursor + 1) % capacity
        return p
    }
}
