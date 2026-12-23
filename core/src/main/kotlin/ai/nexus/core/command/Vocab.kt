package ai.nexus.core.command

import ai.nexus.core.text.Fuzzy

/** What a slot in a phrase holds. Closed kinds take only words from their [Vocab] list. */
enum class Kind(val free: Boolean = false, val closed: Boolean = false, val max: Int = 6, val list: Boolean = false) {
    APP(max = 6), CONTACT(max = 12),
    TEXT(free = true, max = 80), QUERY(free = true, max = 40), SONG(free = true, max = 20), PLACE(free = true, max = 14),
    LABEL(free = true, max = 8), ITEM(free = true, max = 12),
    NUMBER(max = 5), PERCENT(max = 6), TIME(max = 9), DURATION(max = 9), WHEN(max = 14), ORDINAL(max = 3), URL(max = 1),
    MATH(max = 18), MONEY(max = 4),
    SETTING(closed = true, max = 12, list = true), PAGE(closed = true, max = 4), SITE(closed = true, max = 3),
    MSGAPP(closed = true, max = 3), MUSICAPP(closed = true, max = 3), DIR(closed = true, max = 2), STREAM(closed = true, max = 3),
    LANG(closed = true, max = 2), ONOFF(closed = true, max = 2), RINGER(closed = true, max = 2), TRAVEL(closed = true, max = 3),
    BUTTON(closed = true, max = 4), AI(closed = true, max = 2);

    companion object {
        private val byName = mapOf(
            "app" to APP, "contact" to CONTACT, "text" to TEXT, "query" to QUERY, "song" to SONG, "place" to PLACE,
            "label" to LABEL, "item" to ITEM, "n" to NUMBER, "pct" to PERCENT, "time" to TIME, "dur" to DURATION,
            "when" to WHEN, "ord" to ORDINAL, "url" to URL, "math" to MATH, "money" to MONEY, "setting" to SETTING,
            "page" to PAGE, "site" to SITE, "msgapp" to MSGAPP, "musicapp" to MUSICAPP, "dir" to DIR, "stream" to STREAM,
            "lang" to LANG, "onoff" to ONOFF, "ringer" to RINGER, "travel" to TRAVEL, "btn" to BUTTON, "ai" to AI,
        )
        fun of(name: String): Kind = byName[name] ?: error("unknown slot kind {$name}")
        val names: Set<String> get() = byName.keys
    }
}

/** The closed word lists: canonical key → ways to say it (already normalised by [ai.nexus.core.text.Words]). */
object Vocab {
    val setting: Map<String, List<String>> = linkedMapOf(
        "wifi" to listOf("wifi", "wlan", "wireless", "wifi connection", "wifi network"),
        "bluetooth" to listOf("bluetooth", "bt"),
        "data" to listOf("mobiledata", "data", "internet", "net", "mobile internet", "cellular", "4g", "5g", "data pack"),
        "airplane" to listOf("airplane mode", "airplane", "aeroplane"),
        "hotspot" to listOf("hotspot", "mobile hotspot", "wifi hotspot", "personal hotspot", "portable hotspot", "tethering"),
        "location" to listOf("location", "gps", "location services", "location access"),
        "nfc" to listOf("nfc"),
        "torch" to listOf("torch", "flashlight", "flash", "light", "torchlight", "lights", "lamp", "phone light"),
        "dnd" to listOf("dnd", "focus mode", "do not disturb mode", "do not disturb"),
        "rotate" to listOf("autorotate", "rotation", "rotate", "autorotation", "autorotate screen"),
        "dark" to listOf("dark mode", "night mode", "dark"),
        "saver" to listOf("batterysaver", "power saving mode", "batterysaver mode", "low power mode", "power saving", "ultra power saving"),
        "eye" to listOf("eye comfort", "eye protection", "eye care", "night light", "blue light filter", "reading mode", "night shift", "eye comfort mode"),
        "autobright" to listOf("auto brightness", "adaptive brightness", "automatic brightness"),
        "aod" to listOf("always on display", "aod"),
        "sync" to listOf("auto sync", "sync"),
        "datasaver" to listOf("data saver"),
        "haptics" to listOf("haptics", "haptic feedback", "touch vibration", "keyboard vibration"),
    )

