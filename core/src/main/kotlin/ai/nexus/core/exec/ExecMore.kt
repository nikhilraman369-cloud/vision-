package ai.nexus.core.exec

import ai.nexus.core.command.Command
import java.util.Locale

// ================================================================== quick status

/** "Is Wi-Fi on?", "is my phone on silent?", "what's the volume?" - answered on the card. */
internal fun Executor.status(cmd: Command): Outcome {
    when (cmd.text("what")) {
        "volume" -> return Outcome.answer("Volume ${phone.volume("music")}%", "Ringer ${phone.volume("ring")}% · alarm ${phone.volume("alarm")}%")
        "brightness" -> return phone.brightness()?.let { Outcome.answer("Brightness $it%") } ?: Outcome.fail("Can't read the brightness")
        "ringer" -> {
            val now = phone.ringer()
            val asked = cmd.key("ringer")
            val name = mapOf("silent" to "silent", "vibrate" to "on vibrate", "normal" to "ringing normally")
            return if (asked == null || asked == now) Outcome.answer("Your phone is ${name[now] ?: now}")
            else Outcome.answer("No, it's ${name[now] ?: now}")
        }
    }
    val keys = cmd.keys("setting").ifEmpty { return Outcome.fail("Check what?") }
    val lines = keys.map { k ->
        val name = settingSpecs[k]?.name ?: cap(k)
        when (phone.settingState(k)) { true -> "$name is on"; false -> "$name is off"; null -> "Can't tell if $name is on" }
    }
    return Outcome.answer(lines.joinToString(" · "))
}

internal fun Executor.storage(): Outcome {
    val (free, total) = phone.storage() ?: return Outcome.fail("Can't read the storage")
    val used = if (total > 0) ((total - free) * 100 / total).toInt() else 0
    return Outcome.answer("${gb(free)} free of ${gb(total)}", "$used% used" + if (free < 3_000_000_000L) " · running low" else "")
}

internal fun Executor.ram(): Outcome {
    val (free, total) = phone.ram() ?: return Outcome.fail("Can't read the memory")
    return Outcome.answer("${gb(free)} RAM free of ${gb(total)}", "Say \"close all apps\" to free more.")
}

private fun gb(bytes: Long): String {
    val g = bytes / 1e9
    return if (g >= 10) "${g.toInt()} GB" else String.format(Locale.US, "%.1f GB", g)
}

// ================================================================== notifications

/** "Open the message", "open Rahul's message", "open the latest notification": like tapping it in the shade. */
internal fun Executor.openNotice(cmd: Command): Outcome {
    if (cmd.text("action") == "read") return markRead(cmd)
    val all = phone.notices().filter { !Privacy.sensitive(it.title, it.text) }
    val wantMessage = cmd.flag("msg")
    val who = cmd.value("contact")
    var pool = if (wantMessage) all.filter { it.isMessage } else all
    if (who != null) pool = pool.filter { fromPerson(it, who.raw, who.contact?.name) }
    cmd.value("app")?.app?.pkg?.let { pkg -> pool = pool.filter { it.pkg == pkg } }
    val n = pool.firstOrNull()
        ?: return if (who != null) openChat(cmd) else Outcome.fail(if (wantMessage) "No new messages" else "No notifications")
    needScreen()?.let { return it }
    if (phone.openNotice(n)) return Outcome.done("Opened", "${n.title}: ${n.text.take(60)}")
    return if (phone.openApp(n.pkg)) Outcome.done("Opened ${appLabel(n.pkg)}") else Outcome.fail("Couldn't open it")
}

/** "Mark as read", "mark Rahul's messages as read": the notification's own Mark as read button, without opening the chat. */
private fun Executor.markRead(cmd: Command): Outcome {
    val who = cmd.value("contact")
    val pool = phone.notices().filter { it.isMessage && (who == null || fromPerson(it, who.raw, who.contact?.name)) }
    if (pool.isEmpty()) return Outcome.done("Nothing unread")
    val targets = if (cmd.flag("all") || who != null) pool else pool.take(1)
    val done = targets.count { phone.noticeAction(it, listOf("Mark as read", "Mark read", "Read", "Mark as Read")) }
    return when {
        done == 0 -> Outcome.fail("This app has no Mark as read button")
        done == 1 -> Outcome.done("Marked as read", targets.first().title)
        else -> Outcome.done("Marked $done chats as read")
    }
}

