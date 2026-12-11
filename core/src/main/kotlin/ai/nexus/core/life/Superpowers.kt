package ai.nexus.core.life

import ai.nexus.core.device.CalEvent
import ai.nexus.core.device.CallEntry
import ai.nexus.core.nlu.Fuzzy
import java.util.Calendar

/**
 * NEXUS 3 superpowers, all on the phone, no internet, no keys:
 *  - [ScreenMemory]   "Rewind": remembers the text you saw on screen, searchable by voice.
 *  - [Signatures]     "Feel who it is": a unique vibration per person.
 *  - [ScrollGuard]    "Doomscroll Breaker": notices endless Reels/Shorts and pulls you out.
 *  - [Predictor]      "Next Move": learns what you open when, and offers it before you ask.
 *  - [Recap]          "How was my day": calls, apps, calendar and screen, in one paragraph.
 *  - [ShakeDetector]  "SOS Shake": three hard shakes start an emergency countdown.
 */

// ===================================================================== Rewind

/** One remembered screen: which app, when, and its readable lines. */
data class Seen(val pkg: String, val app: String, val timeMs: Long, val lines: List<String>)

class ScreenMemory(private val keepDays: Int = 7, private val maxEntries: Int = 20_000) {
    private val items = ArrayDeque<Seen>()
    private val lastHash = HashMap<String, Int>()
    /** Called with each new entry, so the app can append it to disk. */
    @Volatile var onAdd: ((Seen) -> Unit)? = null

    val size: Int get() = synchronized(items) { items.size }

