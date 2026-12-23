package ai.nexus.core.command

import ai.nexus.core.text.Fuzzy
import java.time.LocalDateTime

data class AppInfo(val label: String, val pkg: String)

/**
 * A contact. [whatsapp] is the WhatsApp number (digits with country code) when the contacts database links one,
 * which lets messages go straight to the chat.
 */
data class ContactInfo(
    val name: String,
    val numbers: List<String> = emptyList(),
    val starred: Boolean = false,
    val whatsapp: String? = null,
    val email: String? = null,
)

/** What the phone knows that understanding needs: installed apps, contacts, the clock and default apps. */
interface World {
    fun apps(): List<AppInfo>
    fun contacts(): List<ContactInfo>
    fun now(): LocalDateTime = LocalDateTime.now()

    /** The package that handles a role on this phone ("dialer", "sms", "browser", "camera", …), if known. */
    fun defaultApp(role: String): String? = null

    /** Changes when apps or contacts change, so indexes can be rebuilt. */
    fun version(): Long = 0
}

/** Common spoken names for apps → the packages they can mean, most likely first. Also roles ("camera"). */
object AppAliases {
    val byAlias: Map<String, List<String>> = mapOf(
        "youtube" to listOf("com.google.android.youtube"), "yt" to listOf("com.google.android.youtube"),
        "ytmusic" to listOf("com.google.android.apps.youtube.music"),
        "instagram" to listOf("com.instagram.android"), "insta" to listOf("com.instagram.android"), "ig" to listOf("com.instagram.android"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"), "wa" to listOf("com.whatsapp"),
        "whatsappbusiness" to listOf("com.whatsapp.w4b"), "chrome" to listOf("com.android.chrome"),
        "google" to listOf("com.google.android.googlequicksearchbox"), "gmail" to listOf("com.google.android.gm"),
        "email" to listOf("com.google.android.gm"), "mail" to listOf("com.google.android.gm"),
        "spotify" to listOf("com.spotify.music"), "maps" to listOf("com.google.android.apps.maps"),
        "google maps" to listOf("com.google.android.apps.maps"), "map" to listOf("com.google.android.apps.maps"),
        "playstore" to listOf("com.android.vending"), "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "fb" to listOf("com.facebook.katana", "com.facebook.lite"), "messenger" to listOf("com.facebook.orca"),
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"), "twitter" to listOf("com.twitter.android"),
        "x" to listOf("com.twitter.android"), "snapchat" to listOf("com.snapchat.android"), "snap" to listOf("com.snapchat.android"),
        "linkedin" to listOf("com.linkedin.android"), "netflix" to listOf("com.netflix.mediaclient"),
        "amazon" to listOf("in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping"),
        "flipkart" to listOf("com.flipkart.android"), "myntra" to listOf("com.myntra.android"), "meesho" to listOf("com.meesho.supply"),
        "phonepe" to listOf("com.phonepe.app"), "paytm" to listOf("net.one97.paytm"), "gpay" to listOf("com.google.android.apps.nbu.paisa.user"),
        "zomato" to listOf("com.application.zomato"), "swiggy" to listOf("in.swiggy.android"), "blinkit" to listOf("com.grofers.customerapp"),
        "zepto" to listOf("com.zeptoconsumerapp"), "uber" to listOf("com.ubercab"), "ola" to listOf("com.olacabs.customer"),
        "rapido" to listOf("com.rapido.passenger"), "keep" to listOf("com.google.android.keep"), "google keep" to listOf("com.google.android.keep"),
        "drive" to listOf("com.google.android.apps.docs"), "google drive" to listOf("com.google.android.apps.docs"),
        "docs" to listOf("com.google.android.apps.docs.editors.docs"), "sheets" to listOf("com.google.android.apps.docs.editors.sheets"),
        "teams" to listOf("com.microsoft.teams"), "zoom" to listOf("us.zoom.videomeetings"), "meet" to listOf("com.google.android.apps.tachyon", "com.google.android.apps.meetings"),
        "google meet" to listOf("com.google.android.apps.tachyon", "com.google.android.apps.meetings"),
        "jiosaavn" to listOf("com.jio.media.jiobeats"), "saavn" to listOf("com.jio.media.jiobeats"), "gaana" to listOf("com.gaana"),
        "wynk" to listOf("com.bsbportal.music"), "hotstar" to listOf("in.startv.hotstar"), "jiocinema" to listOf("com.jio.media.ondemand"),
        "prime video" to listOf("com.amazon.avod.thirdpartyclient"), "truecaller" to listOf("com.truecaller"),
        "discord" to listOf("com.discord"), "reddit" to listOf("com.reddit.frontpage"), "pinterest" to listOf("com.pinterest"),
        "chatgpt" to listOf("com.openai.chatgpt"), "chat gpt" to listOf("com.openai.chatgpt"), "claude" to listOf("com.anthropic.claude"),
        "gemini" to listOf("com.google.android.apps.bard"), "photos" to listOf("com.google.android.apps.photos"),
        "google photos" to listOf("com.google.android.apps.photos"), "lens" to listOf("com.google.ar.lens"), "google lens" to listOf("com.google.ar.lens"),
        "translate" to listOf("com.google.android.apps.translate"), "google translate" to listOf("com.google.android.apps.translate"),
        "jarvis" to listOf("ai.nexus.app"), "signal" to listOf("org.thoughtcrime.securesms"), "threads" to listOf("com.instagram.barcelona"),
        "shazam" to listOf("com.shazam.android"), "duolingo" to listOf("com.duolingo"), "canva" to listOf("com.canva.editor"),
        "irctc" to listOf("cris.org.in.prs.ima"), "makemytrip" to listOf("com.makemytrip"), "bookmyshow" to listOf("com.bt.bms"),
    )

    /** Spoken words for apps that differ per phone; resolved through [World.defaultApp]. */
    val roles: Map<String, String> = mapOf(
        "phone" to "dialer", "dialer" to "dialer", "dialpad" to "dialer", "calls" to "dialer", "phone app" to "dialer",
        "messages" to "sms", "message" to "sms", "sms" to "sms", "messaging" to "sms", "text messages" to "sms",
        "browser" to "browser", "internet" to "browser", "web browser" to "browser",
        "camera" to "camera", "gallery" to "gallery", "albums" to "gallery", "pictures" to "gallery", "photo gallery" to "gallery",
        "clock" to "clock", "alarm" to "clock", "alarms" to "clock", "calendar" to "calendar", "contacts" to "contacts",
        "files" to "files", "file manager" to "files", "my files" to "files", "music" to "music", "music player" to "music",
        "notes" to "notes", "notepad" to "notes", "calculator" to "calculator", "settings" to "settings", "setting" to "settings",
        "weather" to "weather", "recorder" to "recorder", "voice recorder" to "recorder", "sound recorder" to "recorder",
        "app store" to "store", "store" to "store", "themes" to "themes", "compass" to "compass",
    )
}

/** Finds apps and contacts by what was said. Built once per [World.version]. */
class Directory(private val world: World) {
    private data class AppEntry(val app: AppInfo, val words: List<String>)
    private data class ContactEntry(val contact: ContactInfo, val words: List<String>)

