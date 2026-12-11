package ai.nexus.app.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.os.SystemClock
import androidx.core.content.ContextCompat
import ai.nexus.app.NexusApp
import ai.nexus.app.ui.MainActivity
import ai.nexus.core.agent.Wit
import ai.nexus.core.device.MediaKey
import ai.nexus.core.voice.DuckController
import ai.nexus.core.voice.KnockDetector
import ai.nexus.core.voice.WaveDetector
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.OnlineStream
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * JARVIS EARS: always-on, offline, private.
 *  - "Hey Jarvis" (also "OK / Hi Jarvis", or just "Jarvis"): a tiny keyword-spotting model on the phone, ~0.3 s.
 *  - Double-tap the back of the phone: same as saying "Hey Jarvis".
 *  - Then ONE command: this service hands the microphone to the phone's speech recogniser (Google's), which hears
 *    your command live; Jarvis does it and goes back to sleep. The microphone comes back here for "Hey Jarvis".
 *  - Your name: when someone says it and your earbuds are in, Jarvis tells you.
 *  - Conversation awareness: with earbuds in and music playing, other people's voices (or a sudden loud sound) dip
 *    the music; your own voice doesn't (once Jarvis knows your voice).
 *  - Wave over the screen to skip a song, hold to pause.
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
    private var wakeLock: PowerManager.WakeLock? = null

    // ---- the microphone: ours while waiting for "Hey Jarvis", lent to the recogniser while you give a command
    @Volatile private var micWanted = true
    @Volatile private var micHeld = false
    private val gate: (() -> Unit) -> Unit = { then -> lendMic(then) }

    // ---- audio state (touched by the audio thread)
    private val ring = ShortArray(SAMPLE_RATE * 3)
    private var ringPos = 0
    private var ringFilled = 0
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
    private var lightBaseAt = 0L
    private var lightNearSince = 0L
    private var lightCoverAt = 0L
    private var lastWaveAt = 0L
    @Volatile internal var gz = 9.8f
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
        // The recogniser borrows the microphone for your command and gives it back when it's done.
        app.voice.micGate = gate
        scope.launch {
            app.voice.state.collectLatest { v ->
                if (v != VoiceState.LISTENING && v != VoiceState.HEARING) { delay(250); if (!app.voice.listening) micWanted = true }
            }
        }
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
        if (::app.isInitialized && app.voice.micGate === gate) app.voice.micGate = null
        micWanted = true
        publish(Phase.SLEEP)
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
        val talk = PendingIntent.getService(this, 2, Intent(this, NexusVoiceService::class.java).setAction(ACTION_WAKE), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(ai.nexus.app.R.drawable.ic_stat_jarvis)
            .setContentTitle("Say \"Hey Jarvis\"")
            .setContentText("Or double-tap the back of your phone. The wake word runs on your phone only.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Talk", talk).build())
            .addAction(Notification.Action.Builder(null, "Turn off", stop).build())
            .setOngoing(true).build()
        return runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(NOTIF_ID, n)
            true
        }.getOrDefault(false)
    }

    private fun alertName(): String? = if (!prefs.getBoolean("name_alert_on", true)) null
        else prefs.getString("alert_name", null)?.takeIf { it.isNotBlank() } ?: app.memory.settings.name?.substringBefore(' ')

    // ------------------------------------------------------------ the microphone

    /** The recogniser needs the microphone for your command: let go of it (and of any music dip), then let it start. */
    private fun lendMic(then: () -> Unit) {
        micWanted = false
        restoreVolume()
        val started = SystemClock.uptimeMillis()
        val check = object : Runnable {
            override fun run() { if (!micHeld || !running || SystemClock.uptimeMillis() - started > 700) then() else main.postDelayed(this, 15) }
        }
        check.run()
    }

    @SuppressLint("MissingPermission")
    private fun openMic(): AudioRecord? = runCatching {
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val a = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 8))
        if (a.state != AudioRecord.STATE_INITIALIZED) { a.release(); return null }
        a.startRecording()
        if (a.recordingState != AudioRecord.RECORDSTATE_RECORDING) { runCatching { a.stop() }; a.release(); return null }
        a
    }.getOrNull()

    // ------------------------------------------------------------ the audio loop

    private fun startLoop() {
        if (running) return
        running = true
        Thread({
            var audio: AudioRecord? = null
            var kws: KeywordSpotter? = null
            var stream: OnlineStream? = null
            var vad: Vad? = null
            var micFails = 0
            try {
                val bpe = JarvisKws.tokenizer(this)
                kws = JarvisKws.create(this)
                // Your keywords (wake phrases + your name); if any can't be encoded, plain "Hey Jarvis" from the model folder.
                stream = runCatching { kws.createStream(JarvisKws.keywords(bpe, JarvisKws.threshold(prefs), alertName())) }.getOrNull()
                    ?: kws.createStream().also { report("note: custom keywords failed, using plain Hey Jarvis") }
                vad = runCatching { Vad(assets, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = "vad/silero_vad.onnx", threshold = 0.5f, minSilenceDuration = 0.25f, minSpeechDuration = 0.2f, maxSpeechDuration = 20f), sampleRate = SAMPLE_RATE)) }.getOrNull()
                val buf = ShortArray(FRAME)
                val f = FloatArray(FRAME)
                main.post { publish(Phase.SLEEP) }
                while (running) {
                    // The recogniser has the microphone (you're giving a command): wait.
                    if (!micWanted) {
                        if (audio != null) { runCatching { audio.stop() }; runCatching { audio.release() }; audio = null }
                        micHeld = false
                        _level.value = 0f
                        Thread.sleep(20); continue
                    }
                    if (audio == null) {
                        audio = openMic()
                        if (audio == null) {
                            micFails++
                            report("waiting: the microphone is busy (a call, or another app is recording)")
                            Thread.sleep(if (micFails < 5) 500L else 2000L); continue
                        }
                        micFails = 0
                        micHeld = true
                        runCatching { kws.reset(stream) }
                        report("ready: listening for \"Hey Jarvis\"" + (if (vad == null) " (voice detector off)" else ""))
                    }
                    val n = audio.read(buf, 0, FRAME)
                    if (n <= 0) {
                        if (n < 0) { runCatching { audio.stop() }; runCatching { audio.release() }; audio = null; micHeld = false; Thread.sleep(200) }
                        continue
                    }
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

                    // 3) Conversation awareness (not while Jarvis is busy with you)
                    if (!app.voice.listening) duck(speech, rms)

                    _level.value = (rms / 4000.0).coerceIn(0.0, 1.0).toFloat()
                }
            } catch (e: Throwable) {
                report("error: ${e.javaClass.simpleName}: ${e.message?.take(140)}")
                main.post { app.notifyHandsFreeError("\"Hey Jarvis\" stopped: ${e.message ?: e.javaClass.simpleName}. Double-tap and the mic button still work.") }
            } finally {
                runCatching { audio?.stop(); audio?.release() }
                runCatching { stream?.release(); kws?.release(); vad?.release() }
                micHeld = false
                running = false
                main.post { stopSelf() }
            }
        }, "jarvis-ears").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    private fun onKeyword(k: String) {
        _heard.value = _heard.value + 1
        _lastHeard.value = k + " at " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ENGLISH).format(java.util.Date())
        if (k.contains("NAME")) {
            if (app.voice.listening || app.voice.isSpeaking) return
            val now = System.currentTimeMillis()
            if (now - lastNameAt < 15_000) return
            lastNameAt = now
            main.post { nameAlert() }
            return
        }
        // Jarvis saying its own name ("I'm Jarvis") must not wake it up.
        if (app.voice.isSpeaking && app.voice.speakingText.contains("jarvis", ignoreCase = true)) return
        main.post { app.wake() }
    }

    /** Double-tap, the notification's Talk button: listen for one command now, no wake word needed. */
    fun wakeNow() = main.post { app.wake() }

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
        // Whose voice? Check every ~1.2 s of continuous speech (needs "Train Jarvis to my voice").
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

    // ------------------------------------------------------------ double-tap & wave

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
                        return
                    }
                    if (prefs.getBoolean("knock_on", true) && knock.onSample(e.values[0], e.values[1], e.values[2], now)) knocked(now)
                    if (prefs.getBoolean("wave_on", true)) wave.tick(now)?.let { waveAction(it) }
                }
                Sensor.TYPE_PROXIMITY -> {
                    proxEvents++
                    handChanged(e.values[0] < (e.sensor.maximumRange.coerceAtMost(5f)), now, fromLight = false)
                }
                // Many vivo/iQOO phones never give apps real proximity readings (their sensor is "virtual"), so the light
                // sensor next to it is always watched too: a hand over the top of the screen makes it suddenly dark.
                Sensor.TYPE_LIGHT -> lightReading(e.values[0], now)
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun waveAction(a: WaveDetector.Action) {
        // Both sensors may see the same wave: act once.
        val t = System.currentTimeMillis()
        if (t - lastWaveAt < 900) return
        lastWaveAt = t
        // Only while music plays, the phone lies flat (screen up), and no call is on.
        val inCall = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE
        val name = if (a == WaveDetector.Action.NEXT) "next song" else "pause/play"
        if (inCall) { waveLast = "$name ignored: a call is on"; return }
        if (gz < 7.5f) { waveLast = "$name ignored: phone isn't lying flat, screen up"; return }
        if (!am.isMusicActive && a == WaveDetector.Action.NEXT) { waveLast = "next song ignored: no music playing"; return }
        waveLast = "✓ $name"
        app.haptics.tick()
        app.scope.launch { app.systemActions.mediaKey(if (a == WaveDetector.Action.NEXT) MediaKey.NEXT else MediaKey.PLAY_PAUSE) }
    }

    /**
     * A double-tap was felt. Not everything that feels like one is: a finger tapping or typing on the screen, the
     * phone bumping in a pocket or bag, or a call against your ear. Those are ignored (and the reason shown in
     * Settings) instead of waking Jarvis by mistake.
     */
    private fun knocked(now: Long) {
        if (app.voice.listening) return // already listening: nothing to do
        val inCall = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE
        val why = when {
            now - ai.nexus.app.service.NexusAccessibilityService.lastTouchAt < 900 -> "a finger was on the screen"
            proxNear && proxNearAt > 0 && now - proxNearAt > 1200 -> "the phone seems to be in a pocket or face down"
            inCall -> "a call is on"
            else -> null
        }
        knockLast = if (why != null) "double-tap ignored: $why" else "✓ double-tap woke Jarvis"
        if (why == null) wakeNow()
    }

    private var knockPeakAt = 0L
    private var lastCalPeakAt = 0L

    /** Double-tap a few times within 4 seconds; Jarvis measures how your phone feels a tap and sets the trigger to match. */
    fun calibrateKnock(done: (Float) -> Unit) { calPeaks = ArrayList(); calUntil = System.currentTimeMillis() + 4000; calibrating = done }

    /**
     * Light sensor → "is a hand over it?". The normal light level is learned slowly (over ~2 s) from uncovered
     * readings, so a lamp switching on or off or the phone moving doesn't break it; a sudden drop to under 40%
     * is a hand; back over 60% is the hand gone. Covered for more than 4 s = the room got darker: re-learn.
     */
    private fun lightReading(lux: Float, now: Long) {
        lightLux = lux; lightEvents++; lightAt = now
        val dt = (now - lightBaseAt).coerceIn(0, 5000); lightBaseAt = now
        if (lightNear) {
            if (lux > lightBase * 0.6f) { lightNear = false; handChanged(false, now, fromLight = true) }
            else if (now - lightNearSince > 4000) { lightBase = lux.coerceAtLeast(0.1f); lightNear = false; handChanged(false, now, fromLight = true) }
            return
        }
        if (lightBase >= 5f && lux < lightBase * 0.4f) { lightNear = true; lightNearSince = now; handChanged(true, now, fromLight = true); return }
        lightBase = if (lightBase <= 0f) lux else lightBase + (lux - lightBase) * (dt / 2000f).coerceIn(0.02f, 1f)
    }

    /** Your hand covered or uncovered the top of the screen (proximity sensor, or the light sensor). */
    private fun handChanged(near: Boolean, now: Long, fromLight: Boolean) {
        if (fromLight) lightHand = near else proxNear = near
        val since = if (fromLight) lightCoverAt else proxNearAt
        if (near) { if (fromLight) lightCoverAt = now else proxNearAt = now }
        else {
            if (since > 0) waveLast = "hand covered it for ${now - since} ms (${if (fromLight) "light" else "proximity"} sensor)"
            if (fromLight) lightCoverAt = 0 else proxNearAt = 0
        }
        if (!prefs.getBoolean("wave_on", true)) return
        if (!fromLight) { wave.onProximity(near, now)?.let { waveAction(it) }; return }
        // Light sensor: decide when the hand comes away, so lights going off (dark for a long time) never counts.
        if (!near && since > 0) {
            val d = now - since
            when (d) {
                in 40..950 -> waveAction(WaveDetector.Action.NEXT)
                in 1000..2500 -> waveAction(WaveDetector.Action.PLAY_PAUSE)
                else -> {}
            }
        }
    }

    private fun startSensors() {
        val sm = getSystemService(SensorManager::class.java) ?: return
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(sensorListener, it, 5000) }   // 200 Hz
        // Every proximity sensor the phone lists (wake-up and normal): some phones only feed one of them.
        val prox = runCatching { sm.getSensorList(Sensor.TYPE_PROXIMITY) }.getOrDefault(emptyList())
        proxPresent = prox.isNotEmpty()
        prox.forEach { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_FASTEST) }
        val light = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
        lightPresent = light != null
        light?.let { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_FASTEST) }
    }

    // ------------------------------------------------------------ battery, ui

    /** Keeps listening with the screen off (a partial wake lock: the screen stays off). */
    private fun updateWakeLock() {
        if (wakeLock == null) wakeLock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nexus:jarvis")?.apply { setReferenceCounted(false); acquire() }
    }

    private fun report(s: String) { _status.value = s }

    private fun publish(p: Phase) { _ui.value = _ui.value.copy(phase = p) }

    companion object {
        private const val CHANNEL = "nexus_jarvis"
        private const val NOTIF_ID = 11
        private const val SAMPLE_RATE = JarvisKws.SAMPLE_RATE
        private const val FRAME = 640           // 40 ms: the microphone is handed over quickly when you wake Jarvis
        private const val FRAME_MS = 40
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
        @Volatile private var proxPresent = true
        @Volatile private var proxNear = false
        @Volatile private var proxNearAt = 0L
        @Volatile private var proxEvents = 0
        @Volatile private var waveLast = ""
        @Volatile private var knockLast = ""
        @Volatile private var lightPresent = false
        @Volatile private var lightEvents = 0
        @Volatile private var lightLux = 0f
        @Volatile private var lightBase = 0f
        @Volatile private var lightNear = false
        @Volatile private var lightHand = false
        @Volatile private var lightAt = 0L

        /** Live wave-sensor line for Settings: does the phone feel your hand, is it flat, what happened last. */
        fun waveStatus(): String {
            val svc = instance ?: return "Wave sensor: Jarvis is off, turn \"Hey Jarvis\" on first."
            val now = System.currentTimeMillis()
            val flat = svc.gz >= 7.5f
            val hand = if (proxNear || lightHand) "✋ hand detected" else if (proxEvents == 0 && lightEvents == 0) "cover the top of the screen" else "clear"
            val sensors = buildList {
                if (proxEvents >= 2) add("proximity ✓")
                if (lightPresent) add(
                    if (lightEvents == 0) "light: no readings yet"
                    else "light ${lightLux.toInt()} lux (normal ${lightBase.toInt()})" +
                        (if (lightBase < 5f) " · too dark, needs some room light" else "") +
                        (if (now - lightAt > 15_000) " · no reading for ${(now - lightAt) / 1000} s (phone may pause it with the screen off)" else "")
                )
                if (isEmpty()) add(if (!proxPresent && !lightPresent) "no usable sensor, wave can't work" else "no readings yet")
            }
            return "Wave sensor: $hand · phone ${if (flat) "flat ✓" else "not flat"}\nUsing: ${sensors.joinToString(" · ")}" + (if (waveLast.isNotBlank()) "\nLast: $waveLast" else "")
        }

        /** What you just said (shown on the glowing edge while Jarvis works on it). */
        fun showHeard(text: String) { _ui.value = _ui.value.copy(text = text) }

        fun diagnostics(): String = "Hey Jarvis: ${if (instance != null) "service running" else "service NOT running"} · ears ${_status.value} · " +
            "wake words heard ${_heard.value}" + (if (_lastHeard.value.isNotBlank()) " (last: ${_lastHeard.value})" else "") + " · mic level ${(level.value * 100).toInt()}%" +
            " · last tap strength ${"%.1f".format(_knockPeak.value)}" + (if (knockLast.isNotBlank()) " · $knockLast" else "") +
            (instance?.app?.voice?.let { v -> " · recogniser ${v.recognizerName}" + (v.hearingIssue.value?.let { " · last hearing problem: $it" } ?: "") } ?: "")

        /** One friendly line for Settings. */
        fun summary(): String {
            val s = _status.value
            return when {
                instance == null -> "○ Off. Turn it on to wake Jarvis by voice."
                s.startsWith("ready") -> "● Listening for \"Hey Jarvis\"" + (if (_heard.value > 0) " · heard you ${_heard.value}×" else "")
                s.startsWith("waiting") -> "◌ Microphone busy (a call or another app). Waiting…"
                s.startsWith("error") -> "⚠ " + s.removePrefix("error: ")
                else -> "◌ Starting…"
            }
        }

        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, NexusVoiceService::class.java)) } }
        fun stop(c: Context) = c.stopService(Intent(c, NexusVoiceService::class.java))
        fun refreshSettings() { instance?.updateWakeLock() }
        /** Restart so new keywords (name, sensitivity) take effect. */
        fun restart(c: Context) { if (instance != null) { stop(c); Handler(Looper.getMainLooper()).postDelayed({ start(c) }, 600) } }
    }
}
