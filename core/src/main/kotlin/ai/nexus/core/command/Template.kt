package ai.nexus.core.command

/**
 * One way of saying a command, e.g. `(open|launch) [the] {app} [app]`.
 *
 *  - `word`        must be said
 *  - `(a|b c)`     one of the choices
 *  - `[a|b]`       optional, any one of the choices
 *  - `{kind}`      a slot (see [Kind]); `{name:kind}` names it
 *  - `=> k=v,k2=v2` fixed values the command gets when this way is used
 */
class Template(val source: String, val entry: Entry) {
    sealed class El
    class Word(val w: String) : El()
    class Slot(val name: String, val kind: Kind) : El()
    class Group(val alts: List<List<El>>, val optional: Boolean) : El()

    val els: List<El>
    val fixed: Map<String, String>

    /** Extra weight for this way of saying it (`=> prio=-0.3`), on top of the entry's priority. */
    val priority: Double

    init {
        val parts = source.split("=>")
        els = Parser(parts[0].trim()).parseAll()
        val all = if (parts.size > 1) parts[1].split(',').map { it.trim() }.filter { it.isNotEmpty() }.associate {
            val (k, v) = it.split('=', limit = 2); k.trim() to v.trim()
        } else emptyMap()
        priority = all["prio"]?.toDouble() ?: 0.0
        fixed = all - "prio"
        require(els.isNotEmpty()) { "empty template: $source" }
    }

    /** The fewest words this way can be said in. */
    val minWords: Int = minLen(els)

    /** Words the phrase can start with, or null when it can start with a slot. */
    val firstWords: Set<String>? = firstOf(els)

    val slotNames: Set<String> by lazy { buildSet { collect(els, this) } }

    private fun collect(list: List<El>, into: MutableSet<String>) {
        for (e in list) when (e) {
            is Slot -> into += e.name
            is Group -> e.alts.forEach { collect(it, into) }
            is Word -> {}
        }
    }

    private fun minLen(list: List<El>): Int = list.sumOf { e ->
        when (e) {
            is Word -> 1
            is Slot -> 1
            is Group -> if (e.optional) 0 else e.alts.minOf { minLen(it) }
        }
    }

    private fun firstOf(list: List<El>): Set<String>? {
        val out = HashSet<String>()
        for (e in list) {
            when (e) {
                is Word -> { out += e.w; return out }
                is Slot -> return null
                is Group -> {
                    for (alt in e.alts) {
                        if (alt.isEmpty()) continue
                        val f = firstOf(alt) ?: return null
                        out += f
                        if (minLen(alt) == 0) return null
                    }
                    if (!e.optional && e.alts.none { minLen(it) == 0 }) return out
                }
            }
        }
        return null
    }

    private class Parser(val s: String) {
        var i = 0
        fun parseAll(): List<El> {
            val r = seq()
            require(i >= s.length) { "unexpected '${s[i]}' at $i in: $s" }
            return r
        }

        private fun seq(): List<El> {
            val out = ArrayList<El>()
            while (true) {
                skipSpaces()
                if (i >= s.length) return out
                when (s[i]) {
                    '|', ')', ']' -> return out
                    '(' -> { i++; out += Group(alts(')'), optional = false) }
                    '[' -> { i++; out += Group(alts(']'), optional = true) }
                    '{' -> {
                        val end = s.indexOf('}', i)
                        require(end > i) { "unclosed { in: $s" }
                        val body = s.substring(i + 1, end)
                        i = end + 1
                        val (name, kind) = if (':' in body) body.substringBefore(':') to body.substringAfter(':') else body to body
                        out += Slot(name, Kind.of(kind))
                    }
                    else -> {
                        val start = i
                        while (i < s.length && s[i] !in " |()[]{}") i++
                        out += Word(s.substring(start, i))
                    }
                }
            }
        }

        private fun alts(close: Char): List<List<El>> {
            val list = ArrayList<List<El>>()
            while (true) {
                list += seq()
                require(i < s.length) { "unclosed group in: $s" }
                when (s[i]) {
                    '|' -> i++
                    close -> { i++; return list }
                    else -> error("expected '|' or '$close' at $i in: $s")
                }
            }
        }

        private fun skipSpaces() { while (i < s.length && s[i] == ' ') i++ }
    }

    /** Human-readable form for the guide: "open / launch  [the]  ‹app›". */
    fun pretty(): String = prettyList(els).replace(Regex(" +"), " ").trim()

    private fun prettyList(list: List<El>): String = list.joinToString(" ") { e ->
        when (e) {
            is Word -> e.w
            is Slot -> "‹" + slotLabel(e) + "›"
            is Group -> {
                val inner = e.alts.joinToString(" / ") { prettyList(it) }
                if (e.optional) "[$inner]" else if (e.alts.size > 1) "($inner)" else inner
            }
        }
    }

    /** All the concrete word sequences (slots as ‹kind›), for counting distinct phrasings. */
    fun expansions(limit: Int = 100_000): Sequence<String> = sequence {
        val acc = ArrayList<String>()
        suspend fun SequenceScope<String>.go(list: List<El>, idx: Int, rest: List<Pair<List<El>, Int>>) {
            if (idx >= list.size) {
                if (rest.isEmpty()) { yield(acc.joinToString(" ")); return }
                val (l, k) = rest.last()
                go(l, k, rest.dropLast(1))
                return
            }
            when (val e = list[idx]) {
                is Word -> { acc += e.w; go(list, idx + 1, rest); acc.removeAt(acc.size - 1) }
                is Slot -> { acc += "‹" + slotLabel(e) + "›"; go(list, idx + 1, rest); acc.removeAt(acc.size - 1) }
                is Group -> {
                    if (e.optional) go(list, idx + 1, rest)
                    for (alt in e.alts) go(alt, 0, rest + (list to idx + 1))
                }
            }
        }
        go(els, 0, emptyList())
    }.take(limit)

    override fun toString(): String = source

    companion object {
        fun slotLabel(s: Slot): String = when (s.kind) {
            Kind.APP -> "app"; Kind.CONTACT -> "name or number"; Kind.TEXT -> "message"; Kind.QUERY -> "anything"
            Kind.SONG -> "song / artist"; Kind.PLACE -> "place"; Kind.LABEL -> "what's on screen"; Kind.ITEM -> "item"
            Kind.NUMBER -> "number"; Kind.PERCENT -> "number"; Kind.TIME -> "time"; Kind.DURATION -> "how long"
            Kind.WHEN -> "when"; Kind.ORDINAL -> "first / second / last"; Kind.URL -> "website"; Kind.MATH -> "sum"
            Kind.MONEY -> "amount"; Kind.SETTING -> "setting"; Kind.PAGE -> "settings page"; Kind.SITE -> "site / app"
            Kind.MSGAPP -> "WhatsApp / SMS / Telegram"; Kind.MUSICAPP -> "Spotify / YouTube Music / YouTube"
            Kind.DIR -> "up / down / left / right"; Kind.STREAM -> "media / ring / alarm"; Kind.LANG -> "language"
            Kind.ONOFF -> "on / off"; Kind.RINGER -> "silent / vibrate / normal"; Kind.TRAVEL -> "car / bike / walking / bus"
            Kind.BUTTON -> "like / subscribe / follow / save…"; Kind.AI -> "ChatGPT / Gemini / Claude"
        }.let { if (s.name != s.kind.name.lowercase() && s.name !in Kind.names) s.name else it }
    }
}
