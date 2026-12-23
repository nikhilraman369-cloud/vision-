package ai.nexus.app.listen

import ai.nexus.app.sys
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * Turns the microphone into words, as they are spoken. Android's recogniser stops at every pause, so listening starts
 * again right away and the pieces are joined; it goes on until [stop] or [close]. The recogniser stays connected between
 * commands, so listening starts at once. Main thread only.
 */
class Ears(private val ctx: Context, private val out: Listener) {

    interface Listener {
        /** Everything said so far. */
        fun onText(text: String)
        /** Loudness of the microphone in decibels, about twenty times a second. */
        fun onLevel(db: Float)
        /** Sentence number [n] is finished: what was said [before] it, and the recogniser's guesses at it, most likely first. */
        fun onSentence(n: Int, before: String, guesses: List<String>)
        /** After [stop]: there will be no more words. */
        fun onEnd()
        /** The microphone is refused in the background: open the listening screen and call [retryInForeground]. */
        fun onNeedForeground()
        fun onFailed(text: String, detail: String?)
    }

    private val main = Handler(Looper.getMainLooper())
    private val audio = ctx.sys<AudioManager>()
    private var sr: SpeechRecognizer? = null
    /** Goes up whenever the recogniser is replaced or a round is thrown away, so late callbacks are ignored. */
    private var era = 0

    private var active = false
    private var stopping = false
    private var inSegment = false
    private val segments = ArrayList<String>()
    private var partial = ""
    private var beganAt = 0L
    /** One start of the recogniser after another, by number. */
    private var round = 0
    /**
     * The recogniser has answered this round. Android tells all rounds apart by nothing, and a cancelled one can go on
     * talking for a while: what comes before this is about the round before, and must not end the one that just began.
     */
    private var ready = false

    private var language: String? = "en-IN"
    private var names: ArrayList<String> = ArrayList()
    private var headsetVr = false
    private var preferOffline = false
    private var askedForeground = false
    /** Use whatever recogniser the phone has set, because the one asked for by name didn't work. */
    private var plain = false
    private var trouble = 0

    private var earbuds = false
    private var vrDevice: android.bluetooth.BluetoothDevice? = null
    private var focus: AudioFocusRequest? = null
    private var oldMode: Int? = null

    // ---------------------------------------------------------------- control

    fun start(useEarbuds: Boolean, language: String, names: List<String>, headsetVr: Boolean = false) {
        if (inSegment) drop()
        active = true
        stopping = false
        segments.clear(); partial = ""
        this.language = language
        this.names = ArrayList(names)
        this.headsetVr = headsetVr
        preferOffline = false
        askedForeground = false
        trouble = 0
        // Listen first; music, earbuds and everything else follow while the first word is on its way.
        begin()
        takeFocus(useEarbuds)
        if (useEarbuds) routeToEarbuds()
    }

    /** No more speech: hand over what is still on its way, then [Listener.onEnd]. */
    fun stop() {
        if (!active || stopping) return
        stopping = true
        if (inSegment) runCatching { sr?.stopListening() } else end()
    }

    /** Listening is over. The microphone is given back at once; the music too, unless [keepQuiet] says a song is about to start. */
    fun close(keepQuiet: Boolean = false) {
        active = false
        stopping = false
        drop()
        unrouteEarbuds()
        if (!keepQuiet) quietOver()
    }

    /** Lets other sound play again. */
    fun quietOver() {
        if (active) return
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
    }

    /** Another guess turned out to be what was said. */
    fun correct(n: Int, text: String) { if (active && n < segments.size) segments[n] = text }

    fun retryInForeground() {
        if (!active) return
        renew()
        main.postDelayed({ if (active && !inSegment) begin() }, 120)
    }