/** True when a notification came from this person ("Rahul", "Rahul Sharma", "Rahul: hi" in a group). */
internal fun fromPerson(n: Notice, said: String, saved: String?): Boolean {
    val title = n.title.lowercase()
    val names = listOfNotNull(saved, said).map { it.lowercase() }.filter { it.isNotBlank() }
    return names.any { nm -> title.contains(nm) || title.contains(nm.substringBefore(' ')) && nm.substringBefore(' ').length >= 3 }
}

// ================================================================== Play Store

/** Package names of well-known apps, so "install Telegram" opens its own page instead of a search. */
private val storeIds = mapOf(
    "telegram" to "org.telegram.messenger", "instagram" to "com.instagram.android", "insta" to "com.instagram.android",
    "whatsapp" to "com.whatsapp", "whatsapp business" to "com.whatsapp.w4b", "snapchat" to "com.snapchat.android",
    "facebook" to "com.facebook.katana", "messenger" to "com.facebook.orca", "twitter" to "com.twitter.android", "x" to "com.twitter.android",
    "threads" to "com.instagram.barcelona", "linkedin" to "com.linkedin.android", "reddit" to "com.reddit.frontpage",
    "pinterest" to "com.pinterest", "discord" to "com.discord", "signal" to "org.thoughtcrime.securesms", "truecaller" to "com.truecaller",
    "spotify" to "com.spotify.music", "youtube music" to "com.google.android.apps.youtube.music", "ytmusic" to "com.google.android.apps.youtube.music",
    "jiosaavn" to "com.jio.media.jiobeats", "gaana" to "com.gaana", "wynk" to "com.bsbportal.music", "shazam" to "com.shazam.android",
    "netflix" to "com.netflix.mediaclient", "hotstar" to "in.startv.hotstar", "prime video" to "com.amazon.avod.thirdpartyclient",
    "mx player" to "com.mxtech.videoplayer.ad", "vlc" to "org.videolan.vlc", "amazon" to "in.amazon.mShop.android.shopping",
    "flipkart" to "com.flipkart.android", "myntra" to "com.myntra.android", "meesho" to "com.meesho.supply", "ajio" to "com.ril.ajio",
    "zomato" to "com.application.zomato", "swiggy" to "in.swiggy.android", "blinkit" to "com.grofers.customerapp",
    "zepto" to "com.zeptoconsumerapp", "bigbasket" to "com.bigbasket.mobileapp", "uber" to "com.ubercab", "ola" to "com.olacabs.customer",
    "rapido" to "com.rapido.passenger", "chatgpt" to "com.openai.chatgpt", "gemini" to "com.google.android.apps.bard",
    "claude" to "com.anthropic.claude", "perplexity" to "ai.perplexity.app.android", "google maps" to "com.google.android.apps.maps",
    "maps" to "com.google.android.apps.maps", "chrome" to "com.android.chrome", "gmail" to "com.google.android.gm",
    "google photos" to "com.google.android.apps.photos", "google drive" to "com.google.android.apps.docs", "keep" to "com.google.android.keep",
    "google keep" to "com.google.android.keep", "google translate" to "com.google.android.apps.translate", "google lens" to "com.google.ar.lens",
    "zoom" to "us.zoom.videomeetings", "teams" to "com.microsoft.teams", "outlook" to "com.microsoft.office.outlook",
    "canva" to "com.canva.editor", "capcut" to "com.lemon.lvoverseas", "snapseed" to "com.niksoftware.snapseed", "duolingo" to "com.duolingo",
    "bookmyshow" to "com.bt.bms", "makemytrip" to "com.makemytrip", "redbus" to "in.redbus.android", "irctc" to "cris.org.in.prs.ima",
    "firefox" to "org.mozilla.firefox", "brave" to "com.brave.browser", "sharechat" to "in.mohalla.sharechat", "moj" to "in.mohalla.video",
)

