package ai.nexus.core.text

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** A time of day as said. [ampmKnown] is false for "at 7", where morning or evening is still open. */
data class ClockTime(val hour: Int, val minute: Int, val ampmKnown: Boolean) {
    override fun toString(): String = "%d:%02d".format(hour, minute)
}

/**
 * A point in time for alarms, reminders and events. [ambiguous] is true for "at 7" with no am/pm or part of day,
 * where the next sensible 7 o'clock was picked (an alarm said as "wake me up at 7" can then prefer the morning).
 */
data class Moment(val at: LocalDateTime, val hasDate: Boolean, val hasTime: Boolean, val ambiguous: Boolean = false)

/** Durations, times of day and dates, the way people say them. */
object When {
    private val unitSeconds = mapOf(
        "second" to 1L, "seconds" to 1L, "sec" to 1L, "secs" to 1L, "s" to 1L,
        "minute" to 60L, "minutes" to 60L, "min" to 60L, "mins" to 60L, "m" to 60L, "minit" to 60L,
        "hour" to 3600L, "hours" to 3600L, "hr" to 3600L, "hrs" to 3600L, "h" to 3600L, "ghanta" to 3600L, "ghante" to 3600L,
        "day" to 86400L, "days" to 86400L, "din" to 86400L, "week" to 604800L, "weeks" to 604800L,
    )
    private val months = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3, "april" to 4, "apr" to 4,
        "may" to 5, "june" to 6, "jun" to 6, "july" to 7, "jul" to 7, "august" to 8, "aug" to 8, "september" to 9,
        "sept" to 9, "sep" to 9, "october" to 10, "oct" to 10, "november" to 11, "nov" to 11, "december" to 12, "dec" to 12,
    )
    private val weekdays = mapOf(
        "monday" to DayOfWeek.MONDAY, "mon" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "tue" to DayOfWeek.TUESDAY,
        "tues" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY, "wed" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "thu" to DayOfWeek.THURSDAY, "thurs" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "fri" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY, "sat" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY, "sun" to DayOfWeek.SUNDAY,
        "somvar" to DayOfWeek.MONDAY, "mangalvar" to DayOfWeek.TUESDAY, "budhvar" to DayOfWeek.WEDNESDAY, "guruvar" to DayOfWeek.THURSDAY,
        "shukravar" to DayOfWeek.FRIDAY, "shanivar" to DayOfWeek.SATURDAY, "ravivar" to DayOfWeek.SUNDAY, "itvar" to DayOfWeek.SUNDAY,
    )

    /** "7am" → 7 am, "10min" → 10 min, "730pm" → 7:30 pm. */
    fun explode(words: List<String>): List<String> {
        val out = ArrayList<String>()
        for (w in words) {
            Regex("""^(\d{1,2})(am|pm)$""").find(w)?.let { out += it.groupValues[1]; out += it.groupValues[2]; return@let } ?: run {
                Regex("""^(\d{1,2})[:.](\d{2})(am|pm)$""").find(w)?.let { out += it.groupValues[1] + ":" + it.groupValues[2]; out += it.groupValues[3] } ?: run {
                    Regex("""^(\d{1,2})(\d{2})(am|pm)$""").find(w)?.let { out += it.groupValues[1] + ":" + it.groupValues[2]; out += it.groupValues[3] } ?: run {
                        Regex("""^(\d+(?:\.\d+)?)(s|sec|secs|seconds?|m|mins?|minutes?|h|hrs?|hours?)$""").find(w)?.let { out += it.groupValues[1]; out += it.groupValues[2] }
                            ?: out.add(w)
                    }
                }
            }
        }
        return out
    }

    // ------------------------------------------------------------------ durations

    /** Seconds in "10 minutes", "an hour and a half", "1 hour 30 minutes", "half an hour", "90 sec". */
    fun duration(input: List<String>): Long? {
        val ws = explode(input).filter { it != "for" || false }
        if (ws.isEmpty()) return null
        when (ws.joinToString(" ")) {
            "half an hour", "half hour", "a half hour", "half a hour" -> return 1800
            "quarter of an hour", "a quarter of an hour", "quarter hour", "a quarter hour", "quarter of a hour" -> return 900
            "an hour and a half", "a hour and a half", "hour and a half", "one and a half hours", "1 and a half hours", "one and half hours", "hour and half", "dedh ghanta" -> return 5400
            "a minute and a half", "minute and a half" -> return 90
            "a few minutes", "few minutes" -> return 180
            "a couple of minutes", "couple of minutes", "a couple minutes" -> return 120
        }
        var total = 0.0
        var num = ArrayList<String>()
        var i = 0
        var sawUnit = false
        while (i < ws.size) {
            val w = ws[i]
            val unit = unitSeconds[w]
            if (unit != null && (num.isNotEmpty() || w in setOf("hour", "minute", "second", "day", "week"))) {
                if (unit == 60L && w == "m" && num.isEmpty()) return null
                val n = if (num.isEmpty()) 1.0 else Numbers.parse(num) ?: return null
                total += n * unit
                num = ArrayList()
                sawUnit = true
                // "an hour and a half", "2 minutes and a half"
                if (i + 3 < ws.size + 0 && ws.getOrNull(i + 1) == "and" && ws.getOrNull(i + 2) == "a" && ws.getOrNull(i + 3) == "half") {
                    total += unit / 2.0; i += 4; continue
                }
                if (ws.getOrNull(i + 1) == "and" && ws.getOrNull(i + 2) == "half") { total += unit / 2.0; i += 3; continue }
                i++
                continue
            }
            if (w == "and" && sawUnit && num.isEmpty()) { i++; continue }
            if (Numbers.isNumberWord(w) || w == "and" || w == "of" || w == "dozen") { num += w; i++; continue }
            return null
        }
        if (num.isNotEmpty() || !sawUnit) return null
        return if (total >= 1) Math.round(total) else null
    }

    // ------------------------------------------------------------------ clock times

    private val partOfDay = mapOf(
        "morning" to "am", "subah" to "am", "afternoon" to "pm", "dopahar" to "pm", "noon" to "pm",
        "evening" to "pm", "shaam" to "pm", "sham" to "pm", "night" to "night", "raat" to "night", "tonight" to "night",
    )

    /** A time of day, or null if [input] holds anything else. */
    fun clock(input: List<String>): ClockTime? {
        var ws = explode(input).filter { it !in setOf("at", "around", "by", "for", "baje", "bje", "sharp", "exactly", "about") }.toMutableList()
        if (ws.isEmpty()) return null
        // Part of day: "7 in the morning", "evening 6", "7 pm tonight", "subah 7".
        var part: String? = null
        val joined = ws.joinToString(" ")
        for ((phrase, p) in listOf(
            "in the morning" to "am", "in the afternoon" to "pm", "in the evening" to "pm", "at night" to "night", "in the night" to "night",
            "this morning" to "am", "this afternoon" to "pm", "this evening" to "pm", "tonight" to "night",
        )) {
            if (joined.contains(phrase)) { part = p; ws = joined.replaceFirst(phrase, " ").split(' ').filter { it.isNotBlank() }.toMutableList(); break }
        }
        if (part == null) {
            val idx = ws.indexOfFirst { it in partOfDay && it != "noon" }
            if (idx >= 0 && ws.size > 1) { part = partOfDay.getValue(ws[idx]); ws.removeAt(idx) }
        }
        ws.removeAll { it == "the" || it == "in" }
        if (ws.isEmpty()) return null
        var ampm: String? = null
        if (ws.last() == "am" || ws.last() == "pm") { ampm = ws.last(); ws = ws.dropLast(1).toMutableList() }
        if (ws.isNotEmpty() && (ws.last() == "oclock" || ws.last() == "hours" || ws.last() == "hrs")) ws = ws.dropLast(1).toMutableList()
        if (ws.isEmpty()) return null
        val base = baseClock(ws) ?: return null
        var h = base.first
        val m = base.second
        if (h !in 0..24 || m !in 0..59) return null
        var known = base.third
        val p = ampm ?: part
        when (p) {
            "am" -> { if (h == 12) h = 0; if (h > 12) return null; known = true }
            "pm" -> { if (h in 1..11) h += 12; if (h > 23) return null; known = true }
            "night" -> { if (h == 12) h = 0 else if (h in 5..11) h += 12; known = true }
        }
        if (h == 24) h = 0
        if (h >= 13 || h == 0) known = true
        return ClockTime(h, m, known)
    }

    /** (hour, minute, explicit 24h) from the bare time words. */
    private fun baseClock(ws: List<String>): Triple<Int, Int, Boolean>? {
        val s = ws.joinToString(" ")
        when (s) {
            "noon", "midday", "12 noon", "twelve noon" -> return Triple(12, 0, true)
            "midnight", "12 midnight", "twelve midnight" -> return Triple(0, 0, true)
        }
        // h:mm, h.mm
        Regex("""^(\d{1,2})[:.](\d{2})$""").find(s)?.let { return Triple(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt() >= 13) }
        // 1900, 0730
        Regex("""^(\d{2})(\d{2})$""").find(s)?.let {
            val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt()
            if (h in 0..23 && m in 0..59) return Triple(h, m, true)
        }
        // "half past 7", "quarter to 8", "10 past 7", "20 to 8"
        val past = ws.indexOf("past")
        val to = ws.indexOf("to").takeIf { it > 0 } ?: ws.indexOf("till").takeIf { it > 0 } ?: -1
        val split = if (past > 0) past else to
        if (split > 0) {
            val left = ws.subList(0, split).filter { it != "minutes" && it != "minute" && it != "mins" }
            val right = ws.subList(split + 1, ws.size)
            val mins = when (left.joinToString(" ")) {
                "half" -> 30; "quarter", "a quarter" -> 15
                else -> Numbers.parseInt(left) ?: return null
            }
            val hour = hourOf(right) ?: return null
            if (mins !in 1..59) return null
            return if (past > 0) Triple(hour, mins, false) else Triple(if (hour == 1) 12 else hour - 1, 60 - mins, false)
        }
        // single number: "7", "seven", "19"
        if (ws.size == 1) {
            val h = hourOf(ws) ?: return null
            return Triple(h, 0, h >= 13 || h == 0)
        }
        // "7 30", "seven thirty", "seven oh five", "twelve forty five", "19 30"
        val h = hourOf(ws.take(1)) ?: return null
        var rest = ws.drop(1)
        if (rest.firstOrNull() == "oh" || rest.firstOrNull() == "o") rest = rest.drop(1)
        // "7 30 8" is half past seven and eight, not 7:38.
        if (rest.isEmpty() || rest.size > 1 && rest.any { it[0].isDigit() }) return null
        val m = if (rest.size == 1 && Regex("""^\d{2}$""").matches(rest[0])) rest[0].toInt() else Numbers.parseInt(rest) ?: return null
        if (m !in 0..59) return null
        return Triple(h, m, h >= 13)
    }

    private fun hourOf(ws: List<String>): Int? {
        if (ws.isEmpty() || ws.size > 2) return null
        val n = Numbers.parseInt(ws) ?: return null
        return n.takeIf { it in 0..24 }
    }

    // ------------------------------------------------------------------ moments

    /**
     * A date and/or time: "tomorrow at 7", "in 10 minutes", "on friday at 5 pm", "tonight", "next monday morning",
     * "25th december at 10". Ambiguous hours pick the next sensible one after [now].
     */
    fun moment(input: List<String>, now: LocalDateTime): Moment? {
        var ws = explode(input).toMutableList()
        if (ws.isEmpty()) return null
        // "in 10 minutes", "after an hour", "10 minutes from now", "2 hours later"
        run {
            var d = ws
            var rel = false
            if (d.first() == "in" || d.first() == "after" || d.first() == "within") { d = d.drop(1).toMutableList(); rel = true }
            if (d.size >= 2 && d.takeLast(2) == listOf("from", "now")) { d = d.dropLast(2).toMutableList(); rel = true }
            if (d.isNotEmpty() && (d.last() == "later" || d.last() == "baad" || d.last() == "mein")) { d = d.dropLast(1).toMutableList(); rel = true }
            if (rel) duration(d)?.let { return Moment(now.plusSeconds(it).withNano(0), hasDate = it >= 86400, hasTime = true) }
        }
        var date: LocalDate? = null
        var defaultPart: String? = null
        fun take(phrase: String): Boolean {
            val p = phrase.split(' ')
            for (i in 0..ws.size - p.size) {
                if ((p.indices).all { ws[i + it] == p[it] }) {
                    repeat(p.size) { ws.removeAt(i) }
                    return true
                }
            }
            return false
        }
        val today = now.toLocalDate()
        when {
            take("day after tomorrow") || take("parso") || take("day after tmrw") -> date = today.plusDays(2)
            take("tomorrow") || take("tmrw") || take("tomorrow's") || take("kal") || take("tommorow") || take("tomorow") -> date = today.plusDays(1)
            take("today") || take("aaj") -> date = today
            take("tonight") -> { date = today; defaultPart = "night" }
            take("next week") -> date = today.plusWeeks(1)
            take("this weekend") || take("weekend") -> date = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        }
        if (date == null) {
            // weekday: "on friday", "next monday", "this sunday", "coming tuesday"
            val wi = ws.indexOfFirst { it in weekdays }
            if (wi >= 0) {
                val dow = weekdays.getValue(ws[wi])
                val prev = ws.getOrNull(wi - 1)
                // "next monday" is the coming Monday (never today); "monday" alone is today until 8 pm, then next week's.
                date = if (prev == "next") today.with(TemporalAdjusters.next(dow))
                else today.with(TemporalAdjusters.nextOrSame(dow)).let { if (it == today && now.toLocalTime().isAfter(LocalTime.of(20, 0))) it.plusWeeks(1) else it }
                ws.removeAt(wi)
                if (prev in setOf("next", "this", "coming", "on")) ws.removeAt(wi - 1)
            }
        }
        if (date == null) {
            // "25th december", "december 25", "on the 5th", "5 dec"
            val mi = ws.indexOfFirst { it in months }
            fun dayNum(w: String?): Int? = w?.let { Regex("""^(\d{1,2})(st|nd|rd|th)?$""").find(it)?.groupValues?.get(1)?.toInt() ?: Numbers.ordinal(listOf(it)) }?.takeIf { it in 1..31 }
            if (mi >= 0) {
                val month = months.getValue(ws[mi])
                val after = dayNum(ws.getOrNull(mi + 1))
                val before = dayNum(ws.getOrNull(mi - 1)) ?: if (ws.getOrNull(mi - 1) == "of") dayNum(ws.getOrNull(mi - 2)) else null
                val day = after ?: before
                if (day != null) {
                    var d = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
                    if (d != null && d.isBefore(today)) d = d.plusYears(1)
                    date = d
                    if (after != null) { ws.removeAt(mi + 1); ws.removeAt(mi) }
                    else {
                        val ofIdx = if (ws.getOrNull(mi - 1) == "of") mi - 1 else -1
                        ws.removeAt(mi)
                        if (ofIdx >= 0) { ws.removeAt(ofIdx); ws.removeAt(ofIdx - 1) } else ws.removeAt(mi - 1)
                    }
                }
            } else {
                val ti = ws.indexOfFirst { Regex("""^\d{1,2}(st|nd|rd|th)$""").matches(it) }
                if (ti >= 0 && (ws.getOrNull(ti - 1) == "the" || ws.getOrNull(ti - 1) == "on" || ti == 0)) {
                    val day = ws[ti].takeWhile { it.isDigit() }.toInt()
                    var d = runCatching { today.withDayOfMonth(day) }.getOrNull()
                    if (d != null && d.isBefore(today)) d = d.plusMonths(1)
                    date = d
                    ws.removeAt(ti)
                    while (ti - 1 >= 0 && ws.getOrNull(ti - 1) in setOf("the", "on")) ws.removeAt(ti - 1)
                }
            }
        }
        ws.removeAll { it == "on" || it == "the" || it == "of" || it == "this" || it == "coming" || it == "next" }
        // Part of day on its own: "tomorrow morning", "this evening".
        var part = defaultPart
        // "In the evening", "at night".
        if (ws.size == 2 && (ws[0] == "in" || ws[0] == "at") && ws[1] in partOfDay && ws[1] != "noon") ws.removeAt(0)
        val afternoon = ws.size == 1 && (ws[0] == "afternoon" || ws[0] == "dopahar")
        if (ws.size == 1 && ws[0] in partOfDay) { part = partOfDay.getValue(ws[0]); ws.clear() }
        if (ws.isEmpty()) {
            if (date == null && part == null) return null
            val d = date ?: today
            val t = if (afternoon) LocalTime.of(15, 0) else when (part) { "am" -> LocalTime.of(9, 0); "pm" -> LocalTime.of(18, 0); "night" -> LocalTime.of(21, 0); else -> LocalTime.of(9, 0) }
            var at = LocalDateTime.of(d, t)
            if (date == null && at.isBefore(now)) at = at.plusDays(1)
            return Moment(at, hasDate = date != null, hasTime = part != null)
        }
        if (part != null) ws.add(if (part == "night") "night" else part)
        val c = clock(ws) ?: return null
        val d = date ?: today
        var at = LocalDateTime.of(d, LocalTime.of(c.hour % 24, c.minute))
        var ambiguous = false
        if (!c.ampmKnown && c.hour in 1..12) {
            if (date != null && date != today) {
                // "tomorrow at 7" → 7 am; "tomorrow at 3" → 3 pm.
                val h = when (c.hour) { 12 -> 12; in 1..6 -> c.hour + 12; else -> c.hour }
                at = LocalDateTime.of(d, LocalTime.of(h, c.minute))
                ambiguous = true
            } else {
                ambiguous = true
                val a = LocalDateTime.of(d, LocalTime.of(c.hour % 12, c.minute))
                val b = a.plusHours(12)
                at = when {
                    a.isAfter(now) -> a
                    b.isAfter(now) -> b
                    else -> a.plusDays(1)
                }
            }
        } else if (date == null && at.isBefore(now)) {
            at = at.plusDays(1)
        }
        return Moment(at, hasDate = date != null, hasTime = true, ambiguous = ambiguous)
    }

    /** "At six" settled on the [morning] or the evening. */
    fun settle(m: Moment, now: LocalDateTime, morning: Boolean): Moment {
        if (!m.ambiguous || !m.hasTime) return m
        var at = m.at.withHour(m.at.hour % 12 + if (morning) 0 else 12)
        if (!at.isAfter(now)) at = at.plusDays(1)
        return m.copy(at = at, ambiguous = false)
    }

    // ------------------------------------------------------------------ again and again

    private val each = setOf("every", "each", "har")
    private val daily = setOf("daily", "everyday", "roz", "rozana")
    private val parts = setOf("morning", "evening", "afternoon", "night", "subah", "shaam", "raat", "dopahar")

    private fun weekday(w: String): Int? = weekdays[w]?.value
    /** "mondays". */
    private fun weekdaysOf(w: String): Int? = if (w.endsWith("days")) weekday(w.dropLast(1)) else null

    /**
     * "every day", "on weekdays", "every monday and friday", "monday to friday": the days something repeats on (1 is
     * Monday), and [input] without the words that said so. Null when it happens once.
     */
    fun repeats(input: List<String>): Pair<Set<Int>, List<String>>? {
        val days = sortedSetOf<Int>()
        val rest = ArrayList<String>()
        val ws = input
        var i = 0
        fun on() { while (rest.lastOrNull() in setOf("on", "from", "the")) rest.removeAt(rest.size - 1) }
        while (i < ws.size) {
            val w = ws[i]
            val next = ws.getOrNull(i + 1)
            when {
                w in daily -> { days += 1..7; i++ }
                w in each && (next == "day" || next == "din" || next == "roz") || w == "all" && next == "days" -> { days += 1..7; i += 2 }
                w in each && next in parts -> { days += 1..7; i++ }
                w in setOf("weekdays", "workdays", "weekday", "workday") || w in each && next in setOf("weekday", "workday") || w in setOf("week", "working") && next == "days" -> { on(); days += 1..5; i += if (w in each || next == "days") 2 else 1 }
                w == "weekends" || w in each && next == "weekend" -> { on(); days += 6..7; i += if (w in each) 2 else 1 }
                weekday(w) != null && next in setOf("to", "through", "till", "until", "se") && ws.getOrNull(i + 2)?.let { weekday(it) } != null -> {
                    on()
                    var d = weekday(w)!!
                    val end = weekday(ws[i + 2])!!
                    while (true) { days += d; if (d == end) break; d = d % 7 + 1 }
                    i += 3
                }
                w in each && next?.let { weekday(it) } != null || weekdaysOf(w) != null -> {
                    on()
                    if (w in each) i++
                    // "every monday, wednesday and friday"
                    while (true) {
                        days += weekday(ws[i]) ?: weekdaysOf(ws[i])!!
                        i++
                        val k = if (ws.getOrNull(i) in ands) i + 1 else i
                        if (ws.getOrNull(k)?.let { weekday(it) ?: weekdaysOf(it) } == null) break
                        i = k
                    }
                }
                else -> { rest += w; i++ }
            }
        }
        return if (days.isEmpty()) null else days to rest
    }

    /** "every 2 hours", "every half an hour", "har ghante": how often, in seconds, and [input] without it. Days are for [repeats]. */
    fun every(input: List<String>): Pair<Long, List<String>>? {
        val i = input.indexOfFirst { it in each }
        if (i < 0) return null
        for (k in minOf(input.size, i + 6) downTo i + 2)
            duration(input.subList(i + 1, k))?.let { if (it >= 60 && it != 86400L) return it to input.take(i) + input.drop(k) }
        return null
    }

    // ------------------------------------------------------------------ several at once

    private val ands = setOf("and", "aur", "&")
    private val halves = setOf("am", "pm")

    /** Words around a time that say nothing about when: "another for 7", "one at six". */
    private val around = setOf("another", "again", "also", "one", "second", "other", "too", "for", "at", "a", "an", "the", "set", "then", "plus", "more")

    /** [input] cut where one time ends and the next begins: at an "and", and after an "am" that a number follows. */
    private fun pieces(input: List<String>): List<List<String>> {
        val out = ArrayList<MutableList<String>>()
        var now = ArrayList<String>()
        val ws = explode(input)
        for ((i, w) in ws.withIndex()) {
            if (w in ands) { if (now.isNotEmpty()) out += now; now = ArrayList(); continue }
            now += w
            if (w in halves && ws.getOrNull(i + 1)?.firstOrNull()?.isDigit() == true) { out += now; now = ArrayList() }
        }
        if (now.isNotEmpty()) out += now
        // "one at six": the "one" is an alarm, not an hour.
        return out.map { p -> var k = 0; while (k < p.size - 1 && p[k] in around && (p[k] != "one" || p[k + 1] in setOf("at", "for"))) k++; p.drop(k) }
    }

    /** "5 30 5 45": two times without an "and" between them. */
    private fun cut(p: List<String>, now: LocalDateTime): List<List<String>> {
        fun time(ws: List<String>) = moment(ws, now)?.hasTime == true
        // "6 7 and 8 am": nobody says 6:07 like that.
        val hours = p.size == 2 && p.all { w -> Numbers.parseInt(listOf(w)) in 1..9 && w != "05" && !w.startsWith("0") }
        if (!hours && time(p)) return listOf(p)
        for (k in p.size - 1 downTo 1) if (time(p.take(k))) cut(p.drop(k), now).let { rest -> if (rest.all(::time)) return listOf(p.take(k)) + rest }
        return listOf(p)
    }

    /** "One minute two minutes": a unit that isn't smaller than the last one belongs to the next length. */
    private fun cutLengths(p: List<String>): List<List<String>> {
        val out = arrayListOf(ArrayList<String>())
        var open = ArrayList<String>()
        var last = Long.MAX_VALUE
        for (w in p) {
            open += w
            val u = unitSeconds[w] ?: continue
            if (u >= last) out += ArrayList<String>()
            out.last() += open
            open = ArrayList()
            last = u
        }
        out.last() += open
        return out
    }

    /**
     * "6 and 7 am", "6:30, 7 and 7:30 tomorrow morning", "8 am and 8 pm": every time that was said. Empty when [input] is
     * a single time. What is said once counts for all of them, and hours without am or pm end up next to each other.
     */
    fun several(input: List<String>, now: LocalDateTime): List<Moment> {
        val parts = pieces(input).let { ps -> if (ps.size > 1) ps.flatMap { cut(it, now) } else ps }
        if (parts.size !in 2..8) return emptyList()
        val said = parts.map { p -> moment(p, now)?.takeIf { it.hasTime } ?: return emptyList() }
        val dated = said.any { it.hasDate }

        /** The first time after [t] that fits what was said in place [i]. */
        fun next(i: Int, t: LocalDateTime): LocalDateTime? {
            val m = said[i]
            val step = if (m.ambiguous) 12L else 24L
            if (m.hasDate) return listOf(m.at.withHour(m.at.hour % 12), m.at.withHour(m.at.hour % 12 + 12)).filter { m.ambiguous || it == m.at }.firstOrNull { it.isAfter(t) }
            var at = LocalDateTime.of(t.toLocalDate().minusDays(1), m.at.toLocalTime())
            while (!at.isAfter(t)) at = at.plusHours(step)
            return at
        }

        fun from(first: LocalDateTime): List<LocalDateTime>? {
            val out = arrayListOf(first)
            for (i in 1 until said.size) out += next(i, out.last()) ?: return null
            return out
        }

        val starts = ArrayList<LocalDateTime>()
        if (said[0].hasDate) starts += if (said[0].ambiguous) listOf(said[0].at, said[0].at.withHour((said[0].at.hour + 12) % 24)) else listOf(said[0].at)
        else { var at = now; while (starts.size < 20) { at = next(0, at)!!; starts += at } }
        // The closest together wins; between equals, the time that would have been taken by itself.
        val best = starts.mapNotNull(::from).minWithOrNull(compareBy<List<LocalDateTime>>({ Duration.between(it.first(), it.last()) }, { it.first() != said[0].at }, { it.first() })) ?: return said
        val open = said.all { it.ambiguous }
        return best.map { at ->
            var t = at
            // Without a date each one is simply the next time the clock shows it.
            if (!dated) { t = LocalDateTime.of(now.toLocalDate(), at.toLocalTime()); if (!t.isAfter(now)) t = t.plusDays(1) }
            Moment(t, hasDate = dated, hasTime = true, ambiguous = open)
        }
    }

    /** "5 and 10 minutes", "5 minutes and another for 10 minutes": every length that was said, in seconds. Empty when it is one ("5 minutes and 30 seconds"). */
    fun lengths(input: List<String>): List<Long> {
        val parts = pieces(input).flatMap(::cutLengths)
            // "5 10 and 15 minutes".
            .flatMap { p -> if (p.size > 1 && p.all { w -> w.all(Char::isDigit) }) p.map { listOf(it) } else listOf(p) }
        if (parts.size !in 2..8) return emptyList()
        fun unit(p: List<String>) = p.lastOrNull { it in unitSeconds }
        val last = unit(parts.last()) ?: return emptyList()
        val units = parts.map { unitSeconds.getValue(unit(it) ?: last) }
        // "Two and a half hours", "a hundred and twenty minutes": the "and" is inside one number.
        if (parts.drop(1).any { it[0] == "half" || it[0] == "quarter" } || input.any { it == "hundred" || it == "thousand" }) return emptyList()
        if (units.zipWithNext().all { (a, b) -> b < a }) return emptyList()
        return parts.map { p -> duration(p) ?: duration(p + last) ?: return emptyList() }
    }

    /** The hour (0-23) to set an alarm for [c] after [now]: "at 6" in the afternoon means 6 pm. */
    fun nextAlarmHour(c: ClockTime, now: LocalTime): Int {
        if (c.ampmKnown || c.hour !in 1..12) return c.hour
        val am = c.hour % 12
        val pm = am + 12
        val tAm = LocalTime.of(am, c.minute)
        val tPm = LocalTime.of(pm, c.minute)
        return when {
            tAm.isAfter(now) -> am
            tPm.isAfter(now) -> pm
            else -> am
        }
    }
}
