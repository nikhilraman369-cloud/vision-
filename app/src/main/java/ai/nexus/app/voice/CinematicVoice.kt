package ai.nexus.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import ai.nexus.core.voice.JarvisFx
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Jarvis's voice: an on-device neural voice (sherpa-onnx) shaped by [JarvisFx] so it sounds the same
 * everywhere. Replies are split into sentences; the next one is made while the current one plays, so the
 * first words come out fast.
 *
 * What can go wrong, and what happens:
 *  - a voice file is missing or damaged → checked before loading (the speech library would crash the app);
 *    the caller falls back to the built-in voice
 *  - the first sentence is slow (cold start) → the voice is warmed up right after loading
 *  - Bluetooth earbuds swallow the first syllable → a longer silent lead-in when they're connected
 *  - the phone's media volume is at zero → [volumeIsZero] lets the caller say so instead of "speaking" silently
 *  - another app holds the audio → we ask to duck it (music gets quieter, not paused)
 *  - repeated short replies ("Yes, Boss?") → kept ready in memory and on disk, so they play instantly
 */
class CinematicVoice(private val context: Context, private val packs: VoicePackManager) {
    @Volatile private var tts: OfflineTts? = null
    @Volatile private var loadedId: String? = null
    @Volatile private var speaker = 0
    @Volatile private var profile: JarvisFx.Profile = JarvisFx.INSTANT
    @Volatile var lastError: String? = null
        private set
    /** Seconds of work per second of speech on this phone (lower is faster; above 1 means pauses between sentences). */
    @Volatile var realTimeFactor: Float = 0f
        private set
    private val loader = Executors.newSingleThreadExecutor()
    private val synth = Executors.newSingleThreadExecutor()
    private val player = Executors.newSingleThreadExecutor()
    private val generation = AtomicInteger(0)
    @Volatile private var track: AudioTrack? = null
    private val memCache = object : LinkedHashMap<String, Pair<FloatArray, Int>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<FloatArray, Int>>?) = size > 32
    }
    private val diskCache = File(context.cacheDir, "voice-cache")
    private val am = context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    /** Held while the engine speaks and while it's swapped/freed: freeing it mid-sentence would crash the app. */
    private val engineLock = Any()

    val ready: Boolean get() = tts != null
    val loadedPack: String? get() = loadedId

    /** How long the first sentence may take before the caller gives up on this voice. */
    val startTimeoutMs: Long get() = if (packs.pack(loadedId ?: "")?.kind == "kokoro") 25_000 else 10_000

    /** Load (or switch to) a voice in the background. [onLoaded] gets true when it can speak. */
    fun load(id: String, force: Boolean = false, onLoaded: (Boolean) -> Unit = {}) {
        if (!force && loadedId == id && tts != null) { onLoaded(true); return }
        val p0 = packs.pack(id)
        val cur = loadedId?.let { packs.pack(it) }
        // Another voice from the same download (Jarvis Natural ↔ Emma): just switch speaker.
        if (!force && p0 != null && cur != null && tts != null && p0.folder == cur.folder && !p0.bundled && !cur.bundled) {
            speaker = p0.speaker; profile = JarvisFx.profile(p0.profile); loadedId = id
            synchronized(memCache) { memCache.clear() }; onLoaded(true); return
        }
        loader.execute {
            lastError = null
            val ok = runCatching {
                val p = packs.pack(id) ?: error("Unknown voice")
                val engine = create(p)
                synchronized(engineLock) {
                    val old = tts
                    tts = engine; loadedId = id; speaker = p.speaker; profile = JarvisFx.profile(p.profile); realTimeFactor = 0f
                    old?.release()
                }
                synchronized(memCache) { memCache.clear() }
                // Warm up: the first sentence after loading is slow while the engine allocates; do it now, silently.
                runCatching { synthOne("Ready.", 1f, cache = false) }
                true
            }.getOrElse { e -> lastError = (e.message ?: e.javaClass.simpleName); if (loadedId == id) { tts = null; loadedId = null }; false }
            onLoaded(ok)
        }
    }

    private fun create(p: VoicePackManager.Pack): OfflineTts {
        val threads = if (p.kind == "kokoro") 4 else 2 // Piper is fast enough on the two big cores; Kokoro needs all the help
        if (p.bundled && BundledVoice.present(context)) {
            val espeak = BundledVoice.espeakDir(context).absolutePath
            val model = OfflineTtsModelConfig(vits = OfflineTtsVitsModelConfig(model = BundledVoice.MODEL, tokens = BundledVoice.TOKENS, dataDir = espeak), numThreads = threads, debug = false, provider = "cpu")
            return OfflineTts(assetManager = context.assets, config = OfflineTtsConfig(model = model, maxNumSentences = 1))
        }
        val home = packs.home(p.id) ?: error("${p.title} isn't downloaded")
        for (r in p.required) if (!File(home, r).exists()) error("${p.title} is missing $r; download it again")
        val files = home.walkTopDown().maxDepth(1).filter { it.isFile }.toList()
        val onnx = files.firstOrNull { it.name.endsWith(".onnx") }?.absolutePath ?: error("Voice model missing")
        val tokens = File(home, "tokens.txt").absolutePath
        val espeak = File(home, "espeak-ng-data").absolutePath
        val model = if (p.kind == "kokoro") {
            OfflineTtsModelConfig(kokoro = OfflineTtsKokoroModelConfig(model = onnx, voices = File(home, "voices.bin").absolutePath, tokens = tokens,
                dataDir = espeak, lexicon = p.lexicon?.let { File(home, it).absolutePath } ?: "", lang = p.lang ?: ""), numThreads = threads, debug = false, provider = "cpu")
        } else {
            OfflineTtsModelConfig(vits = OfflineTtsVitsModelConfig(model = onnx, tokens = tokens, dataDir = espeak), numThreads = threads, debug = false, provider = "cpu")
        }
        return OfflineTts(config = OfflineTtsConfig(model = model, maxNumSentences = 1))
    }

    fun unload() { loader.execute { synchronized(engineLock) { tts?.release(); tts = null; loadedId = null } } }

    /**
     * Low on memory: drop the cached sentences only. The voice itself stays loaded (it's small next to the brain),
     * because unloading it would make the next reply come out in the phone's voice.
     */
    fun trim() { synchronized(memCache) { memCache.clear() } }

    private fun sentences(text: String): List<String> {
        val parts = text.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
            .flatMap { s -> if (s.length <= 220) listOf(s) else s.split(Regex("(?<=[,;:])\\s+")) }.toMutableList()
        // Fast start: a long first sentence is spoken from its first natural pause, so sound begins sooner.
        val first = parts.firstOrNull() ?: return parts
        if (first.length > 70) {
            val cut = Regex("(?<=[,;:])\\s+|\\s+(?=(?:and|but|so|because|which|while)\\s)").findAll(first).map { it.range.first }.firstOrNull { it in 18..70 }
            if (cut != null) { parts[0] = first.substring(0, cut).trim(); parts.add(1, first.substring(cut).trim()) }
        }
        return parts
    }

    private fun key(text: String, speed: Float) = "${loadedId}|$speaker|${"%.2f".format(speed)}|$text"

    private fun diskFile(k: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest(k.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(diskCache, "$h.pcm")
    }

    /** One chunk of raw engine audio (no effects), from the caches when possible. */
    private fun synthOne(s: String, speed: Float, cache: Boolean = true): Pair<FloatArray, Int>? {
        val k = key(s, speed)
        val small = cache && s.length <= 60
        if (small) {
            synchronized(memCache) { memCache[k] }?.let { return it }
            readDisk(k)?.let { r -> synchronized(memCache) { memCache[k] = r }; return r }
        }
        val t0: Long
        val a = synchronized(engineLock) {
            val engine = tts ?: return null
            t0 = System.nanoTime()
            engine.generate(text = s, sid = speaker, speed = profile.engineSpeed(speed))
        }
        val secs = a.samples.size.toFloat() / a.sampleRate.coerceAtLeast(1)
        if (secs > 0.3f) {
            val rtf = (System.nanoTime() - t0) / 1e9f / secs
            realTimeFactor = if (realTimeFactor <= 0f) rtf else realTimeFactor * 0.7f + rtf * 0.3f
        }
        val r = a.samples to a.sampleRate
        if (small && r.first.isNotEmpty()) { synchronized(memCache) { memCache[k] = r }; writeDisk(k, r) }
        return r
    }

    private fun readDisk(k: String): Pair<FloatArray, Int>? = runCatching {
        val f = diskFile(k)
        if (!f.exists()) return null
        java.io.DataInputStream(f.inputStream().buffered()).use { inp ->
            val rate = inp.readInt(); val n = inp.readInt()
            if (rate !in 8000..48000 || n !in 1..(rate * 20)) return null
            val out = FloatArray(n); for (i in 0 until n) out[i] = inp.readShort() / 32767f
            f.setLastModified(System.currentTimeMillis())
            out to rate
        }
    }.getOrNull()

    private fun writeDisk(k: String, r: Pair<FloatArray, Int>) {
        runCatching {
            diskCache.mkdirs()
            val tmp = File(diskCache, "w${System.nanoTime()}.tmp")
            java.io.DataOutputStream(tmp.outputStream().buffered()).use { o ->
                o.writeInt(r.second); o.writeInt(r.first.size)
                for (v in r.first) o.writeShort((v.coerceIn(-1f, 1f) * 32767f).toInt())
            }
            tmp.renameTo(diskFile(k))
            // Keep the cache small: the 150 most recently used phrases.
            val all = diskCache.listFiles().orEmpty()
            if (all.size > 170) all.sortedBy { it.lastModified() }.take(all.size - 150).forEach { it.delete() }
        }
    }

    /** Plain words for [realTimeFactor], or null before anything was measured. */
    fun speedNote(): String? {
        val r = realTimeFactor.takeIf { it > 0f } ?: return null
        return when {
            r < 0.5f -> "instant on this phone (speech is made %.0f× faster than it plays)".format(1f / r)
            r < 1f -> "fast enough on this phone (%.1f× faster than it plays)".format(1f / r)
            else -> "slower than real time on this phone (%.1f×), so expect short pauses between sentences".format(r)
        }
    }

    /** Media volume at zero: speech would play silently. */
    fun volumeIsZero(): Boolean = runCatching { am?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 }.getOrDefault(false)

    private fun bluetoothOut(): Boolean = runCatching {
        am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == 26 /* BLE headset */ || it.type == 27 /* BLE speaker */
        } == true
    }.getOrDefault(false)

    /**
     * Speak [text]. [onStart] fires when audio begins, [onDone] when it ends or is stopped, [onFail] if no sound came out.
     */
    fun speak(text: String, speed: Float, onStart: () -> Unit, onDone: () -> Unit, onFail: (String) -> Unit = {}): Boolean {
        if (tts == null) return false
        val gen = generation.incrementAndGet()
        val queue = LinkedBlockingQueue<Pair<FloatArray, Int>>()
        val parts = sentences(text)
        val end = FloatArray(0) to -1
        val lastErrRef = AtomicReference<String?>(null)
        val fx = profile
        val leadIn = JarvisFx.leadInMs(bluetoothOut())
        synth.execute {
            for ((i, p) in parts.withIndex()) {
                if (generation.get() != gen) break
                val raw = runCatching { synthOne(p, speed) }.onFailure { lastErrRef.set(it.message ?: it.javaClass.simpleName) }.getOrNull() ?: continue
                if (raw.first.isEmpty()) { lastErrRef.set("the voice produced no sound"); continue }
                val shaped = runCatching { JarvisFx.process(raw.first, raw.second, fx, JarvisFx.pauseMs(p, i == parts.lastIndex)) }.getOrElse { raw.first }
                val out = if (i == 0 && leadIn > 0) FloatArray(leadIn * raw.second / 1000 + shaped.size).also { shaped.copyInto(it, leadIn * raw.second / 1000) } else shaped
                queue.put(out to raw.second)
            }
            queue.put(end)
        }
        player.execute {
            var started = false
            var framesWritten = 0L
            try {
                requestFocus()
                while (generation.get() == gen) {
                    val (samples, rate) = queue.poll(30, TimeUnit.SECONDS) ?: break
                    if (rate < 0) break
                    if (samples.isEmpty()) continue
                    val t = track?.takeIf { it.sampleRate == rate } ?: newTrack(rate).also { nt ->
                        track?.release(); track = nt; framesWritten = 0
                        nt.play()
                    }
                    if (!started) { started = true; onStart() }
                    var off = 0
                    while (off < samples.size && generation.get() == gen) {
                        val n = t.write(samples, off, minOf(4096, samples.size - off), AudioTrack.WRITE_BLOCKING)
                        if (n <= 0) break
                        off += n; framesWritten += n
                    }
                }
                // Let the tail of the last sentence finish playing before releasing the track.
                track?.let { t ->
                    if (generation.get() == gen) {
                        val deadline = System.currentTimeMillis() + 4000
                        while (generation.get() == gen && System.currentTimeMillis() < deadline &&
                            (t.playbackHeadPosition.toLong() and 0xFFFFFFFFL) < framesWritten) Thread.sleep(30)
                        Thread.sleep(60)
                        t.stop()
                    }
                }
            } catch (e: Throwable) {
                lastErrRef.set("audio output failed: " + (e.message ?: e.javaClass.simpleName))
            } finally {
                track?.release(); track = null
                abandonFocus()
                // Nothing was played (and we weren't interrupted): tell the caller so it can use another voice.
                if (!started && generation.get() == gen) { val why = lastErrRef.get() ?: "the voice produced no sound"; lastError = why; onFail(why) }
                onDone()
            }
        }
        return true
    }

    /** Android rejects a buffer that isn't a whole number of frames (4 bytes for mono float). 22050 Hz voices hit this. */
    private fun bufferBytes(rate: Int): Int {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val want = maxOf(if (min > 0) min * 2 else 0, rate)
        return (want + 3) / 4 * 4
    }

    private fun newTrack(rate: Int): AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setBufferSizeInBytes(bufferBytes(rate))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    /** Barge-in / stop: silence immediately. */
    fun stop() {
        generation.incrementAndGet()
        runCatching { track?.pause(); track?.flush() }
    }

    val speaking: Boolean get() = track?.playState == AudioTrack.PLAYSTATE_PLAYING

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        focus = req
        runCatching { am?.requestAudioFocus(req) }
    }

    private fun abandonFocus() { focus?.let { f -> runCatching { am?.abandonAudioFocusRequest(f) } }; focus = null }
}

