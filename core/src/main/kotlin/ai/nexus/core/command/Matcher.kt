package ai.nexus.core.command

import ai.nexus.core.text.Calc
import ai.nexus.core.text.ClockTime
import ai.nexus.core.text.Moment
import ai.nexus.core.text.Numbers
import ai.nexus.core.text.Tok
import ai.nexus.core.text.When
import ai.nexus.core.text.Words
import java.time.LocalDateTime

/** What filled one slot: the words as said, plus what they were resolved to. */
data class Value(
    val kind: Kind,
    val raw: String,
    val words: List<String>,
    val score: Double,
    val from: Int = 0,
    val to: Int = 0,
    val key: String? = null,
    val keys: List<String> = emptyList(),
    val num: Double? = null,
    val app: AppInfo? = null,
    val contact: ContactInfo? = null,
    val contactConf: Double = 0.0,
    val clock: ClockTime? = null,
    val moment: Moment? = null,
    val seconds: Long? = null,
    val calc: Calc.Result? = null,
)

/** One understood command, ready to run. */
data class Command(
    val act: Act,
    val slots: Map<String, Value> = emptyMap(),
    val fixed: Map<String, String> = emptyMap(),
    val heard: String = "",
    val score: Double = 0.0,
    val template: String? = null,
    val fallback: Boolean = false,
) {
    fun has(name: String) = name in slots || name in fixed
    fun value(name: String): Value? = slots[name]
    fun text(name: String): String? = slots[name]?.raw ?: fixed[name]
    fun key(name: String): String? = slots[name]?.key ?: fixed[name]
    fun keys(name: String): List<String> = slots[name]?.keys?.takeIf { it.isNotEmpty() } ?: listOfNotNull(key(name))
    fun num(name: String): Double? = slots[name]?.num ?: fixed[name]?.toDoubleOrNull()
    fun flag(name: String): Boolean = fixed[name] == "1" || fixed[name] == "true"

    override fun toString(): String = buildString {
        append(act)
        val parts = slots.map { (k, v) -> "$k=" + (v.keys.takeIf { it.size > 1 }?.joinToString("+") ?: v.key ?: v.app?.label ?: v.contact?.name ?: v.calc?.answer ?: v.num?.let { Calc.format(it) } ?: v.clock?.toString() ?: v.seconds?.let { "${it}s" } ?: v.moment?.at?.toString() ?: v.raw) } +
            fixed.map { (k, v) -> "$k=$v" }
        if (parts.isNotEmpty()) append(parts.joinToString(", ", "(", ")"))
    }
}

/** Finds the phrase in the [Phrasebook] that best explains what was said. */
class Matcher(private val dir: Directory, private val now: () -> LocalDateTime) {
    private val templates: List<Template> = Phrasebook.entries.flatMap { it.templates }
    private val byFirst: Map<String, List<Template>>
    private val anyFirst: List<Template>

    init {
        val map = HashMap<String, MutableList<Template>>()
        val any = ArrayList<Template>()
        for (t in templates) {
            val f = t.firstWords
            if (f == null) any += t else for (w in f) map.getOrPut(w) { ArrayList() } += t
        }
        byFirst = map
        anyFirst = any
    }

    /** The best reading of [toks] (one clause), or null when no phrase fits. */
    fun best(raw: String, toks: List<Tok>): Command? = Run(raw, toks).run()

    /** Every phrase that fits, best first (for tests and the debug screen). */
    fun ranked(raw: String, toks: List<Tok>, limit: Int = 5): List<Command> = Run(raw, toks, keepAll = true).let { r -> r.run(); r.all.sortedByDescending { it.score }.distinctBy { it.act to it.slots.keys }.take(limit) }

