package ai.nexus.core.voice

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Jarvis's voice character: the same studio chain on every sentence, whatever engine spoke it.
 *
 *  1. trim the engine's silence (sound starts sooner, pauses stay even)
 *  2. optional pitch drop with the length kept (a calmer, deeper voice)
 *  3. EQ: rumble cut, less "boxy" low-mids, more presence and air (clear on a phone speaker)
 *  4. gentle compression (soft words stay audible, loud ones don't blare)
 *  5. a very small "room" so it sounds like a presence, not a phone call
 *  6. level to a steady loudness, a peak limiter (never clips), click-free fades
 *
 * Pure Kotlin on float samples in [-1, 1]; a sentence takes a few milliseconds.
 */
object JarvisFx {

    /** How one voice is shaped. [pitch] < 1 lowers the voice; the engine is asked to speak 1/pitch faster so the pace stays. */
    data class Profile(
        val pitch: Float = 1f,
        val pace: Float = 1f,
        val highPassHz: Float = 85f,
        val lowMidDb: Float = -2.5f,
        val presenceDb: Float = 3f,
        val airDb: Float = 2f,
        val room: Float = 0.07f,
        val compressRatio: Float = 2.8f,
        val targetDb: Float = -17f,
    ) {
        /** Speed to ask the engine for, so that after the pitch drop the pace is [pace] × [userSpeed]. */
        fun engineSpeed(userSpeed: Float) = (userSpeed * pace / pitch).coerceIn(0.5f, 2.5f)
    }

    /** The built-in voice (Piper "Alan", British male): already deep, so no pitch change; a touch brisker. */
    val INSTANT = Profile(pitch = 1f, pace = 1.06f)

    /** The optional natural voice (Kokoro "George", British male): a little higher, so 1.25 semitones lower. */
    val NATURAL = Profile(pitch = 0.93f, pace = 1.0f, presenceDb = 2.5f, airDb = 1.5f, room = 0.06f)

    /** The optional female voice (Kokoro "Emma", British): her own pitch, a softer top end. */
    val FEMALE = Profile(pitch = 1f, pace = 1.0f, highPassHz = 110f, lowMidDb = -1.5f, presenceDb = 2f, airDb = 1f, room = 0.06f)

    /** Profile by name ("instant" | "natural" | "female"); anything else gets [INSTANT]. */
    fun profile(name: String?): Profile = when (name) { "natural" -> NATURAL; "female" -> FEMALE; else -> INSTANT }

    /**
     * Silence before the first sentence. Bluetooth earbuds sleep between sounds and swallow the first
     * syllable while the link wakes up, so they get a longer lead-in.
     */
    fun leadInMs(bluetooth: Boolean): Int = if (bluetooth) 160 else 30

    /** Pause after a chunk, by how it ends: full stop / question, comma-style split, or nothing (last chunk). */
    fun pauseMs(chunk: String, last: Boolean): Int = when {
        last -> 0
        chunk.trimEnd().endsWith(",") || chunk.trimEnd().endsWith(";") || chunk.trimEnd().endsWith(":") -> 90
        else -> 170
    }

    /** Runs the whole chain. Returns a new array (input untouched). */
    fun process(input: FloatArray, sampleRate: Int, p: Profile, pauseAfterMs: Int = 0, trim: Boolean = true): FloatArray {
        if (input.isEmpty()) return input
        var x = if (trim) trimSilence(input, sampleRate) else input.copyOf()
        if (x.isEmpty()) return x
        if (abs(p.pitch - 1f) > 0.005f) x = stretch(x, 1.0 / p.pitch)
        x = Biquad.highPass(sampleRate, p.highPassHz, 0.707f).run(x)
        if (p.lowMidDb != 0f) x = Biquad.peaking(sampleRate, 280f, p.lowMidDb, 1.1f).run(x)
        if (p.presenceDb != 0f) x = Biquad.peaking(sampleRate, 3200f, p.presenceDb, 0.9f).run(x)
        if (p.airDb != 0f) x = Biquad.highShelf(sampleRate, min(7500f, sampleRate * 0.36f), p.airDb).run(x)
        x = compress(x, sampleRate, thresholdDb = -22f, ratio = p.compressRatio)
        // Room tail: room for the reflections to ring out, then the pause.
        val tail = if (p.room > 0f) (0.12f * sampleRate).toInt() else 0
        if (p.room > 0f) x = room(x.copyOf(x.size + tail), sampleRate, p.room)
        x = normalize(x, p.targetDb)
        x = limit(x, sampleRate, ceiling = 0.89f)
        fade(x, sampleRate, inMs = 4f, outMs = 14f)
        if (pauseAfterMs > 0) x = x.copyOf(x.size + pauseAfterMs * sampleRate / 1000)
        return x
    }

    // ------------------------------------------------------------ pieces (public for tests)

    /** Cuts leading/trailing silence below [thresholdDb] (relative to full scale), keeping [keepMs] of lead-in/out. */
    fun trimSilence(x: FloatArray, sr: Int, thresholdDb: Float = -48f, keepMs: Float = 25f): FloatArray {
        val thr = 10f.pow(thresholdDb / 20f)
        val win = max(1, sr / 200) // 5 ms windows
        fun loud(i: Int): Boolean {
            var s = 0f; var n = 0; var k = i
            while (k < min(x.size, i + win)) { s += x[k] * x[k]; n++; k++ }
            return n > 0 && sqrt(s / n) > thr
        }
        var start = 0
        while (start < x.size && !loud(start)) start += win
        if (start >= x.size) return FloatArray(0)
        var end = x.size - 1
        while (end > start && !loud(max(0, end - win))) end -= win
        val keep = (keepMs * sr / 1000f).toInt()
        val a = max(0, start - keep); val b = min(x.size, end + keep)
        return x.copyOfRange(a, b)
    }

    /** Time-stretch by [factor] (> 1 = longer) with cubic interpolation. Played at the same rate, pitch drops by 1/factor. */
    fun stretch(x: FloatArray, factor: Double): FloatArray {
        val n = max(1, (x.size * factor).toInt())
        val out = FloatArray(n)
        val step = 1.0 / factor
        for (i in 0 until n) {
            val pos = i * step
            val k = pos.toInt(); val t = (pos - k).toFloat()
            val y0 = x[(k - 1).coerceIn(0, x.size - 1)]; val y1 = x[k.coerceIn(0, x.size - 1)]
            val y2 = x[(k + 1).coerceIn(0, x.size - 1)]; val y3 = x[(k + 2).coerceIn(0, x.size - 1)]
            // Catmull-Rom
            out[i] = 0.5f * ((2 * y1) + (-y0 + y2) * t + (2 * y0 - 5 * y1 + 4 * y2 - y3) * t * t + (-y0 + 3 * y1 - 3 * y2 + y3) * t * t * t)
        }
        return out
    }

    /** Feed-forward soft-knee compressor with smoothed gain; makeup is handled by [normalize]. */
    fun compress(x: FloatArray, sr: Int, thresholdDb: Float, ratio: Float, kneeDb: Float = 8f, attackMs: Float = 6f, releaseMs: Float = 90f): FloatArray {
        val out = FloatArray(x.size)
        val att = exp(-1.0 / (attackMs * 0.001 * sr)).toFloat()
        val rel = exp(-1.0 / (releaseMs * 0.001 * sr)).toFloat()
        var env = 0f
        var gainDbSmooth = 0f
        for (i in x.indices) {
            val a = abs(x[i])
            env = if (a > env) att * env + (1 - att) * a else rel * env + (1 - rel) * a
            val lvl = if (env > 1e-6f) 20f * log10(env) else -120f
            val over = lvl - thresholdDb
            val gr = when {
                over <= -kneeDb / 2 -> 0f
                over >= kneeDb / 2 -> over * (1f / ratio - 1f)
                else -> (1f / ratio - 1f) * (over + kneeDb / 2).pow(2) / (2 * kneeDb)
            }
            gainDbSmooth = if (gr < gainDbSmooth) att * gainDbSmooth + (1 - att) * gr else rel * gainDbSmooth + (1 - rel) * gr
            out[i] = x[i] * 10f.pow(gainDbSmooth / 20f)
        }
        return out
    }

    /** A small, bright room: a few early reflections plus a short diffuse tail, mixed in at [wet]. In place, returns [x]. */
    fun room(x: FloatArray, sr: Int, wet: Float): FloatArray {
        val dry = x.copyOf()
        val taps = intArrayOf(7, 11, 17, 23, 31).map { it * sr / 1000 }
        val gains = floatArrayOf(0.55f, 0.42f, 0.33f, 0.25f, 0.18f)
        val er = FloatArray(x.size)
        for (i in x.indices) {
            var s = 0f
            for (k in taps.indices) { val j = i - taps[k]; if (j >= 0) s += dry[j] * gains[k] }
            er[i] = s
        }
        // Diffuse tail: two damped combs (~0.4 s decay) through two Schroeder all-pass filters.
        val c1 = comb(dry, sr * 29 / 1000, 0.62f, 0.35f)
        val c2 = comb(dry, sr * 37 / 1000, 0.58f, 0.35f)
        val mix = FloatArray(x.size) { 0.5f * (c1[it] + c2[it]) }
        val tail = allPass(allPass(mix, sr * 5 / 1000, 0.6f), sr * 17 / 10000, 0.6f)
        for (i in x.indices) x[i] = dry[i] + wet * (0.7f * er[i] + 0.5f * tail[i])
        return x
    }

    private fun comb(x: FloatArray, d: Int, feedback: Float, damp: Float): FloatArray {
        val out = FloatArray(x.size); val buf = FloatArray(max(1, d)); var idx = 0; var lp = 0f
        for (i in x.indices) {
            val y = buf[idx]
            lp = y * (1 - damp) + lp * damp
            buf[idx] = x[i] + lp * feedback
            idx = (idx + 1) % buf.size
            out[i] = y
        }
        return out
    }

    private fun allPass(x: FloatArray, d: Int, g: Float): FloatArray {
        val out = FloatArray(x.size); val buf = FloatArray(max(1, d)); var idx = 0
        for (i in x.indices) {
            val b = buf[idx]
            val y = -g * x[i] + b
            buf[idx] = x[i] + g * y
            idx = (idx + 1) % buf.size
            out[i] = y
        }
        return out
    }

    /** Scales to [targetDb] RMS over the voiced part (quiet gaps don't count). */
    fun normalize(x: FloatArray, targetDb: Float): FloatArray {
        val win = 480
        var sum = 0.0; var n = 0
        var i = 0
        while (i < x.size) {
            var s = 0.0; var m = 0
            var k = i
            while (k < min(x.size, i + win)) { s += x[k].toDouble() * x[k]; m++; k++ }
            val rms = sqrt(s / max(1, m))
            if (rms > 0.01) { sum += s; n += m }
            i += win
        }
        if (n == 0) return x
        val rms = sqrt(sum / n)
        val gain = (10.0.pow(targetDb / 20.0) / rms).coerceIn(0.25, 8.0).toFloat()
        return FloatArray(x.size) { x[it] * gain }
    }

    /** Look-ahead peak limiter: no sample ever exceeds [ceiling], without the crunch of hard clipping. */
    fun limit(x: FloatArray, sr: Int, ceiling: Float = 0.89f, lookMs: Float = 3f, releaseMs: Float = 60f): FloatArray {
        val look = max(1, (lookMs * sr / 1000).toInt())
        val rel = exp(-1.0 / (releaseMs * 0.001 * sr)).toFloat()
        val need = FloatArray(x.size)
        // Gain each sample needs, spread backwards over the look-ahead window.
        for (i in x.indices) {
            val a = abs(x[i]); val g = if (a > ceiling) ceiling / a else 1f
            if (g < 1f) { var k = max(0, i - look); while (k <= i) { if (g < (if (need[k] == 0f) 1f else need[k])) need[k] = g; k++ } }
        }
        val out = FloatArray(x.size)
        var gain = 1f
        for (i in x.indices) {
            val target = if (need[i] == 0f) 1f else need[i]
            gain = if (target < gain) target else rel * gain + (1 - rel) * target
            out[i] = (x[i] * gain).coerceIn(-ceiling, ceiling)
        }
        return out
    }

    /** Raised-cosine fades so chunks never click. In place. */
    fun fade(x: FloatArray, sr: Int, inMs: Float, outMs: Float) {
        val a = min(x.size / 2, (inMs * sr / 1000).toInt())
        val b = min(x.size / 2, (outMs * sr / 1000).toInt())
        for (i in 0 until a) x[i] *= (0.5 - 0.5 * cos(PI * i / a)).toFloat()
        for (i in 0 until b) x[x.size - 1 - i] *= (0.5 - 0.5 * cos(PI * i / b)).toFloat()
    }

    fun peak(x: FloatArray): Float { var m = 0f; for (v in x) m = max(m, abs(v)); return m }

    fun rmsDb(x: FloatArray): Float {
        if (x.isEmpty()) return -120f
        var s = 0.0; for (v in x) s += v.toDouble() * v
        val r = sqrt(s / x.size)
        return if (r < 1e-9) -120f else (20 * log10(r)).toFloat()
    }

    /** RBJ cookbook biquads (Direct Form I). */
    class Biquad private constructor(private val b0: Float, private val b1: Float, private val b2: Float, private val a1: Float, private val a2: Float) {
        fun run(x: FloatArray): FloatArray {
            val y = FloatArray(x.size)
            var x1 = 0f; var x2 = 0f; var y1 = 0f; var y2 = 0f
            for (i in x.indices) {
                val v = b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x[i]; y2 = y1; y1 = v
                y[i] = v
            }
            return y
        }

        companion object {
            private fun make(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
                Biquad((b0 / a0).toFloat(), (b1 / a0).toFloat(), (b2 / a0).toFloat(), (a1 / a0).toFloat(), (a2 / a0).toFloat())

            fun highPass(sr: Int, f: Float, q: Float): Biquad {
                val w = 2 * PI * f / sr; val al = sin(w) / (2 * q); val c = cos(w)
                return make((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
            }

            fun peaking(sr: Int, f: Float, db: Float, q: Float): Biquad {
                val a = 10.0.pow(db / 40.0); val w = 2 * PI * f / sr; val al = sin(w) / (2 * q); val c = cos(w)
                return make(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
            }

            fun highShelf(sr: Int, f: Float, db: Float, s: Float = 0.9f): Biquad {
                val a = 10.0.pow(db / 40.0); val w = 2 * PI * f / sr; val c = cos(w); val sn = sin(w)
                val al = sn / 2 * sqrt((a + 1 / a) * (1 / s - 1) + 2)
                val sq = 2 * sqrt(a) * al
                return make(a * ((a + 1) + (a - 1) * c + sq), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sq),
                    (a + 1) - (a - 1) * c + sq, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sq)
            }
        }
    }
}