    val page: Map<String, List<String>> = linkedMapOf(
        "wifi" to listOf("wifi", "wlan", "internet", "network"),
        "bluetooth" to listOf("bluetooth", "connected devices", "connection"),
        "data" to listOf("mobiledata", "mobile network", "sim", "sim card", "network and internet", "cellular", "data"),
        "hotspot" to listOf("hotspot", "tethering"),
        "display" to listOf("display", "screen", "display and brightness", "brightness", "font", "fonts", "font size", "text size", "display size", "refresh rate", "screen refresh rate", "screen resolution"),
        "sound" to listOf("sound", "sounds", "volume", "ringtone", "sound and vibration", "audio"),
        "notifications" to listOf("notification", "notifications", "notification and status bar"),
        "apps" to listOf("apps", "app", "applications", "installed apps", "app management"),
        "battery" to listOf("battery", "power", "battery usage"),
        "storage" to listOf("storage", "memory", "phone storage"),
        "security" to listOf("security", "lockscreen", "screen lock", "fingerprint", "face unlock", "biometrics", "password and security"),
        "privacy" to listOf("privacy", "permissions", "permission manager", "app permissions"),
        "location" to listOf("location", "gps"),
        "accessibility" to listOf("accessibility"),
        "developer" to listOf("developer", "developer options", "developer mode"),
        "about" to listOf("about", "about phone", "about device", "phone info", "software", "system info"),
        "date" to listOf("date", "time", "date and time"),
        "language" to listOf("language", "languages", "language and input", "input"),
        "keyboard" to listOf("keyboard", "keyboards"),
        "accounts" to listOf("accounts", "account", "users and accounts"),
        "google" to listOf("google"),
        "nfc" to listOf("nfc"),
        "datausage" to listOf("data usage", "data use"),
        "wallpaper" to listOf("wallpaper", "wallpapers", "themes", "theme"),
        "homescreen" to listOf("homescreen", "launcher"),
        "defaults" to listOf("default apps", "default"),
        "vpn" to listOf("vpn"),
        "update" to listOf("system update", "software update", "update", "updates", "system updates", "software updates", "phone update", "android update", "os update"),
        "dnd" to listOf("dnd"),
        "cast" to listOf("cast", "screen cast", "screen mirroring", "mirroring"),
        "system" to listOf("system", "general", "system settings"),
        "airplane" to listOf("airplane mode", "airplane"),
        "vibration" to listOf("vibration", "haptics"),
    )

    val site: Map<String, List<String>> = linkedMapOf(
        "youtube" to listOf("youtube", "yt"), "ytmusic" to listOf("ytmusic"), "amazon" to listOf("amazon", "amazon india"),
        "flipkart" to listOf("flipkart"), "myntra" to listOf("myntra"), "meesho" to listOf("meesho"), "ajio" to listOf("ajio"),
        "spotify" to listOf("spotify"), "playstore" to listOf("playstore", "play"), "maps" to listOf("maps", "google maps", "map"),
        "wikipedia" to listOf("wikipedia", "wiki"), "instagram" to listOf("instagram", "insta"),
        "twitter" to listOf("twitter", "x"), "reddit" to listOf("reddit"), "linkedin" to listOf("linkedin"),
        "pinterest" to listOf("pinterest"), "zomato" to listOf("zomato"), "swiggy" to listOf("swiggy"), "blinkit" to listOf("blinkit"),
        "zepto" to listOf("zepto"), "bigbasket" to listOf("bigbasket", "big basket"), "quora" to listOf("quora"),
        "imdb" to listOf("imdb"), "netflix" to listOf("netflix"), "hotstar" to listOf("hotstar", "disney hotstar"),
        "prime" to listOf("prime video", "amazon prime", "prime"), "github" to listOf("github"),
        "google" to listOf("google", "chrome", "the web", "web", "internet", "the internet", "browser"),
        "images" to listOf("google images", "images"), "news" to listOf("google news", "news"),
        "jiosaavn" to listOf("jiosaavn", "saavn"), "gaana" to listOf("gaana"), "facebook" to listOf("facebook", "fb"),
        "whatsapp" to listOf("whatsapp"), "telegram" to listOf("telegram"), "snapchat" to listOf("snapchat"),
    )

