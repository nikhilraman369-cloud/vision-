package ai.nexus.app.service

import ai.nexus.app.sys
import android.Manifest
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
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import ai.nexus.app.JarvisApp
import ai.nexus.app.R
import ai.nexus.app.listen.Source
import ai.nexus.app.ui.MainActivity

/**
 * Keeps Jarvis awake in the background, so listening starts at once, and makes holding Volume Up work with the screen off
 * (phone in the pocket).
 */
class JarvisService : Service() {
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        goForeground()
        runCatching { registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }) }
        if (!sys<PowerManager>().isInteractive) watchKeys(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !JarvisApp.get(this).prefs.keepReady) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { unregisterReceiver(screen) }
        standDown()
        keys?.release(); keys = null
        super.onDestroy()
    }

    private fun goForeground() {
        val nm = sys<NotificationManager>()
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis ready", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Keeps the bubble and the buttons working"; setShowBadge(false)
        })
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis is ready")
            .setContentText("Tap the bubble, hold power, or hold Volume Up")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // Microphone type keeps listening allowed from other apps; fall back when Android refuses it.
        val types = buildList {
            if (Build.VERSION.SDK_INT >= 30 && mic) add(ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or (if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0))
            if (Build.VERSION.SDK_INT >= 34) add(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            add(-1)
        }
        for (t in types) {
            val ok = runCatching { if (t == -1 || Build.VERSION.SDK_INT < 29) startForeground(ID, n) else startForeground(ID, n, t) }.isSuccess
            if (ok) return
        }
    }

    // ---------------------------------------------------------------- Volume Up with the screen off

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            JarvisApp.get(this@JarvisService).session.mayMissRelease()
            watchKeys(i.action == Intent.ACTION_SCREEN_OFF)
        }
    }

    private var keys: MediaSession? = null
    private var pressed = 0
    private var pressedAt = 0L
    private var lastDown = 0L
    private var talking = false
    private val startTalking = Runnable { talking = true; JarvisApp.get(this).session.press(Source.VOLUME) }

    /**
     * With the screen off Android gives the volume keys only to a player that sounds somewhere else (a cast, say). So
     * while the screen is off Jarvis stands in as one, hears every press and release, and turns your music up and down
     * itself when the press is short.
     */
    private fun watchKeys(on: Boolean) {
        val app = JarvisApp.get(this)
        if (!on || !app.prefs.holdVolume) {
            // "Open YouTube" turned the screen on, and the key is still held: stay to hear that it is let go.
            if (!talking) { main.removeCallbacks(startTalking); pressed = 0; standDown() }
            return
        }
        val s = keys ?: runCatching {
            MediaSession(this, "jarvis-keys").apply {
                setCallback(object : MediaSession.Callback() {}, main)
                setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 2, 1) {
                    override fun onAdjustVolume(direction: Int) = key(direction)
                })
            }
        }.getOrNull() ?: return
        keys = s
        s.isActive = true
        goFirst.run()
        runCatching { sys<AudioManager>().registerAudioPlaybackCallback(players, main) }
    }

    private fun standDown() {
        keys?.isActive = false
        main.removeCallbacks(goFirst)
        runCatching { sys<AudioManager>().unregisterAudioPlaybackCallback(players) }
    }

    /**
     * Android gives the volume keys to the player that began last. So Jarvis begins again whenever another one may have,
     * or the keys would belong to your music from its first song on.
     */
    private val goFirst: Runnable = Runnable {
        val s = keys?.takeIf { it.isActive } ?: return@Runnable
        if (pressed > 0 && SystemClock.uptimeMillis() - lastDown < 10_000) { again(); return@Runnable }
        for (state in intArrayOf(PlaybackState.STATE_PAUSED, PlaybackState.STATE_PLAYING)) {
            s.setPlaybackState(PlaybackState.Builder().setState(state, 0, 1f).build())
        }
    }

    private val players = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) = again()
    }

    private fun again() { main.removeCallbacks(goFirst); main.postDelayed(goFirst, 1_000) }

    /** +1 or -1 while a key goes down (again and again while it is held), 0 when it comes up. */
    private fun key(direction: Int) {
        val audio = sys<AudioManager>()
        if (direction == 0) {
            main.removeCallbacks(startTalking)
            val volume = !talking || SystemClock.uptimeMillis() - pressedAt < JarvisAccessibility.BRIEF_MS
            if (talking) { talking = false; JarvisApp.get(this).session.run { if (volume) cancel() else release() } }
            if (pressed > 0 && volume) runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0) }
            pressed = 0
            // It may have gone down while the screen was still on.
            JarvisAccessibility.instance?.letGo()
            if (sys<PowerManager>().isInteractive) standDown()
            return
        }
        if (direction < 0) { pressed = -1; runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0) }; return }
        val now = SystemClock.uptimeMillis()
        val again = pressed > 0 && now - lastDown < REPEAT_MS
        lastDown = now
        if (again) return
        main.removeCallbacks(startTalking)
        talking = false
        pressed = 1
        pressedAt = now
        if (audio.mode != AudioManager.MODE_NORMAL) return
        // The phone may be about to fall asleep again.
        runCatching { sys<PowerManager>().newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:key").acquire(3_000) }
        main.postDelayed(startTalking, JarvisAccessibility.HOLD_MS)
    }

    companion object {
        private const val CHANNEL = "ready"
        private const val ID = 7
        private const val STOP = "ai.nexus.app.STOP_READY"
        /** A held key reports itself more often than this. Anything later is a new press, and the end of the last one was missed. */
        private const val REPEAT_MS = 1_000L
        @Volatile var running = false; private set

        /** Starts (or stops) the ready service to match the setting. Quietly does nothing when Android refuses. */
        fun ensure(c: Context) {
            val want = JarvisApp.get(c).prefs.keepReady
            if (want && !running) runCatching { c.startForegroundService(Intent(c, JarvisService::class.java)) }
            if (!want && running) runCatching { c.startService(Intent(c, JarvisService::class.java).setAction(STOP)) }
        }
    }
}
