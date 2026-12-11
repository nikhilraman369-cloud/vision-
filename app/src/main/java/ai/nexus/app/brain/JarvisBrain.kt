package ai.nexus.app.brain

import android.content.Context
import ai.nexus.core.agent.PhoneBrain
import ai.nexus.core.agent.TextGenerator
import ai.nexus.core.agent.TextStreamer
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Jarvis's own brain: Qwen 2.5 1.5B running on the phone's GPU (CPU if the GPU can't load it).
 * Free, offline, no key. Downloaded once (1.6 GB), loaded once, then kept warm so each answer
 * only pays for thinking. Phone commands never wait for it: it is for conversation,
 * explaining and planning, and for phrases the rules don't understand.
 */
class JarvisBrain(private val context: Context, private val scope: CoroutineScope, private val onBrain: (PhoneBrain?) -> Unit) {

    sealed interface State {
        data object NotDownloaded : State
        data class Downloading(val percent: Int) : State
        data object Loading : State
        data class Ready(val backend: String, val loadMs: Long) : State
        data object Off : State
        /** Unloaded for now because the phone was short of memory or hot; it reloads on the next wake. */
        data class Resting(val why: String) : State
        data class Error(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.NotDownloaded)
    val state: StateFlow<State> = _state

    private val bench = BrainBench(context)
    /** One thread owns the model: loading, answering and closing never overlap. */
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "jarvis-brain").apply { isDaemon = true } }.asCoroutineDispatcher()
    @Volatile private var llm: LlmInference? = null
    private var job: Job? = null

    /** How long the last answer took to its first word, for Settings. */
    @Volatile var lastFirstWordMs: Long = 0
        private set

    val brain = PhoneBrain(TextGenerator { p -> generate(p) }, TextStreamer { p, onText -> stream(p, onText) })

    val downloaded: Boolean get() = bench.downloaded(MODEL)
    val sizeBytes: Long get() = MODEL.bytes

    /** At app start, or when switched back on: load the brain if it's on the phone. */
    fun start(enabled: Boolean) {
        if (!enabled) { unload(); _state.value = if (downloaded) State.Off else State.NotDownloaded; return }
        if (!downloaded) { if (_state.value !is State.Downloading) _state.value = State.NotDownloaded; return }
        if (llm != null || _state.value is State.Loading) return
        job = scope.launch { load() }
    }

    fun download() {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                _state.value = State.Downloading(0)
                bench.download(MODEL) { pct -> _state.value = State.Downloading(pct) }
                load()
            } catch (e: CancellationException) {
                _state.value = State.NotDownloaded
                throw e
            } catch (e: Throwable) {
                _state.value = State.Error("Download stopped: ${e.message?.take(80)}. Tap again: it carries on where it stopped.")
            }
        }
    }

    fun stopDownload() { job?.cancel(); job = null; _state.value = State.NotDownloaded }

    val loaded: Boolean get() = llm != null

    /** Frees the brain's memory for now (low memory, hot phone); [start] brings it back. */
    fun rest(why: String) {
        if (llm == null && _state.value !is State.Loading) return
        job?.cancel(); job = null
        unload()
        _state.value = State.Resting(why)
    }

    /** Frees the memory (the file stays). */
    fun unload() {
        onBrain(null)
        val l = llm; llm = null
        if (l != null) scope.launch(thread) { runCatching { l.close() } }
    }

    fun delete() {
        stopDownload(); unload()
        scope.launch(thread) { bench.fileFor(MODEL).delete(); _state.value = State.NotDownloaded }
    }

    private suspend fun load() = withContext(thread) {
        _state.value = State.Loading
        val path = bench.fileFor(MODEL).absolutePath
        val t0 = System.currentTimeMillis()
        // GPU first: on this phone it gave the first word in ~1.6 s every time. CPU if the GPU can't take it.
        var backend = "GPU"
        val created = runCatching { open(path, LlmInference.Backend.GPU) }.getOrNull()
            ?: runCatching { backend = "CPU"; open(path, LlmInference.Backend.CPU) }.getOrElse {
                _state.value = State.Error("This phone couldn't load the brain: ${it.message?.take(80)}"); return@withContext
            }
        // Told to rest (low memory, heat) while it was loading: don't keep it.
        if (!isActive) { runCatching { created.close() }; return@withContext }
        llm = created
        // One small warm-up answer so the first real question doesn't pay for start-up.
        runCatching { oneShot(created, "<|im_start|>user\nSay OK.<|im_end|>\n<|im_start|>assistant\n") }
        _state.value = State.Ready(backend, System.currentTimeMillis() - t0)
        onBrain(brain)
    }

    private fun open(path: String, backend: LlmInference.Backend) = LlmInference.createFromOptions(
        context,
        LlmInference.LlmInferenceOptions.builder().setModelPath(path).setMaxTokens(MAX_TOKENS).setPreferredBackend(backend).build(),
    )

    private fun session(engine: LlmInference) = LlmInferenceSession.createFromOptions(
        engine, LlmInferenceSession.LlmInferenceSessionOptions.builder().setTopK(20).setTemperature(0.5f).build(),
    )

    private fun oneShot(engine: LlmInference, prompt: String): String {
        val s = session(engine)
        try { s.addQueryChunk(prompt); return s.generateResponse() } finally { runCatching { s.close() } }
    }

    private suspend fun generate(prompt: String): String = withContext(thread) {
        oneShot(llm ?: throw IllegalStateException("Jarvis's brain isn't loaded"), prompt)
    }

    /**
     * Streams the answer: [onText] gets everything written so far and returns false once it
     * has enough; then the model is told to stop. Uses MediaPipe's async call when present.
     */
    private suspend fun stream(prompt: String, onText: (String) -> Boolean): String = withContext(thread) {
        val engine = llm ?: throw IllegalStateException("Jarvis's brain isn't loaded")
        val s = session(engine)
        try {
            s.addQueryChunk(prompt)
            val start = System.currentTimeMillis()
            val async = s.javaClass.methods.firstOrNull { it.name == "generateResponseAsync" && it.parameterTypes.size == 1 && it.parameterTypes[0].isInterface }
            if (async == null) {
                val full = s.generateResponse(); lastFirstWordMs = System.currentTimeMillis() - start; onText(full); return@withContext full
            }
            val sb = StringBuilder()
            val finished = CountDownLatch(1)
            val enough = CountDownLatch(1)
            val stopped = AtomicBoolean(false)
            var first = true
            val listener = java.lang.reflect.Proxy.newProxyInstance(async.parameterTypes[0].classLoader, arrayOf(async.parameterTypes[0])) { _, m, args ->
                if (m.name == "run" && args != null && args.size >= 2) {
                    val part = args[0] as? String ?: ""
                    val text = synchronized(sb) {
                        if (first && part.isNotBlank()) { first = false; lastFirstWordMs = System.currentTimeMillis() - start }
                        sb.append(part); sb.toString()
                    }
                    if (!stopped.get() && !runCatching { onText(text) }.getOrDefault(false)) { stopped.set(true); enough.countDown() }
                    if ((args[1] as? Boolean) == true) { finished.countDown(); enough.countDown() }
                    null
                } else when (m.name) { "hashCode" -> 0; "equals" -> false; "toString" -> "JarvisBrainListener"; else -> null }
            }
            async.invoke(s, listener)
            enough.await(45, TimeUnit.SECONDS)
            if (finished.count > 0) {
                // We have what we'll say: stop the model, and let it finish before the session closes.
                val cancel = s.javaClass.methods.firstOrNull { it.name == "cancelGenerateResponseAsync" && it.parameterTypes.isEmpty() }
                runCatching { cancel?.invoke(s) }
                finished.await(if (cancel != null) 3 else 30, TimeUnit.SECONDS)
            }
            synchronized(sb) { sb.toString() }
        } finally {
            runCatching { s.close() }
        }
    }

    companion object {
        /** ekv1280: the model's memory holds 1280 tokens (prompt + answer). */
        private const val MAX_TOKENS = 1280
        val MODEL = BrainBench.Candidate(
            id = "qwen2.5-1.5b",
            title = "Qwen 2.5 1.5B",
            url = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_seq128_q8_ekv1280.task?download=true",
            bytes = 1_567_364_648L,
            template = "chatml",
            file = "Qwen2.5-1.5B-Instruct_seq128_q8_ekv1280.task",
        )
    }
}
