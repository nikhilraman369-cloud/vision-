package ai.nexus.core.command

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Short human lines for commands: shown live while you speak ("Message Rahul · “on my way”"), while Jarvis works,
 * and as follow-up suggestions after a result. It only describes; the executor still does exactly what was understood.
 */
object Describe {
    /** What these commands will do, or null when there is nothing to do. */
    fun plan(commands: List<Command>, now: LocalDateTime = LocalDateTime.now()): String? =
        commands.filter { it.act != Act.NOTHING }.takeIf { it.isNotEmpty() }?.joinToString("  →  ") { line(it, now) }

    fun line(c: Command, now: LocalDateTime = LocalDateTime.now()): String {
        val text = quote(c.text("text"))
        val person = who(c)
        if (c.act in AS_SAID && c.heard.isNotBlank()) return sentence(c.heard)
        return when (c.act) {
            Act.OPEN_APP -> "Open ${app(c) ?: "the app"}"
            Act.CLOSE_APP -> "Close ${app(c) ?: "the app"}"
            Act.MESSAGE -> join("Message ${person ?: "someone"}" + (msgApp(c)?.let { " on $it" } ?: ""), text)
            Act.REPLY_TO -> join("Reply to ${person ?: "them"}", text)
            Act.REPLY -> join("Reply", text)
            Act.SEND_PHOTO -> "Send your last ${if ((c.key("media") ?: "") == "screenshot") "screenshot" else "photo"} to ${person ?: "someone"}"
            Act.SEND_LOCATION -> "Send your location to ${person ?: "someone"}"
            Act.OPEN_CHAT -> if (person != null) "Open $person's chat" else "Open the chat"
            Act.EMAIL -> join(if (person != null) "Email $person" else "Write an email", text)
            Act.CALL -> "Call ${person ?: "someone"}"
            Act.CALL_SPEAKER -> "Call ${person ?: "someone"} on speaker"
            Act.WA_CALL -> "WhatsApp call ${person ?: "someone"}"
            Act.VIDEO_CALL -> "Video call ${person ?: "someone"}"
            Act.PLAY -> "Play " + (quote(c.text("song")) ?: "music") + (musicApp(c)?.let { " on $it" } ?: "")
            Act.TOGGLE -> setting(c)?.let { s ->
                when (c.key("onoff") ?: c.text("onoff")) { "on" -> "Turn on $s"; "off" -> "Turn off $s"; else -> "Switch $s" }
            } ?: title(c)
            Act.ALARM -> join(if (c.flag("wake")) "Wake you up" else "Alarm", whenText(c, now) ?: c.value("dur")?.seconds?.let { "in " + dur(it) }, often(c), text)
            Act.TIMER -> join("Timer", c.all("dur").mapNotNull { it.seconds }.takeIf { it.isNotEmpty() }?.let { listed(it.map(::dur)) }, text)
            Act.REMINDER -> join("Remind you", text, whenText(c, now), often(c))
            Act.LATER -> join(c.text("do")?.let(Packed::read)?.let(::later) ?: "Later", if (c.text("after") == "song") "after this song" else whenText(c, now), often(c))
            Act.EVENT -> join("Add to calendar", text, whenText(c, now))
            Act.NOTE -> join(if (c.flag("list")) "Add to your list" else "Note", text ?: quote(c.text("item")))
            Act.VOLUME -> level("Volume", c, percent = false)
            Act.BRIGHTNESS -> level("Brightness", c, percent = true)
            Act.NAVIGATE -> "Directions to " + (c.text("place")?.trim() ?: "there")
            Act.MAP_SEARCH, Act.NEARBY, Act.CAB -> join(title(c), (c.text("place") ?: c.text("query"))?.trim())
            Act.CALC -> c.slots.values.firstNotNullOfOrNull { it.calc }?.shown ?: title(c)
            Act.REFUSE -> "Never: money, banking and passwords"
            Act.GOOGLE -> "Search " + (quote(c.text("query")) ?: "the web")
            Act.SEARCH, Act.SITE_SEARCH -> join("Search " + (quote(c.text("query")) ?: ""), c.text("site")?.let { "on ${nice(it)}" } ?: app(c)?.let { "in $it" })
            Act.TAP, Act.LONG_PRESS, Act.DOUBLE_TAP -> join(title(c), quote(c.text("label") ?: c.text("text")))
            Act.TYPE -> join("Type", text)
            Act.SCROLL, Act.SWIPE -> join(title(c), c.key("dir") ?: c.text("dir"))
            else -> join(title(c), main(c))
        }
    }

