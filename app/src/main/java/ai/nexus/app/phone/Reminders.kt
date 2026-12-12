package ai.nexus.app.phone

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import ai.nexus.app.R
import org.json.JSONArray
import org.json.JSONObject

/** Reminders Jarvis sets: an exact alarm that shows a notification, kept across restarts. */
class Reminders : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == FIRE) {
            val id = intent.getLongExtra("id", 0)
            val text = intent.getStringExtra("text") ?: "Reminder"
            show(ctx, id, text)
            remove(ctx, id)
        } else rescheduleAll(ctx)
    }

    companion object {
        private const val FIRE = "ai.nexus.app.REMIND"
        private const val CHANNEL = "reminders"

        fun schedule(ctx: Context, text: String, at: Long): Boolean {
            if (at <= System.currentTimeMillis()) return false
            val id = System.currentTimeMillis()
            val list = load(ctx).put(JSONObject().put("id", id).put("text", text).put("at", at))
            save(ctx, list)
            return arm(ctx, id, text, at)
        }

        private fun arm(ctx: Context, id: Long, text: String, at: Long): Boolean {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(
                ctx, id.toInt(),
                Intent(ctx, Reminders::class.java).setAction(FIRE).putExtra("id", id).putExtra("text", text),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return runCatching {
                if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                true
            }.getOrDefault(false)
        }

        fun rescheduleAll(ctx: Context) {
            val now = System.currentTimeMillis()
            val list = load(ctx)
            val keep = JSONArray()
            for (i in 0 until list.length()) {
                val o = list.getJSONObject(i)
                val at = o.getLong("at")
                if (at > now - 60_000) { keep.put(o); arm(ctx, o.getLong("id"), o.getString("text"), maxOf(at, now + 5_000)) }
            }
            save(ctx, keep)
        }

        private fun remove(ctx: Context, id: Long) {
            val list = load(ctx)
            val keep = JSONArray()
            for (i in 0 until list.length()) list.getJSONObject(i).let { if (it.getLong("id") != id) keep.put(it) }
            save(ctx, keep)
        }

        private fun show(ctx: Context, id: Long, text: String) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true); description = "Reminders you asked Jarvis to set"
            })
            val n = android.app.Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_jarvis)
                .setContentTitle("Reminder")
                .setContentText(text)
                .setStyle(android.app.Notification.BigTextStyle().bigText(text))
                .setCategory(android.app.Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(id.toInt(), n) }
        }

        private fun load(ctx: Context): JSONArray = runCatching { JSONArray(prefs(ctx).getString("list", "[]")) }.getOrDefault(JSONArray())
        private fun save(ctx: Context, a: JSONArray) = prefs(ctx).edit().putString("list", a.toString()).apply()
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    }
}
