package ai.nexus.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Jarvis never speaks. You feel it instead: a tick when it starts listening, two when it stops, a pulse when done. */
class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    private fun play(timings: LongArray, amps: IntArray) {
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(timings, amps, -1)) }
    }

    /** Listening started. */
    fun listen() = play(longArrayOf(0, 18), intArrayOf(0, 160))
    /** Listening stopped, working on it. */
    fun heard() = play(longArrayOf(0, 14, 60, 14), intArrayOf(0, 120, 0, 120))
    /** Done. */
    fun success() = play(longArrayOf(0, 26, 70, 34), intArrayOf(0, 180, 0, 255))
    /** Couldn't do it. */
    fun fail() = play(longArrayOf(0, 40, 70, 40, 70, 40), intArrayOf(0, 255, 0, 255, 0, 255))
    /** A light touch: a countdown before sending, a choice to make. */
    fun tick() = play(longArrayOf(0, 10), intArrayOf(0, 90))
}
