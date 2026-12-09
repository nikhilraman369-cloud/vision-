package ai.nexus.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import ai.nexus.app.NexusApp

/**
 * Normal phone calls: when one rings, NEXUS says who it is ("Rahul calling.") in your earbuds.
 * Android sends this twice; only the copy with the number (needs the call-log permission) is used.
 */
class CallStateReceiver : BroadcastReceiver() {
    companion object { @Volatile private var last: Pair<String, Long>? = null }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (intent.getStringExtra(TelephonyManager.EXTRA_STATE) != TelephonyManager.EXTRA_STATE_RINGING) return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.takeIf { it.isNotBlank() } ?: return
        val now = System.currentTimeMillis()
        if (last?.let { it.first == number && now - it.second < 30_000 } == true) return
        last = number to now
        val pending = goAsync()
        Thread {
            try {
                val name = runCatching {
                    context.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()
                val who = name ?: ai.nexus.core.life.Everyday.spokenNumber(number)
                android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { NexusApp.get(context).announceCall(who, whatsapp = false, video = false) } }
            } finally { pending.finish() }
        }.start()
    }
}