    /** A step that was put off, in words that say it without its sentence. */
    fun later(c: Command): String = when (c.act) {
        Act.PAUSE, Act.STOP -> SLEEP
        Act.RESUME -> "Play music"
        Act.LOCK -> "Lock the phone"
        Act.RINGER -> when (c.text("ringer")) { "silent" -> "Silent mode"; "vibrate" -> "Vibrate only"; else -> "Sound back on" }
        else -> line(c.copy(heard = ""))
    }

    /** What a sleep timer does. */
    const val SLEEP = "Stop the music"

    /** A few natural next steps after [c] ran, each a phrase Jarvis understands. */
    fun followUps(c: Command): List<String> {
        val person = who(c)
        return when (c.act) {
            Act.PLAY, Act.RESUME, Act.NEXT_TRACK, Act.PREV_TRACK -> listOf("next song", "pause")
            Act.PAUSE -> listOf("resume")
            Act.MESSAGE, Act.REPLY_TO, Act.SEND_PHOTO, Act.SEND_LOCATION -> listOfNotNull(person?.let { "call $it" })
            Act.CALL, Act.WA_CALL -> listOf("speaker on", "hang up")
            Act.ALARM -> listOf("show my alarms")
            Act.TIMER -> listOf("cancel the timer")
            Act.VOLUME -> listOf("volume up", "volume down")
            Act.BRIGHTNESS -> listOf("brightness up", "brightness down")
            Act.SCREENSHOT -> listOf("show my last screenshot")
            Act.PHOTO, Act.SELFIE -> listOf("show my last photo")
            else -> emptyList()
        }
    }

    // ---------------------------------------------------------------- pieces

    private fun title(c: Command): String = TITLES[c.act] ?: nice(c.act.name.lowercase().replace('_', ' '))

    private fun main(c: Command): String? = who(c) ?: app(c) ?: quote(c.text("song") ?: c.text("query") ?: c.text("text") ?: c.text("label"))
        ?: c.text("place")?.trim()

    /** The user's own words, as a sentence: best for commands whose title lists alternatives ("Speaker on / off"). */
    private fun sentence(s: String): String = s.trim().trimEnd('.', '?', '!').replaceFirstChar { it.uppercaseChar() }

    private val AS_SAID = setOf(
        Act.STOPWATCH, Act.ZOOM, Act.SPEAKER, Act.MIC, Act.NEXT_ITEM, Act.PREV_ITEM, Act.RINGER, Act.SETTINGS_PAGE, Act.STATUS,
        Act.SCROLL_EDGE, Act.DISMISS_ALARM, Act.CANCEL_TIMER, Act.SNOOZE, Act.WEATHER, Act.NEWS, Act.CALENDAR, Act.SHOW_NOTES,
        Act.TRAFFIC, Act.TAP_NTH, Act.BUTTON, Act.STORE, Act.UNINSTALL, Act.SHARE, Act.TOGGLE_LABEL, Act.SEEK_FWD, Act.SEEK_BACK,
        Act.SCREEN_TIMEOUT, Act.CONNECT_BT, Act.CONNECT_WIFI, Act.SHOW_ALARMS, Act.SHOW_TIMERS, Act.APP_INFO, Act.SHOW_MESSAGES,
        Act.OPEN_NOTICE, Act.LAST_PHOTO, Act.TRANSLATE, Act.DEFINE, Act.ASK_AI, Act.NOW_PLAYING, Act.SHUFFLE, Act.REPEAT,
        Act.POWER_MENU, Act.LOCK, Act.ROTATE, Act.SCAN, Act.PHOTOS, Act.DOWNLOADS, Act.WHERE_AM_I, Act.DATE, Act.TIME,
    )