/** "Install Telegram" (presses Install on its page), "… and open it", "update all apps" (presses Update all). Never buys anything. */
internal fun Executor.store(cmd: Command): Outcome {
    needScreen()?.let { return it }
    if (cmd.text("op") == "update") {
        val app = cmd.value("app")?.app
        if (app != null) {
            if (!phone.start(Intents.view("market://details?id=${app.pkg}", STORE))) return Outcome.fail("Couldn't open the Play Store")
            return if (pressLabel(listOf("Update"), 6000)) Outcome.done("Updating ${app.label}") else Outcome.done("${app.label} in the Play Store", "No update showing - it may be up to date.")
        }
        val opened = phone.start(IntentSpec("com.google.android.finsky.VIEW_MY_DOWNLOADS", pkg = STORE)) || phone.openApp(STORE)
        if (!opened) return Outcome.fail("Couldn't open the Play Store")
        return if (pressLabel(listOf("Update all"), 6000)) Outcome.done("Updating all apps")
        else Outcome.done("Play Store updates", "Tap Update all if it's there, or your apps are up to date.")
    }
    val named = cmd.text("query") ?: cmd.value("app")?.app?.label
    if (cmd.text("op") == "open") {
        // As soon as it is installed, however long that takes: the page's own button turns from Install into Open.
        fun here() = named?.let { directory.findApp(it.lowercase().removeSuffix(" app").trim().split(' ')) }?.takeIf { it.second >= 0.95 }?.first
        here()?.let { return if (phone.openApp(it.pkg)) Outcome.done("Opened ${it.label}") else Outcome.fail("Couldn't open ${it.label}") }
        val open = listOf("Open", "Play")
        waitFor(INSTALLING) { sc -> sc.packageName != STORE || Find.byLabels(sc, open) { !it.editable } != null } ?: return Outcome.fail("It isn't installed yet")
        if (phone.foreground() != STORE || !pressLabel(open, 1500)) return Outcome.fail("It isn't installed yet", "Say \"open ${named ?: "it"}\" when it is.")
        return Outcome.done("Opened ${cap(named ?: "it")}")
    }
    // "Install this", with its page open.
    if (named == null) return if (phone.foreground() == STORE && pressLabel(listOf("Install"), 2500)) Outcome.done("Installing it", "It downloads in the background.")
        else started(Intents.view("market://search?q=&c=apps", STORE), "Play Store")
    val name = named.lowercase().removeSuffix(" app").trim()
    directory.findApp(name.split(' '))?.takeIf { it.second >= 0.95 }?.let { (app, _) ->
        return Outcome.done("${app.label} is already installed", "Say \"open ${app.label}\".")
    }
    val id = storeIds[name]
    if (id != null && phone.start(Intents.view("market://details?id=$id", STORE))) {
        // A free app's button says "Install"; a paid one shows its price, which is never pressed.
        if (pressLabel(listOf("Install"), 6000)) return Outcome.done("Installing ${cap(name)}", "It downloads in the background.")
        return Outcome.done("${cap(name)} in the Play Store", "Tap Install.")
    }
    return started(Intents.view("market://search?q=${Intents.enc(name)}&c=apps", STORE), "Play Store: $name", "Pick the app and tap Install.")
}

private const val STORE = "com.android.vending"

/** How long "… and open it" waits for an app to be installed. */
private const val INSTALLING = 180_000L

// ================================================================== screen

/** Opens [app] (if named and not already in front) so what follows happens inside it. */
private fun Executor.into(app: ai.nexus.core.command.AppInfo?): Outcome? {
    if (app == null || phone.coming == null && phone.foreground() == app.pkg) return null
    if (!phone.openApp(app.pkg)) return Outcome.fail("Couldn't open ${app.label}")
    return needScreen()
}

/** "Tap Login", and with an app named, "open Reels on Instagram" / "check WhatsApp status": opens the app, then taps. */
internal fun Executor.tapIn(cmd: Command): Outcome {
    val app = cmd.value("app")?.app
    into(app)?.let { return it }
    val label = cmd.text("label").orEmpty().replace(Regex("^(a|an|the|my)\\s+", RegexOption.IGNORE_CASE), "")
    return tap(label, soft = cmd.flag("soft") && app == null)
}