    val msgapp: Map<String, List<String>> = linkedMapOf(
        "whatsapp" to listOf("whatsapp", "wa"), "w4b" to listOf("whatsappbusiness"), "sms" to listOf("sms", "text", "messages", "message", "text message", "normal message"),
        "telegram" to listOf("telegram"), "instagram" to listOf("instagram", "insta", "instagram dm", "dm"),
        "messenger" to listOf("messenger", "facebook", "facebook messenger"), "signal" to listOf("signal"),
        "snapchat" to listOf("snapchat", "snap"), "email" to listOf("email", "gmail", "mail"),
    )

    val musicapp: Map<String, List<String>> = linkedMapOf(
        "spotify" to listOf("spotify"), "ytmusic" to listOf("ytmusic", "yt music"), "youtube" to listOf("youtube", "yt"),
        "jiosaavn" to listOf("jiosaavn", "saavn"), "gaana" to listOf("gaana"), "wynk" to listOf("wynk", "wynk music"),
        "apple" to listOf("apple music"), "amazon" to listOf("amazon music"), "soundcloud" to listOf("soundcloud"),
    )

    val dir: Map<String, List<String>> = linkedMapOf(
        "down" to listOf("down", "downward", "downwards", "neeche", "niche"), "up" to listOf("up", "upward", "upwards", "upar"),
        "left" to listOf("left"), "right" to listOf("right"),
    )

    val stream: Map<String, List<String>> = linkedMapOf(
        "music" to listOf("media", "music", "song", "video", "songs", "audio"),
        "ring" to listOf("ring", "ringer", "ringtone", "ringing", "call ring", "phone"),
        "alarm" to listOf("alarm", "alarms"), "call" to listOf("call", "voice call", "in call", "calling"),
        "notification" to listOf("notification", "notifications"), "system" to listOf("system"),
    )

    val lang: Map<String, List<String>> = linkedMapOf(
        "hi" to listOf("hindi"), "en" to listOf("english"), "mr" to listOf("marathi"), "ta" to listOf("tamil"), "te" to listOf("telugu"),
        "kn" to listOf("kannada"), "ml" to listOf("malayalam"), "bn" to listOf("bengali", "bangla"), "gu" to listOf("gujarati"),
        "pa" to listOf("punjabi"), "ur" to listOf("urdu"), "es" to listOf("spanish"), "fr" to listOf("french"), "de" to listOf("german"),
        "ja" to listOf("japanese"), "zh-CN" to listOf("chinese", "mandarin"), "ko" to listOf("korean"), "ar" to listOf("arabic"),
        "ru" to listOf("russian"), "it" to listOf("italian"), "pt" to listOf("portuguese"), "ne" to listOf("nepali"),
        "sa" to listOf("sanskrit"), "or" to listOf("odia", "oriya"),
    )

    val onoff: Map<String, List<String>> = linkedMapOf(
        "on" to listOf("on", "chalu", "start", "enable", "activate", "open", "jalao", "jala do", "jala", "chalao", "chala do"),
        "off" to listOf("off", "of", "band", "bandh", "stop", "disable", "deactivate", "close", "bujhao", "bujha do", "bujha"),
    )

    val ringer: Map<String, List<String>> = linkedMapOf(
        "silent" to listOf("silent", "mute", "quiet", "silence", "muted"),
        "vibrate" to listOf("vibrate", "vibration", "vibrating"),
        "normal" to listOf("normal", "ring", "sound", "general", "loud", "ringing", "ringer"),
    )

    val travel: Map<String, List<String>> = linkedMapOf(
        "d" to listOf("car", "driving", "drive", "road"), "w" to listOf("walk", "walking", "foot"),
        "l" to listOf("bike", "motorbike", "two wheeler", "scooter", "scooty", "motorcycle"),
        "r" to listOf("bus", "train", "metro", "transit", "public transport"), "b" to listOf("cycle", "bicycle", "cycling"),
    )

