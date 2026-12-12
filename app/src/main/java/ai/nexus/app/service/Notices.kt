package ai.nexus.app.service

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import ai.nexus.core.exec.Notice

/**
 * Jarvis's view of your notifications: who wrote, and the reply box that lets it answer with the phone in your pocket.
 * Kept in memory only, never on disk. Also gives access to the music players (media sessions).
 */
class Notices : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
        connected = true
        runCatching { activeNotifications?.forEach { add(it) } }
    }

    override fun onListenerDisconnected() { connected = false; if (instance === this) instance = null }

    override fun onDestroy() { if (instance === this) { instance = null; connected = false }; super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification) { runCatching { add(sbn) } }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        synchronized(lock) {
            forget(sbn.key)
            calls.remove(sbn.key)
            alarms.remove(sbn.key)
        }
    }

    private fun add(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        val ex = n.extras
        val title = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim().orEmpty()
        val text = lastMessage(ex) ?: (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0

        synchronized(lock) {
            // Calls (WhatsApp and the like): remember Answer / Decline / Hang up.
            if (n.category == Notification.CATEGORY_CALL) {
                val acts = n.actions?.toList().orEmpty()
                calls[sbn.key] = CallNote(sbn.packageName, title, acts.associateBy { it.title?.toString()?.lowercase().orEmpty() }, ongoing && acts.none { ANSWER.containsMatchIn(it.title?.toString().orEmpty()) })
            }
            if (n.category == Notification.CATEGORY_ALARM || (CLOCK.containsMatchIn(sbn.packageName) && (ongoing || n.fullScreenIntent != null))) {
                alarms[sbn.key] = "$title $text".lowercase()
            }
            if (summary || ongoing || title.isEmpty()) return
            val reply = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
            val isMessage = n.category == Notification.CATEGORY_MESSAGE || ex.containsKey(Notification.EXTRA_MESSAGES) || sbn.packageName in CHAT_APPS
            store.remove(sbn.key)
            store[sbn.key] = Notice(sbn.key, sbn.packageName, title, text, sbn.postTime, isMessage, reply != null)
            if (reply != null) replies[sbn.key] = reply else replies.remove(sbn.key)
            n.contentIntent?.let { contents[sbn.key] = it } ?: contents.remove(sbn.key)
            buttons[sbn.key] = n.actions?.toList().orEmpty()
            if (n.flags and Notification.FLAG_AUTO_CANCEL != 0) autoCancel += sbn.key else autoCancel -= sbn.key
            while (store.size > 60) forget(store.keys.first())
        }
    }

    /** The newest line of a chat notification ("Rahul: are you coming?" → "are you coming?"). */
    private fun lastMessage(ex: Bundle): String? {
        @Suppress("DEPRECATION")
        val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return null
        val last = msgs.lastOrNull() as? Bundle ?: return null
        return last.getCharSequence("text")?.toString()
    }

    private class CallNote(val pkg: String, val title: String, val actions: Map<String, Notification.Action>, val ongoing: Boolean)

    companion object {
        @Volatile var connected = false; private set
        @Volatile var instance: Notices? = null; private set

        private val lock = Any()
        private val store = LinkedHashMap<String, Notice>()
        private val replies = HashMap<String, Notification.Action>()
        private val contents = HashMap<String, PendingIntent>()
        private val buttons = HashMap<String, List<Notification.Action>>()
        private val autoCancel = HashSet<String>()

        private fun forget(key: String) { store.remove(key); replies.remove(key); contents.remove(key); buttons.remove(key); autoCancel.remove(key) }
        private val calls = LinkedHashMap<String, CallNote>()
        private val alarms = LinkedHashMap<String, String>()

        private val ANSWER = Regex("""\b(answer|accept|pick up)\b""", RegexOption.IGNORE_CASE)
        private val DECLINE = Regex("""\b(decline|reject|dismiss)\b""", RegexOption.IGNORE_CASE)
        private val HANGUP = Regex("""\b(hang up|end call|end|leave)\b""", RegexOption.IGNORE_CASE)
        private val CLOCK = Regex("clock|alarm", RegexOption.IGNORE_CASE)
        private val CHAT_APPS = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android", "com.facebook.orca", "org.thoughtcrime.securesms",
            "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging", "com.snapchat.android", "com.discord", "com.vivo.message",
        )

        fun component(ctx: Context) = ComponentName(ctx, Notices::class.java)

        /** Newest first. */
        fun list(): List<Notice> = synchronized(lock) { store.values.toList().sortedByDescending { it.time } }

        /** Types [text] into the notification's reply box and sends it, without opening the app. */
        fun reply(ctx: Context, key: String, text: String): Boolean {
            val action = synchronized(lock) { replies[key] } ?: return false
            val inputs = action.remoteInputs ?: return false
            return runCatching {
                val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } }
                val fill = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                RemoteInput.addResultsToIntent(inputs, fill, results)
                action.actionIntent.send(ctx, 0, fill)
                true
            }.getOrDefault(false)
        }

        /** Opens what the notification points at, as a tap in the shade would, and clears it if a tap would. */
        fun open(ctx: Context, key: String): Boolean {
            val (pi, cancel) = synchronized(lock) { contents[key] to (key in autoCancel) }
            if (pi == null) return false
            val ok = runCatching {
                if (Build.VERSION.SDK_INT >= 34) {
                    // Android 14+: lend Jarvis's right to open screens to the app that owns the notification.
                    val opts = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    pi.send(ctx, 0, null, null, null, null, opts.toBundle())
                } else pi.send()
                true
            }.getOrDefault(false)
            if (ok && cancel) runCatching { instance?.cancelNotification(key) }
            return ok
        }

        /** Presses one of a notification's own buttons ("Mark as read"), the first of [labels] it has. */
        fun press(key: String, labels: List<String>): Boolean {
            val acts = synchronized(lock) { buttons[key] } ?: return false
            val a = labels.firstNotNullOfOrNull { l -> acts.firstOrNull { it.title?.toString()?.trim().equals(l, ignoreCase = true) } } ?: return false
            return runCatching { a.actionIntent.send(); true }.getOrDefault(false)
        }

        /** A call ringing through an app (WhatsApp…): true/false = pressed or failed, null = no such call. */
        fun pressCall(answer: Boolean): Boolean? {
            val c = synchronized(lock) { calls.values.lastOrNull { !it.ongoing } } ?: return null
            val a = c.actions.entries.firstOrNull { (t, _) -> (if (answer) ANSWER else DECLINE).containsMatchIn(t) }?.value ?: return null
            return runCatching { a.actionIntent.send(); true }.getOrDefault(false)
        }

        /** Hangs up a call that's going on in an app. */
        fun hangUp(): Boolean? {
            val c = synchronized(lock) { calls.values.lastOrNull { it.ongoing } } ?: return null
            val a = c.actions.entries.firstOrNull { (t, _) -> HANGUP.containsMatchIn(t) || DECLINE.containsMatchIn(t) }?.value ?: return null
            return runCatching { a.actionIntent.send(); true }.getOrDefault(false)
        }

        fun appCallRinging(): Boolean = synchronized(lock) { calls.values.any { !it.ongoing } }
        fun appCallOngoing(): Boolean = synchronized(lock) { calls.values.any { it.ongoing } }

        fun alarmRinging(): Boolean = synchronized(lock) { alarms.values.any { !it.contains("timer") && !it.contains("time's up") && !it.contains("upcoming") } }
        fun timerRinging(): Boolean = synchronized(lock) { alarms.values.any { it.contains("time's up") || it.contains("timer") && !it.contains("running") } }

        fun clearAll(): Boolean = instance?.let { runCatching { it.cancelAllNotifications(); true }.getOrDefault(false) } ?: false

        /** The music players Android knows about, the one playing first. */
        fun players(ctx: Context): List<MediaController> {
            if (!connected) return emptyList()
            val all = runCatching { ctx.getSystemService(MediaSessionManager::class.java)!!.getActiveSessions(component(ctx)) }.getOrNull() ?: return emptyList()
            return all.sortedByDescending { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        }
    }
}
