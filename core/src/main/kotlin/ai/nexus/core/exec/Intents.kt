package ai.nexus.core.exec

import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.ZoneId

/** Android intent names and the intents Jarvis sends, kept free of Android classes. */
object Intents {
    const val VIEW = "android.intent.action.VIEW"
    const val SEND = "android.intent.action.SEND"
    const val SENDTO = "android.intent.action.SENDTO"
    const val DIAL = "android.intent.action.DIAL"
    const val INSERT = "android.intent.action.INSERT"
    const val DELETE = "android.intent.action.DELETE"
    const val WEB_SEARCH = "android.intent.action.WEB_SEARCH"
    const val EXTRA_TEXT = "android.intent.extra.TEXT"
    const val EXTRA_STREAM = "android.intent.extra.STREAM"
    const val EXTRA_SUBJECT = "android.intent.extra.SUBJECT"
    const val EXTRA_TITLE = "android.intent.extra.TITLE"
    const val QUERY = "query"

    const val SET_ALARM = "android.intent.action.SET_ALARM"
    const val SET_TIMER = "android.intent.action.SET_TIMER"
    const val SHOW_ALARMS = "android.intent.action.SHOW_ALARMS"
    const val SHOW_TIMERS = "android.intent.action.SHOW_TIMERS"
    const val DISMISS_ALARM = "android.intent.action.DISMISS_ALARM"
    const val SNOOZE_ALARM = "android.intent.action.SNOOZE_ALARM"
    const val DISMISS_TIMER = "android.intent.action.DISMISS_TIMER"
    const val EXTRA_HOUR = "android.intent.extra.alarm.HOUR"
    const val EXTRA_MINUTES = "android.intent.extra.alarm.MINUTES"
    const val EXTRA_MESSAGE = "android.intent.extra.alarm.MESSAGE"
    const val EXTRA_SKIP_UI = "android.intent.extra.alarm.SKIP_UI"
    const val EXTRA_LENGTH = "android.intent.extra.alarm.LENGTH"
    const val EXTRA_DAYS = "android.intent.extra.alarm.DAYS"
    const val EXTRA_SEARCH_MODE = "android.intent.extra.alarm.SEARCH_MODE"
    const val EXTRA_SNOOZE_DURATION = "android.intent.extra.alarm.SNOOZE_DURATION"

