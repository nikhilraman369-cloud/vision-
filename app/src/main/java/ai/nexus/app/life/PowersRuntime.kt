package ai.nexus.app.life

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import ai.nexus.app.NexusApp
import ai.nexus.core.life.ScreenMemory
import ai.nexus.core.life.ScrollGuard
import ai.nexus.core.life.Seen
import ai.nexus.core.life.ShakeDetector
import ai.nexus.core.life.Signatures
import ai.nexus.core.screen.ScreenClassifier
import ai.nexus.core.screen.ScreenKind
import ai.nexus.core.screen.ScreenSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * The phone side of NEXUS 3's superpowers: feeds the screen to Rewind, the Doomscroll Breaker and Next Move,
 * vibrates who-it-is signatures, and runs the SOS shake. Everything stays on the phone.
 */
class PowersRuntime(private val app: NexusApp) {
    private val ctx: Context = app
    private val prefs = ctx.getSharedPreferences("nexus", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val rewindDir = File(ctx.filesDir, "rewind").apply { mkdirs() }
    private val habitsFile = File(ctx.filesDir, "habits.tsv")

    // 4.1: off (Jarvis is kept to the essentials; these extras no longer have switches in Settings).
    fun rewindOn() = prefs.getBoolean("rewind", false)
    fun feelOn() = prefs.getBoolean("feel_who", false)
    fun scrollLimit() = prefs.getInt("scroll_limit", 0)          // 0 = off
    fun sosContacts(): List<String> = prefs.getString("sos_contacts", "").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    // ------------------------------------------------------------ start

    fun start() {
        val nexus = app.nexus
        app.scope.launch(Dispatchers.IO) {
            // Rewind: last 7 days from disk.
            val cutoff = System.currentTimeMillis() - 7 * 86_400_000L
            rewindDir.listFiles()?.forEach { f -> if (f.lastModified() < cutoff) f.delete() }
            val seen = rewindDir.listFiles()?.sortedBy { it.name }?.flatMap { f -> runCatching { f.readLines() }.getOrDefault(emptyList()).mapNotNull(ScreenMemory::decode) }.orEmpty()
            nexus.screenMemory.restore(seen.filter { it.timeMs >= cutoff })
            nexus.screenMemory.onAdd = { s -> app.scope.launch(Dispatchers.IO) { runCatching { File(rewindDir, day(s.timeMs) + ".tsv").appendText(ScreenMemory.encode(s) + "\n") } } }
            nexus.onRewindCleared = { app.scope.launch(Dispatchers.IO) { rewindDir.listFiles()?.forEach { it.delete() } } }
            // Next Move: your app habits.
            val habits = runCatching { habitsFile.readLines() }.getOrDefault(emptyList()).mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { p -> p[1].toLongOrNull()?.let { p[0] to it } } }
            nexus.predictor.restore(habits.takeLast(5000))
        }
        startSos()
    }

