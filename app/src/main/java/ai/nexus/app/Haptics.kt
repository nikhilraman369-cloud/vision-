package ai.nexus.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Jarvis never speaks. You feel it instead, with the phone's richest haptics where it has them (Android 11+ primitives:
 * a rising "inhale" when it starts listening, crisp ticks when it understood, a satisfying click when done, a low
 * double thud when it couldn't), and plain buzzes elsewhere.
 */
class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") context.sys<Vibrator>()

    private fun play(timings: LongArray, amps: IntArray) {
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(timings, amps, -1)) }
    }

    /** Plays a composition when every primitive in it is supported; false means use the plain buzz. */
    private fun compose(vararg parts: Triple<Int, Float, Int>): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val v = vibrator ?: return false
        val ids = parts.map { it.first }.distinct().toIntArray()
        if (!runCatching { v.areAllPrimitivesSupported(*ids) }.getOrDefault(false)) return false
        return runCatching {
            val c = VibrationEffect.startComposition()
            parts.forEach { (id, scale, delay) -> c.addPrimitive(id, scale, delay) }
            v.vibrate(c.compose()); true
        }.getOrDefault(false)
    }

    private val rise get() = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
    private val tickP get() = VibrationEffect.Composition.PRIMITIVE_TICK
    private val lowTick get() = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
    private val click get() = VibrationEffect.Composition.PRIMITIVE_CLICK
    private val thud get() = VibrationEffect.Composition.PRIMITIVE_THUD

    /** Listening started: a short rising inhale. */
    fun listen() { if (!compose(Triple(rise, 0.55f, 0), Triple(tickP, 0.5f, 10))) play(longArrayOf(0, 18), intArrayOf(0, 160)) }
    /** Listening stopped, working on it: two crisp ticks. */
    fun heard() { if (!compose(Triple(tickP, 0.7f, 0), Triple(tickP, 1f, 55))) play(longArrayOf(0, 14, 60, 14), intArrayOf(0, 120, 0, 120)) }
    /** Done: a soft swell into a firm click. */
    fun success() { if (!compose(Triple(rise, 0.3f, 0), Triple(click, 1f, 30))) play(longArrayOf(0, 26, 70, 34), intArrayOf(0, 180, 0, 255)) }
    /** Couldn't do it: two low thuds. */
    fun fail() { if (!compose(Triple(thud, 1f, 0), Triple(thud, 0.9f, 110))) play(longArrayOf(0, 40, 70, 40, 70, 40), intArrayOf(0, 255, 0, 255, 0, 255)) }
    /** A light touch: a countdown before sending, a choice to make. */
    fun tick() { if (!compose(Triple(lowTick, 0.8f, 0))) play(longArrayOf(0, 10), intArrayOf(0, 90)) }
}