    private var builtFor = Long.MIN_VALUE
    private var apps: List<AppEntry> = emptyList()
    private var byPkg: Map<String, AppInfo> = emptyMap()
    private var contacts: List<ContactEntry> = emptyList()

    @Synchronized
    private fun ensure() {
        val v = world.version()
        if (v == builtFor && (apps.isNotEmpty() || contacts.isNotEmpty())) return
        builtFor = v
        val list = world.apps()
        apps = list.map { AppEntry(it, Fuzzy.nameWords(it.label)) }.filter { it.words.isNotEmpty() }
        byPkg = list.associateBy { it.pkg }
        contacts = world.contacts().map { ContactEntry(it, Fuzzy.nameWords(it.name)) }.filter { it.words.isNotEmpty() }
    }

    fun installed(pkg: String): Boolean { ensure(); return pkg in byPkg }
    fun app(pkg: String): AppInfo? { ensure(); return byPkg[pkg] }
    fun allApps(): List<AppInfo> { ensure(); return apps.map { it.app } }
    fun allContacts(): List<ContactInfo> { ensure(); return contacts.map { it.contact } }

    /** Another installed app's name starts with [said] and goes on: "youtube" could still become "YouTube Music". */
    fun startsLonger(said: List<String>, pkg: String): Boolean = longer(said) { it != pkg }

    /** Some installed app's name starts with [said], or is it. */
    fun startsWith(said: List<String>): Boolean { ensure(); return apps.any { it.words == said } || longer(said) { true } }

    private fun longer(said: List<String>, which: (String) -> Boolean): Boolean {
        ensure()
        val phrase = said.joinToString(" ")
        if (apps.any { which(it.app.pkg) && it.words.size > said.size && it.words.subList(0, said.size) == said }) return true
        return AppAliases.byAlias.any { (name, pkgs) -> name.startsWith("$phrase ") && pkgs.any { which(it) && it in byPkg } }
    }

