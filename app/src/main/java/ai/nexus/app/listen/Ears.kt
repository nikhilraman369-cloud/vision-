package ai.nexus.app.listen

import ai.nexus.app.sys
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Listens from the first tap to the second, however long you talk: Android's recogniser stops at every pause,
 * so each finished piece is kept and listening starts again until you tap. Uses the earbuds' microphone when asked.
 * Main thread only.
 */
class Ears(private val ctx: Context, private val out: Listener) {

    interface Listener {
        fun onPartial(text: String)
        fun onLevel(level: Float)
        /** What you said: the recogniser's alternatives, most likely first. Empty when nothing was heard. */
        fun onHeard(alternatives: List<String>)
        /** The microphone is refused in the background: open the listening screen and call [retryInForeground]. */
        fun onNeedForeground()
        fun onFailed(text: String, detail: String?)
    }

    private val main = Handler(Looper.getMainLooper())
    private val audio = ctx.sys<AudioManager>()
    private var sr: SpeechRecognizer? = null

    private var active = false
    private var stopping = false
    private var inSegment = false
    private val segments = ArrayList<String>()
    private var lastAlts: List<String> = emptyList()
    private var partial = ""
    private var startedAt = 0L
    private var lastVoiceAt = 0L
    private var silenceMs = 8000L
    private var language: String? = "en-IN"
    private var bias: ArrayList<String> = ArrayList()
    private var preferOffline = false
    private var busyRetries = 0
    private var askedForeground = false
    /** Hands-free (pocket, earbuds): the command ends when you pause, nothing to tap. */
    private var handsFree = false
    private var headsetVr = false
    private var lastPartialAt = 0L

    private var earbuds = false
    private var vrDevice: android.bluetooth.BluetoothDevice? = null
    private var scoReceiver: BroadcastReceiver? = null
    private var focus: AudioFocusRequest? = null
    private var oldMode: Int? = null

    // ---------------------------------------------------------------- control

