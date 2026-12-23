package ai.nexus.app.ui

import ai.nexus.app.sys
import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.service.Notices

/** One thing Jarvis needs from you, how to tell it's done, and where to switch it on. */
class SetupItem(
    val title: String,
    val detail: String,
    val essential: Boolean,
    val done: (Activity) -> Boolean,
    val fix: (Activity) -> Unit,
    val button: String = "Allow",
    /** Icon name for [Glyph]. */
    val glyph: String = "info",
)

object Setup {
    const val REQUEST = 41

    private fun granted(a: Activity, vararg p: String) = p.all { a.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun open(a: Activity, vararg intents: Intent) {
        for (i in intents) if (runCatching { a.startActivity(i) }.isSuccess) return
    }

    private fun pkgUri(a: Activity) = Uri.parse("package:${a.packageName}")

    private val people = buildList {
        add(Manifest.permission.READ_CONTACTS); add(Manifest.permission.CALL_PHONE); add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.ANSWER_PHONE_CALLS); add(Manifest.permission.READ_CALL_LOG); add(Manifest.permission.SEND_SMS)
    }.toTypedArray()

    private val extras = buildList {
        add(Manifest.permission.READ_CALENDAR); add(Manifest.permission.WRITE_CALENDAR)
        add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) { add(Manifest.permission.READ_MEDIA_IMAGES); add(Manifest.permission.READ_MEDIA_VIDEO) }
        else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
    }.toTypedArray()

    /** Holding the power button starts whichever app is the phone's digital assistant. */
    val power = SetupItem("Power button", "Make Jarvis your digital assistant: Default digital assistant app → Jarvis. " +
        "If holding power still shows the power menu, set Settings → Shortcuts & accessibility → Power button to the digital assistant.", true,
        { assistant(it) },
        { open(it, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }, "Set up", glyph = "power")

    fun assistant(c: android.content.Context): Boolean = Build.VERSION.SDK_INT >= 29 && runCatching { c.sys<RoleManager>().isRoleHeld(RoleManager.ROLE_ASSISTANT) }.getOrDefault(false)

    val items: List<SetupItem> = buildList {
        add(SetupItem("Microphone", "So Jarvis can hear you after you tap or hold a button. It never listens on its own.", true,
            { granted(it, Manifest.permission.RECORD_AUDIO) },
            { it.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST) }, glyph = "mic"))
        add(SetupItem("Phone control", "Lets Jarvis see the screen and tap, type and swipe for you. Turn on \"Jarvis phone control\". " +
            "If it's greyed out: App info → ⋮ → Allow restricted settings, then try again.", true,
            { JarvisAccessibility.enabled(it) },
            { open(it, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, "Turn on", glyph = "cursor"))
        add(power)
        add(SetupItem("Calls, contacts and SMS", "Call and text people by name, answer and end calls.", true,
            { granted(it, *people) },
            { it.requestPermissions(people, REQUEST) }, glyph = "phone"))
        add(SetupItem("Notification access", "Reply to messages without opening them, control music, answer WhatsApp calls.", true,
            { Notices.connected || enabledListener(it) },
            {
                val c = Notices.component(it).flattenToString()
                open(it,
                    Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS").putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", c),
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }, "Turn on", glyph = "bell"))
        if (Build.VERSION.SDK_INT >= 33) add(SetupItem("Notifications", "For the reminders you set.", false,
            { granted(it, Manifest.permission.POST_NOTIFICATIONS) },
            { it.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST) }, glyph = "chat"))
        add(SetupItem("Stay ready", "Keeps the bubble and the buttons alive in the background. On vivo/iQOO also allow " +
            "\"High background power consumption\" for Jarvis in Battery settings.", false,
            { it.sys<PowerManager>().isIgnoringBatteryOptimizations(it.packageName) },
            { a -> open(a, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri(a)), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, glyph = "bolt"))
        add(SetupItem("System settings", "Brightness, auto-rotate and screen timeout in one step.", false,
            { Settings.System.canWrite(it) },
            { a -> open(a, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri(a))) }, glyph = "sun"))
        add(SetupItem("Do Not Disturb", "True silent mode and DND on request.", false,
            { it.sys<NotificationManager>().isNotificationPolicyAccessGranted },
            { a -> open(a, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }, "Turn on", glyph = "moon"))
        add(SetupItem("Calendar, location, photos, Bluetooth", "Events, \"where am I\", sending your last photo, your paired earbuds.", false,
            { granted(it, *extras) },
            { it.requestPermissions(extras, REQUEST) }, glyph = "pin"))
        add(SetupItem("Earbuds button", "Talk from your pocket: hold your earbud button (its assistant gesture) and speak. " +
            "Tap Set up; if Android asks which app, pick Jarvis → Always.", false,
            { a -> earbudsHandler(a) == a.packageName },
            { a -> fixEarbuds(a) }, "Set up", glyph = "earbuds"))
    }

    /** Which app answers the earbuds' "assistant" request: a package, "android" when Android would ask, or null. */
    fun earbudsHandler(a: Activity): String? = runCatching {
        a.packageManager.resolveActivity(Intent(Intent.ACTION_VOICE_COMMAND), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()

    private fun fixEarbuds(a: Activity) {
        val handler = earbudsHandler(a)
        when {
            handler == a.packageName -> {}
            // First make Jarvis the digital assistant (the power-button / gesture assistant too).
            Build.VERSION.SDK_INT >= 29 && !assistant(a) -> open(a, Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            // Android will ask which app: ask now, so "Jarvis → Always" can be picked once.
            handler == null || handler == "android" -> open(a, Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Another app has it: its "Open by default" page has Clear defaults.
            else -> open(a, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$handler")))
        }
    }

    private fun enabledListener(a: Activity): Boolean {
        val flat = Settings.Secure.getString(a.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(a.packageName)
    }

    fun appInfo(a: Activity) = open(a, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri(a)))

    fun ready(a: Activity) = items.filter { it.essential }.all { it.done(a) }
}
