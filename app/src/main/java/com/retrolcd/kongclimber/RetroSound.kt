package com.retrolcd.kongclimber

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** Short, original synthesized LCD-game sound effects. */
class RetroSound(context: Context) {
    enum class Effect {
        JUMP,
        BARREL,
        CLIMB,
        CRANE,
        CUT,
        HIT,
        WIN,
        EXTRA_LIFE
    }

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(5)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundIds = mapOf(
        Effect.JUMP to pool.load(context, R.raw.jump, 1),
        Effect.BARREL to pool.load(context, R.raw.barrel, 1),
        Effect.CLIMB to pool.load(context, R.raw.climb, 1),
        Effect.CRANE to pool.load(context, R.raw.crane, 1),
        Effect.CUT to pool.load(context, R.raw.cut, 1),
        Effect.HIT to pool.load(context, R.raw.hit, 1),
        Effect.WIN to pool.load(context, R.raw.win, 1),
        Effect.EXTRA_LIFE to pool.load(context, R.raw.extra_life, 1)
    )

    @Volatile
    private var muted = false

    fun play(effect: Effect) {
        if (muted) return
        val soundId = soundIds[effect] ?: return
        pool.play(soundId, 0.8f, 0.8f, 1, 0, 1f)
    }

    /** Toggles mute and returns true when sound is enabled. */
    fun toggleMute(): Boolean {
        muted = !muted
        return !muted
    }

    fun release() {
        pool.release()
    }
}