/** Soft earcons: activation chime, thinking pulse, success and error tones. */
class SoundFx {
    private fun tone(freqs: List<Pair<Double, Int>>, volume: Float = 0.18f) = Thread {
        runCatching {
            val rate = 22050
            val data = ArrayList<Float>()
            for ((f, ms) in freqs) {
                val n = rate * ms / 1000
                for (i in 0 until n) {
                    val env = minOf(1.0, i / (rate * 0.01)) * minOf(1.0, (n - i) / (rate * 0.03))
                    data += (Math.sin(2 * Math.PI * f * i / rate) * env * volume).toFloat()
                }
            }
            val arr = data.toFloatArray()
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(arr.size * 4).setTransferMode(AudioTrack.MODE_STATIC).build()
            t.write(arr, 0, arr.size, AudioTrack.WRITE_BLOCKING)
            t.play()
            Thread.sleep(freqs.sumOf { it.second }.toLong() + 60)
            t.release()
        }
    }.start()

    fun activate() = tone(listOf(660.0 to 70, 990.0 to 90))
    fun thinking() = tone(listOf(520.0 to 60), 0.08f)
    fun success() = tone(listOf(784.0 to 60, 1046.0 to 110), 0.14f)
    fun error() = tone(listOf(440.0 to 90, 330.0 to 140), 0.16f)
}