    fun start(useEarbuds: Boolean, language: String, bias: List<String>, silenceStopSeconds: Int, handsFree: Boolean = false, headsetVr: Boolean = false) {
        cancelRecognizer()
        active = true
        stopping = false
        inSegment = false
        segments.clear(); lastAlts = emptyList(); partial = ""
        startedAt = SystemClock.uptimeMillis(); lastVoiceAt = startedAt; lastPartialAt = 0L
        this.handsFree = handsFree
        this.headsetVr = headsetVr
        // Hands-free gives up sooner when nothing is said at all.
        silenceMs = if (handsFree) 6000L else silenceStopSeconds.coerceIn(3, 30) * 1000L
        this.language = language
        this.bias = ArrayList(bias)
        preferOffline = false
        busyRetries = 0
        askedForeground = false
        takeFocus(useEarbuds)
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, 500)
        if (useEarbuds) routeToEarbuds { if (active) begin() } else begin()
    }

    /** The second tap: finish with what was said. */
    fun stop() {
        if (!active || stopping) return
        stopping = true
        if (inSegment) {
            runCatching { sr?.stopListening() }
            main.postDelayed(stopWatchdog, 2200)
        } else finish()
    }

    fun cancel() {
        active = false
        stopping = false
        main.removeCallbacks(watchdog); main.removeCallbacks(stopWatchdog)
        cancelRecognizer()
        release()
    }

    fun retryInForeground() {
        if (!active) return
        cancelRecognizer()
        main.postDelayed({ if (active) begin() }, 250)
    }

    /** Gives the microphone, the earbuds and the music back. Safe to call more than once. */
    fun release() {
        if (active) return
        unrouteEarbuds()
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
    }

    // ---------------------------------------------------------------- the recogniser

    private fun begin() {
        if (!active) return
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            fail("Speech recognition is missing", "Install or enable the Google app (Speech Services by Google).")
            return
        }
        val r = sr ?: runCatching { SpeechRecognizer.createSpeechRecognizer(ctx) }.getOrNull()?.also { it.setRecognitionListener(listener); sr = it }
        if (r == null) { fail("Couldn't start listening", null); return }
        inSegment = true
        runCatching { r.startListening(intent()) }.onFailure { inSegment = false; recreate() }
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        language?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        if (handsFree) {
            // Nothing to tap: a natural pause ends the command.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
        } else {
            // Keep going through short pauses: you tap when you're done.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L)
        }
        if (Build.VERSION.SDK_INT >= 33 && bias.isNotEmpty()) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, bias)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() { lastVoiceAt = SystemClock.uptimeMillis() }
        override fun onRmsChanged(rmsdB: Float) {
            val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (rmsdB > 5.5f) lastVoiceAt = SystemClock.uptimeMillis()
            out.onLevel(level)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onPartialResults(b: Bundle?) {
            val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (p.isEmpty()) return
            partial = p
            busyRetries = 0
            lastVoiceAt = SystemClock.uptimeMillis()
            lastPartialAt = lastVoiceAt
            out.onPartial(joined(p))
        }

        override fun onResults(b: Bundle?) {
            inSegment = false
            val alts = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
            if (alts.isNotEmpty()) {
                busyRetries = 0
                segments += alts[0]
                lastAlts = alts
                partial = ""
                out.onPartial(joined(""))
                // Hands-free: the recogniser heard you pause, so that was the command.
                if (handsFree) { stopping = true; finish(); return }
            }
            next()
        }

        override fun onError(error: Int) {
            inSegment = false
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> next()
                SpeechRecognizer.ERROR_CLIENT -> if (stopping) finish() else recreate()
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 10 /* too many requests */ -> if (stopping) finish() else recreate()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_AUDIO -> {
                    if (hasText()) { finish(); return }
                    if (!askedForeground) { askedForeground = true; out.onNeedForeground() } else fail("The microphone is busy", "Another app may be using it.")
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER, 11 /* server disconnected */ -> {
                    if (hasText() || stopping) { finish(); return }
                    if (!preferOffline) { preferOffline = true; recreate() } else fail("Can't reach speech recognition", "Check your internet connection.")
                }
                12, 13 /* language not supported / unavailable */ -> {
                    if (language != null) { language = null; recreate() } else fail("Speech recognition isn't ready", "Open the Google app once to set it up.")
                }
                else -> if (hasText() || stopping) finish() else fail("Listening stopped", "Error $error. Tap to try again.")
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    /** One piece is done: finish if you tapped, otherwise keep listening. */
    private fun next() {
        if (!active) return
        if (stopping) { finish(); return }
        main.postDelayed({ if (active && !stopping && !inSegment) begin() }, 80)
    }

    private fun recreate() {
        cancelRecognizer()
        if (!active) return
        if (++busyRetries > 4) { if (hasText()) finish() else fail("Speech recognition is busy", "Try again in a moment.") ; return }
        main.postDelayed({ if (active && !stopping) begin() else if (active) finish() }, 300)
    }

    private fun cancelRecognizer() {
        inSegment = false
        sr?.let { r -> runCatching { r.cancel() }; runCatching { r.destroy() } }
        sr = null
    }

    private val stopWatchdog = Runnable { if (active && stopping) finish() }

    /** Stops by itself after a long silence or a minute of talking. */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!active) return
            val now = SystemClock.uptimeMillis()
            if (!stopping && (now - lastVoiceAt > silenceMs || now - startedAt > 60_000)) { stop(); return }
            // Hands-free: words came, then nothing new for a while (some recognisers never end the piece by themselves).
            if (!stopping && handsFree && partial.isNotBlank() && lastPartialAt > 0 && now - lastPartialAt > 2200) { stop(); return }
            main.postDelayed(this, 400)
        }
    }

    private fun hasText() = segments.isNotEmpty() || partial.isNotBlank()

    private fun joined(p: String) = (segments + p).filter { it.isNotBlank() }.joinToString(" ")

    private fun finish() {
        if (!active) return
        active = false
        stopping = false
        main.removeCallbacks(watchdog); main.removeCallbacks(stopWatchdog)
        val head = segments.dropLast(if (partial.isBlank()) 1 else 0).joinToString(" ")
        val tails = if (partial.isNotBlank()) listOf(partial) else lastAlts
        val alts = if (tails.isEmpty()) listOfNotNull(head.takeIf { it.isNotBlank() }) else tails.map { "$head $it".trim() }
        cancelRecognizer()
        unrouteEarbuds()
        out.onHeard(alts.distinct())
    }

    private fun fail(text: String, detail: String?) {
        if (!active) return
        active = false
        main.removeCallbacks(watchdog); main.removeCallbacks(stopWatchdog)
        cancelRecognizer()
        unrouteEarbuds()
        out.onFailed(text, detail)
    }

    // ---------------------------------------------------------------- music and the earbuds

    private fun takeFocus(pause: Boolean) {
        focus?.let { old -> runCatching { audio.abandonAudioFocusRequest(old) } }
        focus = null
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val req = AudioFocusRequest.Builder(if (pause) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs).setOnAudioFocusChangeListener { }.build()
        if (runCatching { audio.requestAudioFocus(req) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = req
    }

    /** Routes the microphone to the earbuds (a short "call" link), then continues. Never during a real call. */
    private fun routeToEarbuds(then: () -> Unit) {
        if (audio.mode != AudioManager.MODE_NORMAL) { then(); return }
        var started = false
        // The earbuds asked for an assistant: answer with hands-free voice recognition, which also opens their mic.
        if (headsetVr) HeadsetVr.start()?.let { d -> vrDevice = d; started = true }
        if (started) {
            earbuds = true
        } else if (Build.VERSION.SDK_INT >= 31) {
            val dev = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                ?: audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
            if (dev != null && runCatching { audio.setCommunicationDevice(dev) }.getOrDefault(false)) {
                started = true
                if (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET) { setMode(); earbuds = true; main.postDelayed({ then() }, 350); return }
            }
        } else if (audio.isBluetoothScoAvailableOffCall) {
            @Suppress("DEPRECATION") runCatching { audio.startBluetoothSco(); audio.isBluetoothScoOn = true; started = true }
        }
        if (!started) { then(); return }
        earbuds = true
        if (vrDevice == null) setMode()
        var done = false
        val go = { if (!done) { done = true; then() } }
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (isInitialStickyBroadcast) return
                if (i.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) == AudioManager.SCO_AUDIO_STATE_CONNECTED) go()
            }
        }
        scoReceiver = r
        val filter = IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        runCatching { if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, filter, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(r, filter) }
        main.postDelayed({ go() }, 1600)
    }

    /** In "communication" mode Android takes speech from the earbuds' microphone. */
    private fun setMode() {
        if (oldMode == null) { oldMode = audio.mode; runCatching { audio.mode = AudioManager.MODE_IN_COMMUNICATION } }
    }

    private fun unrouteEarbuds() {
        scoReceiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        scoReceiver = null
        if (!earbuds) return
        earbuds = false
        val vr = vrDevice
        vrDevice = null
        if (vr != null) HeadsetVr.stop(vr)
        else if (Build.VERSION.SDK_INT >= 31) runCatching { audio.clearCommunicationDevice() }
        else @Suppress("DEPRECATION") runCatching { audio.isBluetoothScoOn = false; audio.stopBluetoothSco() }
        oldMode?.let { m -> runCatching { audio.mode = m } }
        oldMode = null
    }
}