    private fun day(ms: Long) = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(ms))

    // ------------------------------------------------------------ screens (from the accessibility service)

    private val skip = setOf("com.android.systemui", "ai.nexus.app", "com.google.android.inputmethod.latin", "com.vivo.card", "com.android.launcher3",
        "com.bbk.launcher2", "com.google.android.apps.nexuslauncher", "com.vivo.launcher")
    @Volatile private var lastStored = 0L

    fun onScreen(s: ScreenSnapshot) {
        val pkg = s.packageName
        if (pkg in skip || pkg.contains("launcher") || pkg.contains("inputmethod")) return
        val now = System.currentTimeMillis()
        // Doomscroll Breaker
        val limit = scrollLimit()
        if (limit > 0) {
            val app = app
            app.nexus.scrollGuard.limitMin = limit
            val kind = ScreenClassifier.classify(s)
            val short = kind == ScreenKind.IG_REELS || kind == ScreenKind.YT_SHORTS
            val key = if (short) s.readableText().take(4).hashCode() else null
            when (val a = app.nexus.scrollGuard.onScreen(short, key, now)) {
                is ScrollGuard.Action.Nudge -> main.post { vibrate(longArrayOf(0, 200, 150, 200)); app.speakProactive(ScrollGuard.nudgeText(a, app.memory.settings.addressAs.ifBlank { "Boss" })) }
                is ScrollGuard.Action.PullOut -> main.post {
                    app.speakProactive(ScrollGuard.pullText(a, app.memory.settings.addressAs.ifBlank { "Boss" }))
                    main.postDelayed({ ai.nexus.app.service.NexusAccessibilityService.instance?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME) }, 2500)
                }
                null -> {}
            }
        }
        // Rewind: at most one snapshot every 2.5 s.
        if (rewindOn() && now - lastStored > 2500) {
            lastStored = now
            val label = app.nexus.apps.labelFor(pkg)
            app.nexus.screenMemory.add(pkg, label, now, s.readableText())
        }
    }

    /** The app in front changed (for Next Move). */
    fun onForeground(pkg: String) {
        if (pkg in skip || pkg.contains("launcher") || pkg.contains("inputmethod")) return
        val now = System.currentTimeMillis()
        val before = app.nexus.predictor.entries().size
        app.nexus.predictor.record(pkg, now)
        if (app.nexus.predictor.entries().size != before) app.scope.launch(Dispatchers.IO) { runCatching { habitsFile.appendText("$pkg\t$now\n") } }
    }

    // ------------------------------------------------------------ feel who it is

    private val lastBuzz = HashMap<String, Long>()

    /** A message or call from [name]: their own vibration. */
    fun feel(name: String) {
        if (!feelOn() || name.isBlank()) return
        val now = System.currentTimeMillis()
        synchronized(lastBuzz) { if (now - (lastBuzz[name] ?: 0L) < 8000) return; lastBuzz[name] = now }
        main.postDelayed({ vibrate(Signatures.patternFor(name)) }, 700)   // after the app's own buzz
    }

    fun vibrate(pattern: LongArray) {
        runCatching {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)!!.defaultVibrator
            else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)!!
            v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }

    // ------------------------------------------------------------ SOS shake

    private val shake = ShakeDetector()
    @Volatile var sosPending = false
        private set
    private var sosRunnable: Runnable? = null

    private fun startSos() {
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (sosContacts().isEmpty() || !prefs.getBoolean("sos_on", true)) return
                val m = Math.sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble())
                if (shake.onSample(m, System.currentTimeMillis()) && !sosPending) main.post { sosCountdown(dryRun = false) }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }, acc, SensorManager.SENSOR_DELAY_GAME)
    }

    /** 10 seconds of buzzing and a spoken warning; "cancel" (or "stop") stops it; then SMS with your location to each SOS contact. */
    fun sosCountdown(dryRun: Boolean) {
        if (sosPending) return
        sosPending = true
        vibrate(longArrayOf(0, 500, 200, 500, 200, 500))
        app.speakProactive(if (dryRun) "SOS test. In a real emergency I'd send your location now. Say cancel to stop." else "SOS in 10 seconds. Say cancel to stop.")
        var left = 10
        val tick = object : Runnable {
            override fun run() {
                if (!sosPending) return
                left--
                if (left > 0) { vibrate(longArrayOf(0, 120)); main.postDelayed(this, 1000); return }
                sosPending = false
                if (dryRun) { app.speakProactive("Test finished. Nothing was sent."); return }
                app.scope.launch { sendSos() }
            }
        }
        sosRunnable = tick
        main.postDelayed(tick, 1000)
    }

    fun cancelSos(): Boolean {
        if (!sosPending) return false
        sosPending = false
        sosRunnable?.let { main.removeCallbacks(it) }
        vibrate(longArrayOf(0, 60, 80, 60))
        app.speakProactive("SOS cancelled.")
        return true
    }

    private suspend fun sendSos() {
        val loc = runCatching { app.systemActions.currentLocation() }.getOrNull()
        val text = ShakeDetector.message(app.memory.settings.name, loc?.first, loc?.second)
        val sent = ArrayList<String>()
        for (who in sosContacts()) {
            val number = who.filter { it.isDigit() || it == '+' }.takeIf { it.count(Char::isDigit) >= 10 }
                ?: runCatching { app.systemActions.contacts(who).firstOrNull()?.numbers?.firstOrNull() }.getOrNull()
                ?: continue
            if (runCatching { app.systemActions.sendSms(number, text) }.getOrNull() is ai.nexus.core.device.SysResult.Done) sent += who
        }
        main.post { app.speakProactive(if (sent.isEmpty()) "I couldn't send the SOS. Check the SMS permission and your SOS contacts." else "SOS sent to ${sent.joinToString(" and ")} with your location.") }
    }
}
