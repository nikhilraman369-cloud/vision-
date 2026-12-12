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
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import ai.nexus.app.JarvisApp
import ai.nexus.app.R
import ai.nexus.app.listen.ListenActivity
import ai.nexus.app.listen.Source
import ai.nexus.app.ui.MainActivity

/**
 * Keeps Jarvis ready: a quiet notification with a Talk button, the microphone allowed even when you're in another
 * app, and the pocket shortcut (volume up, down, up with the screen off while music plays).
 */
class JarvisService : Service() {
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        goForeground()
        val f = IntentFilter(VOLUME_CHANGED)
        runCatching { if (Build.VERSION.SDK_INT >= 33) registerReceiver(volume, f, Context.RECEIVER_EXPORTED) else registerReceiver(volume, f) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !JarvisApp.get(this).prefs.keepReady) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { unregisterReceiver(volume) }
        super.onDestroy()
    }

    private fun goForeground() {
        val nm = sys<NotificationManager>()
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis ready", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Keeps the bubble and shortcuts working"; setShowBadge(false)
        })
        val talk = PendingIntent.getActivity(this, 1,
            Intent(this, ListenActivity::class.java).setAction("ai.nexus.app.TALK").putExtra(ListenActivity.EXTRA_FROM, "notification").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("Jarvis is ready")
            .setContentText("Tap the bubble, or press volume up + down together")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Talk", talk).build())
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

    // ---------------------------------------------------------------- pocket shortcut

    private val presses = ArrayDeque<Pair<Long, Int>>()
    private var volumeBefore = -1
    private var ignoreUntil = 0L

    private val volume = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val app = JarvisApp.get(c)
            if (!app.prefs.pocketCombo) return
            if (i.getIntExtra(EXTRA_STREAM, -1) != AudioManager.STREAM_MUSIC) return
            val now = SystemClock.uptimeMillis()
            if (now < ignoreUntil) return
            // Only with the screen off (phone in a pocket); with the screen on the volume-keys combo is used.
            if (sys<PowerManager>().isInteractive) { presses.clear(); return }
            val new = i.getIntExtra(EXTRA_VALUE, -1)
            val old = i.getIntExtra(EXTRA_PREV, -1)
            if (new < 0 || old < 0 || new == old) return
            val dir = if (new > old) 1 else -1
            while (presses.isNotEmpty() && now - presses.first().first > 1600) presses.removeFirst()
            if (presses.isEmpty()) volumeBefore = old
            presses.addLast(now to dir)
            val dirs = presses.map { it.second }
            if (dirs.size >= 3 && dirs.takeLast(3).let { it[0] != it[1] && it[1] != it[2] }) {
                presses.clear()
                ignoreUntil = now + 1200
                val audio = sys<AudioManager>()
                if (volumeBefore >= 0) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0) }
                main.post { app.session.toggle(Source.POCKET) }
            }
        }
    }

    companion object {
        private const val CHANNEL = "ready"
        private const val ID = 7
        private const val STOP = "ai.nexus.app.STOP_READY"
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
        @Volatile var running = false; private set

        /** Starts (or stops) the ready service to match the setting. Quietly does nothing when Android refuses. */
        fun ensure(c: Context) {
            val want = JarvisApp.get(c).prefs.keepReady
            if (want && !running) runCatching { c.startForegroundService(Intent(c, JarvisService::class.java)) }
            if (!want && running) runCatching { c.startService(Intent(c, JarvisService::class.java).setAction(STOP)) }
        }
    }
}