/** "Search for shoes", and "search in Settings for battery": opens the app first when one is named. */
internal fun Executor.searchIn(cmd: Command): Outcome {
    val app = cmd.value("app")?.app
    val q = cmd.text("query") ?: ""
    if (app == null) return search(q)
    if (q.isBlank()) return Outcome.fail("Search ${app.label} for what?")
    Intents.searchIn(app.pkg, q)?.let { if (phone.start(it)) return Outcome.done("Searching $q", app.label) }
    into(app)?.let { return it }
    return if (inAppSearch(q)) Outcome.done("Searching $q", app.label) else Outcome.done("Opened ${app.label}", "Couldn't find its search box.")
}

/** "Refresh", "reload the page": the browser's reload, else a pull-down from the top like a thumb. */
internal fun Executor.refresh(): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val s = phone.screen()!!
    Find.byLabels(s, listOf("Reload", "Refresh", "Reload page", "Refresh page")) { !it.editable }?.let { press(s, it); return Outcome.done("Refreshed") }
    // Pull to refresh: start below the app bar, drag most of the way down.
    val x = s.screenWidth / 2
    phone.swipe(x, s.screenHeight * 28 / 100, x, s.screenHeight * 78 / 100, 450)
    return Outcome.done("Refreshed")
}

/** A screenshot, then the phone's own "Long screenshot" / "Capture more" button so it keeps scrolling. */
internal fun Executor.longScreenshot(): Outcome {
    val shot = screenshot()
    if (!shot.ok) return shot
    if (pressLabel(listOf("Long screenshot", "Scrolling screenshot", "Capture more", "Scroll", "Extended screenshot", "Long screenshots", "Scroll capture", "Expand"), 3500) { !it.editable })
        return Outcome.done("Long screenshot", "It scrolls by itself; tap the screen to stop.")
    return Outcome.done("Screenshot taken", "This phone has no long-screenshot button to press.")
}

/** "Decline and text I'm driving": declines, then texts the caller. */
internal fun Executor.rejectAndText(cmd: Command): Outcome {
    // "Reject the call … and text him …": by the time the text is known the call is gone already.
    val gone = cmd.flag("sms") && phone.callState() != CallState.RINGING && declined?.let { phone.clock() - it.at < 60_000 } == true
    val r = if (gone) Outcome.done("Declined") else reject()
    if (!r.ok || !cmd.flag("sms")) return r
    val text = cmd.text("text")?.takeIf { it.isNotBlank() }?.let { dictation(it) } ?: "Can't talk right now. I'll call you back."
    // Their number reaches the call history a moment after the call ends. Until then the newest one there is somebody else's.
    val logged = until(5000) { phone.lastCallAt().let { it != null && it != declined?.before } }
    val number = (if (logged) phone.lastCallNumber(incoming = true, within = 180_000) else null)
        ?: return Outcome.fail("Declined, but not texted", if (phone.has(Perm.CALL_LOG)) "Couldn't find their number." else "Allow call history for Jarvis in Setup.")
    if (phone.has(Perm.SMS) && phone.sendSms(number, text)) return Outcome.done("Declined and texted", text)
    return if (phone.start(Intents.sms(number, text))) Outcome.done("Declined", "Message ready: tap send.") else Outcome.done("Declined")
}

// ================================================================== rotation

/** "Rotate the screen", "landscape mode", "portrait". Locks the screen that way until "auto rotate on". */
internal fun Executor.rotate(cmd: Command): Outcome {
    val mode = cmd.text("mode") ?: "flip"
    if (phone.orientation(mode)) {
        return Outcome.done(when (mode) { "landscape" -> "Landscape"; "portrait" -> "Portrait"; "auto" -> "Auto-rotate on"; else -> "Rotated" },
            if (mode == "auto") null else "Say \"auto rotate on\" to follow the phone again.")
    }
    if (!phone.has(Perm.WRITE_SETTINGS)) return Outcome.fail("Jarvis can't rotate the screen yet", "Allow \"Modify system settings\" in Jarvis's setup.")
    return Outcome.fail("Couldn't rotate the screen")
}
