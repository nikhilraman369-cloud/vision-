package ai.nexus.app.brain

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

/**
 * Brain speed test: downloads free on-device models (the list is checked by the build server each build),
 * runs the same 10 real questions on this phone, and measures what matters for talking to Jarvis:
 * time to the first word, words per second, how steady that is, load time, memory and heat.
 */
class BrainBench(private val context: Context) {

    data class Candidate(val id: String, val title: String, val url: String, val bytes: Long, val template: String, val file: String)

    data class Answer(val question: String, val firstWordMs: Long, val totalMs: Long, val words: Int, val wordsPerSec: Double, val text: String)

    data class Result(
        val model: Candidate,
        val backend: String,
        val loadMs: Long,
        val answers: List<Answer>,
        val error: String? = null,
        val tempStartC: Float? = null,
        val tempEndC: Float? = null,
        val thermalEnd: Int? = null,
        val ramUsedMb: Long? = null,
    )

    private val dir = File(context.filesDir, "models").apply { mkdirs() }

    fun fileFor(c: Candidate) = File(dir, c.file.substringAfterLast('/'))
    fun downloaded(c: Candidate) = fileFor(c).let { it.exists() && it.length() == c.bytes }
    fun deleteAll(): Long = (dir.listFiles() ?: emptyArray()).sumOf { f -> f.length().also { f.delete() } }
    fun usedBytes(): Long = (dir.listFiles() ?: emptyArray()).sumOf { it.length() }