    /** Short names for actions whose own words wouldn't say it well. */
    private val TITLES = mapOf(
        Act.CLOSE_CURRENT to "Close this app",
        Act.CLOSE_ALL to "Close all apps",
        Act.HOME to "Go home",
        Act.BACK to "Go back",
        Act.RECENTS to "Recent apps",
        Act.LAST_APP to "Switch to the last app",
        Act.NOTIFICATIONS to "Show notifications",
        Act.QUICK_SETTINGS to "Quick settings",
        Act.CLOSE_PANEL to "Close the panel",
        Act.CLEAR_NOTIFICATIONS to "Clear notifications",
        Act.SCREENSHOT to "Take a screenshot",
        Act.SPLIT_SCREEN to "Split screen",
        Act.SWIPE to "Swipe",
        Act.SCROLL to "Scroll",
        Act.TAP to "Tap",
        Act.TAP_NUMBER to "Tap number",
        Act.LONG_PRESS to "Long-press",
        Act.DOUBLE_TAP to "Double-tap",
        Act.SHOW_NUMBERS to "Number every button",
        Act.HIDE_NUMBERS to "Hide the numbers",
        Act.CLEAR_TEXT to "Clear the text",
        Act.DELETE_WORD to "Delete a word",
        Act.SELECT_ALL to "Select all",
        Act.ENTER to "Press enter",
        Act.SEND_NOW to "Press send",
        Act.REFRESH to "Refresh",
        Act.COMMENT to "Comment",
        Act.REDIAL to "Redial",
        Act.CALL_BACK to "Call back",
        Act.ANSWER to "Answer the call",
        Act.REJECT to "Decline the call",
        Act.HANG_UP to "Hang up",
        Act.DIALER to "Dial pad",
        Act.CALL_LOG to "Call history",
        Act.SEND_PHOTO to "Send your last photo",
        Act.SEND_LOCATION to "Send your location",
        Act.RESUME to "Play",
        Act.NEXT_TRACK to "Next song",
        Act.PREV_TRACK to "Previous song",
        Act.RESTART_TRACK to "Play from the start",
        Act.PHOTO to "Take a photo",
        Act.SELFIE to "Take a selfie",
        Act.VIDEO to "Record a video",
        Act.SCREEN_RECORD to "Record the screen",
        Act.ALARM to "Alarm",
        Act.MAP_SEARCH to "Find on the map",
        Act.NEARBY to "Find nearby",
        Act.CAB to "Book a cab",
        Act.OPEN_URL to "Open",
        Act.CALC to "Calculate",
        Act.BATTERY to "Battery level",
        Act.STORAGE to "Storage left",
        Act.HELP to "What can you do",
        Act.AGAIN to "Do it again",
        Act.UNDO to "Undo",
        Act.CANCEL to "Cancel",
        Act.TOGGLE to "Switch",
        Act.SEARCH to "Search",
        Act.SITE_SEARCH to "Search",
        Act.STOP to "Stop",
        Act.PAUSE to "Pause",
        Act.NEXT to "Next",
        Act.PREVIOUS to "Previous",
        Act.MUTE to "Mute",
        Act.UNMUTE to "Unmute",
        Act.COPY to "Copy",
        Act.PASTE to "Paste",
        Act.CUT to "Cut",
    )

