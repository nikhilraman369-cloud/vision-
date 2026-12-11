package ai.nexus.core

import ai.nexus.core.voice.JarvisFx
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Jarvis's voice chain: never clips, steady loudness, trims silence, drops pitch without changing length. */
class JarvisFxTest {
    /** A speech-like test signal: syllables of a 120 Hz buzz with harmonics, with gaps and silence around it. */
    private fun speechLike(sr: Int, seconds: Float, amp: Float, lead: Float = 0.3f): FloatArray {
        val n = (sr * (seconds + 2 * lead)).toInt()
        val r = Random(7)
        return FloatArray(n) { i ->
            val t = i.toFloat() / sr - lead
            if (t < 0 || t > seconds) 0f else {
                val syl = (sin(2 * PI * 3.2 * t) * 0.5 + 0.5).toFloat()
                var v = 0f
                for (h in 1..8) v += (sin(2 * PI * 120 * h * t) / h).toFloat()
                amp * syl * v * 0.4f + (r.nextFloat() - 0.5f) * 0.002f
            }
        }
    }

    @Test fun neverClipsAndKeepsASteadyLevel() {
        val sr = 22050
        for (amp in listOf(0.05f, 0.4f, 1.6f)) {
            val out = JarvisFx.process(speechLike(sr, 1.5f, amp), sr, JarvisFx.INSTANT)
            assertTrue(JarvisFx.peak(out) <= 0.891f, "peak ${JarvisFx.peak(out)} for amp $amp")
            assertTrue(out.none { it.isNaN() || it.isInfinite() })
            // Voiced loudness lands near the target whatever went in (within a few dB).
            val voiced = out.copyOfRange(out.size / 4, out.size * 3 / 4)
            assertTrue(JarvisFx.rmsDb(voiced) in -24f..-12f, "rms ${JarvisFx.rmsDb(voiced)} for amp $amp")
        }
    }

    @Test fun trimsSilenceSoSoundStartsSooner() {
        val sr = 24000
        val x = speechLike(sr, 1f, 0.5f, lead = 0.4f)
        val t = JarvisFx.trimSilence(x, sr)
        assertTrue(t.size < x.size - sr * 0.6f, "${t.size} vs ${x.size}")
        assertTrue(abs(t[t.size / 2]) >= 0f && JarvisFx.trimSilence(FloatArray(sr), sr).isEmpty())
    }

    @Test fun pitchDropKeepsThePace() {
        val sr = 24000
        val tone = FloatArray(sr) { (0.5 * sin(2 * PI * 200 * it / sr)).toFloat() }
        val st = JarvisFx.stretch(tone, 1.0 / 0.93)
        assertEquals((sr / 0.93).toInt(), st.size)
        // Zero crossings per second: 200 Hz → about 186 Hz when played at the same rate.
        var zc = 0; for (i in 1 until st.size) if ((st[i - 1] < 0) != (st[i] < 0)) zc++
        val hz = zc / 2.0 / (st.size.toDouble() / sr)
        assertTrue(abs(hz - 186) < 3, "pitch $hz")
        // The engine is asked to speak faster by the same amount, so the length comes out as before.
        assertEquals(1f / 0.93f, JarvisFx.NATURAL.engineSpeed(1f), 0.001f)
    }

    @Test fun pausesComeAfterSentencesNotAtTheEnd() {
        val sr = 22050
        val a = JarvisFx.process(speechLike(sr, 0.8f, 0.3f), sr, JarvisFx.INSTANT, pauseAfterMs = JarvisFx.pauseMs("Good evening, Boss.", last = false))
        val b = JarvisFx.process(speechLike(sr, 0.8f, 0.3f), sr, JarvisFx.INSTANT, pauseAfterMs = JarvisFx.pauseMs("Good evening, Boss.", last = true))
        assertEquals(170 * sr / 1000, a.size - b.size)
        assertEquals(90, JarvisFx.pauseMs("First this,", last = false))
        // Ends quietly (no click).
        assertTrue(abs(b.last()) < 0.01f)
    }

    @Test fun limiterHoldsHugePeaks() {
        val sr = 16000
        val x = FloatArray(sr) { if (it % 400 == 0) 3f else (0.2 * sin(2 * PI * 300 * it / sr)).toFloat() }
        val y = JarvisFx.limit(x, sr)
        assertTrue(JarvisFx.peak(y) <= 0.89f + 1e-4f)
    }

    /**
     * Not a check: renders WAV files through the chain for listening (set -Djarvisfx.in=dir -Djarvisfx.out=dir).
     * Files named *natural* use the natural profile, *emma* or *female* the female one, the rest Jarvis's built-in profile.
     */
    @Test fun renderSamplesForListening() {
        val inDir = System.getProperty("jarvisfx.in") ?: return
        val outDir = File(System.getProperty("jarvisfx.out") ?: return).apply { mkdirs() }
        for (f in File(inDir).listFiles().orEmpty().filter { it.name.endsWith(".wav") }.sorted()) {
            val (x, sr) = readWav(f)
            val p = JarvisFx.profile(when { f.name.contains("natural") -> "natural"; f.name.contains("female") || f.name.contains("emma") -> "female"; else -> "instant" })
            writeWav(File(outDir, f.name), JarvisFx.process(x, sr, p), sr)
        }
    }

    private fun readWav(f: File): Pair<FloatArray, Int> {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12; var sr = 0; var bits = 16; var fmt = 1; var data: FloatArray? = null
        while (pos + 8 <= b.limit()) {
            val id = String(ByteArray(4) { b.get(pos + it) }); val len = b.getInt(pos + 4); val body = pos + 8
            if (id == "fmt ") { fmt = b.getShort(body).toInt(); sr = b.getInt(body + 4); bits = b.getShort(body + 14).toInt() }
            if (id == "data") {
                data = if (fmt == 3 && bits == 32) FloatArray(len / 4) { b.getFloat(body + it * 4) }
                else FloatArray(len / 2) { b.getShort(body + it * 2) / 32768f }
            }
            pos = body + len + (len and 1)
        }
        return (data ?: FloatArray(0)) to sr
    }

    private fun writeWav(f: File, x: FloatArray, sr: Int) {
        val o = ByteArrayOutputStream()
        val bb = ByteBuffer.allocate(44 + x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(sr).putInt(sr * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(x.size * 2)
        for (v in x) bb.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        o.write(bb.array()); f.writeBytes(o.toByteArray())
    }
}
