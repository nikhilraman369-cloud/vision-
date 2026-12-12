package ai.nexus.core

import ai.nexus.core.command.AppInfo
import ai.nexus.core.command.ContactInfo
import ai.nexus.core.command.World
import java.time.LocalDateTime

/** A phone like the owner's: the usual Indian app set and a few contacts. */
class FakeWorld(var clock: LocalDateTime = LocalDateTime.of(2026, 12, 12, 14, 30)) : World {
    val appList = mutableListOf(
        AppInfo("YouTube", "com.google.android.youtube"), AppInfo("WhatsApp", "com.whatsapp"), AppInfo("Instagram", "com.instagram.android"),
        AppInfo("Spotify", "com.spotify.music"), AppInfo("YouTube Music", "com.google.android.apps.youtube.music"), AppInfo("Chrome", "com.android.chrome"),
        AppInfo("Gmail", "com.google.android.gm"), AppInfo("Maps", "com.google.android.apps.maps"), AppInfo("Camera", "com.android.camera"),
        AppInfo("Settings", "com.android.settings"), AppInfo("Clock", "com.android.BBKClock"), AppInfo("Calculator", "com.android.bbkcalculator"),
        AppInfo("Albums", "com.vivo.gallery"), AppInfo("Phone", "com.google.android.dialer"), AppInfo("Messages", "com.google.android.apps.messaging"),
        AppInfo("Contacts", "com.android.contacts"), AppInfo("Play Store", "com.android.vending"), AppInfo("Amazon Shopping", "in.amazon.mShop.android.shopping"),
        AppInfo("Flipkart", "com.flipkart.android"), AppInfo("Zomato", "com.application.zomato"), AppInfo("Swiggy", "in.swiggy.android"),
        AppInfo("Uber", "com.ubercab"), AppInfo("Ola", "com.olacabs.customer"), AppInfo("Telegram", "org.telegram.messenger"),
        AppInfo("Snapchat", "com.snapchat.android"), AppInfo("Netflix", "com.netflix.mediaclient"), AppInfo("JioHotstar", "in.startv.hotstar"),
        AppInfo("JioSaavn", "com.jio.media.jiobeats"), AppInfo("Keep Notes", "com.google.android.keep"), AppInfo("File Manager", "com.android.filemanager"),
        AppInfo("Calendar", "com.google.android.calendar"), AppInfo("Google", "com.google.android.googlequicksearchbox"), AppInfo("PhonePe", "com.phonepe.app"),
        AppInfo("Paytm", "net.one97.paytm"), AppInfo("Google Pay", "com.google.android.apps.nbu.paisa.user"), AppInfo("Truecaller", "com.truecaller"),
        AppInfo("LinkedIn", "com.linkedin.android"), AppInfo("X", "com.twitter.android"), AppInfo("Facebook", "com.facebook.katana"),
        AppInfo("Messenger", "com.facebook.orca"), AppInfo("Drive", "com.google.android.apps.docs"), AppInfo("ChatGPT", "com.openai.chatgpt"),
        AppInfo("Photos", "com.google.android.apps.photos"), AppInfo("Notes", "com.android.notes"), AppInfo("Weather", "com.vivo.weather"),
        AppInfo("Myntra", "com.myntra.android"), AppInfo("Google Lens", "com.google.ar.lens"), AppInfo("Jarvis", "ai.nexus.app"),
        AppInfo("Blinkit", "com.grofers.customerapp"), AppInfo("Gemini", "com.google.android.apps.bard"),
    )
    val contactList = mutableListOf(
        ContactInfo("Mummy", listOf("+91 98100 11111"), starred = true, whatsapp = "919810011111"),
        ContactInfo("Papa", listOf("+91 98100 22222"), starred = true, whatsapp = "919810022222"),
        ContactInfo("Rahul Sharma", listOf("98765 43210"), whatsapp = "919876543210", email = "rahul.sharma@gmail.com"),
        ContactInfo("Rahul Verma", listOf("98111 00000")),
        ContactInfo("Priya", listOf("99999 12345"), whatsapp = "919999912345", email = "priya@example.com"),
        ContactInfo("Amit Kumar", listOf("90000 11111"), whatsapp = "919000011111"),
        ContactInfo("Neha Singh", listOf("90000 22222"), whatsapp = "919000022222"),
        ContactInfo("Rohan", listOf("90000 33333")), ContactInfo("Ankit", listOf("90000 44444")), ContactInfo("Sneha", listOf("90000 55555")),
        ContactInfo("Vikram", listOf("90000 66666")), ContactInfo("Pooja", listOf("90000 77777")), ContactInfo("Arjun", listOf("90000 88888")),
        ContactInfo("Kavya", listOf("90000 99999")), ContactInfo("Dr Mehta", listOf("011 2345 6789")), ContactInfo("Office", listOf("0120 400 4000")),
    )
    var ver = 1L
    override fun apps() = appList
    override fun contacts() = contactList
    override fun now(): LocalDateTime = clock
    override fun version() = ver
    override fun defaultApp(role: String): String? = when (role) {
        "dialer" -> "com.google.android.dialer"; "sms" -> "com.google.android.apps.messaging"; "browser" -> "com.android.chrome"
        "camera" -> "com.android.camera"; "gallery" -> "com.vivo.gallery"; "clock" -> "com.android.BBKClock"; "calendar" -> "com.google.android.calendar"
        "contacts" -> "com.android.contacts"; "files" -> "com.android.filemanager"; "music" -> "com.spotify.music"; "notes" -> "com.android.notes"
        "calculator" -> "com.android.bbkcalculator"; "settings" -> "com.android.settings"; "weather" -> "com.vivo.weather"
        else -> null
    }
}