    /** Store a screen if it shows something new. Private screens (banking, payments, codes) are never stored. */
    fun add(pkg: String, app: String, timeMs: Long, rawLines: List<String>): Boolean {
        val lines = rawLines.map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.length in 3..400 }.distinct().take(60)
        if (lines.isEmpty()) return false
        if (Everyday.isPrivate(pkg, lines.joinToString(" "))) return false
        val h = lines.hashCode()
        synchronized(items) {
            if (lastHash[pkg] == h) return false
            // Mostly the same as the last screen of this app (a tiny scroll): skip.
            val prev = items.lastOrNull { it.pkg == pkg }
            if (prev != null && timeMs - prev.timeMs < 60_000 && lines.count { it in prev.lines } >= lines.size * 0.85) return false
            lastHash[pkg] = h
            val s = Seen(pkg, app, timeMs, lines)
            items.addLast(s)
            val cutoff = timeMs - keepDays * 86_400_000L
            while (items.isNotEmpty() && (items.size > maxEntries || items.first().timeMs < cutoff)) items.removeFirst()
            onAdd?.invoke(s)
            return true
        }
    }

    /** Load from disk (oldest first). */
    fun restore(all: List<Seen>) = synchronized(items) { items.clear(); all.sortedBy { it.timeMs }.forEach { items.addLast(it) } }

    fun clear() = synchronized(items) { items.clear(); lastHash.clear() }

    data class Hit(val seen: Seen, val line: String, val score: Double)

    private val STOP = setOf("the", "a", "an", "that", "this", "i", "saw", "seen", "see", "was", "what", "where", "did", "on", "in", "of", "to", "my", "me", "it",
        "about", "for", "with", "some", "something", "thing", "one", "there", "is", "at", "and", "or", "which", "looked", "looking", "read", "earlier", "today", "yesterday")

    /** Lines matching [query], best first; recent screens win ties. [sinceMs]/[untilMs] narrow it to a time window. */
    fun search(query: String, now: Long, sinceMs: Long? = null, untilMs: Long? = null, limit: Int = 5): List<Hit> {
        val terms = Fuzzy.normalize(query).split(' ').filter { it.length > 1 && it !in STOP }
        val all = synchronized(items) { items.toList() }.filter { (sinceMs == null || it.timeMs >= sinceMs) && (untilMs == null || it.timeMs <= untilMs) }
        if (terms.isEmpty()) return all.takeLast(limit).reversed().map { Hit(it, it.lines.firstOrNull { l -> l.split(' ').size >= 3 } ?: it.lines.first(), 0.0) }
        val hits = ArrayList<Hit>()
        for (s in all) for (line in s.lines) {
            val words = Fuzzy.normalize(line).split(' ')
            var score = 0.0
            for (t in terms) {
                score += when {
                    words.contains(t) -> 1.0
                    words.any { it.startsWith(t) || (t.length > 4 && it.length > 4 && Fuzzy.similarity(it, t) >= 0.85) } -> 0.7
                    else -> 0.0
                }
            }
            if (score <= 0) continue
            val coverage = score / terms.size
            if (terms.size > 1 && coverage < 0.5) continue
            val ageH = (now - s.timeMs) / 3_600_000.0
            hits += Hit(s, line, coverage + 0.15 / (1 + ageH / 24))
        }
        return hits.sortedByDescending { it.score }.distinctBy { it.line }.take(limit)
    }

    /** What was on screen around [atMs] (for "what was I looking at an hour ago?"). */
    fun around(atMs: Long): Seen? = synchronized(items) { items.toList() }.minByOrNull { kotlin.math.abs(it.timeMs - atMs) }
        ?.takeIf { kotlin.math.abs(it.timeMs - atMs) < 45 * 60_000L }

    fun answer(query: String?, now: Long, minutesAgo: Int?, dayOffset: Int?): String {
        if (minutesAgo != null && query.isNullOrBlank()) {
            val s = around(now - minutesAgo * 60_000L) ?: return "I don't have anything from around then."
            return "About ${ago(now, s.timeMs)} you were in ${s.app}: \"${s.lines.filter { it.split(' ').size >= 3 }.take(2).joinToString(" … ").take(220).ifBlank { s.lines.first() }}\"."
        }
        val since = dayOffset?.let { Everyday.dayStart(now, it) }
        val until = dayOffset?.let { Everyday.dayStart(now, it + 1) }
        val hits = search(query.orEmpty(), now, since, until)
        if (hits.isEmpty()) return "I don't remember seeing \"${query.orEmpty().trim()}\"" + (if (dayOffset == -1) " yesterday." else " in the last week.") + " Rewind only keeps what was on your screen while Jarvis was running."
        val top = hits.first()
        val more = hits.drop(1).map { it.seen.app }.distinct().filter { it != top.seen.app }
        return "You saw it in ${top.seen.app} ${ago(now, top.seen.timeMs)}: \"${top.line.take(220)}\"." + (if (more.isNotEmpty()) " Also in ${more.take(2).joinToString(" and ")}." else "")
    }

    companion object {
        fun ago(now: Long, t: Long): String {
            val min = ((now - t) / 60_000).toInt()
            return when {
                min < 1 -> "just now"
                min < 60 -> "$min minute${if (min == 1) "" else "s"} ago"
                Everyday.dayStart(t) == Everyday.dayStart(now) -> "today at ${Everyday.clock(t)}"
                Everyday.dayStart(t) == Everyday.dayStart(now, -1) -> "yesterday at ${Everyday.clock(t)}"
                else -> "on ${java.text.SimpleDateFormat("EEEE", java.util.Locale.ENGLISH).format(java.util.Date(t))} at ${Everyday.clock(t)}"
            }
        }

        /** Disk format: one screen per line, tab separated, lines joined with \u001F. */
        fun encode(s: Seen): String = listOf(s.timeMs.toString(), s.pkg, s.app.replace('\t', ' '), s.lines.joinToString("\u001F") { it.replace('\t', ' ').replace('\n', ' ') }).joinToString("\t")
        fun decode(line: String): Seen? = line.split('\t').takeIf { it.size == 4 }?.let { p ->
            p[0].toLongOrNull()?.let { Seen(p[1], p[2], it, p[3].split('\u001F').filter { l -> l.isNotBlank() }) }
        }
    }
}

// ===================================================================== Feel who it is

object Signatures {
    /**
     * A vibration pattern unique to a person (off/on ms pairs, starting with a pause). Family gets a heartbeat.
     * The same name always feels the same, so after a few days you know who it is without looking.
     */
    fun patternFor(name: String): LongArray {
        val n = Fuzzy.normalize(name)
        if (Regex("\\b(?:mom|mum|mummy|mother|maa|mamma|amma|dad|papa|father|daddy|pappa)\\b").containsMatchIn(n)) return longArrayOf(0, 90, 110, 260, 600, 90, 110, 260)
        var h = 7
        for (c in n) h = h * 31 + c.code
        h = h and 0x7fffffff
        val pulses = 2 + h % 3                    // 2–4 pulses
        val out = arrayListOf(0L)
        for (i in 0 until pulses) {
            val long = (h shr (i + 2)) and 1 == 1
            out += if (long) 300L else 80L
            if (i < pulses - 1) out += 140L
        }
        return out.toLongArray()
    }

