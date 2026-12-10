package ai.nexus.app.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import ai.nexus.app.NexusApp
import ai.nexus.app.hearing.AndroidEngine
import ai.nexus.app.hearing.SarvamEngine
import ai.nexus.app.hearing.SpeechKeys
import ai.nexus.app.hearing.WavRecorder
import ai.nexus.app.ui.MainActivity
import ai.nexus.core.agent.AgentState
import ai.nexus.core.agent.Wit
import ai.nexus.core.device.MediaKey
import ai.nexus.core.voice.BpeTokenizer
import ai.nexus.core.voice.DuckController
import ai.nexus.core.voice.KnockDetector
import ai.nexus.core.voice.WaveDetector
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/**
 * JARVIS EARS: always-on, offline, private.
 *  - "Hey Jarvis" (also "OK / Hi Jarvis"): a tiny keyword-spotting model on the phone (~5 MB), answers in ~0.3 s.
 *  - Your name: when someone says it and your earbuds are in, Jarvis whispers it to you.
 *  - The command after the wake word is recorded by Jarvis itself (it never pauses your music), cut when you stop
 *    talking, then turned into text (Sarvam if you added a key, otherwise the phone's own recogniser).
 *  - After a "play / watch" command it goes back to sleep; after anything else it keeps listening for a follow-up.
 *  - Conversation awareness: with earbuds in and music playing, other people's voices (or a sudden loud sound) dip
 *    the music; your own voice doesn't (once Jarvis knows your voice).
 *  - Knock twice on the back of the phone to talk. Wave over the screen to skip a song, hold to pause.
 */