    private val notNames = setOf(
        "the", "a", "an", "my", "this", "that", "it", "me", "him", "her", "them", "us", "you", "your", "his", "their", "our",
        "on", "to", "and", "for", "with", "saying", "say", "that", "is", "are", "app", "please", "now", "then", "everyone",
        "someone", "somebody", "all", "back", "again", "here", "there", "i", "we", "of", "in", "at", "from", "by",
    )

    /** The best app for these words with a confidence in 0..1, or null. */
    fun findApp(words: List<String>): Pair<AppInfo, Double>? {
        ensure()
        if (words.isEmpty() || words.size > 6) return null
        val ws = words.map { it.removeSuffix("'s") }.filter { it != "app" && it != "application" }
        if (ws.isEmpty() || ws.all { it in notNames }) return null
        val phrase = ws.joinToString(" ")
        AppAliases.byAlias[phrase]?.firstNotNullOfOrNull { byPkg[it] }?.let { return it to 1.0 }
        AppAliases.roles[phrase]?.let { role -> world.defaultApp(role)?.let { pkg -> return (byPkg[pkg] ?: AppInfo(phrase.replaceFirstChar { it.uppercase() }, pkg)) to 0.97 } }
        var best: AppInfo? = null
        var bestScore = 0.0
        var bestLen = Int.MAX_VALUE
        for (e in apps) {
            val score = if (e.words == ws) 1.0 else {
                val (said, named, q) = Fuzzy.cover(ws, e.words)
                if (said < 0.99) 0.0 else q * (0.72 + 0.28 * named)
            }
            if (score > bestScore + 1e-9 || (score > 0 && Math.abs(score - bestScore) < 1e-9 && e.words.size < bestLen)) {
                best = e.app; bestScore = score; bestLen = e.words.size
            }
        }
        return if (best != null && bestScore >= 0.8) best to bestScore else null
    }

    private val family: List<Set<String>> = listOf(
        setOf("mom", "mum", "mummy", "mumma", "mama", "maa", "ma", "mother", "mommy", "ammi", "amma", "mamma", "mumy"),
        setOf("dad", "papa", "daddy", "father", "pappa", "pa", "abbu", "baba", "pitaji", "dada"),
        setOf("bro", "brother", "bhai", "bhaiya", "bhaiyya"), setOf("sis", "sister", "didi", "behen", "dii"),
        setOf("wife", "biwi", "wifey"), setOf("husband", "hubby", "pati"), setOf("grandma", "nani", "dadi", "granny"),
        setOf("grandpa", "nana", "dadaji", "grandfather"), setOf("uncle", "chacha", "mama ji", "mamu"), setOf("aunt", "aunty", "chachi", "mausi", "bua"),
    )

    /** Contacts that fit these words, best first, with confidence. A spoken phone number is a contact too. */
    fun findContacts(words: List<String>): List<Pair<ContactInfo, Double>> {
        ensure()
        if (words.isEmpty()) return emptyList()
        ai.nexus.core.text.Numbers.phoneNumber(words)?.let { num ->
            val digits = num.filter { it.isDigit() }
            val known = contacts.firstOrNull { c -> c.contact.numbers.any { it.filter(Char::isDigit).endsWith(digits.takeLast(10)) } }
            return listOf((known?.contact ?: ContactInfo(num, listOf(num))) to 1.0)
        }
        val ws = words.map { it.removeSuffix("'s").removeSuffix("’s") }.filter { it != "ji" || words.size == 1 }
        if (ws.isEmpty() || ws.size > 5 || ws.any { it in notNames && it != "ma" && it != "pa" }) return emptyList()
        val out = ArrayList<Pair<ContactInfo, Double>>()
        val fam = family.firstOrNull { f -> ws.joinToString(" ") in f || (ws.size == 1 && ws[0] in f) }
        for (e in contacts) {
            var score = if (e.words == ws) 1.0 else {
                val (said, named, q) = Fuzzy.cover(ws, e.words)
                if (said < 0.99) 0.0 else q * (0.84 + 0.14 * named)
            }
            if (fam != null && score < 0.97 && e.words.any { it in fam }) score = maxOf(score, 0.95)
            if (score >= 0.8) out += e.contact to (score + if (e.contact.starred) 0.01 else 0.0).coerceAtMost(1.0)
        }
        return out.sortedWith(compareByDescending<Pair<ContactInfo, Double>> { it.second }.thenBy { it.first.name.length })
    }

    /** True when [words] could be someone's name we just don't have saved (used to message WhatsApp groups and new people). */
    fun plausibleName(words: List<String>): Boolean =
        words.size in 1..3 && words.all { w -> w.length >= 2 && w.all { it.isLetter() || it == '\'' } && w !in notNames }
}