    private inner class Run(val raw: String, val toks: List<Tok>, val keepAll: Boolean = false) {
        val n = toks.size
        val words = toks.map { it.w }
        val tail = Words.fillerTail(words)
        val memo = HashMap<Long, Any>()
        val names = arrayOfNulls<String>(24)
        val vals = arrayOfNulls<Value>(24)
        var depth = 0
        var lits = 0
        var best: Command? = null
        var bestScore = Double.NEGATIVE_INFINITY
        val all = ArrayList<Command>()
        var budget = 0
        lateinit var current: Template

        fun run(): Command? {
            if (n == 0) return null
            val first = words[0]
            val candidates = (byFirst[first].orEmpty() + anyFirst).sortedBy { order[it] }
            for (t in candidates) {
                if (t.minWords > n) continue
                current = t
                budget = 30_000
                walk(t.els, 0, 0) { pos -> if (tail[pos]) consider(pos) }
            }
            return best
        }

        fun consider(pos: Int) {
            var s = lits * 1.0 + current.entry.priority + current.priority - 0.05 * (n - pos)
            for (d in 0 until depth) s += vals[d]!!.score
            if (s > bestScore + 1e-9 || keepAll) {
                val slots = LinkedHashMap<String, Value>()
                for (d in 0 until depth) slots[names[d]!!] = vals[d]!!
                val cmd = Command(current.entry.act, slots, current.fixed, Words.span(raw, toks, 0, n), s, current.source)
                if (keepAll) all += cmd
                if (s > bestScore + 1e-9) { bestScore = s; best = cmd }
            }
        }

        fun walk(els: List<Template.El>, i: Int, pos: Int, k: (Int) -> Unit) {
            if (--budget <= 0) return
            if (i == els.size) { k(pos); return }
            when (val e = els[i]) {
                is Template.Word -> if (pos < n && words[pos] == e.w) { lits++; walk(els, i + 1, pos + 1, k); lits-- }
                is Template.Slot -> {
                    val maxLen = minOf(e.kind.max, n - pos)
                    for (len in 1..maxLen) {
                        val v = value(e.kind, pos, pos + len) ?: continue
                        names[depth] = e.name; vals[depth] = v; depth++
                        walk(els, i + 1, pos + len, k)
                        depth--
                    }
                }
                is Template.Group -> {
                    for (alt in e.alts) walk(alt, 0, pos) { p -> walk(els, i + 1, p, k) }
                    if (e.optional) walk(els, i + 1, pos, k)
                }
            }
        }

        fun value(kind: Kind, from: Int, to: Int): Value? {
            val key = (kind.ordinal.toLong() shl 32) or (from.toLong() shl 16) or to.toLong()
            val cached = memo[key]
            if (cached != null) return cached as? Value
            val v = compute(kind, from, to)
            memo[key] = v ?: NONE
            return v
        }

        fun compute(kind: Kind, from: Int, to: Int): Value? {
            val ws = words.subList(from, to)
            val len = ws.size
            val raw0 = Words.span(raw, toks, from, to)
            fun v(score: Double) = Value(kind, raw0, ws, score, from, to)
            if (kind.free) {
                if (kind == Kind.LABEL && len > 8) return null
                // A place, song or label can't start or end with a joining word ("hi to", "and play").
                // Message text and searches can ("to bring the charger", "how to …").
                if (kind != Kind.TEXT && kind != Kind.QUERY && (ws.first() in edgeWords || ws.last() in edgeWords)) return null
                return v(0.3 + 0.02 * (len - 1))
            }
            if (kind.closed) {
                val keys = Vocab.lookupList(kind, ws) ?: return null
                // A listed word is worth about as much as a literal word, never more: a phrase written for
                // that exact word ("home screen") must beat a general one ("{page}").
                return v(len * 0.95 + 0.1).copy(key = keys.first(), keys = keys)
            }
            return when (kind) {
                Kind.APP -> dir.findApp(ws)?.let { (app, conf) -> v(len * nameScore(conf)).copy(app = app, key = app.pkg) }
                Kind.CONTACT -> contact(ws, from, to, raw0)
                Kind.NUMBER -> Numbers.parse(ws)?.let { v(len * 1.1).copy(num = it) }
                Kind.PERCENT -> percent(ws)?.let { v(len * 1.1).copy(num = it) }
                Kind.ORDINAL -> Numbers.ordinal(ws, strict = true)?.let { v(len * 1.05).copy(num = it.toDouble()) }
                Kind.TIME -> When.clock(ws)?.let { v(len * 1.05).copy(clock = it) }
                Kind.DURATION -> When.duration(ws)?.let { v(len * 1.05).copy(seconds = it) }
                Kind.WHEN -> When.moment(ws, now())?.let { v(len * 1.05).copy(moment = it) }
                Kind.URL -> if (len == 1 && looksUrl(ws[0])) v(1.5).copy(key = ws[0]) else null
                Kind.MATH -> Calc.parse(ws)?.let { v(len * 1.0 + 0.2).copy(calc = it, num = it.value) }
                Kind.MONEY -> money(ws)?.let { v(len * 1.1).copy(num = it) }
                else -> null
            }
        }

        fun contact(ws: List<String>, from: Int, to: Int, raw0: String): Value? {
            val len = ws.size
            if (len == 1 && ws[0].contains('@') && ws[0].contains('.')) {
                return Value(Kind.CONTACT, raw0, ws, 1.3, from, to, contact = ContactInfo(raw0, email = raw0), contactConf = 1.0)
            }
            val found = dir.findContacts(ws)
            if (found.isNotEmpty()) {
                val (c, conf) = found.first()
                val isNumber = ai.nexus.core.text.Numbers.phoneNumber(ws) != null
                val score = if (isNumber) 1.3 + 0.05 * len else len * nameScore(conf)
                return Value(Kind.CONTACT, raw0, ws, score, from, to, contact = c, contactConf = conf, key = c.name)
            }
            if (!dir.plausibleName(ws)) return null
            // Someone we don't have saved (a WhatsApp group, a new number's name). Prefer short names unless they were
            // said as Capitalised Names.
            var score = 0.45
            for (i in 1 until len) {
                val t = toks[from + i]
                val capital = raw.getOrNull(t.start)?.isUpperCase() == true
                score += if (capital) 0.04 else 0.005
            }
            return Value(Kind.CONTACT, raw0, ws, score, from, to, contact = null, contactConf = 0.0, key = raw0)
        }
    }