    /** The models the build server checked today (free, no login, really downloadable). */
    suspend fun candidates(): List<Candidate> = withContext(Dispatchers.IO) {
        val json = httpText(LIST_URL)
        val arr = JSONObject(json).getJSONArray("models")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Candidate(o.getString("id"), o.getString("title"), o.getString("url"), o.getLong("bytes"), o.optString("template", "chatml"), o.getString("file"))
        }
    }

    /** Download with resume; progress 0..100. */
    suspend fun download(c: Candidate, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val f = fileFor(c)
        if (f.exists() && f.length() > c.bytes) f.delete()
        // Check the space first: a 1.6 GB download that fills the phone at 90% helps nobody.
        ai.nexus.app.util.Downloader.requireSpace(f.parentFile ?: context.filesDir, c.bytes - (if (f.exists()) f.length() else 0L))
        var tries = 0
        while (f.length() < c.bytes) {
            coroutineContext.ensureActive()
            try {
                val have = if (f.exists()) f.length() else 0L
                val conn = open(c.url).apply { if (have > 0) setRequestProperty("Range", "bytes=$have-") }
                val code = conn.responseCode
                if (code !in listOf(200, 206)) throw IllegalStateException("download refused (HTTP $code)")
                if (conn.contentType?.startsWith("text/html") == true) throw IllegalStateException("the network sent a web page instead of the file (a Wi-Fi sign-in page?)")
                val append = code == 206
                RandomAccessFile(f, "rw").use { out ->
                    if (append) out.seek(have) else out.setLength(0)
                    conn.inputStream.use { inp ->
                        val buf = ByteArray(1 shl 16)
                        var done = if (append) have else 0L
                        var lastPct = -1
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = inp.read(buf); if (n < 0) break
                            out.write(buf, 0, n); done += n
                            val pct = (done * 100 / c.bytes).toInt()
                            if (pct != lastPct) { lastPct = pct; progress(pct) }
                        }
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: ai.nexus.app.util.Downloader.NotEnoughSpace) { throw e } catch (e: Exception) {
                if (++tries > 5) throw IllegalStateException("download kept failing: ${e.message}")
                Thread.sleep(2000L * tries)
            }
        }
        if (f.length() != c.bytes) throw IllegalStateException("download incomplete")
    }

    /** Load the model on [backend] and run the 10 questions. Never throws: problems are in the result. */
    suspend fun run(c: Candidate, backend: LlmInference.Backend, status: (String) -> Unit): Result = withContext(Dispatchers.IO) {
        val tempStart = batteryTempC()
        val ramBefore = availRamMb()
        val t0 = System.currentTimeMillis()
        val llm = try {
            status("Loading ${c.title} on ${backend.name}…")
            LlmInference.createFromOptions(
                context,
                LlmInference.LlmInferenceOptions.builder().setModelPath(fileFor(c).absolutePath).setMaxTokens(1024).setPreferredBackend(backend).build(),
            )
        } catch (e: Throwable) {
            return@withContext Result(c, backend.name, 0, emptyList(), error = "couldn't load: ${e.message?.take(160) ?: e.javaClass.simpleName}")
        }
        val loadMs = System.currentTimeMillis() - t0
        val ramUsed = (ramBefore - availRamMb()).coerceAtLeast(0)
        val answers = ArrayList<Answer>()
        var error: String? = null
        try {
            // Warm-up (not counted), like Jarvis would after loading.
            runCatching { ask(llm, c, "Say OK.", 8_000) }
            for ((i, q) in QUESTIONS.withIndex()) {
                coroutineContext.ensureActive()
                status("${c.title} (${backend.name}): question ${i + 1}/${QUESTIONS.size}")
                answers += ask(llm, c, q, 30_000)
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            error = "failed while answering: ${e.message?.take(160) ?: e.javaClass.simpleName}"
        } finally {
            runCatching { llm.close() }
        }
        Result(c, backend.name, loadMs, answers, error, tempStart, batteryTempC(), thermalStatus(), ramUsed)
    }

    private fun prompt(c: Candidate, q: String): String {
        val sys = "You are Jarvis, a helpful phone assistant. Answer briefly."
        return when (c.template) {
            "gemma" -> "<start_of_turn>user\n$sys\n\n$q<end_of_turn>\n<start_of_turn>model\n"
            "phi" -> "<|system|>$sys<|end|><|user|>$q<|end|><|assistant|>"
            else -> "<|im_start|>system\n$sys<|im_end|>\n<|im_start|>user\n$q<|im_end|>\n<|im_start|>assistant\n"
        }
    }

    /** One question, streamed: when did the first word come, how fast did the rest come. */
    private fun ask(llm: LlmInference, c: Candidate, q: String, limitMs: Long): Answer {
        val session = LlmInferenceSession.createFromOptions(llm, LlmInferenceSession.LlmInferenceSessionOptions.builder().setTopK(1).setTemperature(0f).build())
        try {
            session.addQueryChunk(prompt(c, q))
            val sb = StringBuilder()
            val start = System.currentTimeMillis()
            var first = -1L
            val async = session.javaClass.methods.firstOrNull { it.name == "generateResponseAsync" && it.parameterTypes.size == 1 && it.parameterTypes[0].isInterface }
            if (async == null) {
                val full = session.generateResponse()
                val total = System.currentTimeMillis() - start
                val words = clean(full).split(Regex("\\s+")).count { it.isNotBlank() }
                return Answer(q, total, total, words, words * 1000.0 / total.coerceAtLeast(1), clean(full))
            }
            val done = CountDownLatch(1)
            val stop = AtomicBoolean(false)
            val listener = java.lang.reflect.Proxy.newProxyInstance(async.parameterTypes[0].classLoader, arrayOf(async.parameterTypes[0])) { _, m, args ->
                if (m.name == "run" && args != null && args.size >= 2) {
                    val part = args[0] as? String ?: ""
                    synchronized(sb) {
                        if (first < 0 && part.isNotBlank()) first = System.currentTimeMillis() - start
                        sb.append(part)
                        // Long enough to judge speed: stop at ~120 words.
                        if (sb.length > 700) stop.set(true)
                    }
                    if ((args[1] as? Boolean) == true) done.countDown()
                    if (stop.get()) done.countDown()
                    null
                } else when (m.name) { "hashCode" -> 0; "equals" -> false; "toString" -> "BrainBench"; else -> null }
            }
            async.invoke(session, listener)
            val finished = done.await(limitMs, TimeUnit.MILLISECONDS)
            val total = System.currentTimeMillis() - start
            val text = synchronized(sb) { sb.toString() }
            if (!finished || stop.get()) {
                val cancel = session.javaClass.methods.firstOrNull { it.name == "cancelGenerateResponseAsync" && it.parameterTypes.isEmpty() }
                runCatching { cancel?.invoke(session) }
                Thread.sleep(300)
            }
            val words = clean(text).split(Regex("\\s+")).count { it.isNotBlank() }
            val genMs = (total - first.coerceAtLeast(0)).coerceAtLeast(1)
            return Answer(q, if (first < 0) total else first, total, words, if (words > 1) (words - 1) * 1000.0 / genMs else 0.0, clean(text) + if (!finished) " [timed out]" else "")
        } finally {
            runCatching { session.close() }
        }
    }

    private fun clean(s: String) = s.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("<\\|[^|]*\\|>|<end_of_turn>"), "").trim()

    // ------------------------------------------------------------ phone state

    private fun batteryTempC(): Float? = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.div(10f)
    }.getOrNull()

    private fun thermalStatus(): Int? = if (Build.VERSION.SDK_INT >= 29) runCatching { context.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull() else null

    private fun availRamMb(): Long = runCatching {
        val mi = ActivityManager.MemoryInfo(); context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mi); mi.availMem / 1_048_576
    }.getOrDefault(0)

    private fun open(url: String): HttpURLConnection {
        var u = URL(url)
        repeat(6) {
            val c = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 20_000; readTimeout = 60_000
                setRequestProperty("User-Agent", "Jarvis-brain-test")
            }
            val code = c.responseCode
            if (code in 300..399) { u = URL(u, c.getHeaderField("Location")); c.disconnect() } else return (u.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 60_000; setRequestProperty("User-Agent", "Jarvis-brain-test")
            }.also { c.disconnect() }
        }
        throw IllegalStateException("too many redirects")
    }

    private fun httpText(url: String): String = open(url).let { c -> c.inputStream.bufferedReader().use { it.readText() } }

    companion object {
        const val LIST_URL = "https://github.com/nikhilraman369-cloud/vision-/releases/download/latest-build/brain_models.json"

        val QUESTIONS = listOf(
            "Say hi to me in one short sentence.",
            "What is the capital of Australia? One sentence.",
            "Explain what a black hole is in two sentences.",
            "Plan my evening: gym at 6, study for 2 hours, dinner with family. Give a short list with times.",
            "Mujhe kal subah 6 baje uthna hai, koi tip do. Answer in Hinglish, 2 sentences.",
            "I said: 'hit up rahul and tell him I'm running late'. Reply only with the phone action, like: message Rahul: <text>",
            "Write a polite 2-line message to my professor asking for a 2-day extension.",
            "I have 3 exams in 5 days. How should I split my study time? Keep it short.",
            "Tell me a short, clever joke.",
            "Summarize in one sentence: The meeting moved from Monday 10am to Tuesday 3pm because the manager is travelling.",
        )

        fun thermalName(s: Int?) = when (s) { null -> "?"; 0 -> "cool"; 1 -> "light"; 2 -> "moderate"; 3 -> "severe (slowing down)"; 4 -> "critical"; else -> "emergency" }

        /** Plain-text report to copy back to Claude. */
        fun report(results: List<Result>, phone: String): String = buildString {
            append("Jarvis brain speed test · ").append(phone).append('\n')
            for (r in results) {
                append("\n== ").append(r.model.title).append(" · ").append(r.backend).append(" · ").append("%.2f GB".format(r.model.bytes / 1e9)).append('\n')
                if (r.error != null && r.answers.isEmpty()) { append("ERROR: ").append(r.error).append('\n'); continue }
                val a = r.answers
                val fw = a.map { it.firstWordMs }.sorted()
                val wps = a.filter { it.words > 3 }.map { it.wordsPerSec }.sorted()
                append("load ").append(r.loadMs / 1000.0).append(" s · RAM ~").append(r.ramUsedMb).append(" MB\n")
                if (fw.isNotEmpty()) append("first word: median ").append(fw[fw.size / 2]).append(" ms, worst ").append(fw.last()).append(" ms\n")
                if (wps.isNotEmpty()) append("speed: median ").append("%.1f".format(wps[wps.size / 2])).append(" words/s, slowest ").append("%.1f".format(wps.first())).append(", fastest ").append("%.1f".format(wps.last())).append('\n')
                append("heat: battery ").append(r.tempStartC ?: "?").append("→").append(r.tempEndC ?: "?").append(" °C, phone ").append(thermalName(r.thermalEnd)).append('\n')
                r.error?.let { append("note: ").append(it).append('\n') }
                for ((i, x) in a.withIndex()) append("Q").append(i + 1).append(" [").append(x.firstWordMs).append(" ms, ").append("%.1f".format(x.wordsPerSec)).append(" w/s] ").append(x.text.replace('\n', ' ').take(160)).append('\n')
            }
        }
    }
}
