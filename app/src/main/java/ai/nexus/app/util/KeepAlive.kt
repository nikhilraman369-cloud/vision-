package ai.nexus.app.util

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast

/**
 * Keeping Jarvis alive in the background. Android's battery saver, and phone makers' own "background
 * managers" (vivo/iQOO, Xiaomi, OPPO/realme/OnePlus), stop apps that listen in the background; these open
 * the right settings page, trying each known screen for the phone's make before falling back to the
 * app's own settings.
 */
object KeepAlive {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("nexus", Context.MODE_PRIVATE)
    private fun make() = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
    private val vivo get() = make().let { "vivo" in it || "iqoo" in it }
    private val xiaomi get() = make().let { "xiaomi" in it || "redmi" in it || "poco" in it }
    private val oppo get() = make().let { "oppo" in it || "realme" in it || "oneplus" in it }

    fun batteryExempt(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true

    fun askBatteryExemption(a: Activity) {
        runCatching { a.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}"))) }
            .onFailure { runCatching { a.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
    }

    /** This make has its own background manager, and the user hasn't been sent there yet. */
    fun needsVendorStep(ctx: Context): Boolean = (vivo || xiaomi || oppo) && !prefs(ctx).getBoolean("vendor_keepalive_done", false)

    fun openVendorSettings(a: Activity) {
        prefs(a).edit().putBoolean("vendor_keepalive_done", true).apply()
        val screens = when {
            vivo -> listOf(
                "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
                "com.vivo.abe" to "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity",
            )
            xiaomi -> listOf(
                "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
                "com.miui.powerkeeper" to "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
            )
            oppo -> listOf(
                "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
                "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
            )
            else -> emptyList()
        }
        for ((pkg, cls) in screens) {
            val ok = runCatching { a.startActivity(Intent().setComponent(ComponentName(pkg, cls))); true }.getOrDefault(false)
            if (ok) { Toast.makeText(a, "Find Jarvis here and allow it to run in the background.", Toast.LENGTH_LONG).show(); return }
        }
        // Every make has this: the app's own page → Battery → allow background activity.
        runCatching { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))) }
        Toast.makeText(a, "Tap Battery, then allow background activity (or \"high background power use\").", Toast.LENGTH_LONG).show()
    }
}