    private val order: Map<Template, Int> = templates.withIndex().associate { it.value to it.index }

    companion object {
        private val NONE = Any()

        /** An exact name is worth a little more than a literal word; a near miss ("lock" ≈ "Clock") is worth less. */
        fun nameScore(conf: Double) = if (conf >= 0.99) 1.15 else 0.3 + 0.6 * conf
        private val edgeWords = setOf("and", "to", "on", "saying", "that", "with", "then", "aur")
        private val tlds = Regex("""^(https?://)?(www\.)?[a-z0-9-]+(\.[a-z0-9-]+)*\.(com|in|org|net|co|io|ai|app|dev|me|tv|info|edu|gov|uk|us|xyz|store|shop|online|site|tech|co\.in|org\.in)(/\S*)?$""")
        fun looksUrl(w: String) = tlds.matches(w) && !w.contains('@')

        private val fractions = mapOf("half" to 50.0, "a half" to 50.0, "quarter" to 25.0, "a quarter" to 25.0, "three quarters" to 75.0, "three quarter" to 75.0, "full" to 100.0)

        fun percent(ws: List<String>): Double? {
            var w = ws
            if (w.isEmpty()) return null
            fractions[w.joinToString(" ")]?.let { return it }
            if (w.last() in setOf("percent", "%", "per", "pc", "percentage")) w = w.dropLast(1)
            val v = Numbers.parse(w) ?: return null
            return v.takeIf { it in 0.0..100.0 }
        }

        fun money(ws: List<String>): Double? {
            val cur = setOf("rupees", "rupee", "rs", "inr", "bucks", "rupaye", "rupaiye", "rupay", "₹", "dollars", "dollar", "usd")
            var w = ws
            var hasCur = false
            if (w.first().startsWith("₹") || w.first().startsWith("$")) { hasCur = true; w = listOf(w.first().drop(1)).filter { it.isNotEmpty() } + w.drop(1) }
            if (w.isNotEmpty() && w.first() in cur) { hasCur = true; w = w.drop(1) }
            if (w.isNotEmpty() && w.last() in cur) { hasCur = true; w = w.dropLast(1) }
            if (!hasCur || w.isEmpty()) return null
            return Numbers.parse(w)
        }
    }
}
