package ai.nexus.app.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import ai.nexus.core.nlu.Devanagari
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

enum class VoiceState { OFF, LISTENING, HEARING, SPEAKING }

/**
 * Speech in and out.
 *
 * Listening is ONE command per wake: "Hey Jarvis", a double-tap on the back of the phone, or a tap on the core
 * opens one listening window. You say the command (as long as you like), Jarvis does it, then goes back to sleep.
 * The only exception: when Jarvis has just asked you something ("Which Rahul?"), it listens once more for the answer.
 *
 * Hearing is done by the phone's real speech recogniser, listening live (Google's when it's installed: the most
 * accurate for Indian English and names). It never picks NEXUS itself. While it listens, the "Hey Jarvis" service
 * lends it the microphone ([micGate]) and takes it back afterwards. It never listens while Jarvis is speaking, so it
 * can't hear itself.
 */
class VoiceEngine(
    private val context: Context,
    /** Picks the best of the recogniser's guesses (e.g. the one NEXUS understands). */
    private val chooseBest: (List<String>) -> String = { it.first() },
    private val onUtterance: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _state = MutableStateFlow(VoiceState.OFF)
    val state: StateFlow<VoiceState> = _state
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial
    /** Loudness of your voice while the recogniser listens (0..1), for the core and the edge glow. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level

    /** How long Jarvis waits for you to start talking after you wake it (it keeps listening while you talk). */
    @Volatile var firstWindowMs = 7000L
    @Volatile var language = "auto"
    @Volatile var speechRate = 1.0f

    // Listening session
    @Volatile private var conversation = false     // woken: one command (plus answers to Jarvis's own questions)
    @Volatile private var windowUntil = 0L         // the recogniser may run until then
    @Volatile private var awaitingReply = false    // an utterance is being handled
    @Volatile private var systemSpeaking = false
    private var answersLeft = 0
    private var windowGen = 0
    private var errorsInWindow = 0
    private var langTag = "en-IN"
    private var offlineRetry = false
    private var useBias = true
    private var candidateIndex = 0
    private var candidates: List<ComponentName>? = null

    fun inConversation() = conversation
    fun startConversation() = startListening()
    fun endConversation() = main.post { closeSession() }
    /** Compatibility no-op. */
    fun extendConversation() {}

    // ---- what the engine needs to know about the rest of NEXUS
    /** True while NEXUS is thinking or working (so we don't start listening mid-task). */
    @Volatile var agentBusy: () -> Boolean = { false }
    /** True while NEXUS has asked you something and waits for your answer (then it listens once more). */
    @Volatile var agentWaiting: () -> Boolean = { false }
    /** The "Hey Jarvis" service holds the microphone: it calls back once it has let go, so the recogniser can have it. */
    @Volatile var micGate: ((then: () -> Unit) -> Unit)? = null
    /** Names and app labels the recogniser should expect (used by Android 13+ recognisers that support it). */
    @Volatile var biasWords: List<String> = emptyList()
    /** What Jarvis is saying right now (so it doesn't wake itself up by saying its own name). */
    @Volatile var speakingText: String = ""
        private set
    /** Which speech recogniser did the listening last (for the self-check). */
    @Volatile var recognizerName: String = "not used yet"
        private set

    // ---- problems, shown to the user instead of failing silently
    private val _issue = MutableStateFlow<String?>(null)
    val issue: StateFlow<String?> = _issue
    private fun fail(why: String) { _issue.value = why }
    /** Why listening didn't work (no recogniser, no internet, microphone busy…). Null when the last attempt worked. */
    private val _hearingIssue = MutableStateFlow<String?>(null)
    val hearingIssue: StateFlow<String?> = _hearingIssue

    fun init() {
        tts = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (!ttsReady) fail("the phone's speech engine didn't start (Settings → Text-to-speech output)")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { main.post { id?.let { sysStarted += it }; _issue.value = null; sysFailures = 0; _state.value = VoiceState.SPEAKING; pauseRecognizer() } }
                override fun onDone(id: String?) { main.post { sysFinished(id) } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { fail("the phone's speech engine reported an error"); sysFinished(id) } }
                override fun onError(id: String?, errorCode: Int) { main.post { fail("the phone's speech engine failed (code $errorCode)"); sysFinished(id) } }
            })
        }
    }

    /** True when the phone has a speech recogniser NEXUS can use. */
    val available: Boolean get() = recognizerCandidates().isNotEmpty() || runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /** Wake: interrupt any speech and listen for one command. */
    fun startListening() = main.post {
        if (conversation && listening) { windowUntil = maxOf(windowUntil, System.currentTimeMillis() + 4000); return@post }
        if (isSpeaking) silence()
        conversation = true
        answersLeft = 2
        errorsInWindow = 0
        offlineRetry = false
        useBias = true
        langTag = "en-IN"
        openWindow(firstWindowMs)
    }

    /** You only said "Jarvis": keep listening for the actual command. */
    fun listenAgain() = main.post { if (conversation) openWindow(firstWindowMs) }

    fun stopListening() = main.post { closeSession() }

    val listening: Boolean get() = _state.value == VoiceState.LISTENING || _state.value == VoiceState.HEARING

    fun toggle() { if (listening) stopListening() else startListening() }

    /** Stop talking immediately (voice interruption from the bubble or "stop"). */
    fun shutUp() = main.post { silence(); afterSpeaking() }

    /** Cut off all speech and forget anything waiting to be said. */
    private fun silence() {
        neuralToken++
        neuralQueue.clear(); cinematic?.stop(); tts?.stop()
        sysOpen.clear(); sysStarted.clear(); systemSpeaking = false; neuralBusy = false
    }

    private fun openWindow(ms: Long) {
        awaitingReply = false
        windowUntil = System.currentTimeMillis() + ms
        errorsInWindow = 0
        _partial.value = ""
        _state.value = VoiceState.LISTENING
        val gen = ++windowGen
        watchdog(gen)
        startRecognizer()
    }

    /** If the recogniser stops answering, don't stay "listening" forever (and give the microphone back). */
    private fun watchdog(gen: Int) {
        main.postDelayed({
            if (gen != windowGen || !conversation || awaitingReply) return@postDelayed
            if (System.currentTimeMillis() > windowUntil + 2500) { pauseRecognizer(); windowExpired() } else watchdog(gen)
        }, 1000)
    }

    private fun closeSession() {
        conversation = false; awaitingReply = false; windowUntil = 0; windowGen++
        pauseRecognizer()
        if (_state.value != VoiceState.SPEAKING) _state.value = VoiceState.OFF
        _partial.value = ""
        _level.value = 0f
    }

    /** The command (and any reply) is finished: back to sleep, or listen for the answer to Jarvis's question. */
    fun commandFinished() = main.post { replyFinished() }

    /**
     * One turn = you speak → Jarvis does it (and says so) → sleep. Only when Jarvis has just asked you something
     * does it listen once more, and only after it has finished talking AND working (so it never hears itself).
     */
    private fun replyFinished(waitedMs: Long = 0) {
        if (!conversation || !awaitingReply || isSpeaking) return
        if (agentBusy()) {
            if (waitedMs < 90_000) main.postDelayed({ replyFinished(waitedMs + 400) }, 400) else closeSession()
            return
        }
        if (agentWaiting() && answersLeft > 0) {
            answersLeft--
            main.postDelayed({ if (conversation && awaitingReply && !isSpeaking && !agentBusy()) openWindow(8000) }, 350)
        } else closeSession()
    }

    // ---------------- voice output: neural pack first, then the system voice (always something is tried)
    @Volatile var cinematic: CinematicVoice? = null
    @Volatile var useNeural = true
    /** After a failure the phone's voice covers for a minute while Jarvis's voice reloads (never switched off for good). */
    @Volatile private var neuralCooldownUntil = 0L
    private var neuralFailures = 0
    /** Asked to reload Jarvis's voice after it failed (set by the app). */
    var onNeuralBroken: (() -> Unit)? = null
    private var warnedVolume = false
    @Volatile var pitch = 0.95f
    @Volatile var effects = true
    @Volatile var muted = false
    private val neuralQueue = ArrayDeque<String>()
    @Volatile private var neuralBusy = false
    private var neuralToken = 0
    private var neuralStarted = false
    private var britishVoice: android.speech.tts.Voice? = null
    private var triedBritish = false

    // System-voice bookkeeping: which utterances are queued / have started.
    private val sysOpen = HashSet<String>()
    private val sysStarted = HashSet<String>()
    private var sysSeq = 0
    private var sysFailures = 0

    /** The system's British English male voice, if installed (Google TTS: rjs / gbd / gbb). */
    private fun pickBritishVoice(t: TextToSpeech): android.speech.tts.Voice? = runCatching {
        val vs = t.voices.orEmpty().filter { it.locale.language == "en" && it.locale.country == "GB" && !it.isNetworkConnectionRequired && it.features?.contains("notInstalled") != true }
        vs.firstOrNull { v -> listOf("rjs", "gbd", "gbb", "male").any { v.name.contains(it, true) } } ?: vs.firstOrNull()
    }.getOrNull()

    /** Pick the best voice this phone's engine can really speak with; never leave it on a language it lacks. */
    private fun configureSystemVoice(t: TextToSpeech, hindi: Boolean) {
        if (hindi) { if (t.isLanguageAvailable(Locale("hi", "IN")) >= TextToSpeech.LANG_AVAILABLE) { t.language = Locale("hi", "IN"); return } }
        else {
            if (!triedBritish) { britishVoice = pickBritishVoice(t); triedBritish = true }
            val ok = britishVoice?.let { v -> runCatching { t.setVoice(v) == TextToSpeech.SUCCESS }.getOrDefault(false) } ?: false
            if (ok) return
        }
        for (loc in listOf(Locale.UK, Locale("en", "IN"), Locale.US, Locale.ENGLISH)) {
            if (t.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) { t.language = loc; return }
        }
        // Otherwise leave the engine's own default voice.
    }

    fun speak(text: String) = main.post {
        if (muted) { afterSpeaking(); return@post }
        if (text.isBlank()) { afterSpeaking(); return@post }
        // Speaking during a listening window: stop listening (it must not hear itself).
        if (conversation) { awaitingReply = true; windowUntil = 0 }
        pauseRecognizer()
        speakingText = text
        val c = cinematic
        // Speaking into a muted phone looks like a broken voice: say why once (and vibrate), then speak anyway.
        if (c?.volumeIsZero() == true) { if (!warnedVolume) { warnedVolume = true; fail("the phone's media volume is at zero, so you can't hear me. Turn the volume up") } }
        else warnedVolume = false
        if (useNeural && c != null && c.ready && System.currentTimeMillis() >= neuralCooldownUntil && !Devanagari.containsDevanagari(text)) {
            neuralQueue.addLast(text)
            if (!neuralBusy) playNextNeural()
            return@post
        }
        speakSystem(text)
    }

    private fun speakSystem(text: String) {
        val t = tts
        if (t == null || !ttsReady) {
            fail("the phone's speech engine isn't ready (Settings → Text-to-speech output)")
            afterSpeaking(); return
        }
        runCatching {
            configureSystemVoice(t, Devanagari.containsDevanagari(text) || language == "hi")
            t.setSpeechRate(speechRate)
            t.setPitch(pitch)
        }
        val id = "nexus-${++sysSeq}"
        sysOpen += id
        systemSpeaking = true
        _state.value = VoiceState.SPEAKING
        val r = runCatching { t.speak(text, TextToSpeech.QUEUE_ADD, null, id) }.getOrDefault(TextToSpeech.ERROR)
        if (r != TextToSpeech.SUCCESS) { fail("the phone's speech engine refused to speak"); sysFinished(id); return }
        // If the engine never starts (silent failure), don't leave NEXUS "speaking" forever.
        main.postDelayed({
            if (id in sysOpen && id !in sysStarted) {
                runCatching { t.stop() }
                if (++sysFailures >= 1) fail("the phone's speech engine didn't make any sound. Install or enable Google \"Speech Services\" text-to-speech")
                sysFinished(id)
            }
        }, 5000)
    }

    private fun sysFinished(id: String?) {
        id?.let { sysOpen.remove(it); sysStarted.remove(it) }
        if (sysOpen.isEmpty()) systemSpeaking = false
        afterSpeaking()
    }

    private fun playNextNeural() {
        val c = cinematic?.takeIf { useNeural && it.ready && System.currentTimeMillis() >= neuralCooldownUntil } ?: run {
            // No downloaded voice: the phone's voice says whatever is queued.
            val rest = neuralQueue.toList(); neuralQueue.clear(); neuralBusy = false
            if (rest.isEmpty()) afterSpeaking() else rest.forEach { speakSystem(it) }
            return
        }
        val next = neuralQueue.removeFirstOrNull() ?: run { neuralBusy = false; afterSpeaking(); return }
        neuralBusy = true
        neuralStarted = false
        val token = ++neuralToken
        _state.value = VoiceState.SPEAKING
        val ok = c.speak(next, speechRate,
            onStart = { main.post { if (token == neuralToken) { neuralStarted = true; neuralFailures = 0; if (!warnedVolume) _issue.value = null; _state.value = VoiceState.SPEAKING; pauseRecognizer() } } },
            onDone = { main.post { if (token == neuralToken) playNextNeural() } },
            onFail = { why -> main.post { if (token == neuralToken) neuralFailed(next, why) } })
        if (!ok) { neuralFailed(next, "the voice isn't loaded"); return }
        // The first sentence should start within a few seconds; if not, use the phone's voice.
        main.postDelayed({ if (token == neuralToken && !neuralStarted) { cinematic?.stop(); neuralFailed(next, "the voice took too long to start") } }, c.startTimeoutMs)
    }

    /**
     * Jarvis's voice made no sound: this reply (and anything queued) is said by the phone's voice, and Jarvis's
     * voice is reloaded and tried again after a short pause (1, 2, then 5 minutes), never switched off for good.
     */
    private fun neuralFailed(text: String, why: String) {
        neuralToken++
        neuralBusy = false
        neuralFailures++
        neuralCooldownUntil = System.currentTimeMillis() + when (neuralFailures) { 1 -> 60_000L; 2 -> 120_000L; else -> 300_000L }
        runCatching { onNeuralBroken?.invoke() }
        fail("Jarvis's voice couldn't play ($why), so the phone's voice is covering for a moment while it restarts")
        val rest = neuralQueue.toList(); neuralQueue.clear()
        speakSystem(text)
        rest.forEach { speakSystem(it) }
    }

    /** For the "Test voice" button: speaks and reports what happened. */
    fun diagnose(): String = buildString {
        append(if (muted) "Voice is muted. " else "")
        append(if (useNeural && cinematic?.ready == true) "Jarvis's voice: loaded" + (cinematic?.speedNote()?.let { ", $it" } ?: "") + ". " else "Jarvis's voice: not loaded" + (cinematic?.lastError?.let { " ($it)" } ?: "") + ". ")
        if (System.currentTimeMillis() < neuralCooldownUntil) append("It failed a moment ago and is restarting; the phone's voice covers until then. ")
        if (cinematic?.volumeIsZero() == true) append("Media volume is at zero. ")
        append(if (ttsReady) "Phone voice: ready. " else "Phone voice: NOT ready. ")
        _issue.value?.let { append("Last problem: $it. ") }
        bluetoothHint()?.let { append(it) }
    }

    /** A connected Bluetooth speaker/earbuds takes the sound away from the phone speaker. */
    fun bluetoothHint(): String? = runCatching {
        val am = context.getSystemService(android.media.AudioManager::class.java)
        val bt = am?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)?.any {
            it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == 26 /* BLE headset */ || it.type == 27 /* BLE speaker */
        }
        if (bt == true) "A Bluetooth audio device is connected, so my voice may be playing there instead of the phone speaker." else null
    }.getOrNull()

    val isSpeaking: Boolean get() = neuralBusy || systemSpeaking

    private fun afterSpeaking() {
        if (isSpeaking) return
        speakingText = ""
        if (_state.value == VoiceState.SPEAKING) _state.value = VoiceState.OFF
        replyFinished()
    }

    // ---------------- hearing: the phone's recogniser, live

    private fun recognizerIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        // en-IN: English the way it's spoken in India, with Indian names. Falls back to en-US if a recogniser lacks it.
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // Let you finish your sentence: a short pause doesn't cut you off.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
        if (offlineRetry) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // Contact names and app names, so "Vansika" and "Swiggy" come out right (recognisers that support it).
        if (useBias && Build.VERSION.SDK_INT >= 33) biasWords.takeIf { it.isNotEmpty() }?.let { putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(it.take(120))) }
    }

    /** The phone's real speech recognisers, best first: Google's, then the phone's default, then any other. Never NEXUS itself. */
    private fun recognizerCandidates(): List<ComponentName> {
        candidates?.let { return it }
        val own = context.packageName
        val all = runCatching {
            context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
                .mapNotNull { it.serviceInfo }.filter { it.packageName != own }.map { ComponentName(it.packageName, it.name) }
        }.getOrDefault(emptyList())
        val def = runCatching { android.provider.Settings.Secure.getString(context.contentResolver, "voice_recognition_service") }.getOrNull()
            ?.let { ComponentName.unflattenFromString(it) }?.takeIf { it.packageName != own && it in all }
        val ranked = LinkedHashSet<ComponentName>()
        all.filter { it.packageName == "com.google.android.googlequicksearchbox" }.forEach { ranked += it }
        def?.let { ranked += it }
        all.filter { it.packageName.startsWith("com.google") }.forEach { ranked += it }
        ranked += all
        return ranked.toList().also { if (it.isNotEmpty()) candidates = it }
    }

    private fun createRecognizer(): SpeechRecognizer? {
        val list = recognizerCandidates()
        if (list.isEmpty()) {
            recognizerName = "phone default"
            return runCatching { if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null }.getOrNull()
        }
        val c = list[candidateIndex % list.size]
        recognizerName = c.packageName
        return runCatching { SpeechRecognizer.createSpeechRecognizer(context, c) }.getOrNull()
    }

    private fun dropRecognizer() { runCatching { recognizer?.destroy() }; recognizer = null }

    /** Borrow the microphone from the "Hey Jarvis" service (if it's running), then start the recogniser. */
    private fun startRecognizer() {
        if (isSpeaking || !windowOpen()) return
        val gen = windowGen
        val gate = micGate
        if (gate == null) launchRecognizer(gen) else gate { main.post { launchRecognizer(gen) } }
    }

    private fun launchRecognizer(gen: Int) {
        if (gen != windowGen || isSpeaking || !windowOpen()) return
        val r = recognizer ?: createRecognizer()?.also { it.setRecognitionListener(listener); recognizer = it }
        if (r == null) { hearingFailed("this phone has no speech recogniser I can use. Install or update the Google app (it does the listening)"); return }
        runCatching { r.startListening(recognizerIntent()) }.onFailure { e ->
            dropRecognizer()
            if (++errorsInWindow <= 3) main.postDelayed({ if (windowOpen()) startRecognizer() }, 400)
            else hearingFailed("the speech recogniser wouldn't start (${e.message?.take(80) ?: e.javaClass.simpleName})")
        }
    }

    /** Stops the recogniser without changing what the bubble shows. */
    private fun pauseRecognizer() { runCatching { recognizer?.cancel() } }

    private fun windowOpen() = conversation && !awaitingReply && System.currentTimeMillis() < windowUntil

    /** Window over with nothing heard: go to sleep. */
    private fun windowExpired() {
        conversation = false; windowUntil = 0; windowGen++
        if (_state.value == VoiceState.LISTENING || _state.value == VoiceState.HEARING) _state.value = VoiceState.OFF
        _partial.value = ""
        _level.value = 0f
    }

    /** Listening can't work right now: say why (once, in the chat) and go back to sleep. */
    private fun hearingFailed(why: String) {
        _hearingIssue.value = why
        pauseRecognizer()
        windowExpired()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { if (windowOpen()) _state.value = VoiceState.LISTENING }
        override fun onBeginningOfSpeech() { if (windowOpen()) { _state.value = VoiceState.HEARING; windowUntil = maxOf(windowUntil, System.currentTimeMillis() + 15_000) } }
        override fun onRmsChanged(rmsdB: Float) { if (windowOpen()) _level.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {
            if (!windowOpen()) return
            _partial.value = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            if (!windowOpen()) { if (!awaitingReply && !isSpeaking && windowUntil != 0L) windowExpired(); return }
            errorsInWindow++
            val left = windowUntil - System.currentTimeMillis()
            fun retry(delayMs: Long) {
                if (_state.value == VoiceState.HEARING) _state.value = VoiceState.LISTENING
                main.postDelayed({ if (windowOpen()) startRecognizer() }, delayMs)
            }
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> hearingFailed("Jarvis isn't allowed to use the microphone (Settings → Apps → Jarvis → Permissions → Microphone)")
                // No internet: try the recogniser's offline English once.
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    if (!offlineRetry && left > 800) { offlineRetry = true; retry(100) }
                    else hearingFailed("there's no internet, and the phone's offline English isn't installed (Google app → Settings → Voice → Offline speech recognition → English (India))")
                12 /* ERROR_LANGUAGE_NOT_SUPPORTED */, 13 /* ERROR_LANGUAGE_UNAVAILABLE */ ->
                    if (langTag != "en-US" && left > 800) { langTag = "en-US"; retry(100) }
                    else if (!offlineRetry && left > 800) { offlineRetry = true; retry(100) }
                    else hearingFailed("the phone's speech recogniser has no English installed")
                // The recogniser service failed or disconnected: recreate it; if it keeps failing, use the next recogniser.
                SpeechRecognizer.ERROR_CLIENT, 11 /* ERROR_SERVER_DISCONNECTED */ -> {
                    dropRecognizer()
                    useBias = false
                    if (errorsInWindow >= 2) candidateIndex++
                    if (errorsInWindow <= 4 && left > 600) retry(300)
                    else hearingFailed("the phone's speech recogniser isn't responding" + (if ((candidates?.size ?: 0) <= 1) ". Update the Google app from the Play Store" else ""))
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { pauseRecognizer(); if (left > 800) retry(500) else windowExpired() }
                SpeechRecognizer.ERROR_AUDIO -> if (errorsInWindow <= 3 && left > 800) retry(400) else hearingFailed("the microphone is busy (is another app recording, or a call on?)")
                10 /* ERROR_TOO_MANY_REQUESTS */ -> hearingFailed("the recogniser asked me to slow down; try again in a minute")
                // Nothing understood yet (silence or noise): keep listening quietly until the window closes.
                else -> if (left > 1200) retry(if (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH) 120 else 250) else windowExpired()
            }
        }

        override fun onResults(results: Bundle?) {
            if (!conversation || awaitingReply) return
            val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val text = if (all.isEmpty()) "" else runCatching { chooseBest(all) }.getOrDefault(all.first())
            _partial.value = ""
            if (text.isNotEmpty()) {
                _hearingIssue.value = null
                awaitingReply = true; windowUntil = 0; windowGen++
                _state.value = VoiceState.OFF
                _level.value = 0f
                onUtterance(text)
            } else if (windowOpen() && windowUntil - System.currentTimeMillis() > 1200) main.postDelayed({ if (windowOpen()) startRecognizer() }, 150)
            else windowExpired()
        }
    }

    /** A quick confirmation finished (tick + vibration): sleep, or listen for the answer to a question. */
    fun tick() = main.post { replyFinished() }

    fun release() {
        main.post {
            dropRecognizer()
            tts?.shutdown(); tts = null
        }
    }
}
