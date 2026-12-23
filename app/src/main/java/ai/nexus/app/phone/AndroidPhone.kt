package ai.nexus.app.phone

import ai.nexus.app.sys
import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import ai.nexus.app.JarvisApp
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.service.Notices
import ai.nexus.core.exec.Battery
import ai.nexus.core.exec.CalendarItem
import ai.nexus.core.exec.CallState
import ai.nexus.core.exec.Global
import ai.nexus.core.exec.IntentSpec
import ai.nexus.core.exec.Intents
import ai.nexus.core.exec.MediaCmd
import ai.nexus.core.exec.MediaInfo
import ai.nexus.core.exec.Notice
import ai.nexus.core.exec.Perm
import ai.nexus.core.exec.Phone
import ai.nexus.core.exec.TextOp
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The phone, for the executor: accessibility for the screen, system services for the rest. Calls block; never on the main thread. */
class AndroidPhone(private val app: JarvisApp) : Phone {
    private val ctx: Context = app
    private val main = Handler(Looper.getMainLooper())
    private val pm: PackageManager = ctx.packageManager
    private val audio by lazy { ctx.sys<AudioManager>() }
    private val keyguard by lazy { ctx.sys<KeyguardManager>() }
    private val telecom by lazy { ctx.sys<TelecomManager>() }
    private val telephony by lazy { ctx.sys<TelephonyManager>() }
    private val a11y get() = JarvisAccessibility.instance

    private fun granted(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    init {
        // Start following the torch now, so "torch off" knows it is on.
        main.post { runCatching { camera } }
    }

    // ================================================================ what is going on

    override fun now(): LocalDateTime = LocalDateTime.now()
    override fun clock(): Long = SystemClock.uptimeMillis()
    override fun awaitChange(ms: Long): Boolean = a11y?.awaitChange(ms) ?: run { if (ms > 0) sleep(ms); false }
    override fun screen(): ScreenSnapshot? = a11y?.snapshot()
    override fun foreground(): String? = a11y?.foreground()
    override fun touchedAt(): Long? = a11y?.overlay?.touchedAt()
    override fun previousApp(): String? = a11y?.previousApp()
    override fun isLauncher(pkg: String?): Boolean = a11y?.isLauncher(pkg) ?: (pkg?.contains("launcher") == true)
    override fun locked(): Boolean = keyguard.isKeyguardLocked

    override fun unlock(): Boolean {
        if (!keyguard.isKeyguardLocked) return true
        val wasOff = !ctx.sys<PowerManager>().isInteractive || SystemClock.uptimeMillis() - litAt < 5_000
        val ok = UnlockActivity.unlock(ctx, if (wasOff) 2500 else 6000)
        // Still locked in a pocket: switch the screen off again rather than leave it lit.
        if (!ok && wasOff) a11y?.global(Global.LOCK)
        return ok
    }

    private fun cellState(): Int = if (granted(Manifest.permission.READ_PHONE_STATE)) runCatching {
        @Suppress("DEPRECATION") telephony.callState
    }.getOrDefault(TelephonyManager.CALL_STATE_IDLE) else TelephonyManager.CALL_STATE_IDLE

    override fun callState(): CallState {
        when (cellState()) {
            TelephonyManager.CALL_STATE_RINGING -> return CallState.RINGING
            TelephonyManager.CALL_STATE_OFFHOOK -> return CallState.IN_CALL
        }
        if (Notices.appCallRinging()) return CallState.RINGING
        if (Notices.appCallOngoing()) return CallState.IN_CALL
        return when (audio.mode) {
            AudioManager.MODE_RINGTONE -> CallState.RINGING
            AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> CallState.IN_CALL
            else -> CallState.IDLE
        }
    }

    override fun media(): MediaInfo? {
        val c = Notices.players(ctx).firstOrNull() ?: return null
        val st = c.playbackState
        val md = c.metadata
        return MediaInfo(
            pkg = c.packageName,
            playing = st?.state == PlaybackState.STATE_PLAYING || st?.state == PlaybackState.STATE_BUFFERING,
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            positionMs = st?.position ?: -1,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: -1,
        )
    }

    override fun battery(): Battery {
        val bm = ctx.sys<BatteryManager>()
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        val toFull = if (charging) bm.computeChargeTimeRemaining().takeIf { it > 0 }?.let { (it / 60000).toInt() } else null
        return Battery(pct, charging, toFull)
    }

    override fun notices(): List<Notice> = Notices.list()

    override fun storage(): Pair<Long, Long>? = runCatching {
        // The same numbers Settings shows: the marketed size, and free space counting clearable cache.
        val ssm = ctx.sys<android.app.usage.StorageStatsManager>()
        ssm.getFreeBytes(android.os.storage.StorageManager.UUID_DEFAULT) to ssm.getTotalBytes(android.os.storage.StorageManager.UUID_DEFAULT)
    }.getOrNull() ?: runCatching { val st = android.os.StatFs(android.os.Environment.getDataDirectory().path); st.availableBytes to st.totalBytes }.getOrNull()

    override fun ram(): Pair<Long, Long>? = runCatching {
        val mi = android.app.ActivityManager.MemoryInfo()
        ctx.sys<android.app.ActivityManager>().getMemoryInfo(mi)
        mi.availMem to mi.totalMem
    }.getOrNull()

    override fun installed(pkg: String): Boolean = runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    override fun canStart(spec: IntentSpec): Boolean = intent(spec)?.let { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY) != null } ?: false

