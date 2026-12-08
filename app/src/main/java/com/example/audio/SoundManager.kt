package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.R
import com.example.data.SettingsManager

class SoundManager(
    context: Context,
    private val settingsManager: SettingsManager
) {
    private val appContext = context.applicationContext
    private var soundPool: SoundPool? = null
    private var startSoundId: Int = 0
    private var rewindSoundId: Int = 0
    private var collisionSoundId: Int = 0
    private var newRecordSoundId: Int = 0
    private var isReleased: Boolean = false

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    init {
        initSoundPool()
    }

    private fun initSoundPool() {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
            startSoundId = pool.load(appContext, R.raw.sfx_start, 1)
            rewindSoundId = pool.load(appContext, R.raw.sfx_rewind, 1)
            collisionSoundId = pool.load(appContext, R.raw.sfx_collision, 1)
            newRecordSoundId = pool.load(appContext, R.raw.sfx_new_record, 1)
            soundPool = pool
        } catch (_: Throwable) {
            soundPool = null
        }
    }

    fun playStart() {
        playSfx(startSoundId, volume = 0.75f, rate = 1.0f)
    }

    fun playRewind() {
        playSfx(rewindSoundId, volume = 0.8f, rate = 1.0f)
        vibrate(durationMs = 28L, amplitude = 90)
    }

    fun playCollision() {
        playSfx(collisionSoundId, volume = 0.95f, rate = 1.0f)
        vibrate(durationMs = 110L, amplitude = 200)
    }

    fun playNewRecord() {
        playSfx(newRecordSoundId, volume = 0.85f, rate = 1.0f)
        vibrate(durationMs = 45L, amplitude = 120)
    }

    private fun playSfx(soundId: Int, volume: Float, rate: Float) {
        if (isReleased || !settingsManager.settings.value.soundEnabled) return
        val pool = soundPool ?: return
        if (soundId != 0) {
            try {
                pool.play(soundId, volume, volume, 1, 0, rate)
            } catch (_: Throwable) {
                // Ignore playback issues on constrained devices
            }
        }
    }

    private fun vibrate(durationMs: Long, amplitude: Int) {
        if (isReleased || !settingsManager.settings.value.vibrationEnabled) return
        val vib = vibrator ?: return
        try {
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        } catch (_: Throwable) {
            // Ignore vibration failures
        }
    }

    fun release() {
        isReleased = true
        try {
            soundPool?.release()
        } catch (_: Throwable) {
        } finally {
            soundPool = null
        }
    }
}