    const val PLAY_FROM_SEARCH = "android.media.action.MEDIA_PLAY_FROM_SEARCH"
    const val STILL_IMAGE_CAMERA = "android.media.action.STILL_IMAGE_CAMERA"
    const val VIDEO_CAMERA = "android.media.action.VIDEO_CAMERA"
    const val CREATE_NOTE = "com.google.android.gms.actions.CREATE_NOTE"
    const val VIEW_DOWNLOADS = "android.intent.action.VIEW_DOWNLOADS"

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    fun encPlus(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun view(url: String, pkg: String? = null) = IntentSpec(VIEW, data = url, pkg = pkg)
    fun settings(action: String) = IntentSpec("android.settings.$action")
    fun appDetails(pkg: String) = IntentSpec("android.settings.APPLICATION_DETAILS_SETTINGS", data = "package:$pkg")
    fun uninstall(pkg: String) = IntentSpec(DELETE, data = "package:$pkg")
    fun dial(number: String? = null) = IntentSpec(DIAL, data = number?.let { "tel:$it" })
    fun callLog() = IntentSpec(VIEW, type = "vnd.android.cursor.dir/calls")
    fun sms(number: String, body: String? = null) = IntentSpec(SENDTO, data = "smsto:$number", extras = body?.let { mapOf("sms_body" to it) } ?: emptyMap())

    fun googleSearch(q: String) = IntentSpec(WEB_SEARCH, extras = mapOf(QUERY to q))
    fun googleUrl(q: String) = view("https://www.google.com/search?q=${encPlus(q)}")

    /** [days] it repeats on, 1 for Monday to 7 for Sunday; none for once. */
    fun alarm(hour: Int, minute: Int, label: String?, days: List<Int> = emptyList()) = IntentSpec(
        SET_ALARM,
        extras = buildMap {
            put(EXTRA_HOUR, hour); put(EXTRA_MINUTES, minute); put(EXTRA_SKIP_UI, true)
            // Android's calendar starts the week with 1 for Sunday.
            if (days.isNotEmpty()) put(EXTRA_DAYS, days.map { it % 7 + 1 })
            if (!label.isNullOrBlank()) put(EXTRA_MESSAGE, label)
        },
    )

    fun timer(seconds: Long, label: String?) = IntentSpec(
        SET_TIMER,
        extras = buildMap {
            put(EXTRA_LENGTH, seconds.toInt()); put(EXTRA_SKIP_UI, true)
            if (!label.isNullOrBlank()) put(EXTRA_MESSAGE, label)
        },
    )

    fun dismissAlarm(mode: String? = null, hour: Int? = null, minute: Int? = null) = IntentSpec(
        DISMISS_ALARM,
        extras = buildMap {
            mode?.let { put(EXTRA_SEARCH_MODE, it) }
            hour?.let { put(EXTRA_HOUR, it) }
            minute?.let { put(EXTRA_MINUTES, it) }
            put(EXTRA_SKIP_UI, true)
        },
    )

    fun playFromSearch(pkg: String?, query: String) = IntentSpec(
        PLAY_FROM_SEARCH, pkg = pkg,
        extras = mapOf(QUERY to query, "android.intent.extra.focus" to "vnd.android.cursor.item/*"),
    )

    fun millis(t: LocalDateTime): Long = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun calendarAt(t: LocalDateTime) = view("content://com.android.calendar/time/${millis(t)}")

    fun insertEvent(title: String, start: LocalDateTime, allDay: Boolean) = IntentSpec(
        INSERT, data = "content://com.android.calendar/events",
        extras = mapOf("title" to title, "beginTime" to millis(start), "endTime" to millis(if (allDay) start.plusDays(1) else start.plusHours(1)), "allDay" to allDay),
    )

    fun camera(front: Boolean, video: Boolean = false) = IntentSpec(
        if (video) VIDEO_CAMERA else STILL_IMAGE_CAMERA,
        extras = if (front) mapOf(
            "android.intent.extras.CAMERA_FACING" to 1, "android.intent.extras.LENS_FACING_FRONT" to 1,
            "android.intent.extra.USE_FRONT_CAMERA" to true, "camerafacing" to "front", "default_camera" to "1",
        ) else emptyMap(),
    )

    /** Google Maps turn-by-turn. [mode]: d drive, w walk, l two-wheeler, b bicycle, r transit. */
    fun navigate(place: String, mode: String?): IntentSpec =
        if (mode == "r") view("https://www.google.com/maps/dir/?api=1&destination=${encPlus(place)}&travelmode=transit")
        else view("google.navigation:q=${encPlus(place)}" + (mode?.let { "&mode=$it" } ?: ""))

    fun mapSearch(q: String) = view("geo:0,0?q=${encPlus(q)}")

    // ---------------------------------------------------------------- apps by name
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    const val YOUTUBE = "com.google.android.youtube"
    const val YT_MUSIC = "com.google.android.apps.youtube.music"
    const val SPOTIFY = "com.spotify.music"
    const val CHROME = "com.android.chrome"
    const val MAPS = "com.google.android.apps.maps"
    const val GMAIL = "com.google.android.gm"
    const val KEEP = "com.google.android.keep"
    const val GOOGLE = "com.google.android.googlequicksearchbox"
    const val LENS = "com.google.ar.lens"
    const val TELEGRAM = "org.telegram.messenger"
    const val INSTAGRAM = "com.instagram.android"
    const val SETTINGS = "com.android.settings"
    const val JARVIS = "ai.nexus.app"

    val musicApps: Map<String, List<String>> = linkedMapOf(
        "ytmusic" to listOf(YT_MUSIC), "spotify" to listOf(SPOTIFY), "jiosaavn" to listOf("com.jio.media.jiobeats"),
        "gaana" to listOf("com.gaana"), "wynk" to listOf("com.bsbportal.music"), "apple" to listOf("com.apple.android.music"),
        "amazon" to listOf("com.amazon.mp3"), "soundcloud" to listOf("com.soundcloud.android"), "youtube" to listOf(YOUTUBE),
    )

    /** What a song request says when it means your own liked songs; each app has a page for them. */
    const val LIKED = "liked songs"
    val liked: Map<String, String> = mapOf("ytmusic" to "https://music.youtube.com/playlist?list=LM", "spotify" to "spotify:collection:tracks", "youtube" to "https://www.youtube.com/playlist?list=LL")

    /** Music apps in the order "play …" tries them when you haven't picked one (YouTube itself is never the default). */
    val musicPreference: List<String> = listOf(SPOTIFY, YT_MUSIC, "com.jio.media.jiobeats", "com.bsbportal.music", "com.gaana", "com.apple.android.music", "com.amazon.mp3", "com.soundcloud.android")

    val messagingApps: Map<String, List<String>> = linkedMapOf(
        "whatsapp" to listOf(WHATSAPP, WHATSAPP_BUSINESS), "w4b" to listOf(WHATSAPP_BUSINESS), "telegram" to listOf(TELEGRAM, "org.telegram.messenger.web", "org.thunderdog.challegram"),
        "instagram" to listOf(INSTAGRAM), "messenger" to listOf("com.facebook.orca"), "signal" to listOf("org.thoughtcrime.securesms"),
        "snapchat" to listOf("com.snapchat.android"),
    )

    val aiApps: Map<String, Pair<String, String>> = mapOf(
        "chatgpt" to ("com.openai.chatgpt" to "https://chatgpt.com/?q="), "gemini" to ("com.google.android.apps.bard" to "https://gemini.google.com/app?q="),
        "claude" to ("com.anthropic.claude" to "https://claude.ai/new?q="), "perplexity" to ("ai.perplexity.app.android" to "https://www.perplexity.ai/search?q="),
        "copilot" to ("com.microsoft.copilot" to "https://copilot.microsoft.com/?q="), "meta" to ("com.facebook.stella" to "https://www.meta.ai/?q="),
    )

    /** Search pages that open straight in the site's app when it is installed. */
    fun siteSearch(site: String, q: String): IntentSpec? {
        val e = enc(q); val p = encPlus(q)
        return when (site) {
            "youtube" -> view("https://www.youtube.com/results?search_query=$p", YOUTUBE)
            "ytmusic" -> view("https://music.youtube.com/search?q=$p", YT_MUSIC)
            "spotify" -> view("spotify:search:$e", SPOTIFY)
            "amazon" -> view("https://www.amazon.in/s?k=$p")
            "flipkart" -> view("https://www.flipkart.com/search?q=$p")
            "myntra" -> view("https://www.myntra.com/${enc(q.trim().replace(' ', '-'))}")
            "meesho" -> view("https://www.meesho.com/search?q=$p")
            "ajio" -> view("https://www.ajio.com/search/?text=$p")
            "playstore" -> view("market://search?q=$p&c=apps")
            "maps" -> mapSearch(q)
            "wikipedia" -> view("https://en.wikipedia.org/w/index.php?search=$p")
            "twitter" -> view("https://x.com/search?q=$p")
            "reddit" -> view("https://www.reddit.com/search/?q=$p")
            "linkedin" -> view("https://www.linkedin.com/search/results/all/?keywords=$p")
            "pinterest" -> view("https://in.pinterest.com/search/pins/?q=$p")
            "zomato" -> view("https://www.zomato.com/search?q=$p")
            "swiggy" -> view("https://www.swiggy.com/search?query=$p")
            "blinkit" -> view("https://blinkit.com/s/?q=$p")
            "zepto" -> view("https://www.zeptonow.com/search?query=$p")
            "bigbasket" -> view("https://www.bigbasket.com/ps/?q=$p")
            "quora" -> view("https://www.quora.com/search?q=$p")
            "imdb" -> view("https://www.imdb.com/find/?q=$p")
            "github" -> view("https://github.com/search?q=$p")
            "google" -> googleUrl(q)
            "images" -> view("https://www.google.com/search?tbm=isch&q=$p")
            "news" -> view("https://news.google.com/search?q=$p")
            "jiosaavn" -> view("https://www.jiosaavn.com/search/$e")
            "gaana" -> view("https://gaana.com/search/$e")
            "facebook" -> view("https://www.facebook.com/search/top?q=$p")
            "instagram" -> view("https://www.instagram.com/explore/search/keyword/?q=$p")
            else -> null
        }
    }

    /** The package a search site lives in, for searching inside the app when no link works. */
    val sitePackages: Map<String, String> = mapOf(
        "youtube" to YOUTUBE, "ytmusic" to YT_MUSIC, "spotify" to SPOTIFY, "amazon" to "in.amazon.mShop.android.shopping",
        "flipkart" to "com.flipkart.android", "myntra" to "com.myntra.android", "instagram" to INSTAGRAM, "whatsapp" to WHATSAPP,
        "telegram" to TELEGRAM, "snapchat" to "com.snapchat.android", "netflix" to "com.netflix.mediaclient", "hotstar" to "in.startv.hotstar",
        "prime" to "com.amazon.avod.thirdpartyclient", "zomato" to "com.application.zomato", "swiggy" to "in.swiggy.android",
        "playstore" to "com.android.vending", "maps" to MAPS, "twitter" to "com.twitter.android", "reddit" to "com.reddit.frontpage",
        "linkedin" to "com.linkedin.android", "pinterest" to "com.pinterest", "jiosaavn" to "com.jio.media.jiobeats", "gaana" to "com.gaana",
        "facebook" to "com.facebook.katana", "blinkit" to "com.grofers.customerapp", "zepto" to "com.zeptoconsumerapp",
        "meesho" to "com.meesho.supply", "ajio" to "com.ril.ajio", "bigbasket" to "com.bigbasket.mobileapp",
    )

    /** Search links for the app in front, so "search for X" searches where you are. */
    fun searchIn(pkg: String, q: String): IntentSpec? {
        val site = sitePackages.entries.firstOrNull { it.value == pkg }?.key
        return when {
            pkg == CHROME || pkg == GOOGLE -> IntentSpec(VIEW, data = "https://www.google.com/search?q=${encPlus(q)}", pkg = pkg)
            site in setOf("whatsapp", "telegram", "snapchat", "netflix", "hotstar", "prime", "instagram") -> null
            site != null -> siteSearch(site, q)?.let { if (it.pkg == null) it.copy(pkg = pkg) else it }
            else -> null
        }
    }

    /** Settings screens Jarvis can open, best first. */
    val settingsPages: Map<String, List<IntentSpec>> = mapOf(
        "wifi" to listOf(settings("WIFI_SETTINGS")),
        "bluetooth" to listOf(settings("BLUETOOTH_SETTINGS")),
        "data" to listOf(settings("DATA_ROAMING_SETTINGS"), settings("NETWORK_OPERATOR_SETTINGS"), settings("WIRELESS_SETTINGS")),
        "hotspot" to listOf(IntentSpec(component = "com.android.settings/.TetherSettings"), IntentSpec(component = "com.android.settings/.Settings\$TetherSettingsActivity"), settings("WIRELESS_SETTINGS")),
        "display" to listOf(settings("DISPLAY_SETTINGS")),
        "sound" to listOf(settings("SOUND_SETTINGS")),
        "notifications" to listOf(settings("ALL_APPS_NOTIFICATION_SETTINGS"), settings("NOTIFICATION_SETTINGS"), settings("APPLICATION_SETTINGS")),
        "apps" to listOf(settings("MANAGE_APPLICATIONS_SETTINGS"), settings("APPLICATION_SETTINGS")),
        "battery" to listOf(IntentSpec("android.intent.action.POWER_USAGE_SUMMARY"), settings("BATTERY_SAVER_SETTINGS")),
        "storage" to listOf(settings("INTERNAL_STORAGE_SETTINGS")),
        "security" to listOf(settings("SECURITY_SETTINGS")),
        "privacy" to listOf(settings("PRIVACY_SETTINGS"), settings("SECURITY_SETTINGS")),
        "location" to listOf(settings("LOCATION_SOURCE_SETTINGS")),
        "accessibility" to listOf(settings("ACCESSIBILITY_SETTINGS")),
        "developer" to listOf(settings("APPLICATION_DEVELOPMENT_SETTINGS")),
        "about" to listOf(settings("DEVICE_INFO_SETTINGS")),
        "date" to listOf(settings("DATE_SETTINGS")),
        "language" to listOf(settings("LOCALE_SETTINGS")),
        "keyboard" to listOf(settings("INPUT_METHOD_SETTINGS")),
        "accounts" to listOf(settings("SYNC_SETTINGS")),
        "google" to listOf(IntentSpec("com.google.android.gms.settings.GOOGLE_SETTINGS"), settings("SYNC_SETTINGS")),
        "nfc" to listOf(settings("NFC_SETTINGS")),
        "datausage" to listOf(settings("DATA_USAGE_SETTINGS")),
        "wallpaper" to listOf(IntentSpec("android.intent.action.SET_WALLPAPER"), settings("DISPLAY_SETTINGS")),
        "homescreen" to listOf(settings("HOME_SETTINGS")),
        "defaults" to listOf(settings("MANAGE_DEFAULT_APPS_SETTINGS")),
        "vpn" to listOf(settings("VPN_SETTINGS")),
        "update" to listOf(settings("SYSTEM_UPDATE_SETTINGS"), settings("DEVICE_INFO_SETTINGS")),
        "dnd" to listOf(settings("ZEN_MODE_SETTINGS"), settings("SOUND_SETTINGS")),
        "cast" to listOf(settings("CAST_SETTINGS")),
        "system" to listOf(settings("SETTINGS")),
        "airplane" to listOf(settings("AIRPLANE_MODE_SETTINGS")),
        "vibration" to listOf(settings("SOUND_SETTINGS")),
    )

    /** Indian numbers in the form WhatsApp links want: country code, no plus. */
    fun waNumber(raw: String): String? {
        val d = raw.filter { it.isDigit() }
        return when {
            raw.trim().startsWith("+") && d.length >= 10 -> d
            d.length == 10 -> "91$d"
            d.length == 11 && d.startsWith("0") -> "91" + d.drop(1)
            d.length == 12 && d.startsWith("91") -> d
            d.length > 10 -> d
            else -> null
        }
    }
}