    private fun join(vararg parts: String?): String = parts.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }.joinToString(" · ")

    private fun nice(s: String): String = s.trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }

    private fun quote(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }?.let { "“$it”" }

    private fun who(c: Command): String? = c.value("contact")?.let { v ->
        val said = v.raw.trim()
        val name = v.contact?.name ?: return@let nice(said)
        // Only a first name for a longer saved name ("Rahul" for "Rahul Verma"): show what was said, since Jarvis asks
        // which one when two contacts share it. Nicknames ("Mom" for "Mummy") show the saved name.
        val saidWords = said.lowercase().split(' ').filter { it.isNotEmpty() }
        val nameWords = name.lowercase().split(' ').filter { it.isNotEmpty() }
        if (saidWords.isNotEmpty() && saidWords.size < nameWords.size && nameWords.containsAll(saidWords)) nice(said) else name
    }

    private fun app(c: Command): String? = c.value("app")?.let { v -> v.app?.label ?: nice(v.raw) }

    private fun msgApp(c: Command): String? = c.key("msgapp")?.let { MSG[it] ?: nice(it) }

    private fun musicApp(c: Command): String? = c.key("musicapp")?.let { MUSIC[it] ?: nice(it) } ?: c.value("app")?.app?.label

    private fun setting(c: Command): String? = c.key("setting")?.let { SETTING[it] ?: nice(it) } ?: c.text("setting")?.let(::nice)

    private fun level(name: String, c: Command, percent: Boolean): String {
        val n = c.num("pct")
        val raw = c.text("pct") ?: ""
        val unit = if (percent || raw.contains('%') || raw.contains("percent")) "%" else ""
        val num = n?.let { (if (it == Math.floor(it)) it.toLong().toString() else it.toString()) + unit }
        return when (c.key("op")) {
            "up" -> "$name up" + (num?.let { " by $it" } ?: "")
            "down" -> "$name down" + (num?.let { " by $it" } ?: "")
            "set" -> "$name to " + (num ?: "?")
            "max" -> "$name to full"
            "min" -> "$name to lowest"
            else -> join(name, num)
        }
    }

    private fun often(c: Command): String? = c.text("days")?.let { d -> repeated(d.map { it.digitToInt() }) } ?: c.text("every")?.toLongOrNull()?.let(::every)

    /** "every hour", "every 90 min", "every 2 days". */
    fun every(seconds: Long): String = "every " + when {
        seconds == 604800L -> "week"
        seconds % 86400 == 0L -> "${seconds / 86400} days"
        seconds == 3600L -> "hour"
        seconds == 60L -> "minute"
        else -> dur(seconds)
    }

    /** "every day", "on weekdays", "every Monday and Friday". */
    fun repeated(days: List<Int>): String = when (days.sorted()) {
        (1..7).toList() -> "every day"
        (1..5).toList() -> "on weekdays"
        listOf(6, 7) -> "on weekends"
        else -> "every " + listed(days.sorted().map { java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) })
    }

    /** "a", "a and b", "a, b and c". */
    fun listed(all: List<String>): String = if (all.size < 2) all.joinToString("") else all.dropLast(1).joinToString(", ") + " and " + all.last()

    private fun whenText(c: Command, now: LocalDateTime): String? {
        val all = c.all("when")
        if (all.size > 1) return listed(all.map { whenText(it, c, now) ?: it.raw })
        return whenText(all.firstOrNull() ?: return null, c, now)
    }

    private fun whenText(v: Value, c: Command, now: LocalDateTime): String? {
        v.moment?.let { m ->
            // What happens every Monday has no date.
            if ("days" in c.fixed) return if (m.hasTime) m.at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)) else null
            val date = m.at.toLocalDate()
            val day = when (date) {
                now.toLocalDate() -> "today"
                now.toLocalDate().plusDays(1) -> "tomorrow"
                else -> m.at.format(DateTimeFormatter.ofPattern(if (date.isBefore(now.toLocalDate().plusDays(7))) "EEEE" else "EEE d MMM", Locale.ENGLISH))
            }
            val time = m.at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
            return when {
                m.hasTime && m.hasDate && day != "today" -> "$day $time"
                m.hasTime -> time
                else -> day
            }
        }
        v.clock?.let { return "%d:%02d".format(it.hour, it.minute) }
        v.seconds?.let { return "in " + dur(it) }
        return v.raw.takeIf { it.isNotBlank() }
    }

    private fun dur(seconds: Long): String {
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return listOfNotNull(if (h > 0) "$h h" else null, if (m > 0) "$m min" else null, if (s > 0 && h == 0L) "$s s" else null)
            .joinToString(" ").ifEmpty { "0 s" }
    }

    private val MSG = mapOf(
        "whatsapp" to "WhatsApp", "w4b" to "WhatsApp Business", "sms" to "SMS", "telegram" to "Telegram", "instagram" to "Instagram",
        "messenger" to "Messenger", "signal" to "Signal", "snapchat" to "Snapchat", "email" to "email",
    )
    private val MUSIC = mapOf(
        "spotify" to "Spotify", "ytmusic" to "YouTube Music", "youtube" to "YouTube", "jiosaavn" to "JioSaavn", "gaana" to "Gaana",
        "wynk" to "Wynk", "apple" to "Apple Music", "amazon" to "Amazon Music", "soundcloud" to "SoundCloud",
    )
    private val SETTING = mapOf(
        "wifi" to "Wi-Fi", "bluetooth" to "Bluetooth", "data" to "mobile data", "airplane" to "airplane mode", "hotspot" to "hotspot",
        "location" to "location", "nfc" to "NFC", "torch" to "the torch", "dnd" to "Do Not Disturb", "rotate" to "auto-rotate",
        "dark" to "dark mode", "saver" to "battery saver", "eye" to "eye comfort", "autobright" to "auto brightness",
        "aod" to "always-on display", "sync" to "auto sync", "datasaver" to "data saver", "haptics" to "touch vibration",
    )
}