    val button: Map<String, List<String>> = linkedMapOf(
        "like" to listOf("like", "heart", "love"), "dislike" to listOf("dislike", "unlike"),
        "subscribe" to listOf("subscribe"), "unsubscribe" to listOf("unsubscribe"), "follow" to listOf("follow"),
        "unfollow" to listOf("unfollow"), "save" to listOf("save", "bookmark"), "download" to listOf("download"),
        "skipad" to listOf("skip ad", "skip ads", "skip the ad", "skip advert", "skip advertisement", "skip this ad"),
        "fullscreen" to listOf("full screen", "fullscreen"), "captions" to listOf("captions", "subtitles", "cc", "closed captions"),
        "repost" to listOf("repost", "retweet"),
        "flipcam" to listOf("switch camera", "flip camera", "flip the camera", "switch the camera", "change camera", "rotate camera"),
        "delete" to listOf("delete", "trash"), "edit" to listOf("edit", "crop"),
        "wallpaper" to listOf("set as wallpaper", "set wallpaper", "make wallpaper", "make it wallpaper", "make it my wallpaper", "use as wallpaper"),
    )

    val ai: Map<String, List<String>> = linkedMapOf(
        "chatgpt" to listOf("chatgpt", "chat gpt", "gpt", "openai"), "gemini" to listOf("gemini", "bard"),
        "claude" to listOf("claude"), "perplexity" to listOf("perplexity"), "copilot" to listOf("copilot"), "meta" to listOf("meta ai"),
    )

    fun of(kind: Kind): Map<String, List<String>> = when (kind) {
        Kind.SETTING -> setting; Kind.PAGE -> page; Kind.SITE -> site; Kind.MSGAPP -> msgapp; Kind.MUSICAPP -> musicapp
        Kind.DIR -> dir; Kind.STREAM -> stream; Kind.LANG -> lang; Kind.ONOFF -> onoff; Kind.RINGER -> ringer
        Kind.TRAVEL -> travel; Kind.BUTTON -> button; Kind.AI -> ai
        else -> emptyMap()
    }

    private val compiled: Map<Kind, List<Pair<List<String>, String>>> by lazy {
        Kind.entries.filter { it.closed }.associateWith { k ->
            of(k).flatMap { (key, ways) -> ways.map { it.split(' ') to key } }.sortedByDescending { it.first.size }
        }
    }

    /** The canonical key for exactly these words, or null. Allows one small slip in long words ("bluetoth"). */
    fun lookup(kind: Kind, words: List<String>): String? {
        val list = compiled[kind] ?: return null
        for ((ws, key) in list) if (ws == words) return key
        if (words.size == 1 && words[0].length >= 5) {
            var best: String? = null
            var bestScore = 0.0
            for ((ws, key) in list) {
                if (ws.size != 1 || ws[0].length < 5) continue
                // A plural is a different word here ("Downloads" is a place, "download" a button); the lists spell out plurals they accept.
                if (words[0] == ws[0] + "s" || words[0] == ws[0] + "es") continue
                val s = Fuzzy.word(words[0], ws[0])
                if (s > bestScore) { bestScore = s; best = key }
            }
            if (bestScore >= 0.88) return best
        }
        return null
    }

    /** "wifi and bluetooth", "wifi bluetooth and data" → keys in order, for kinds that take lists. */
    fun lookupList(kind: Kind, words: List<String>): List<String>? {
        lookup(kind, words)?.let { return listOf(it) }
        if (!kind.list) return null
        val keys = ArrayList<String>()
        var i = 0
        while (i < words.size) {
            if (words[i] == "and" || words[i] == "aur" || words[i] == "plus") { if (keys.isEmpty()) return null; i++; continue }
            var found = false
            for (len in minOf(4, words.size - i) downTo 1) {
                val k = lookup(kind, words.subList(i, i + len)) ?: continue
                keys += k; i += len; found = true; break
            }
            if (!found) return null
        }
        return keys.distinct().takeIf { it.size >= 2 }
    }

    /** Every way of saying anything in a closed list. */
    fun waysOf(kind: Kind): List<String> = of(kind).values.flatten()
}