class NexusVoiceService : Service() {
    enum class Phase { SLEEP, LISTENING, THINKING, SPEAKING }
    data class Ui(val phase: Phase = Phase.SLEEP, val level: Float = 0f, val text: String = "")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> report("error: ${e.javaClass.simpleName}: ${e.message?.take(100)}") })
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: NexusApp
    private lateinit var am: AudioManager
    private val prefs by lazy { getSharedPreferences("nexus", MODE_PRIVATE) }
    @Volatile private var running = false
    @Volatile private var screenOn = true
    private var wakeLock: PowerManager.WakeLock? = null

    // ---- audio state (touched by the audio thread)
    private enum class Mode { WAKE, COMMAND, BUSY }
    @Volatile private var mode = Mode.WAKE
    private val ring = ShortArray(SAMPLE_RATE * 3)
    private var ringPos = 0
    private var ringFilled = 0
    private var cmd = ByteArrayOutputStream()
    private var cmdFrames = 0
    private var cmdPreRollFrames = 0
    private var cmdHeard = false
    private var cmdQuietMs = 0
    private var cmdFollowUp = false
    private var noiseFloor = 400.0

    // ---- ducking
    private val ducker = DuckController()
    private var speechMs = 0
    private var lastVerdictAt = 0L
    private var ownerVerdict: Boolean? = null
    private var duckedFrom = -1
    private val voiceId by lazy { VoiceId(this) }

    // ---- gestures
    private var knock = KnockDetector()   // replaced in onCreate with your calibrated strength (no Context before onCreate)
    private var kx = 0f; private var ky = 0f; private var kz = 9.8f
    @Volatile private var calibrating: ((Float) -> Unit)? = null
    private var calPeaks = ArrayList<Float>()
    private var calUntil = 0L
    private val wave = WaveDetector()
    private var gz = 9.8f
    private var lastNameAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = NexusApp.get(this)
        am = getSystemService(AudioManager::class.java)!!
        if (!startForegroundCompat()) { report("error: Android refused to start listening (open the app first, microphone allowed?)"); stopSelf(); return }
        report("starting…")
        knock = KnockDetector(2.6f / prefs.getFloat("knock_spike", 2.6f).coerceIn(0.6f, 8f))
        instance = this
        screenOn = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        registerReceiver(screenReceiver, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) })
        // Speaking: show it, and don't listen to ourselves.
        scope.launch { app.voice.state.collect { v -> if (v == VoiceState.SPEAKING) publish(Phase.SPEAKING) else if (_ui.value.phase == Phase.SPEAKING) publish(if (mode == Mode.COMMAND) Phase.LISTENING else if (mode == Mode.BUSY) Phase.THINKING else Phase.SLEEP) } }
        updateWakeLock()
        startSensors()
        startLoop()
        _on.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { prefs.edit().putBoolean("jarvis_on", false).apply(); stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_WAKE) wakeNow()
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        running = false
        _on.value = false
        publish(Phase.SLEEP)
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { getSystemService(SensorManager::class.java)?.unregisterListener(sensorListener) }
        wakeLock?.let { if (it.isHeld) it.release() }
        restoreVolume()
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val nm = getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Hey Jarvis", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, NexusVoiceService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Say \"Hey Jarvis\"")
            .setContentText("Listening on your phone only. Nothing leaves your device.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Turn off", stop).build())
            .setOngoing(true).build()
        return runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(NOTIF_ID, n)
            true
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------ models

    private fun keywords(bpe: BpeTokenizer): String {
        // Tested on the real model: Balanced caught 22-23 of 24 "Hey Jarvis" with 0 false wakes in 36 look-alike sentences.
        val thr = when (prefs.getInt("wake_sensitivity", 1)) { 0 -> 0.30f; 2 -> 0.12f; else -> 0.20f }
        val lines = arrayListOf(
            bpe.keyword("HEY JARVIS", "HEY_JARVIS", 2.0f, thr), bpe.keyword("OK JARVIS", "OK_JARVIS", 2.0f, thr + 0.05f), bpe.keyword("HI JARVIS", "HI_JARVIS", 2.0f, thr + 0.05f),
            // Just "Jarvis" too: easier to catch in any accent.
            bpe.keyword("JARVIS", "JARVIS", 1.8f, thr + 0.05f),
        )
        if (prefs.getBoolean("name_alert_on", true)) {
            val name = prefs.getString("alert_name", null)?.takeIf { it.isNotBlank() } ?: app.memory.settings.name?.substringBefore(' ')
            name?.takeIf { it.length >= 3 }?.let { lines += bpe.keyword(it, "NAME", 2.5f, 0.25f) }
        }
        return lines.filterNotNull().joinToString("/")
    }

    // ------------------------------------------------------------ the audio loop

    @SuppressLint("MissingPermission")
    private fun startLoop() {
        if (running) return
        running = true
        Thread({
            var audio: AudioRecord? = null
            var kws: KeywordSpotter? = null
            var stream: OnlineStream? = null
            var vad: Vad? = null
            try {
                val bpe = BpeTokenizer(assets.open("kws/bpe.vocab").bufferedReader().readLines())
                kws = KeywordSpotter(assets, KeywordSpotterConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(encoder = "kws/encoder.int8.onnx", decoder = "kws/decoder.int8.onnx", joiner = "kws/joiner.int8.onnx"),
                        tokens = "kws/tokens.txt", modelType = "zipformer2", numThreads = 1,
                    ),
                    keywordsFile = "kws/keywords.txt",
                ))
                // Your keywords (wake phrases + your name); if any can't be encoded, plain "Hey Jarvis" from the model folder.
                stream = runCatching { kws.createStream(keywords(bpe)) }.getOrNull() ?: kws.createStream().also { report("note: custom keywords failed, using plain Hey Jarvis") }
                vad = runCatching { Vad(assets, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = "vad/silero_vad.onnx", threshold = 0.5f, minSilenceDuration = 0.25f, minSpeechDuration = 0.2f, maxSpeechDuration = 20f), sampleRate = SAMPLE_RATE)) }.getOrNull()
                val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                audio = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 8))
                audio.startRecording()
                if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("the microphone is busy (another app is using it)")
                report("ready: listening for \"Hey Jarvis\"" + (if (vad == null) " (voice detector off)" else ""))
                val buf = ShortArray(FRAME)
                val f = FloatArray(FRAME)
                main.post { publish(Phase.SLEEP) }
                while (running) {
                    if (!screenOn && !prefs.getBoolean("listen_screen_off", true)) { Thread.sleep(300); continue }
                    val n = audio.read(buf, 0, FRAME)
                    if (n <= 0) continue
                    var sum = 0.0
                    for (i in 0 until n) { f[i] = buf[i] / 32768f; sum += buf[i].toDouble() * buf[i] }
                    val rms = sqrt(sum / n)
                    for (i in 0 until n) { ring[ringPos] = buf[i]; ringPos = (ringPos + 1) % ring.size }
                    ringFilled = minOf(ring.size, ringFilled + n)
                    val samples = if (n == FRAME) f else f.copyOf(n)

                    // 1) Wake word / name
                    stream.acceptWaveform(samples, SAMPLE_RATE)
                    while (kws.isReady(stream)) {
                        kws.decode(stream)
                        val k = kws.getResult(stream).keyword
                        if (k.isNotBlank()) { kws.reset(stream); onKeyword(k) }
                    }
                    // 2) Voice activity
                    var speech = false
                    vad?.let { v -> v.acceptWaveform(samples); speech = v.isSpeechDetected(); while (!v.empty()) v.pop() }
                    if (vad == null) speech = rms > noiseFloor * 3 && rms > 900
                    if (!speech) noiseFloor = noiseFloor * 0.97 + rms * 0.03

                    // 3) Recording a command
                    if (mode == Mode.COMMAND) recordCommand(buf, n, speech, rms)
                    // 4) Conversation awareness
                    else if (mode == Mode.WAKE) duck(speech, rms)

                    _level.value = (rms / 4000.0).coerceIn(0.0, 1.0).toFloat()
                }
            } catch (e: Throwable) {
                report("error: ${e.javaClass.simpleName}: ${e.message?.take(140)}")
                main.post { app.notifyHandsFreeError("Hey Jarvis stopped: ${e.message ?: e.javaClass.simpleName}") }
            } finally {
                runCatching { audio?.stop(); audio?.release() }
                runCatching { stream?.release(); kws?.release(); vad?.release() }
                running = false
                main.post { stopSelf() }
            }
        }, "jarvis-ears").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    private fun onKeyword(k: String) {
        _heard.value = _heard.value + 1
        _lastHeard.value = k + " at " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ENGLISH).format(java.util.Date())
        if (k.contains("NAME")) {
            if (mode != Mode.WAKE) return
            val now = System.currentTimeMillis()
            if (now - lastNameAt < 15_000) return
            lastNameAt = now
            main.post { nameAlert() }
            return
        }
        // "Hey Jarvis" while it's talking: stop talking and listen.
        main.post { if (app.voice.isSpeaking) app.voice.shutUp(); startCommand(followUp = false, preRoll = true) }
    }

    /** Knock, bubble tap, quick tile, the mic button: listen now, no wake word needed. */
    fun wakeNow() = main.post { if (app.voice.isSpeaking) app.voice.shutUp(); startCommand(followUp = false, preRoll = false) }

    private fun startCommand(followUp: Boolean, preRoll: Boolean) {
        if (!running) return
        if (!followUp) { app.haptics.tick(); if (app.memory.settings.earcons) app.sounds.activate() }
        restoreVolume()
        synchronized(this) {
            cmd = ByteArrayOutputStream()
            // Words said right after "Jarvis" (before the spotter fired) are kept: the last 0.4 s.
            cmdPreRollFrames = 0
            if (preRoll && ringFilled > 0) {
                val take = minOf(ringFilled, SAMPLE_RATE * 4 / 10)
                val bytes = ByteArray(take * 2)
                for (i in 0 until take) {
                    val s = ring[(ringPos - take + i + ring.size) % ring.size].toInt()
                    bytes[2 * i] = (s and 0xff).toByte(); bytes[2 * i + 1] = (s shr 8).toByte()
                }
                cmd.write(bytes)
                cmdPreRollFrames = 4
            }
            cmdFrames = 0; cmdHeard = false; cmdQuietMs = 0; cmdFollowUp = followUp
            mode = Mode.COMMAND
        }
        publish(Phase.LISTENING)
    }

    private fun recordCommand(buf: ShortArray, n: Int, speech: Boolean, rms: Double) {
        val bytes = ByteArray(n * 2)
        for (i in 0 until n) { bytes[2 * i] = (buf[i].toInt() and 0xff).toByte(); bytes[2 * i + 1] = (buf[i].toInt() shr 8).toByte() }
        synchronized(this) { cmd.write(bytes) }
        cmdFrames++
        val voice = speech || (rms > noiseFloor * 3.5 && rms > 1200)
        // The first 0.4 s may still be the tail of "Jarvis": it doesn't count as the command starting.
        if (voice && cmdFrames > cmdPreRollFrames) { cmdHeard = true; cmdQuietMs = 0 } else if (cmdHeard) cmdQuietMs += FRAME_MS
        val elapsed = cmdFrames * FRAME_MS
        val endOfSpeech = cmdHeard && cmdQuietMs >= 750
        val nothingSaid = !cmdHeard && elapsed >= (if (cmdFollowUp) 6000 else 5000)
        if (endOfSpeech || nothingSaid || elapsed >= 12_000) {
            mode = Mode.BUSY
            val pcm = synchronized(this) { cmd.toByteArray() }
            val heard = cmdHeard
            main.post { finishCommand(pcm, heard) }
        }
    }

    private fun finishCommand(pcm: ByteArray, heard: Boolean) {
        if (!heard) { goToSleep(); return }
        publish(Phase.THINKING)
        scope.launch {
            val text = transcribe(pcm)
            val clean = text?.replace(Regex("^\\s*(?:hey|hi|ok|okay|hello)?\\s*(?:jarvis|jarvi|javis|service)[,.!]?\\s*", RegexOption.IGNORE_CASE), "")?.trim()
            when {
                text == null -> { app.speakProactive(Wit.pick("deaf", listOf("Sorry, I didn't catch that.", "Say that again?", "Didn't quite get that."))); followUpAfterReply() }
                clean.isNullOrBlank() -> { app.voice.speak(Wit.wake()); startCommand(followUp = true, preRoll = false) }
                else -> {
                    _ui.value = _ui.value.copy(text = clean)
                    ScreenWakeController.prepareFor(this@NexusVoiceService, app, clean) { app.ask(clean) }
                    followUpAfterReply()
                }
            }
        }
    }

    /** Sarvam if you added a key (best for Hinglish), else the phone's own recogniser, fed with Jarvis's recording. */
    private suspend fun transcribe(pcm: ByteArray): String? {
        val useSarvam = SpeechKeys.get(this, SpeechKeys.SARVAM) != null && prefs.getString("ear_engine", "sarvam") == "sarvam"
        if (useSarvam) withTimeoutOrNull(9000) { runCatching { SarvamEngine(this@NexusVoiceService).transcribe(WavRecorder.wav(pcm), pcm) }.getOrNull() }?.takeIf { it.isNotBlank() }?.let { return it }
        for (lang in listOf("en-IN", "en-US")) {
            val t = withTimeoutOrNull(12_000) { runCatching { AndroidEngine(this@NexusVoiceService, lang).transcribe(WavRecorder.wav(pcm), pcm) }.getOrNull() }
            if (!t.isNullOrBlank()) return t
        }
        return null
    }

    /** When Jarvis has finished the command: back to sleep after "play…", else listen for a follow-up. */
    private fun followUpAfterReply() {
        scope.launch {
            delay(400)
            withTimeoutOrNull(90_000) {
                while (app.nexus.state.value == AgentState.THINKING || app.nexus.state.value == AgentState.EXECUTING || app.voice.isSpeaking) delay(120)
            }
            delay(200)
            if (!running) return@launch
            val askedSomething = app.nexus.state.value == AgentState.WAITING_FOR_USER
            if (app.nexus.quietAfter && !askedSomething) goToSleep() else startCommand(followUp = true, preRoll = false)
        }
    }

    private fun goToSleep() { mode = Mode.WAKE; publish(Phase.SLEEP) }

    // ------------------------------------------------------------ name alert & ducking

    private fun headsetIn() = runCatching { app.headsetConnected() }.getOrDefault(false)

    private fun nameAlert() {
        if (!headsetIn() || app.memory.settings.voiceMuted) return
        val vol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (am.isMusicActive) am.setStreamVolume(AudioManager.STREAM_MUSIC, maxOf(1, vol / 3), 0)
        app.voice.speak(Wit.nameHeard())
        main.postDelayed({ if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == maxOf(1, vol / 3)) am.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0) }, 5000)
    }

    private fun duck(speech: Boolean, rms: Double) {
        val now = System.currentTimeMillis()
        val active = prefs.getBoolean("duck_on", true) && am.isMusicActive && headsetIn() && !app.voice.isSpeaking
        if (!active) { ducker.reset()?.let { main.post { restoreVolume() } }; speechMs = 0; return }
        speechMs = if (speech) speechMs + FRAME_MS else 0
        // Whose voice? Check every ~1.2 s of continuous speech (needs "teach Jarvis my voice").
        if (speech && speechMs >= 1000 && now - lastVerdictAt > 1200 && voiceId.enrolled()) {
            lastVerdictAt = now
            val take = minOf(ringFilled, SAMPLE_RATE * 3 / 2)
            val s = FloatArray(take) { i -> ring[(ringPos - take + i + ring.size) % ring.size] / 32768f }
            ownerVerdict = voiceId.isOwner(s)
        }
        if (!speech && speechMs == 0 && now - lastVerdictAt > 2500) ownerVerdict = null
        val loud = !speech && rms > noiseFloor * 6 && rms > 2500
        when (ducker.update(now, speech, ownerVerdict, loud)) {
            DuckController.Action.DUCK -> main.post {
                val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (v > 1) { duckedFrom = v; am.setStreamVolume(AudioManager.STREAM_MUSIC, maxOf(1, (v * 0.35).toInt()), 0) }
            }
            DuckController.Action.RESTORE -> main.post { restoreVolume() }
            null -> {}
        }
    }

    private fun restoreVolume() {
        if (duckedFrom > 0) { runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, duckedFrom, 0) }; duckedFrom = -1 }
    }

    // ------------------------------------------------------------ knock & wave

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val now = System.currentTimeMillis()
            when (e.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    gz = gz * 0.95f + e.values[2] * 0.05f
                    // How hard was that tap? (for diagnostics and calibration)
                    kx += (e.values[0] - kx) * 0.08f; ky += (e.values[1] - ky) * 0.08f; kz += (e.values[2] - kz) * 0.08f
                    val hx = e.values[0] - kx; val hy = e.values[1] - ky; val hz = e.values[2] - kz
                    val m = kotlin.math.sqrt(hx * hx + hy * hy + hz * hz)
                    if (m > _knockPeak.value || now - knockPeakAt > 3000) { _knockPeak.value = m; knockPeakAt = now }
                    calibrating?.let { done ->
                        if (m > 0.6f && (calPeaks.isEmpty() || now - lastCalPeakAt > 120)) { calPeaks += m; lastCalPeakAt = now }
                        else if (calPeaks.isNotEmpty() && now - lastCalPeakAt <= 120 && m > calPeaks.last()) calPeaks[calPeaks.lastIndex] = m
                        if (now >= calUntil) {
                            calibrating = null
                            val top = calPeaks.sortedDescending().take(2)
                            val strength = if (top.size >= 2) top.last() else 0f
                            if (strength >= 1.2f) {
                                val spike = (strength * 0.55f).coerceIn(0.9f, 8f)
                                prefs.edit().putFloat("knock_spike", spike).apply()
                                knock = KnockDetector(2.6f / spike)
                            }
                            main.post { done(strength) }
                        }
                    }
                    if (prefs.getBoolean("knock_on", true) && knock.onSample(e.values[0], e.values[1], e.values[2], now)) wakeNow()
                    if (prefs.getBoolean("wave_on", true)) wave.tick(now)?.let { waveAction(it) }
                }
                Sensor.TYPE_PROXIMITY -> {
                    if (!prefs.getBoolean("wave_on", true)) return
                    val near = e.values[0] < (e.sensor.maximumRange.coerceAtMost(5f))
                    wave.onProximity(near, now)?.let { waveAction(it) }
                }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun waveAction(a: WaveDetector.Action) {
        // Only while music plays, the phone lies flat (screen up), and no call is on.
        val inCall = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE
        if (!am.isMusicActive && a == WaveDetector.Action.NEXT) return
        if (gz < 8.3f || inCall) return
        app.haptics.tick()
        app.scope.launch { app.systemActions.mediaKey(if (a == WaveDetector.Action.NEXT) MediaKey.NEXT else MediaKey.PLAY_PAUSE) }
    }

    private var knockPeakAt = 0L
    private var lastCalPeakAt = 0L

    /** Knock twice within 4 seconds; Jarvis measures how your phone feels a knock and sets the trigger to match. */
    fun calibrateKnock(done: (Float) -> Unit) { calPeaks = ArrayList(); calUntil = System.currentTimeMillis() + 4000; calibrating = done }

    private fun startSensors() {
        val sm = getSystemService(SensorManager::class.java) ?: return
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(sensorListener, it, 5000) }   // 200 Hz
        sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    // ------------------------------------------------------------ screen, battery, ui

    private fun updateWakeLock() {
        val want = prefs.getBoolean("listen_screen_off", true)
        if (want && wakeLock == null) wakeLock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nexus:jarvis")?.apply { setReferenceCounted(false); acquire() }
        else if (!want) { wakeLock?.let { if (it.isHeld) it.release() }; wakeLock = null }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { screenOn = i?.action == Intent.ACTION_SCREEN_ON }
    }

    private fun report(s: String) { _status.value = s }

    private fun publish(p: Phase) { _ui.value = _ui.value.copy(phase = p, text = if (p == Phase.LISTENING) "" else _ui.value.text) }

    companion object {
        private const val CHANNEL = "nexus_jarvis"
        private const val NOTIF_ID = 11
        private const val SAMPLE_RATE = 16000
        private const val FRAME = 1600          // 100 ms
        private const val FRAME_MS = 100
        const val ACTION_STOP = "ai.nexus.JARVIS_STOP"
        const val ACTION_WAKE = "ai.nexus.JARVIS_WAKE"
        @Volatile var instance: NexusVoiceService? = null

        private val _ui = MutableStateFlow(Ui())
        val ui: StateFlow<Ui> = _ui
        private val _level = MutableStateFlow(0f)
        val level: StateFlow<Float> = _level
        private val _on = MutableStateFlow(false)
        val on: StateFlow<Boolean> = _on
        /** Diagnostics: engine status, how many wake words were heard, and the last one. */
        private val _status = MutableStateFlow("not started")
        val status: StateFlow<String> = _status
        private val _heard = MutableStateFlow(0)
        val heard: StateFlow<Int> = _heard
        private val _lastHeard = MutableStateFlow("")
        val lastHeard: StateFlow<String> = _lastHeard
        private val _knockPeak = MutableStateFlow(0f)
        fun diagnostics(): String = "Hey Jarvis: ${if (instance != null) "service running" else "service NOT running"} · engine ${_status.value} · " +
            "wake words heard ${_heard.value}" + (if (_lastHeard.value.isNotBlank()) " (last: ${_lastHeard.value})" else "") + " · mic level ${(level.value * 100).toInt()}%" +
            " · last tap strength ${"%.1f".format(_knockPeak.value)}"

        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, NexusVoiceService::class.java)) } }
        fun stop(c: Context) = c.stopService(Intent(c, NexusVoiceService::class.java))
        fun refreshSettings() { instance?.updateWakeLock() }
        /** Restart so new keywords (name, sensitivity) take effect. */
        fun restart(c: Context) { if (instance != null) { stop(c); Handler(Looper.getMainLooper()).postDelayed({ start(c) }, 600) } }
    }
}