    /** Connects to the recogniser before it is needed. The microphone stays off. */
    fun warm() {
        if (active || !SpeechRecognizer.isRecognitionAvailable(ctx)) return
        val r = recogniser() ?: return
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            r.checkRecognitionSupport(intent(), ctx.mainExecutor, object : android.speech.RecognitionSupportCallback {
                override fun onSupportResult(support: android.speech.RecognitionSupport) {}
                override fun onError(error: Int) {}
            })
        }
    }

    // ---------------------------------------------------------------- the recogniser

    private fun recogniser(): SpeechRecognizer? = sr ?: runCatching {
        val by = google()
        (if (by == null) SpeechRecognizer.createSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx, by)).also {
            era++
            it.setRecognitionListener(Hearing(era))
            sr = it
        }
    }.getOrNull()

    /** Google's recogniser by name when the phone is set to another one: it streams words fastest. Null keeps the phone's choice. */
    private fun google(): ComponentName? {
        if (plain) return null
        val set = runCatching { Settings.Secure.getString(ctx.contentResolver, "voice_recognition_service") }.getOrNull()?.let { ComponentName.unflattenFromString(it) }
        if (set != null && set.packageName in GOOGLE) return null
        val all = runCatching { ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0) }.getOrNull().orEmpty().mapNotNull { it.serviceInfo }
        return GOOGLE.firstNotNullOfOrNull { p -> all.firstOrNull { it.packageName == p } }?.let { ComponentName(it.packageName, it.name) }
    }

    private fun begin() {
        if (!active || inSegment) return
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            fail("Speech recognition is missing", "Install or enable the Google app (Speech Services by Google).")
            return
        }
        val r = recogniser()
        if (r == null) { fail("Couldn't start listening", null); return }
        inSegment = true
        ready = false
        round++
        beganAt = SystemClock.uptimeMillis()
        runCatching { r.startListening(intent()) }.onFailure { inSegment = false; again() }
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        language?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        // Jarvis decides when you are done, so the recogniser should run through every pause.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 8000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 6000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 20000L)
        if (Build.VERSION.SDK_INT >= 33) {
            // A message goes out the way it was said.
            putExtra(RecognizerIntent.EXTRA_MASK_OFFENSIVE_WORDS, false)
            if (names.isNotEmpty()) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, names)
        }
    }

    private inner class Hearing(private val of: Int) : RecognitionListener {
        private val late get() = of != era || !active

        /** Nothing of this round yet. A recogniser that never says it is ready is believed after a moment. */
        private val early: Boolean get() {
            if (!ready && SystemClock.uptimeMillis() - beganAt > 400) ready = true
            return !ready
        }

        override fun onReadyForSpeech(params: Bundle?) { if (!late) ready = true }
        override fun onBeginningOfSpeech() { if (!late) ready = true }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onRmsChanged(rmsdB: Float) { if (!late && ready) out.onLevel(rmsdB) }

        override fun onPartialResults(b: Bundle?) {
            if (late || early) return
            val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (p.isEmpty() || p == partial) return
            partial = p
            trouble = 0
            out.onText(joined(p))
        }

        override fun onResults(b: Bundle?) {
            if (late || early) return
            inSegment = false
            val guesses = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(partial).filter { it.isNotEmpty() } }
            if (guesses.isNotEmpty()) {
                trouble = 0
                val before = joined("")
                partial = ""
                segments += guesses[0]
                out.onSentence(segments.size - 1, before, guesses)
            }
            next()
        }

        override fun onError(error: Int) {
            if (late) return
            val after = SystemClock.uptimeMillis() - beganAt
            Log.i(Session.TIMING, "the recogniser says $error, $after ms into round $round${if (ready) "" else ", before it was ready"}")
            // Being refused the microphone is always about now; anything else may be the end of the round before.
            if (ready || error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || error == SpeechRecognizer.ERROR_AUDIO) { over(error, after); return }
            val n = round
            main.postDelayed({ if (active && inSegment && n == round && !ready) over(error, 0) }, if (error in ends) 1500 else 160)
        }

        /** This round is over, and why. */
        private fun over(error: Int, after: Long) {
            inSegment = false
            // Words that were shown but never confirmed still count.
            if (partial.isNotBlank()) { segments += partial; partial = "" }
            when (error) {
                in ends -> if (after < 250) again() else next()
                SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 10 /* too many requests */, 11 /* server disconnected */ -> again()
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_AUDIO -> when {
                    stopping -> end()
                    !plain && google() != null -> { plain = true; again() }
                    !askedForeground -> { askedForeground = true; out.onNeedForeground() }
                    else -> fail("The microphone is busy", "Another app may be using it.")
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> when {
                    stopping -> end()
                    !preferOffline -> { preferOffline = true; again() }
                    else -> fail("Can't reach speech recognition", "Check your internet connection.")
                }
                12, 13 /* language not supported / unavailable */ -> if (language != null) { language = null; again() } else fail("Speech recognition isn't ready", "Open the Google app once to set it up.")
                else -> if (stopping) end() else fail("Listening stopped", "Error $error. Tap to try again.")
            }
        }
    }

    /** One sentence is done: go straight on with the next, unless listening is over. */
    private fun next() {
        if (stopping) end() else main.post { begin() }
    }

    /** The recogniser stumbled: a fresh one, at once the first time, then with a little more room. */
    private fun again() {
        if (stopping) { end(); return }
        renew()
        trouble++
        if (trouble > 6) { fail("Speech recognition is busy", "Try again in a moment."); return }
        main.postDelayed({ begin() }, if (trouble == 1) 0L else 60L * trouble)
    }

    /** Throws away what the recogniser is doing, but stays connected to it. */
    private fun drop() {
        inSegment = false
        partial = ""
        sr?.let { r -> era++; runCatching { r.cancel() }; runCatching { r.setRecognitionListener(Hearing(era)) } }
    }

    private fun renew() {
        inSegment = false
        era++
        sr?.let { r -> runCatching { r.cancel() }; runCatching { r.destroy() } }
        sr = null
    }

    private fun joined(p: String) = (segments + p).filter { it.isNotBlank() }.joinToString(" ")

    private fun end() { if (active) { stopping = true; out.onEnd() } }

    private fun fail(text: String, detail: String?) {
        if (!active) return
        renew()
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

    /**
     * Moves the microphone to the earbuds (a short "call" link). The phone's own microphone listens until the link is
     * there, so nothing you say first is lost. Never during a real call.
     */
    private fun routeToEarbuds() {
        if (audio.mode != AudioManager.MODE_NORMAL) return
        // The earbuds asked for an assistant: answer with hands-free voice recognition, which also opens their mic.
        if (headsetVr) HeadsetVr.start()?.let { d -> vrDevice = d; earbuds = true; return }
        if (Build.VERSION.SDK_INT >= 31) {
            val dev = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                ?: audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET } ?: return
            if (!runCatching { audio.setCommunicationDevice(dev) }.getOrDefault(false)) return
        } else {
            if (!audio.isBluetoothScoAvailableOffCall) return
            @Suppress("DEPRECATION") if (runCatching { audio.startBluetoothSco(); audio.isBluetoothScoOn = true }.isFailure) return
        }
        earbuds = true
        // In "communication" mode Android takes speech from the earbuds' microphone.
        if (oldMode == null) { oldMode = audio.mode; runCatching { audio.mode = AudioManager.MODE_IN_COMMUNICATION } }
    }

    private fun unrouteEarbuds() {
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

    private companion object {
        /** How a round ends when nobody spoke. */
        val ends = setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        val GOOGLE = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts")
    }
}