    override fun has(perm: Perm): Boolean = when (perm) {
        Perm.CALL -> granted(Manifest.permission.CALL_PHONE)
        Perm.SMS -> granted(Manifest.permission.SEND_SMS)
        Perm.CALENDAR -> granted(Manifest.permission.READ_CALENDAR) && granted(Manifest.permission.WRITE_CALENDAR)
        Perm.LOCATION -> granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)
        Perm.CONTACTS -> granted(Manifest.permission.READ_CONTACTS)
        Perm.MEDIA_FILES -> if (Build.VERSION.SDK_INT >= 33) granted(Manifest.permission.READ_MEDIA_IMAGES) else granted(Manifest.permission.READ_EXTERNAL_STORAGE)
        Perm.WRITE_SETTINGS -> Settings.System.canWrite(ctx)
        Perm.DND -> ctx.sys<NotificationManager>().isNotificationPolicyAccessGranted
        Perm.NOTIFICATIONS -> Notices.connected
        Perm.CALL_LOG -> granted(Manifest.permission.READ_CALL_LOG)
    }

    override fun alarmRinging(): Boolean = Notices.alarmRinging()
    override fun timerRinging(): Boolean = Notices.timerRinging()

    // ================================================================ buttons and apps

    override fun global(action: Global): Boolean = a11y?.global(action) ?: false

    /** When Jarvis lit a dark screen. */
    @Volatile private var litAt = 0L
    private var stuckAt = -60_000L

    /**
     * Something opens for you to look at, so a dark screen lights up. A lock screen that asks for nothing (a swipe, or
     * Smart Lock trusting your earbuds) leaves; any other stays, and what was opened is there as soon as you unlock.
     */
    private fun light() {
        val power = ctx.sys<PowerManager>()
        val dark = !power.isInteractive
        val now = SystemClock.uptimeMillis()
        if (dark) litAt = now
        // Asking lights the screen as well. If it doesn't help, the next apps don't wait for it.
        if (keyguard.isKeyguardLocked && !keyguard.isDeviceLocked && now - stuckAt > 10_000 && !UnlockActivity.unlock(ctx, 1_000)) stuckAt = now
        if (!dark || power.isInteractive) return
        @Suppress("DEPRECATION")
        val how = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE
        runCatching { power.newWakeLock(how, "jarvis:light").acquire(2_000) }
    }

    override fun start(spec: IntentSpec): Boolean {
        val i = intent(spec) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        if (!spec.unseen) app.session.leaving()
        // A song plays just as well in a pocket.
        if (!spec.unseen && spec.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) light()
        return try { ctx.startActivity(i); true } catch (e: Exception) { false }
    }

    /** Straight to the app's first screen, like tapping its icon, without the opening animation. */
    override fun openApp(pkg: String): Boolean {
        val known = app.world.launcher(pkg)
        val i = if (known != null) Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(known)
            else pm.getLaunchIntentForPackage(pkg) ?: pm.getLeanbackLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        app.session.leaving()
        light()
        return try { ctx.startActivity(i); true } catch (e: Exception) { if (known != null) app.world.invalidateApps(); false }
    }

    /** IntentSpec → Intent. */
    fun intent(spec: IntentSpec): Intent? = runCatching {
        val i = Intent(spec.action ?: Intent.ACTION_VIEW)
        val uri = spec.data?.let { Uri.parse(it) }
        when {
            uri != null && spec.type != null -> i.setDataAndType(uri, spec.type)
            uri != null -> i.data = uri
            spec.type != null -> i.type = spec.type
        }
        spec.pkg?.let { i.setPackage(it) }
        spec.component?.let { c -> ComponentName.unflattenFromString(c)?.let { i.component = it } }
        spec.categories.forEach { i.addCategory(it) }
        for ((k, v) in spec.extras) when (v) {
            is String -> if (k == Intent.EXTRA_STREAM) {
                val u = Uri.parse(v)
                i.putExtra(k, u); i.clipData = ClipData.newRawUri("", u); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else i.putExtra(k, v)
            is Int -> i.putExtra(k, v)
            is Long -> i.putExtra(k, v)
            is Boolean -> i.putExtra(k, v)
            is Double -> i.putExtra(k, v)
            is Float -> i.putExtra(k, v)
            is IntArray -> i.putExtra(k, v)
            is List<*> -> if (k == Intent.EXTRA_STREAM) {
                val uris = ArrayList(v.map { Uri.parse(it.toString()) })
                i.putParcelableArrayListExtra(k, uris); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else if (v.all { it is Int }) i.putIntegerArrayListExtra(k, ArrayList(v.map { it as Int })) else i.putStringArrayListExtra(k, ArrayList(v.map { it.toString() }))
            else -> i.putExtra(k, v.toString())
        }
        i
    }.getOrNull()

    // ================================================================ the touch screen

    override fun click(node: UiNode): Boolean = a11y?.click(node) ?: false
    override fun longClick(node: UiNode): Boolean = a11y?.longClick(node) ?: false
    override fun tap(x: Int, y: Int): Boolean = a11y?.tap(x, y) ?: false
    override fun doubleTap(x: Int, y: Int): Boolean = a11y?.doubleTap(x, y) ?: false
    override fun longTap(x: Int, y: Int): Boolean = a11y?.longTap(x, y) ?: false
    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long): Boolean = a11y?.swipe(x1, y1, x2, y2, ms) ?: false
    override fun pinch(zoomIn: Boolean): Boolean = a11y?.pinch(zoomIn) ?: false
    override fun scroll(node: UiNode, forward: Boolean): Boolean = a11y?.scroll(node, forward) ?: false
    override fun setText(node: UiNode, text: String): Boolean = a11y?.setText(node, text) ?: false
    override fun fresh(node: UiNode): UiNode = a11y?.fresh(node) ?: node
    override fun customAction(node: UiNode, label: String): Boolean = a11y?.customAction(node, label) ?: false
    override fun setProgress(node: UiNode, fraction: Float): Boolean = a11y?.setProgress(node, fraction) ?: false
    override fun showNumbers(nodes: List<UiNode>) { a11y?.overlay?.showNumbers(nodes.map { it.bounds }) }
    override fun hideNumbers() { a11y?.overlay?.hideNumbers() }

    private val clipboard by lazy { ctx.sys<ClipboardManager>() }

    override fun textOp(node: UiNode, op: TextOp): Boolean {
        val s = a11y ?: return false
        if (node.password) return false
        return when (op) {
            TextOp.SELECT_ALL -> s.textAction(node, 0, selectAll = true)
            TextOp.COPY -> {
                val t = node.text
                if (!t.isNullOrEmpty()) runCatching { main.post { clipboard.setPrimaryClip(ClipData.newPlainText("Jarvis", t)) }; true }.getOrDefault(false)
                else s.textAction(node, AccessibilityNodeInfo.ACTION_COPY)
            }
            TextOp.CUT -> {
                val t = node.text
                if (!t.isNullOrEmpty() && node.editable) { main.post { clipboard.setPrimaryClip(ClipData.newPlainText("Jarvis", t)) }; s.setText(node, "") }
                else s.textAction(node, AccessibilityNodeInfo.ACTION_CUT)
            }
            TextOp.PASTE -> s.textAction(node, AccessibilityNodeInfo.ACTION_PASTE)
            TextOp.ENTER -> s.imeEnter(node)
        }
    }

    // ================================================================ calls

    override fun call(number: String, speaker: Boolean): Boolean {
        if (!granted(Manifest.permission.CALL_PHONE)) return false
        val extras = Bundle().apply { if (speaker) putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }
        return runCatching { telecom.placeCall(Uri.fromParts("tel", number, null), extras); true }.getOrElse {
            start(IntentSpec(Intent.ACTION_CALL, data = "tel:${Uri.encode(number)}"))
        }
    }

    override fun answer(): Boolean {
        if (cellState() == TelephonyManager.CALL_STATE_RINGING && granted(Manifest.permission.ANSWER_PHONE_CALLS)) {
            if (runCatching { telecom.acceptRingingCall(); true }.getOrDefault(false)) return true
        }
        return Notices.pressCall(answer = true) == true
    }

    override fun endCall(): Boolean {
        if (cellState() != TelephonyManager.CALL_STATE_IDLE && granted(Manifest.permission.ANSWER_PHONE_CALLS)) {
            @Suppress("DEPRECATION")
            if (runCatching { telecom.endCall() }.getOrDefault(false)) return true
        }
        if (Notices.hangUp() == true) return true
        return Notices.pressCall(answer = false) == true
    }

    override fun speakerphone(on: Boolean): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            if (on) {
                val spk = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } ?: return false
                audio.setCommunicationDevice(spk)
            } else { audio.clearCommunicationDevice(); true }
        } else {
            @Suppress("DEPRECATION") audio.isSpeakerphoneOn = on
            @Suppress("DEPRECATION") audio.isSpeakerphoneOn == on
        }
    }.getOrDefault(false)

    override fun micMute(mute: Boolean): Boolean = runCatching { audio.isMicrophoneMute = mute; audio.isMicrophoneMute == mute }.getOrDefault(false)

    override fun lastCallAt(): Long? {
        if (!granted(Manifest.permission.READ_CALL_LOG)) return null
        return runCatching {
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.DATE), "${CallLog.Calls.TYPE} != ${CallLog.Calls.OUTGOING_TYPE}", null, "${CallLog.Calls.DATE} DESC")
                ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
    }

    override fun lastCallNumber(incoming: Boolean, within: Long): String? {
        if (!granted(Manifest.permission.READ_CALL_LOG)) return null
        val types = if (incoming) "${CallLog.Calls.INCOMING_TYPE},${CallLog.Calls.MISSED_TYPE},${CallLog.Calls.REJECTED_TYPE}" else "${CallLog.Calls.OUTGOING_TYPE}"
        return runCatching {
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER), 
                "${CallLog.Calls.TYPE} IN ($types) AND ${CallLog.Calls.DATE} > ?", arrayOf((if (within == Long.MAX_VALUE) 0L else System.currentTimeMillis() - within).toString()), "${CallLog.Calls.DATE} DESC")?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    override fun whatsappCall(name: String, numbers: List<String>, video: Boolean): Boolean {
        if (!granted(Manifest.permission.READ_CONTACTS)) return false
        val mime = if (video) "vnd.android.cursor.item/vnd.com.whatsapp.video.call" else "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
        val tails = numbers.map { it.filter(Char::isDigit).takeLast(10) }.filter { it.length >= 6 }
        val id = runCatching {
            ctx.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DISPLAY_NAME, "data1"),
                "${ContactsContract.Data.MIMETYPE} = ?", arrayOf(mime), null,
            )?.use { c ->
                var byName: Long? = null
                while (c.moveToNext()) {
                    val rowId = c.getLong(0)
                    val display = c.getString(1).orEmpty()
                    val data = c.getString(2).orEmpty().filter(Char::isDigit)
                    if (tails.any { t -> data.endsWith(t) }) return@use rowId
                    if (byName == null && display.equals(name, ignoreCase = true)) byName = rowId
                }
                byName
            }
        }.getOrNull() ?: return false
        val pkg = if (installed(Intents.WHATSAPP)) Intents.WHATSAPP else Intents.WHATSAPP_BUSINESS
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.withAppendedPath(ContactsContract.Data.CONTENT_URI, id.toString()), mime).setPackage(pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.session.leaving()
        return try { ctx.startActivity(i); true } catch (e: Exception) {
            try { ctx.startActivity(i.setPackage(null)); true } catch (e2: Exception) { false }
        }
    }

    override fun affinity(numbers: List<String>): Int {
        if (!granted(Manifest.permission.READ_CALL_LOG)) return 0
        val tails = numbers.map { it.filter(Char::isDigit).takeLast(10) }.filter { it.length >= 6 }.toSet()
        if (tails.isEmpty()) return 0
        val since = System.currentTimeMillis() - 120L * 24 * 3600 * 1000
        return runCatching {
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER), "${CallLog.Calls.DATE} > ?", arrayOf(since.toString()), "${CallLog.Calls.DATE} DESC")?.use { c ->
                var n = 0
                var seen = 0
                while (c.moveToNext() && seen < 3000) { seen++; val num = c.getString(0)?.filter(Char::isDigit) ?: continue; if (tails.any { num.endsWith(it) }) n++ }
                n
            } ?: 0
        }.getOrDefault(0)
    }

    // ================================================================ messages

    /** Hands the text to the network and moves on; if the network refuses it later, you hear about it then. */
    override fun sendSms(number: String, text: String): Boolean {
        if (!granted(Manifest.permission.SEND_SMS)) return false
        return runCatching {
            val sms: SmsManager = smsManager()
            val parts = sms.divideMessage(text)
            val action = "ai.nexus.app.SMS_SENT.${System.nanoTime()}"
            var left = parts.size
            var told = false
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (resultCode != android.app.Activity.RESULT_OK && !told) { told = true; app.session.tell("The text to $number wasn't sent", "Check your signal or balance.") }
                    if (--left == 0) runCatching { ctx.unregisterReceiver(this) }
                }
            }
            val filter = IntentFilter(action)
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED) else ctx.registerReceiver(r, filter)
            val sent = ArrayList(parts.indices.map { k ->
                PendingIntent.getBroadcast(ctx, k, Intent(action).setPackage(ctx.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            })
            sms.sendMultipartTextMessage(number, null, parts, sent, null)
            true
        }.getOrDefault(false)
    }

    private fun smsManager(): SmsManager {
        val sub = SmsManager.getDefaultSmsSubscriptionId().takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }
            ?: runCatching {
                if (granted(Manifest.permission.READ_PHONE_STATE)) ctx.sys<SubscriptionManager>().activeSubscriptionInfoList?.firstOrNull()?.subscriptionId else null
            }.getOrNull()
        return if (Build.VERSION.SDK_INT >= 31) {
            val base = ctx.sys<SmsManager>()
            if (sub != null) base.createForSubscriptionId(sub) else base
        } else {
            @Suppress("DEPRECATION") if (sub != null) SmsManager.getSmsManagerForSubscriptionId(sub) else SmsManager.getDefault()
        }
    }

    override fun reply(notice: Notice, text: String): Boolean = Notices.reply(ctx, notice.key, text)
    override fun clearNotifications(): Boolean = Notices.clearAll()
    override fun openNotice(notice: Notice): Boolean { app.session.leaving(); return Notices.open(ctx, notice.key) }
    override fun noticeAction(notice: Notice, labels: List<String>): Boolean = Notices.press(notice.key, labels)

    // ================================================================ media and sound

    private fun player(pkg: String? = null): MediaController? = Notices.players(ctx).let { list -> if (pkg == null) list.firstOrNull() else list.firstOrNull { it.packageName == pkg } }

    override fun media(cmd: MediaCmd): Boolean {
        val c = player()
        if (c != null) {
            val t = c.transportControls
            val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
            when (cmd) {
                MediaCmd.PLAY -> t.play()
                MediaCmd.PAUSE -> t.pause()
                MediaCmd.TOGGLE -> if (playing) t.pause() else t.play()
                MediaCmd.NEXT -> t.skipToNext()
                MediaCmd.PREVIOUS -> t.skipToPrevious()
                MediaCmd.STOP -> t.stop()
            }
            return true
        }
        // Without notification access, media keys still reach the player that played last.
        val key = when (cmd) {
            MediaCmd.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaCmd.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaCmd.TOGGLE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaCmd.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaCmd.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            MediaCmd.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
        }
        return runCatching {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            true
        }.getOrDefault(false)
    }

    override fun seekTo(ms: Long): Boolean {
        val c = player() ?: return false
        return runCatching { c.transportControls.seekTo(ms.coerceAtLeast(0)); true }.getOrDefault(false)
    }

    override fun playFromSearch(pkg: String, query: String): Boolean {
        // 1. The app's player is already around: ask it directly.
        player(pkg)?.let { c ->
            val can = (c.playbackState?.actions ?: 0L) and PlaybackState.ACTION_PLAY_FROM_SEARCH != 0L
            if (can) return runCatching { c.transportControls.playFromSearch(query, Bundle()); true }.getOrDefault(false)
        }
        // 2. Connect to the app's media service (works for apps that allow it).
        val service = runCatching {
            pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0).firstOrNull()?.serviceInfo
        }.getOrNull() ?: return false
        val latch = CountDownLatch(1)
        var controller: MediaController? = null
        var browser: MediaBrowser? = null
        main.post {
            browser = runCatching {
                MediaBrowser(ctx, ComponentName(service.packageName, service.name), object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() { controller = runCatching { MediaController(ctx, browser!!.sessionToken) }.getOrNull(); latch.countDown() }
                    override fun onConnectionFailed() { latch.countDown() }
                    override fun onConnectionSuspended() { latch.countDown() }
                }, null).also { it.connect() }
            }.getOrNull()
            if (browser == null) latch.countDown()
        }
        latch.await(1200, TimeUnit.MILLISECONDS)
        val c = controller
        val ok = c != null && runCatching { c.transportControls.playFromSearch(query, Bundle()); true }.getOrDefault(false)
        main.postDelayed({ runCatching { browser?.disconnect() } }, 4000)
        return ok
    }

    // The framework's controls have no shuffle/repeat: the executor presses the app's own buttons.
    override fun shuffle(on: Boolean): Boolean = false
    override fun repeat(mode: String): Boolean = false

    private fun stream(name: String): Int = when (name) {
        "ring" -> AudioManager.STREAM_RING
        "alarm" -> AudioManager.STREAM_ALARM
        "call" -> AudioManager.STREAM_VOICE_CALL
        "notification" -> AudioManager.STREAM_NOTIFICATION
        "system" -> AudioManager.STREAM_SYSTEM
        else -> AudioManager.STREAM_MUSIC
    }

    override fun volume(stream: String): Int {
        val st = stream(stream)
        val max = audio.getStreamMaxVolume(st).coerceAtLeast(1)
        return (audio.getStreamVolume(st) * 100f / max).roundToInt()
    }

    override fun setVolume(stream: String, pct: Int): Boolean = runCatching {
        val st = stream(stream)
        val max = audio.getStreamMaxVolume(st)
        val min = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(st) else 0
        val v = (pct.coerceIn(0, 100) * max / 100f).roundToInt().coerceIn(min, max)
        audio.setStreamVolume(st, v, 0)
        true
    }.getOrDefault(false)

    override fun mute(stream: String, mute: Boolean): Boolean = runCatching {
        audio.adjustStreamVolume(stream(stream), if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0); true
    }.getOrDefault(false)

    override fun ringer(): String = when (audio.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> "silent"
        AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
        else -> "normal"
    }

    override fun setRinger(mode: String): Boolean = runCatching {
        audio.ringerMode = when (mode) { "silent" -> AudioManager.RINGER_MODE_SILENT; "vibrate" -> AudioManager.RINGER_MODE_VIBRATE; else -> AudioManager.RINGER_MODE_NORMAL }
        ringer() == mode
    }.getOrDefault(false)

    private val videos = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.Future<String?>>()
    private val finder = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "jarvis-video") }

    /** Looks a video up while its name is still being said, so it is known by the time you've finished. */
    override fun findVideo(query: String) { lookUp(query) }

    private fun lookUp(query: String): java.util.concurrent.Future<String?> {
        val key = query.trim().lowercase()
        if (videos.size > 60) videos.clear()
        return videos.getOrPut(key) { finder.submit(java.util.concurrent.Callable { YouTube.videoId(key) }) }
    }

    override fun youtubeVideoId(query: String): String? = runCatching { lookUp(query).get(4, TimeUnit.SECONDS) }.getOrNull().also { if (it == null) videos.remove(query.trim().lowercase()) }

    // ================================================================ settings

    private var torchOn = false
    private var torchCamera: String? = null
    private val camera by lazy {
        ctx.sys<CameraManager>().also { cm ->
            runCatching {
                cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == torchId(cm)) torchOn = enabled }
                }, main)
            }
        }
    }

    private fun torchId(cm: CameraManager): String? = torchCamera ?: runCatching {
        cm.cameraIdList.firstOrNull { id ->
            val ch = cm.getCameraCharacteristics(id)
            ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true && ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull()?.also { torchCamera = it }

    private fun sysInt(name: String): Int? = runCatching { Settings.System.getInt(ctx.contentResolver, name) }.getOrNull()
    private fun secInt(name: String): Int? = runCatching { Settings.Secure.getInt(ctx.contentResolver, name) }.getOrNull()
    private fun globalInt(name: String): Int? = runCatching { Settings.Global.getInt(ctx.contentResolver, name) }.getOrNull()

    override fun settingState(key: String): Boolean? = runCatching {
        when (key) {
            "wifi" -> ctx.sys<android.net.wifi.WifiManager>().isWifiEnabled
            "bluetooth" -> ctx.sys<BluetoothManager>().adapter?.isEnabled
            "data" -> runCatching { telephony.isDataEnabled }.getOrNull() ?: globalInt("mobile_data")?.let { it == 1 }
            "airplane" -> globalInt(Settings.Global.AIRPLANE_MODE_ON) == 1
            "hotspot" -> runCatching {
                val wm = ctx.sys<android.net.wifi.WifiManager>()
                wm.javaClass.getMethod("isWifiApEnabled").invoke(wm) as Boolean
            }.getOrNull()
            "location" -> ctx.sys<LocationManager>().isLocationEnabled
            "nfc" -> NfcAdapter.getDefaultAdapter(ctx)?.isEnabled
            "torch" -> { camera; torchOn }
            "dnd" -> ctx.sys<NotificationManager>().currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }
            "rotate" -> sysInt(Settings.System.ACCELEROMETER_ROTATION)?.let { it == 1 }
            "dark" -> ctx.sys<UiModeManager>().nightMode.let { m ->
                if (m == UiModeManager.MODE_NIGHT_AUTO || m == UiModeManager.MODE_NIGHT_CUSTOM) (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                else m == UiModeManager.MODE_NIGHT_YES
            }
            "saver" -> ctx.sys<PowerManager>().isPowerSaveMode
            "eye" -> secInt("night_display_activated")?.let { it == 1 }
            "autobright" -> sysInt(Settings.System.SCREEN_BRIGHTNESS_MODE)?.let { it == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC }
            "aod" -> secInt("doze_always_on")?.let { it == 1 }
            "sync" -> ContentResolver.getMasterSyncAutomatically()
            "datasaver" -> ctx.sys<ConnectivityManager>().restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
            "haptics" -> sysInt(Settings.System.HAPTIC_FEEDBACK_ENABLED)?.let { it == 1 }
            else -> null
        }
    }.getOrNull()

    override fun setSetting(key: String, on: Boolean): Boolean = runCatching {
        when (key) {
            "torch" -> { val cm = camera; val id = torchId(cm) ?: return false; cm.setTorchMode(id, on); torchOn = on; true }
            "dnd" -> {
                val nm = ctx.sys<NotificationManager>()
                if (!nm.isNotificationPolicyAccessGranted) return false
                nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL); true
            }
            "rotate" -> Settings.System.canWrite(ctx) && Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0)
            "autobright" -> Settings.System.canWrite(ctx) && Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            "haptics" -> Settings.System.canWrite(ctx) && Settings.System.putInt(ctx.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, if (on) 1 else 0)
            "sync" -> { ContentResolver.setMasterSyncAutomatically(on); true }
            "wifi" -> if (Build.VERSION.SDK_INT < 29) { @Suppress("DEPRECATION") ctx.sys<android.net.wifi.WifiManager>().setWifiEnabled(on) } else false
            "bluetooth" -> if (Build.VERSION.SDK_INT < 33) {
                val ad = ctx.sys<BluetoothManager>().adapter ?: return false
                @Suppress("DEPRECATION", "MissingPermission") if (on) ad.enable() else ad.disable()
            } else false
            else -> false
        }
    }.getOrDefault(false)

    // Brightness: Android stores a linear value; the slider (and people) think in a perceptual curve.
    private fun brightnessMax(): Int {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        val cfg = if (id != 0) runCatching { res.getInteger(id) }.getOrNull() else null
        val cur = sysInt(Settings.System.SCREEN_BRIGHTNESS) ?: 0
        val base = cfg?.takeIf { it > 0 } ?: 255
        return listOf(base, 255, 1023, 2047, 4095).first { it >= cur }
    }

    override fun brightness(): Int? {
        val v = sysInt(Settings.System.SCREEN_BRIGHTNESS) ?: return null
        val max = brightnessMax()
        return (toGamma(v.toFloat() / max) * 100).roundToInt().coerceIn(0, 100)
    }

    override fun setBrightness(pct: Int): Boolean {
        if (!Settings.System.canWrite(ctx)) return false
        val max = brightnessMax()
        val linear = (toLinear(pct.coerceIn(1, 100) / 100f) * max).roundToInt().coerceIn(1, max)
        return runCatching {
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, linear)
        }.getOrDefault(false)
    }

    // Android's HLG-style curve (SettingsLib BrightnessUtils), both directions, on 0..1.
    private val gR = 0.5f; private val gA = 0.17883277f; private val gB = 0.28466892f; private val gC = 0.55991073f
    private fun toGamma(linear: Float): Float { val v = linear.coerceIn(0f, 1f) * 12f; return (if (v <= 1f) sqrt(v) * gR else gA * ln(v - gB) + gC).coerceIn(0f, 1f) }
    private fun toLinear(gamma: Float): Float { val g = gamma.coerceIn(0f, 1f); val v = if (g <= gR) (g / gR) * (g / gR) else exp((g - gC) / gA) + gB; return (v / 12f).coerceIn(0f, 1f) }

    override fun setScreenTimeout(seconds: Long): Boolean = Settings.System.canWrite(ctx) && runCatching {
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, (seconds * 1000).toInt())
    }.getOrDefault(false)

    @Suppress("MissingPermission")
    override fun orientation(mode: String): Boolean {
        if (!Settings.System.canWrite(ctx)) return false
        val cr = ctx.contentResolver
        return runCatching {
            if (mode == "auto") return Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1)
            val cur = ctx.sys<android.hardware.display.DisplayManager>().getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation ?: android.view.Surface.ROTATION_0
            val upright = cur == android.view.Surface.ROTATION_0 || cur == android.view.Surface.ROTATION_180
            val target = when (mode) {
                "landscape" -> android.view.Surface.ROTATION_90
                "portrait" -> android.view.Surface.ROTATION_0
                else -> if (upright) android.view.Surface.ROTATION_90 else android.view.Surface.ROTATION_0
            }
            Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) && Settings.System.putInt(cr, Settings.System.USER_ROTATION, target)
        }.getOrDefault(false)
    }

    override fun pairedDevices(): List<String> = runCatching {
        if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_CONNECT)) return emptyList()
        ctx.sys<BluetoothManager>().adapter?.bondedDevices?.mapNotNull { it.name }.orEmpty()
    }.getOrDefault(emptyList())

    // ================================================================ time, places, files, web

    override fun remind(text: String, at: LocalDateTime, days: List<Int>, every: Long, step: String?, say: String?): Boolean = Reminders.schedule(ctx, text, Intents.millis(at), days, every, step, say)
    override fun putOff(): List<Pair<String, LocalDateTime>> = Reminders.putOff(ctx)
    override fun forget(text: String, at: LocalDateTime) = Reminders.forget(ctx, text, Intents.millis(at))

    override fun addEvent(title: String, start: LocalDateTime, allDay: Boolean): Boolean {
        if (!granted(Manifest.permission.WRITE_CALENDAR) || !granted(Manifest.permission.READ_CALENDAR)) return false
        return runCatching {
            val calId = ctx.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY),
                "${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
                null, "${CalendarContract.Calendars.IS_PRIMARY} DESC",
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return false
            val zone = if (allDay) "UTC" else ZoneId.systemDefault().id
            val begin = if (allDay) start.toLocalDate().atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli() else Intents.millis(start)
            val end = if (allDay) begin + 24 * 3600 * 1000 else begin + 3600 * 1000
            val v = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, begin)
                put(CalendarContract.Events.DTEND, end)
                put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
                put(CalendarContract.Events.EVENT_TIMEZONE, zone)
            }
            val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return false
            val eventId = ContentUris.parseId(uri)
            if (!allDay) ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId); put(CalendarContract.Reminders.MINUTES, 15); put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            })
            true
        }.getOrDefault(false)
    }

    override fun events(day: LocalDate): List<CalendarItem>? {
        if (!granted(Manifest.permission.READ_CALENDAR)) return null
        val zone = ZoneId.systemDefault()
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return runCatching {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
            ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY), null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                val out = ArrayList<CalendarItem>()
                while (c.moveToNext()) {
                    val allDay = c.getInt(2) == 1
                    val begin = c.getLong(1)
                    val start = if (allDay) day.atStartOfDay() else LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(begin), zone)
                    out += CalendarItem(c.getString(0) ?: "(No title)", start, allDay)
                }
                out
            } ?: emptyList()
        }.getOrNull()
    }

    override fun latestMedia(kind: String): String? {
        if (!has(Perm.MEDIA_FILES)) return null
        val video = kind == "video"
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val (where, args) = when (kind) {
            "screenshot" -> if (Build.VERSION.SDK_INT >= 29) "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" to arrayOf("%Screenshot%")
                else "${MediaStore.MediaColumns.DATA} LIKE ?" to arrayOf("%Screenshot%")
            "photo" -> if (Build.VERSION.SDK_INT >= 29) "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} NOT LIKE ?" to arrayOf("DCIM/%", "%Screenshot%")
                else "${MediaStore.MediaColumns.DATA} LIKE ?" to arrayOf("%/DCIM/%")
            else -> null to null
        }
        fun query(w: String?, a: Array<String>?): String? = ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID), w, a, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
            if (c.moveToFirst()) ContentUris.withAppendedId(base, c.getLong(0)).toString() else null
        }
        return runCatching { query(where, args) ?: if (where != null && kind != "screenshot") query(null, null) else null }.getOrNull()
    }

    @Suppress("MissingPermission")
    override fun location(): Pair<Double, Double>? {
        if (!has(Perm.LOCATION)) return null
        val lm = ctx.sys<LocationManager>()
        if (!lm.isLocationEnabled) return null
        val providers = listOfNotNull(if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) || it == "fused" }
        val recent = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filter { System.currentTimeMillis() - it.time < 10 * 60_000 }.minByOrNull { it.accuracy }
        if (recent != null) return recent.latitude to recent.longitude
        if (Build.VERSION.SDK_INT >= 30) {
            for (p in providers) {
                val latch = CountDownLatch(1)
                var got: Location? = null
                runCatching { lm.getCurrentLocation(p, null, ctx.mainExecutor) { got = it; latch.countDown() } }.onFailure { latch.countDown() }
                latch.await(7, TimeUnit.SECONDS)
                got?.let { return it.latitude to it.longitude }
            }
        }
        return providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { it.latitude to it.longitude }
    }

    override fun placeName(lat: Double, lon: Double): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        @Suppress("DEPRECATION") val a = Geocoder(ctx, Locale.ENGLISH).getFromLocation(lat, lon, 1)?.firstOrNull() ?: return null
        listOfNotNull(a.subLocality ?: a.thoroughfare, a.locality ?: a.subAdminArea).distinct().joinToString(", ").ifBlank { null }
    }.getOrNull()

    override fun fetch(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 7000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
        c.setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
        if (c.responseCode !in 200..299) return null
        c.inputStream.bufferedReader().use { r ->
            val sb = StringBuilder()
            val buf = CharArray(8192)
            while (sb.length < 2_000_000) { val n = r.read(buf); if (n < 0) break; sb.append(buf, 0, n) }
            sb.toString()
        }
    }.getOrNull()

    // ================================================================ the user: on screen only

    override fun progress(text: String) = app.session.progress(text)
    override fun confirm(title: String, detail: String?, seconds: Int): Boolean = app.session.confirm(title, detail, seconds)
    override fun choose(title: String, options: List<String>): Int? = app.session.choose(title, options)
    override fun cancelled(): Boolean = app.runner.cancelled

    override fun sleep(ms: Long) {
        val end = SystemClock.uptimeMillis() + ms
        while (!cancelled()) {
            val left = end - SystemClock.uptimeMillis()
            if (left <= 0) return
            try { Thread.sleep(minOf(left, 40L)) } catch (_: InterruptedException) { return }
        }
    }

    /** Reads which app opens with which screen, so the first "open …" is as quick as the next. */
    fun learnApps() { app.world.apps(); runCatching { canStart(Intents.view("https://www.google.com")) } }
}
