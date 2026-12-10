package ai.nexus.app.voice

import android.content.Context
import android.content.SharedPreferences
import ai.nexus.core.voice.BpeTokenizer
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/**
 * The "Hey Jarvis" keyword spotter: a ~5 MB model that runs on the phone (offline, no key).
 * Shared by the always-on service and by "Train Jarvis to my voice".
 */
object JarvisKws {
    const val SAMPLE_RATE = 16000

    fun create(ctx: Context): KeywordSpotter = KeywordSpotter(ctx.assets, KeywordSpotterConfig(
        featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
        modelConfig = OnlineModelConfig(
            transducer = OnlineTransducerModelConfig(encoder = "kws/encoder.int8.onnx", decoder = "kws/decoder.int8.onnx", joiner = "kws/joiner.int8.onnx"),
            tokens = "kws/tokens.txt", modelType = "zipformer2", numThreads = 1,
        ),
        keywordsFile = "kws/keywords.txt",
    ))

    fun tokenizer(ctx: Context) = BpeTokenizer(ctx.assets.open("kws/bpe.vocab").bufferedReader().readLines())

    /**
     * The wake phrases at trigger level [thr] (lower = more sensitive), plus [name] for the earbuds name alert.
     * Tested on the real model: at 0.20, 22-23 of 24 "Hey Jarvis" caught, 0 false wakes in 36 look-alike sentences.
     */
    fun keywords(bpe: BpeTokenizer, thr: Float, name: String?): String {
        val lines = arrayListOf(
            bpe.keyword("HEY JARVIS", "HEY_JARVIS", 2.0f, thr), bpe.keyword("OK JARVIS", "OK_JARVIS", 2.0f, thr + 0.05f), bpe.keyword("HI JARVIS", "HI_JARVIS", 2.0f, thr + 0.05f),
            // Just "Jarvis" too: easier to catch in any accent.
            bpe.keyword("JARVIS", "JARVIS", 1.8f, thr + 0.05f),
        )
        name?.takeIf { it.length >= 3 }?.let { lines += bpe.keyword(it, "NAME", 2.5f, 0.25f) }
        return lines.filterNotNull().joinToString("/")
    }

    /** Your trigger level: tuned to your voice by "Train Jarvis to my voice" (else 0.20), moved by the sensitivity choice. */
    fun threshold(prefs: SharedPreferences): Float {
        val tuned = prefs.getFloat("wake_threshold", -1f)
        val base = if (tuned > 0f) tuned else 0.20f
        return when (prefs.getInt("wake_sensitivity", 1)) { 0 -> base + 0.08f; 2 -> base - 0.06f; else -> base }.coerceIn(0.05f, 0.40f)
    }

    /** Strictest-to-loosest levels tried when tuning to your voice. */
    private val LEVELS = floatArrayOf(0.40f, 0.34f, 0.28f, 0.23f, 0.19f, 0.15f, 0.12f, 0.09f, 0.07f, 0.05f)

    /**
     * How sure the model is about each recording of you saying "Hey Jarvis": the strictest level that still
     * catches it, or null if even the loosest misses it. [clips] are 16 kHz mono samples in -1..1.
     */
    fun measure(ctx: Context, clips: List<FloatArray>): List<Float?> {
        val kws = create(ctx)
        try {
            val bpe = tokenizer(ctx)
            return clips.map { clip -> LEVELS.firstOrNull { t -> catches(kws, keywords(bpe, t, null), clip) } }
        } finally { runCatching { kws.release() } }
    }

    private fun catches(kws: KeywordSpotter, words: String, clip: FloatArray): Boolean {
        val s = runCatching { kws.createStream(words) }.getOrNull() ?: return false
        try {
            s.acceptWaveform(clip, SAMPLE_RATE)
            s.acceptWaveform(FloatArray(SAMPLE_RATE / 2), SAMPLE_RATE)   // a little silence after, like real life
            s.inputFinished()
            while (kws.isReady(s)) { kws.decode(s); if (kws.getResult(s).keyword.isNotBlank()) return true }
            return false
        } finally { runCatching { s.release() } }
    }

    /**
     * The level to use from [measure]'s results: a step looser than the least sure catch, so your normal way of
     * saying it always gets through. Null when fewer than 2 of the recordings could be caught at all.
     */
    fun tunedLevel(results: List<Float?>): Float? {
        val caught = results.filterNotNull()
        if (caught.size < 2) return null
        val weakest = caught.minOrNull() ?: return null
        val i = LEVELS.indexOfFirst { it <= weakest }
        return LEVELS[minOf(LEVELS.lastIndex, i + 1)].coerceAtMost(0.28f)
    }
}
