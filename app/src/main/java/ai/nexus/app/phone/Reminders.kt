package ai.nexus.app.phone

import ai.nexus.app.sys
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
import ai.nexus.app.R
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reminders Jarvis sets: an exact alarm that shows a notification, once, on the same days every week or every few hours,
 * kept across restarts. One that comes back has a button to end it.
 */
class Reminders : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0)
        when (intent.action) {
            FIRE -> { show(ctx, id, intent.getStringExtra("text") ?: "Reminder"); next(ctx, id) }
            STOP -> { remove(ctx, id); ctx.sys<NotificationManager>().cancel(id.toInt()) }
            else -> rescheduleAll(ctx)
        }
    }

    companion object {
        private const val FIRE = "ai.nexus.app.REMIND"
        private const val STOP = "ai.nexus.app.REMIND_STOP"
        private const val CHANNEL = "reminders"
        private const val QUIET = "reminders_quiet"

        /** It comes back on [days], 1 for Monday to 7 for Sunday, or [every] so many seconds; without either it is shown once. */
        fun schedule(ctx: Context, text: String, at: Long, days: List<Int>, every: Long): Boolean {
            if (at <= System.currentTimeMillis()) return false
            val list = load(ctx)
            // Two set in the same millisecond still need a number each.
            val id = maxOf(System.currentTimeMillis(), (list.maxOfOrNull { it.getLong("id") } ?: 0) + 1)
            save(ctx, list + JSONObject().put("id", id).put("text", text).put("at", at).put("days", days.joinToString("")).put("every", every))
            return arm(ctx, id, text, at)
        }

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
            arm(ctx, id, o.getString("text"), at)
        }

        private fun pending(ctx: Context, id: Long, text: String): PendingIntent = PendingIntent.getBroadcast(
            ctx, id.toInt(),
            Intent(ctx, Reminders::class.java).setAction(FIRE).putExtra("id", id).putExtra("text", text),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun arm(ctx: Context, id: Long, text: String, at: Long): Boolean {
            val am = ctx.sys<AlarmManager>()
            val pi = pending(ctx, id, text)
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
                at?.let { arm(ctx, o.getLong("id"), o.getString("text"), it) }
                at != null
            })
        }

        private fun remove(ctx: Context, id: Long) {
            ctx.sys<AlarmManager>().cancel(pending(ctx, id, ""))
            save(ctx, load(ctx).filter { it.getLong("id") != id })
        }

        private fun show(ctx: Context, id: Long, text: String) {
            val o = load(ctx).firstOrNull { it.getLong("id") == id }
            val every = o?.optLong("every") ?: 0
            // "Drink water, every 2 hours" is no reason to wake anybody.
            val night = every > 0 && LocalTime.now().hour !in 7..22
            val nm = ctx.sys<NotificationManager>()
            nm.createNotificationChannel(
                if (night) NotificationChannel(QUIET, "Reminders at night", NotificationManager.IMPORTANCE_LOW).apply { description = "What comes back every few hours, without a sound" }
                else NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); description = "Reminders you asked Jarvis to set" }
            )
            val n = Notification.Builder(ctx, if (night) QUIET else CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_jarvis)
                .setContentTitle("Reminder")
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
            if (every > 0 || !o?.optString("days").isNullOrEmpty()) {
                val stop = PendingIntent.getBroadcast(ctx, id.toInt(), Intent(ctx, Reminders::class.java).setAction(STOP).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                n.addAction(Notification.Action.Builder(null as Icon?, "Stop repeating", stop).build())
            }
            runCatching { nm.notify(id.toInt(), n.build()) }
        }

        private fun load(ctx: Context): List<JSONObject> = runCatching {
            JSONArray(prefs(ctx).getString("list", "[]")).let { a -> (0 until a.length()).map(a::getJSONObject) }
        }.getOrDefault(emptyList())
        private fun save(ctx: Context, all: List<JSONObject>) = prefs(ctx).edit().putString("list", JSONArray(all).toString()).apply()
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    }
}