    /** "Rahul feels like: short, long, short." */
    fun describe(name: String): String {
        val p = patternFor(name)
        if (p.size == 8 && p[2] == 110L) return "a heartbeat, twice"
        return p.drop(1).filterIndexed { i, _ -> i % 2 == 0 }.joinToString(", ") { if (it >= 250) "long" else "short" }
    }
}

// ===================================================================== Doomscroll Breaker

/**
 * Watches Reels / Shorts time. [limitMin] of continuous short videos → a spoken nudge; twice that → NEXUS takes you
 * to the home screen. A 3-minute break resets it.
 */
class ScrollGuard(var limitMin: Int = 20) {
    sealed interface Action { data class Nudge(val minutes: Int, val videos: Int) : Action; data class PullOut(val minutes: Int, val videos: Int) : Action }

    private var startedAt = 0L
    private var lastSeenAt = 0L
    private var videos = 0
    private var lastItem: Int? = null
    private var nudged = false
    private var pulled = false

    /** Feed every screen. [shortVideo] = Reels/Shorts on screen; [itemKey] changes when a new video shows. */
    fun onScreen(shortVideo: Boolean, itemKey: Int?, now: Long): Action? {
        if (!shortVideo) {
            if (lastSeenAt != 0L && now - lastSeenAt > 3 * 60_000L) reset()
            return null
        }
        if (startedAt == 0L || now - lastSeenAt > 3 * 60_000L) { reset(); startedAt = now }
        lastSeenAt = now
        if (itemKey != null && itemKey != lastItem) { videos++; lastItem = itemKey }
        val minutes = ((now - startedAt) / 60_000).toInt()
        if (!pulled && minutes >= limitMin * 2) { pulled = true; return Action.PullOut(minutes, videos) }
        if (!nudged && minutes >= limitMin) { nudged = true; return Action.Nudge(minutes, videos) }
        return null
    }

    private fun reset() { startedAt = 0L; videos = 0; lastItem = null; nudged = false; pulled = false }

    companion object {
        fun nudgeText(a: Action.Nudge, boss: String) =
            "$boss, that's ${a.minutes} minutes of short videos, about ${a.videos} of them. Is this what you wanted to do right now? I'll pull you out at ${a.minutes * 2}."
        fun pullText(a: Action.PullOut, boss: String) =
            "${a.minutes} minutes, $boss. I'm taking you out. Say \"open Instagram\" if you really want to go back."
    }
}

// ===================================================================== Next Move

/** Learns which app you open at which time of day / day of week, and predicts the next ones. */
class Predictor {
    private val log = ArrayDeque<Pair<String, Long>>()

    fun record(pkg: String, timeMs: Long) = synchronized(log) {
        if (log.lastOrNull()?.first == pkg && timeMs - log.last().second < 10 * 60_000L) return@synchronized
        log.addLast(pkg to timeMs)
        while (log.size > 5000) log.removeFirst()
    }

    fun restore(entries: List<Pair<String, Long>>) = synchronized(log) { log.clear(); entries.forEach { log.addLast(it) } }
    fun entries(): List<Pair<String, Long>> = synchronized(log) { log.toList() }

