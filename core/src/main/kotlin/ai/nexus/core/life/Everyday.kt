package ai.nexus.core.life

import ai.nexus.core.device.CalEvent
import ai.nexus.core.device.CallEntry
import ai.nexus.core.screen.ScreenSnapshot
import java.util.Calendar

/**
 * The words NEXUS says for the everyday helpers: calendar, missed calls, screen time, the earbuds
 * briefing, numbers on screen. Pure functions, so every sentence is tested.
 */
object Everyday {

    // ------------------------------------------------------------ time helpers

    fun clock(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val h = c.get(Calendar.HOUR_OF_DAY); val m = c.get(Calendar.MINUTE)
        return "${if (h % 12 == 0) 12 else h % 12}${if (m == 0) "" else ":%02d".format(m)} ${if (h < 12) "AM" else "PM"}"
    }

    fun dayStart(ms: Long, plusDays: Int = 0): Long = Calendar.getInstance().apply {
        timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, plusDays)
    }.timeInMillis

    fun at(now: Long, hour: Int, minute: Int, tomorrow: Boolean): Long = Calendar.getInstance().apply {
        timeInMillis = dayStart(now, if (tomorrow) 1 else 0); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
    }.timeInMillis

    private fun ago(now: Long, t: Long): String {
        val min = ((now - t) / 60_000).toInt()
        return when {
            min < 1 -> "just now"
            min < 60 -> "$min minute${if (min == 1) "" else "s"} ago"
            dayStart(t) == dayStart(now) -> "at ${clock(t)}"
            dayStart(t) == dayStart(now, -1) -> "yesterday at ${clock(t)}"
            else -> "on ${java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(t))}"
        }
    }

    fun spokenNumber(n: String): String {
        val d = n.filter { it.isDigit() }.let { if (it.length == 12 && it.startsWith("91")) it.drop(2) else it }
        return if (d.length == 10) d.substring(0, 5) + " " + d.substring(5) else d
    }

    // ------------------------------------------------------------ calendar

    private val LINK = Regex("https?://(?:[\\w-]+\\.)*(?:meet\\.google\\.com/[a-z]{3,4}-[a-z]{4}-[a-z]{3,4}|zoom\\.us/(?:j|my|w)/[\\w?=.&-]+|teams\\.microsoft\\.com/l/meetup-join/\\S+|teams\\.live\\.com/meet/\\S+|meet\\.jit\\.si/\\S+|webex\\.com/\\S+)", RegexOption.IGNORE_CASE)
    private val BARE_MEET = Regex("\\bmeet\\.google\\.com/[a-z]{3,4}-[a-z]{4}-[a-z]{3,4}\\b", RegexOption.IGNORE_CASE)

    /** The video-call link in an event (Meet, Zoom, Teams, Jitsi, Webex), if any. */
    fun meetingLink(e: CalEvent): String? {
        val text = listOfNotNull(e.location, e.description).joinToString(" ")
        LINK.find(text)?.let { return it.value.trimEnd('.', ',', ')', '>', '"') }
        return BARE_MEET.find(text)?.let { "https://" + it.value }
    }

    private fun describe(e: CalEvent, withTime: Boolean = true): String {
        val where = e.location?.trim()?.takeIf { it.isNotEmpty() && !LINK.containsMatchIn(it) && !it.startsWith("http") }
        val time = if (e.allDay) "all day" else "at ${clock(e.beginMs)}"
        return listOfNotNull(e.title.ifBlank { "An event" }, if (withTime) time else null, where?.let { "in $it" }).joinToString(" ") +
            (if (meetingLink(e) != null) ", online" else "")
    }

    /** The event happening now or next, from now on. */
    fun nextEvent(events: List<CalEvent>, now: Long): CalEvent? =
        events.filter { !it.allDay && it.endMs > now }.minByOrNull { it.beginMs }

    fun agenda(events: List<CalEvent>, now: Long, day: String): String {
        when (day) {
            "next" -> {
                val e = nextEvent(events, now) ?: return "Nothing else on your calendar today."
                if (e.beginMs <= now) return "Right now: ${describe(e, false)}, until ${clock(e.endMs)}."
                val mins = ((e.beginMs - now) / 60_000).toInt()
                val inTime = if (mins < 60) "in $mins minute${if (mins == 1) "" else "s"}" else clock(e.beginMs).let { "at $it" }
                return "Next: ${describe(e, false)}, $inTime."
            }
            else -> {
                val tomorrow = day == "tomorrow"
                val from = dayStart(now, if (tomorrow) 1 else 0); val to = dayStart(now, if (tomorrow) 2 else 1)
                val list = events.filter { it.beginMs < to && it.endMs > from && (tomorrow || it.endMs > now || it.allDay) }.sortedBy { it.beginMs }
                val label = if (tomorrow) "tomorrow" else "today"
                if (list.isEmpty()) return if (tomorrow) "Your calendar is clear tomorrow." else "Nothing else on your calendar today."
                val parts = list.take(6).map { describe(it) }
                val more = if (list.size > 6) ", and ${list.size - 6} more" else ""
                return "${list.size} thing${if (list.size == 1) "" else "s"} $label: " + parts.joinToString("; ") + more + "."
            }
        }
    }

    fun freeAt(events: List<CalEvent>, atMs: Long): String {
        val busy = events.filter { !it.allDay && it.beginMs <= atMs && it.endMs > atMs }
        if (busy.isNotEmpty()) return "No, you have ${busy.first().title.ifBlank { "something" }} then, until ${clock(busy.first().endMs)}."
        val after = events.filter { !it.allDay && it.beginMs > atMs && it.beginMs - atMs < 3 * 3600_000L }.minByOrNull { it.beginMs }
        return "Yes, you're free at ${clock(atMs)}" + (after?.let { ". Next after that: ${it.title.ifBlank { "an event" }} at ${clock(it.beginMs)}." } ?: ".")
    }

    /** The meeting to join: one in progress, else the next one starting within 30 minutes that has a link. */
    fun meetingToJoin(events: List<CalEvent>, now: Long): CalEvent? = events
        .filter { !it.allDay && meetingLink(it) != null && it.endMs > now && it.beginMs - now < 30 * 60_000L }
        .minByOrNull { it.beginMs }

    // ------------------------------------------------------------ calls

    fun missed(entries: List<CallEntry>, now: Long): List<CallEntry> =
        entries.filter { it.type == "missed" && now - it.timeMs < 24 * 3600_000L }.sortedByDescending { it.timeMs }

    fun missedText(entries: List<CallEntry>, now: Long): String {
        val m = missed(entries, now)
        if (m.isEmpty()) return "No missed calls in the last day."
        val byWho = m.groupBy { it.name ?: spokenNumber(it.number) }
        val parts = byWho.entries.take(4).map { (who, calls) -> who + (if (calls.size > 1) " ${calls.size} times, last ${ago(now, calls.first().timeMs)}" else " ${ago(now, calls.first().timeMs)}") }
        return "You missed ${m.size} call${if (m.size == 1) "" else "s"}: " + parts.joinToString("; ") + (if (byWho.size > 4) ", and others" else "") + ". Say \"call back\" to call ${byWho.keys.first()}."
    }

    // ------------------------------------------------------------ screen time

    fun usageText(usage: Map<String, Long>, label: (String) -> String, appPkg: String?, appName: String?, days: Int): String {
        val span = if (days > 1) "this week" else "today"
        fun dur(ms: Long): String {
            val m = (ms / 60_000).toInt()
            return when { m < 1 -> "under a minute"; m < 60 -> "$m minute${if (m == 1) "" else "s"}"; else -> "${m / 60} hour${if (m / 60 == 1) "" else "s"}" + (if (m % 60 > 0) " ${m % 60} minutes" else "") }
        }
        if (appName != null) {
            val ms = appPkg?.let { usage[it] } ?: 0L
            return if (ms < 60_000) "You've barely used ${appName.replaceFirstChar { it.uppercase() }} $span." else "${dur(ms)} on ${label(appPkg!!)} $span."
        }
        val top = usage.filter { it.value >= 60_000 }.entries.sortedByDescending { it.value }
        if (top.isEmpty()) return "Hardly any screen time $span."
        val total = top.sumOf { it.value }
        return "${dur(total)} of screen time $span. Most: " + top.take(3).joinToString(", ") { "${label(it.key)} ${dur(it.value)}" } + "."
    }

    // ------------------------------------------------------------ the earbuds briefing

    fun briefing(now: Long, addressAs: String, events: List<CalEvent>?, battery: Int?, entries: List<CallEntry>?): String {
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        val hello = when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
        val parts = arrayListOf("$hello, $addressAs. It's ${clock(now)}.")
        events?.let { ev ->
            val next = nextEvent(ev.filter { it.beginMs < dayStart(now, 1) }, now)
            parts += if (next == null) "Nothing else on your calendar today." else
                if (next.beginMs <= now) "You're in ${next.title.ifBlank { "an event" }} until ${clock(next.endMs)}." else "Next: ${describe(next, false)} at ${clock(next.beginMs)}."
        }
        entries?.let { e -> missed(e.filter { now - it.timeMs < 6 * 3600_000L }, now).takeIf { it.isNotEmpty() }?.let { m ->
            val who = m.map { it.name ?: spokenNumber(it.number) }.distinct()
            parts += "You missed a call from ${who.take(2).joinToString(" and ")}${if (who.size > 2) " and others" else ""}."
        } }
        battery?.takeIf { it <= 30 }?.let { parts += "Battery is at $it percent." }
        return parts.joinToString(" ")
    }

    fun callerAnnouncement(name: String, whatsapp: Boolean, video: Boolean): String =
        if (whatsapp) "$name, WhatsApp ${if (video) "video" else "voice"} call." else "$name calling."

    // ------------------------------------------------------------ screen data

    private val PHONE = Regex("(?<![\\d])(?:\\+?91[ -]?)?[6-9]\\d{4}[ -]?\\d{5}(?![\\d])|(?<![\\d])\\+\\d{1,3}[ -]?\\d{3,5}[ -]?\\d{3,5}[ -]?\\d{0,5}(?![\\d])")

    /** Phone numbers visible on screen, most prominent (highest on screen) first. */
    fun phoneNumbers(s: ScreenSnapshot): List<String> = s.nodes
        .filter { !it.text.isNullOrBlank() || !it.contentDescription.isNullOrBlank() }
        .sortedBy { it.bounds.top }
        .flatMap { n -> PHONE.findAll(listOfNotNull(n.text, n.contentDescription).joinToString(" ")).map { m -> m.value.filter { c -> c.isDigit() || c == '+' } }.toList() }
        .filter { it.count(Char::isDigit) in 10..13 }
        .distinct()

    private val PRIVATE_APPS = setOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "com.sbi.lotusintouch",
        "com.csam.icici.bank.imobile", "com.snapwork.hdfc", "com.axis.mobile", "com.msf.kbank.mobile", "com.dreamplug.androidapp", "com.mobikwik_new", "in.amazon.mShop.android.shopping.pay")
    private val PRIVATE_TEXT = Regex("\\b(?:otp|one[- ]time password|verification code|cvv|upi pin|enter (?:your )?pin|card number|account number|net ?banking)\\b|\\b\\d{4,8}\\b[^.]{0,30}\\bis your\\b", RegexOption.IGNORE_CASE)

    /** Banking, payment and OTP screens are never sent anywhere. */
    fun isPrivate(pkg: String, text: String): Boolean =
        pkg in PRIVATE_APPS || Regex("bank|upi|wallet|pay\\b|\\.pay\\.|paisa|finance|trading|broking|demat", RegexOption.IGNORE_CASE).containsMatchIn(pkg) || PRIVATE_TEXT.containsMatchIn(text)

    /**
     * The readable body of a screen, for reading aloud or summarizing: sentences and paragraphs,
     * without buttons, tabs, menus and other short labels.
     */
    fun mainText(s: ScreenSnapshot): List<String> = s.nodes
        .filter { n -> !n.editable && !n.text.isNullOrBlank() && n.bounds.bottom > s.screenHeight * 0.06 && n.bounds.top < s.screenHeight * 0.95 }
        .filter { n ->
            val t = n.text!!.trim(); val words = t.split(Regex("\\s+")).size
            words >= 6 || (words >= 3 && t.last() in ".!?:\"”") || (!n.clickable && words >= 4)
        }
        .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
        .map { it.text!!.trim().replace(Regex("\\s+"), " ") }
        .distinct()
}
