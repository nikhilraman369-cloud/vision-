package ai.nexus.app.phone

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import ai.nexus.core.command.AppInfo
import ai.nexus.core.command.ContactInfo
import ai.nexus.core.command.World
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the phone has: its apps, your contacts (with WhatsApp numbers and emails) and its default apps. Cached. */
class AndroidWorld(private val ctx: Context) : World {
    @Volatile private var appCache: List<AppInfo>? = null
    @Volatile private var contactCache: List<ContactInfo>? = null
    private val ver = AtomicLong(1)
    private val defaults = ConcurrentHashMap<String, String>()
    private val pm: PackageManager get() = ctx.packageManager

    override fun apps(): List<AppInfo> = appCache ?: synchronized(this) { appCache ?: loadApps().also { appCache = it } }
    override fun contacts(): List<ContactInfo> = contactCache ?: synchronized(this) { contactCache ?: loadContacts().also { contactCache = it } }
    override fun version(): Long = ver.get()

    /** The screen each app starts with, so opening one asks Android nothing first. */
    private val launchers = ConcurrentHashMap<String, ComponentName>()
    fun launcher(pkg: String): ComponentName? = launchers[pkg]

    fun invalidateApps() { launchers.clear(); appCache = null; defaults.clear(); ver.incrementAndGet() }
    fun invalidateContacts() { contactCache = null; ver.incrementAndGet() }

    /** Re-reads apps when one is installed or removed, and contacts when they change. */
    fun watch() {
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { invalidateApps() } }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(r, f)
        watchContacts()
    }

    private var contactsWatched = false

    /** Called again after the contacts permission is granted. */
    fun watchContacts() {
        if (contactsWatched || ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        contactsWatched = true
        runCatching {
            ctx.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { invalidateContacts() }
            })
        }
        invalidateContacts()
    }

    // ---------------------------------------------------------------- apps

    private fun loadApps(): List<AppInfo> = runCatching {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val list = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(i, PackageManager.ResolveInfoFlags.of(0)) else pm.queryIntentActivities(i, 0)
        list.forEach { r -> r.activityInfo?.let { a -> launchers.putIfAbsent(a.packageName, ComponentName(a.packageName, a.name)) } }
        list.mapNotNull { r ->
            val pkg = r.activityInfo?.packageName ?: return@mapNotNull null
            val label = runCatching { r.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            AppInfo(label, pkg)
        }.distinctBy { it.pkg }
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- contacts

    private class Builder(val name: String) {
        val numbers = ArrayList<String>()
        var starred = false
        var whatsapp: String? = null
        var email: String? = null
    }

    private fun loadContacts(): List<ContactInfo> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val byId = LinkedHashMap<Long, Builder>()
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
        val email = ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
        val wa = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
        val wa4b = "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile"
        runCatching {
            ctx.contentResolver.query(
                ContactsContract.Data.CONTENT_URI, arrayOf("contact_id", "display_name", "mimetype", "data1", "starred"),
                "mimetype IN (?,?,?,?)", arrayOf(phone, email, wa, wa4b), "display_name ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val data = c.getString(3)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                    val b = byId.getOrPut(id) { Builder(name) }
                    if (c.getInt(4) == 1) b.starred = true
                    when (c.getString(2)) {
                        phone -> if (b.numbers.none { same(it, data) }) b.numbers += data
                        email -> if (b.email == null) b.email = data
                        wa -> b.whatsapp = data.substringBefore('@').filter { it.isDigit() }.takeIf { it.length >= 8 }
                        wa4b -> if (b.whatsapp == null) b.whatsapp = data.substringBefore('@').filter { it.isDigit() }.takeIf { it.length >= 8 }
                    }
                }
            }
        }
        return byId.values.filter { it.numbers.isNotEmpty() || it.email != null }
            .map { ContactInfo(it.name, it.numbers, it.starred, it.whatsapp, it.email) }
    }

    private fun same(a: String, b: String): Boolean {
        val x = a.filter { it.isDigit() }.takeLast(10); val y = b.filter { it.isDigit() }.takeLast(10)
        return x.isNotEmpty() && x == y
    }

    // ---------------------------------------------------------------- default apps

    override fun defaultApp(role: String): String? {
        defaults[role]?.let { return it.ifEmpty { null } }
        val pkg = runCatching { resolveRole(role) }.getOrNull()?.takeIf { it != "android" && it.isNotBlank() }
        defaults[role] = pkg ?: ""
        return pkg
    }

    private fun resolve(i: Intent): String? {
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 33) pm.resolveActivity(i, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        else pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
        val p = r?.activityInfo?.packageName
        // "android" is the chooser: no default set, so take the first app that can do it.
        if (p == null || p == "android") {
            @Suppress("DEPRECATION")
            val all = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(i, PackageManager.ResolveInfoFlags.of(0)) else pm.queryIntentActivities(i, 0)
            return all.firstOrNull { it.activityInfo?.packageName != "android" }?.activityInfo?.packageName
        }
        return p
    }

    private fun main(category: String) = resolve(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category))

    private fun byLabel(vararg words: String): String? = apps().firstOrNull { a -> words.any { a.label.contains(it, ignoreCase = true) } }?.pkg

    private fun resolveRole(role: String): String? = when (role) {
        "dialer" -> ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        "sms" -> Telephony.Sms.getDefaultSmsPackage(ctx)
        "browser" -> resolve(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
        "camera" -> resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        "gallery" -> main(Intent.CATEGORY_APP_GALLERY) ?: byLabel("Gallery", "Albums", "Photos")
        "clock" -> resolve(Intent(AlarmClock.ACTION_SHOW_ALARMS)) ?: byLabel("Clock")
        "calendar" -> main(Intent.CATEGORY_APP_CALENDAR) ?: byLabel("Calendar")
        "contacts" -> main(Intent.CATEGORY_APP_CONTACTS) ?: byLabel("Contacts")
        "files" -> (if (Build.VERSION.SDK_INT >= 29) main(Intent.CATEGORY_APP_FILES) else null) ?: byLabel("File Manager", "Files", "My Files")
        "music" -> main(Intent.CATEGORY_APP_MUSIC) ?: byLabel("Music")
        "email" -> main(Intent.CATEGORY_APP_EMAIL) ?: resolve(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")))
        "maps" -> main(Intent.CATEGORY_APP_MAPS) ?: byLabel("Maps")
        "calculator" -> main(Intent.CATEGORY_APP_CALCULATOR) ?: byLabel("Calculator")
        "settings" -> "com.android.settings"
        "notes" -> byLabel("Notes", "Keep", "Notepad", "Memo")
        "weather" -> byLabel("Weather")
        "recorder" -> byLabel("Recorder", "Recorder")
        "store" -> "com.android.vending"
        "themes" -> byLabel("Themes", "Theme")
        "compass" -> byLabel("Compass")
        else -> null
    }
}