    /** The [n] apps you most likely want now, with a reason. Needs a few days of use to be confident. */
    fun predict(now: Long, current: String?, n: Int = 3, exclude: Set<String> = emptySet()): List<Pair<String, String>> {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val hour = c.get(Calendar.HOUR_OF_DAY); val weekend = c.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
        val score = HashMap<String, Double>()
        val why = HashMap<String, String>()
        val all = entries()
        for ((pkg, t) in all) {
            if (pkg == current || pkg in exclude) continue
            val tc = Calendar.getInstance().apply { timeInMillis = t }
            val dh = kotlin.math.abs(tc.get(Calendar.HOUR_OF_DAY) - hour).let { minOf(it, 24 - it) }
            val sameKind = tc.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY } == weekend
            val ageDays = (now - t) / 86_400_000.0
            val w = (if (dh == 0) 1.0 else if (dh == 1) 0.5 else 0.08) * (if (sameKind) 1.0 else 0.6) / (1 + ageDays / 14)
            score[pkg] = (score[pkg] ?: 0.0) + w
            if (dh <= 1) why[pkg] = "you usually open it around ${Everyday.clock(Everyday.at(now, hour, 0, false))}"
        }
        // What usually follows the current app.
        if (current != null) {
            for (i in 0 until all.size - 1) if (all[i].first == current && all[i + 1].second - all[i].second < 10 * 60_000L) {
                val nx = all[i + 1].first
                if (nx != current && nx !in exclude) { score[nx] = (score[nx] ?: 0.0) + 0.8; why[nx] = "you often open it next" }
            }
        }
        return score.entries.filter { it.value >= 0.9 }.sortedByDescending { it.value }.take(n).map { it.key to (why[it.key] ?: "you use it a lot") }
    }
}

// ===================================================================== How was my day

object Recap {
    fun day(now: Long, boss: String, usage: Map<String, Long>?, label: (String) -> String, calls: List<CallEntry>?, events: List<CalEvent>?,
            screens: Int, people: List<String>): String {
        val parts = ArrayList<String>()
        val start = Everyday.dayStart(now)
        events?.filter { it.beginMs in start..now && !it.allDay }?.takeIf { it.isNotEmpty() }?.let { ev ->
            parts += "You had ${ev.size} thing${if (ev.size == 1) "" else "s"} on your calendar: ${ev.take(3).joinToString(", ") { it.title.ifBlank { "an event" } }}."
        }
        calls?.filter { it.timeMs >= start }?.let { c ->
            val talked = c.filter { it.type == "incoming" || it.type == "outgoing" }.map { it.name ?: Everyday.spokenNumber(it.number) }.distinct()
            val missed = c.filter { it.type == "missed" }.map { it.name ?: Everyday.spokenNumber(it.number) }.distinct()
            if (talked.isNotEmpty()) parts += "You spoke with ${talked.take(3).joinToString(", ")}${if (talked.size > 3) " and ${talked.size - 3} others" else ""} on the phone."
            if (missed.isNotEmpty()) parts += "You missed ${missed.take(2).joinToString(" and ")}."
        }
        if (people.isNotEmpty()) parts += "Messages came from ${people.take(3).joinToString(", ")}${if (people.size > 3) " and others" else ""}."
        usage?.filter { it.value >= 60_000 }?.takeIf { it.isNotEmpty() }?.let { u ->
            val total = u.values.sum() / 60_000
            val top = u.entries.sortedByDescending { it.value }.take(2).joinToString(" and ") { "${label(it.key)} ${it.value / 60_000} minutes" }
            parts += "Screen time: ${total / 60}h ${total % 60}m, mostly $top."
        }
        if (screens > 0) parts += "Rewind saved $screens screens you can ask me about."
        if (parts.isEmpty()) return "Quiet day so far, $boss. Give me calendar, call-log and usage access in Self-check and I'll tell you much more."
        return "Here's your day, $boss. " + parts.joinToString(" ")
    }
}

// ===================================================================== SOS Shake

/** Three hard shakes within 2.5 seconds. Feed accelerometer magnitudes (m/s²) with timestamps. */
class ShakeDetector(private val threshold: Double = 27.0, private val needed: Int = 3, private val windowMs: Long = 2500) {
    private val peaks = ArrayDeque<Long>()
    private var lastPeak = -10_000L

    fun onSample(magnitude: Double, timeMs: Long): Boolean {
        if (magnitude < threshold || timeMs - lastPeak < 250) return false
        lastPeak = timeMs
        peaks.addLast(timeMs)
        while (peaks.isNotEmpty() && timeMs - peaks.first() > windowMs) peaks.removeFirst()
        if (peaks.size >= needed) { peaks.clear(); return true }
        return false
    }

    companion object {
        fun message(name: String?, lat: Double?, lng: Double?): String =
            "SOS from ${name ?: "me"} (sent automatically by my phone). I may need help." +
                (if (lat != null && lng != null) " My location: https://maps.google.com/?q=%.6f,%.6f".format(java.util.Locale.US, lat, lng) else " Location unavailable.")
    }
}
