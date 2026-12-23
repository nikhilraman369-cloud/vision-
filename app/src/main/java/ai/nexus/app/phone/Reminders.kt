package ai.nexus.app.phone

import ai.nexus.app.JarvisApp
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.sys
import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import ai.nexus.app.R
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reminders Jarvis sets: an exact alarm that shows a notification, once, on the same days every week or every few hours,
 * kept across restarts. One that comes back has a button to end it. "Stop the music in 30 minutes" is kept here as well:
 * when it is due, Jarvis does it by itself, and until then a silent notification counts down and can call it off.
 */
class Reminders : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0)
        when (intent.action) {
            FIRE -> fire(ctx, id, intent.getStringExtra("text") ?: "Reminder")
            // "Call Mom", said this morning for now: her chat or the call opens on a tap, never by itself.
            SAY -> {
                ctx.sys<NotificationManager>().cancel(id.toInt())
                if (Build.VERSION.SDK_INT >= 31) JarvisAccessibility.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                intent.getStringExtra("say")?.let { JarvisApp.get(ctx).session.runText(it) }
            }
            STOP -> { remove(ctx, id); ctx.sys<NotificationManager>().cancel(id.toInt()) }
            else -> rescheduleAll(ctx)
        }
    }

    companion object {
        private const val FIRE = "ai.nexus.app.REMIND"
        private const val STOP = "ai.nexus.app.REMIND_STOP"
        private const val SAY = "ai.nexus.app.REMIND_SAY"
        private const val CHANNEL = "reminders"
        private const val QUIET = "reminders_quiet"
        private const val LATER = "later"

        /**
         * It comes back on [days], 1 for Monday to 7 for Sunday, or [every] so many seconds; without either it is shown once.
         * With [step] that is done instead of showing it; [say] is what its button says to Jarvis.
         */
        fun schedule(ctx: Context, text: String, at: Long, days: List<Int>, every: Long, step: String? = null, say: String? = null): Boolean {
            if (at <= System.currentTimeMillis()) return false
            val list = load(ctx)
            // Two set in the same millisecond still need a number each.
            val id = maxOf(System.currentTimeMillis(), (list.maxOfOrNull { it.getLong("id") } ?: 0) + 1)
            save(ctx, list + JSONObject().put("id", id).put("text", text).put("at", at).put("days", days.joinToString("")).put("every", every).put("step", step.orEmpty()).put("say", say.orEmpty()))
            if (step != null && days.isEmpty()) countDown(ctx, id, text, at)
            return arm(ctx, id, text, at, step != null)
        }

        /** What is still waiting to be done by itself. */
        fun putOff(ctx: Context): List<Pair<String, LocalDateTime>> = load(ctx).filter { it.optString("step").isNotEmpty() }
            .map { it.getString("text") to Instant.ofEpochMilli(it.getLong("at")).atZone(ZoneId.systemDefault()).toLocalDateTime() }

        private fun fire(ctx: Context, id: Long, text: String) {
            val o = load(ctx).firstOrNull { it.getLong("id") == id }
            val step = o?.optString("step").orEmpty()
            if (step.isEmpty()) {
                // One that was put off and is done already has two ways to come here.
                if (o == null && text.startsWith(DONE_BY_ITSELF)) return
                show(ctx, id, text); next(ctx, id)
                return
            }
            if (o!!.getLong("at") > System.currentTimeMillis() + 1500) return
            val again = o.optString("days").isNotEmpty()
            next(ctx, id)
            JarvisApp.get(ctx).session.due(step)
            if (again) show(ctx, id, text.removePrefix(DONE_BY_ITSELF))
        }

        /** Marks the text of an alarm whose step is done by itself. */
        private const val DONE_BY_ITSELF = "\u0001"

        fun forget(ctx: Context, text: String, at: Long) =
            load(ctx).filter { it.getString("text") == text && it.getLong("at") == at }.forEach { remove(ctx, it.getLong("id")) }

        /** When [o] is due after [after], if it comes back at all. */
        private fun following(o: JSONObject, after: Long): Long? {
            val at = o.getLong("at")
            val every = o.optLong("every") * 1000
            if (every > 0) return at + ((after - at).coerceAtLeast(0) / every + 1) * every
            val days = o.optString("days").ifEmpty { return null }
            val zone = ZoneId.systemDefault()
            var t = Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()
            do { t = t.plusDays(1) } while (t.dayOfWeek.value.digitToChar() !in days || t.atZone(zone).toInstant().toEpochMilli() <= after)
            return t.atZone(zone).toInstant().toEpochMilli()
        }

        /** It was shown: gone for good, or set for the next time. */
        private fun next(ctx: Context, id: Long) {
            val list = load(ctx)
            val o = list.firstOrNull { it.getLong("id") == id } ?: return
            val at = following(o, System.currentTimeMillis()) ?: return remove(ctx, id)
            o.put("at", at)
            save(ctx, list)
            arm(ctx, id, o.getString("text"), at, o.optString("step").isNotEmpty())
        }

        private fun pending(ctx: Context, id: Long, text: String): PendingIntent = PendingIntent.getBroadcast(
            ctx, id.toInt(),
            Intent(ctx, Reminders::class.java).setAction(FIRE).putExtra("id", id).putExtra("text", text),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun arm(ctx: Context, id: Long, text: String, at: Long, step: Boolean): Boolean {
            val am = ctx.sys<AlarmManager>()
            val pi = pending(ctx, id, if (step) DONE_BY_ITSELF + text else text)
            // Android's alarms are too coarse for "in 5 seconds".
            val left = at - System.currentTimeMillis()
            if (step && left < 60_000) Handler(Looper.getMainLooper()).postDelayed({ fire(ctx, id, DONE_BY_ITSELF + text) }, left.coerceAtLeast(0))
            return runCatching {
                if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                true
            }.getOrDefault(false)
        }

        fun rescheduleAll(ctx: Context) {
            val now = System.currentTimeMillis()
            save(ctx, load(ctx).filter { o ->
                // Due just now: shown a moment later. If the phone was off at the time, the next one counts.
                val at = if (o.getLong("at") > now - 60_000) maxOf(o.getLong("at"), now + 5_000) else following(o, now)?.also { o.put("at", it) }
                at?.let { arm(ctx, o.getLong("id"), o.getString("text"), it, o.optString("step").isNotEmpty()) }
                at != null
            })
        }

        private fun remove(ctx: Context, id: Long) {
            ctx.sys<AlarmManager>().cancel(pending(ctx, id, ""))
            ctx.sys<NotificationManager>().cancel(LATER, id.toInt())
            save(ctx, load(ctx).filter { it.getLong("id") != id })
        }

        private fun button(ctx: Context, id: Long, name: String, action: String, say: String? = null) = Notification.Action.Builder(null as Icon?, name,
            PendingIntent.getBroadcast(ctx, id.toInt(), Intent(ctx, Reminders::class.java).setAction(action).putExtra("id", id).putExtra("say", say), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()

        private fun quietly(ctx: Context) = ctx.sys<NotificationManager>().createNotificationChannel(
            NotificationChannel(QUIET, "Without a sound", NotificationManager.IMPORTANCE_LOW).apply { description = "What Jarvis will do later, and reminders at night that come back every few hours" })

        /** "Stop the music", with the time left and a way to call it off. */
        private fun countDown(ctx: Context, id: Long, text: String, at: Long) {
            quietly(ctx)
            val n = Notification.Builder(ctx, QUIET).setSmallIcon(R.drawable.ic_stat_jarvis).setContentTitle(text).setContentText("Jarvis does it by itself")
                .setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).setTimeoutAfter((at - System.currentTimeMillis()).coerceAtLeast(1000))
                .setOnlyAlertOnce(true).addAction(button(ctx, id, "Cancel", STOP)).build()
            runCatching { ctx.sys<NotificationManager>().notify(LATER, id.toInt(), n) }
        }

        private fun show(ctx: Context, id: Long, text: String) {
            val o = load(ctx).firstOrNull { it.getLong("id") == id }
            val every = o?.optLong("every") ?: 0
            // "Drink water, every 2 hours" is no reason to wake anybody, and what Jarvis did by itself none to look.
            val step = o?.optString("step").orEmpty().isNotEmpty()
            val night = step || every > 0 && LocalTime.now().hour !in 7..22
            val nm = ctx.sys<NotificationManager>()
            if (night) quietly(ctx) else nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); description = "Reminders you asked Jarvis to set" }
            )
            val n = Notification.Builder(ctx, if (night) QUIET else CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_jarvis)
                .setContentTitle(if (step) "Done by Jarvis" else "Reminder")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
            o?.optString("say")?.takeIf { it.isNotEmpty() }?.let { n.addAction(button(ctx, id, "Do it now", SAY, it)) }
            if (every > 0 || !o?.optString("days").isNullOrEmpty()) n.addAction(button(ctx, id, "Stop repeating", STOP))
            runCatching { nm.notify(id.toInt(), n.build()) }
        }

        private fun load(ctx: Context): List<JSONObject> = runCatching {
            JSONArray(prefs(ctx).getString("list", "[]")).let { a -> (0 until a.length()).map(a::getJSONObject) }
        }.getOrDefault(emptyList())
        private fun save(ctx: Context, all: List<JSONObject>) = prefs(ctx).edit().putString("list", JSONArray(all).toString()).apply()
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    }
}
