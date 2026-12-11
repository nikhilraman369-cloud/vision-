package ai.nexus.app.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.File

/**
 * Knows your voice (offline). A free 26 MB speaker model turns a second of speech into a "voiceprint";
 * yours is saved once ("teach Jarvis my voice"), and from then on Jarvis can tell you from other people,
 * so music dips for them and not for you. Nothing leaves the phone.
 */
class VoiceId(private val context: Context) {
    companion object {
        const val MODEL_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx"
        const val MATCH = 0.55f
    }

    private val dir = File(context.filesDir, "voiceid").apply { mkdirs() }
    val modelFile = File(dir, "speaker.onnx")
    private val printFile = File(dir, "owner.print")
    @Volatile private var extractor: SpeakerEmbeddingExtractor? = null
    @Volatile var owner: FloatArray? = loadPrint()
        private set

    fun modelReady() = modelFile.exists() && modelFile.length() > 1_000_000
    fun enrolled() = owner != null

    /** Download the speaker model once (resumable). [progress] gets 0..100. */
    fun download(progress: (Int) -> Unit): Boolean = runCatching {
        if (modelReady()) return true
        val tmp = File(dir, "speaker.part")
        ai.nexus.app.util.Downloader.download(MODEL_URL, tmp, { true }, progress = progress)
        tmp.renameTo(modelFile)
        modelReady()
    }.getOrDefault(false)

    @Synchronized private fun ext(): SpeakerEmbeddingExtractor? {
        extractor?.let { return it }
        if (!modelReady()) return null
        return runCatching { SpeakerEmbeddingExtractor(null, SpeakerEmbeddingExtractorConfig(model = modelFile.absolutePath, numThreads = 2)) }
            .getOrNull()?.also { extractor = it }
    }

    /** A voiceprint for 16 kHz mono samples (at least ~1 s), or null. */
    fun print(samples: FloatArray): FloatArray? {
        val e = ext() ?: return null
        return runCatching {
            val s = e.createStream()
            s.acceptWaveform(samples, 16000)
            s.inputFinished()
            val v = if (e.isReady(s)) e.compute(s) else null
            s.release()
            v
        }.getOrNull()
    }

    /** true = it's you, false = someone else, null = can't tell (no model / not enrolled). */
    fun isOwner(samples: FloatArray): Boolean? {
        val o = owner ?: return null
        val p = print(samples) ?: return null
        return ai.nexus.core.voice.cosine(o, p) >= MATCH
    }

    /** Save your voice from a few recordings (each a FloatArray of 16 kHz samples). */
    fun enroll(recordings: List<FloatArray>): Boolean {
        val prints = recordings.mapNotNull { print(it) }
        if (prints.isEmpty()) return false
        val mean = FloatArray(prints[0].size)
        for (p in prints) for (i in mean.indices) mean[i] += p[i] / prints.size
        owner = mean
        runCatching { printFile.writeText(mean.joinToString(",")) }
        return true
    }

    fun forget() { owner = null; printFile.delete() }

    private fun loadPrint(): FloatArray? = runCatching {
        if (!printFile.exists()) null else printFile.readText().split(',').map { it.toFloat() }.toFloatArray()
    }.getOrNull()
}

/** 16-bit PCM bytes → floats in -1..1. */
fun pcmToFloats(pcm: ByteArray): FloatArray {
    val out = FloatArray(pcm.size / 2)
    for (i in out.indices) out[i] = ((pcm[2 * i].toInt() and 0xff) or (pcm[2 * i + 1].toInt() shl 8)).toShort() / 32768f
    return out
}
