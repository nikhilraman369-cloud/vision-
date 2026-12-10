package ai.nexus.core.nlu

/**
 * Jarvis's own brain: it learns new ways of saying things and generalizes them, with no AI model.
 *
 * When you say something it didn't get ("yo hit up rahul with hi there") and then say it in a way it does
 * ("message rahul saying hi there"), it learns a *pattern*: the words both sentences share become slots.
 *   "yo hit up {1} with {2}"  →  "message {1} saying {2}"
 * From then on "yo hit up priya with see you at 9" just works. Patterns also match loosely (a word more,
 * a word less, a slightly different word), so it keeps getting better the more you use it.
 */
class Cortex {
    data class Rule(val from: List<String>, val to: List<String>, val learnedAt: Long, var uses: Int = 0) {
        val slots: Int get() = from.count { isSlot(it) }
        val literals: Int get() = from.count { !isSlot(it) }
        fun pattern() = from.joinToString(" ")
        fun output() = to.joinToString(" ")
    }

    private val rules = ArrayList<Rule>()
    /** Called when a rule is learned (to save it). */
    @Volatile var onLearn: ((Rule) -> Unit)? = null

    val size: Int get() = synchronized(rules) { rules.size }
    fun all(): List<Rule> = synchronized(rules) { rules.toList() }
    fun clear() = synchronized(rules) { rules.clear() }
    fun forget(pattern: String) = synchronized(rules) { rules.removeAll { it.pattern() == pattern } }

    /** Restore a saved rule ("pattern" → "output", slots written as {1}, {2}). */
    fun load(pattern: String, output: String, learnedAt: Long = 0L) = synchronized(rules) {
        val r = Rule(tokens(pattern), tokens(output), learnedAt)
        rules.removeAll { it.from == r.from }
        rules += r
    }

    /** [said] (not understood) means [meant] (understood). Returns the learned rule. */
    fun learn(said: String, meant: String, now: Long = System.currentTimeMillis()): Rule? {
        val a = tokens(said); val b = tokens(meant)
        if (a.isEmpty() || b.isEmpty() || a == b || a.size > 25 || b.size > 40) return null
        val aSlot = IntArray(a.size); val bSlot = IntArray(b.size)   // 0 = literal, k = slot k
        var k = 0
        while (k < 4) {
            var best: Triple<Int, Int, Int>? = null   // (start in a, start in b, length)
            for (i in a.indices) for (j in b.indices) {
                var n = 0
                while (i + n < a.size && j + n < b.size && aSlot[i + n] == 0 && bSlot[j + n] == 0 && a[i + n] == b[j + n]) n++
                if (n > 0 && (best == null || n > best.third)) best = Triple(i, j, n)
            }
            val (i, j, n) = best ?: break
            val run = a.subList(i, i + n)
            if (run.all { it in STOP }) {   // "the", "to" alone are never slots: keep them literal
                for (x in 0 until n) { aSlot[i + x] = -1; bSlot[j + x] = -1 }
                continue
            }
            // Two slots side by side are ambiguous ("{1} {2}"): keep this one literal instead.
            val adjacent = (i > 0 && aSlot[i - 1] > 0) || (i + n < a.size && aSlot[i + n] > 0)
            k++
            val mark = if (adjacent) -1 else k
            if (adjacent) k--
            for (x in 0 until n) { aSlot[i + x] = mark; bSlot[j + x] = mark }
        }
        // Number the slots in the order they appear in what was said: {1}, {2}, …
        val order = LinkedHashMap<Int, Int>()
        for (v in aSlot) if (v > 0 && v !in order) order[v] = order.size + 1
        for (i in aSlot.indices) if (aSlot[i] > 0) aSlot[i] = order.getValue(aSlot[i])
        for (i in bSlot.indices) if (bSlot[i] > 0) bSlot[i] = order[bSlot[i]] ?: -1
        val from = collapse(a, aSlot); val to = collapse(b, bSlot)
        // A pattern of only slots would match anything: refuse.
        if (from.none { !isSlot(it) }) return null
        val r = Rule(from, to, now)
        synchronized(rules) { rules.removeAll { it.from == r.from }; rules += r }
        onLearn?.invoke(r)
        return r
    }

    private fun collapse(words: List<String>, slot: IntArray): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < words.size) {
            if (slot[i] > 0) { val s = slot[i]; out += "{$s}"; while (i < words.size && slot[i] == s) i++ }
            else { out += words[i]; i++ }
        }
        return out
    }

    /** Rewrite [text] with the best learned pattern, or null. [fuzzy] also allows small differences. */
    fun rewrite(text: String, fuzzy: Boolean = true): String? {
        val t = tokens(text)
        if (t.isEmpty()) return null
        val list = all().sortedWith(compareByDescending<Rule> { it.literals }.thenByDescending { it.learnedAt })
        for (r in list) exact(r, t)?.let { caps -> r.uses++; return fill(r, caps) }
        if (!fuzzy) return null
        var best: Pair<Rule, Map<Int, List<String>>>? = null
        var bestCost = Int.MAX_VALUE
        for (r in list) {
            val (cost, caps) = loose(r.from, t) ?: continue
            val allowed = maxOf(1, r.literals / 3)
            if (cost <= allowed && cost < bestCost) { bestCost = cost; best = r to caps }
        }
        return best?.let { (r, caps) -> r.uses++; fill(r, caps) }
    }

    private fun fill(r: Rule, caps: Map<Int, List<String>>): String =
        r.to.flatMap { tok -> slotNo(tok)?.let { caps[it] ?: emptyList() } ?: listOf(tok) }.joinToString(" ")

    private fun exact(r: Rule, t: List<String>): Map<Int, List<String>>? {
        val rx = Regex("^" + r.from.joinToString(" ") { tok -> if (isSlot(tok)) "(.+?)" else Regex.escape(tok) } + "$")
        val m = rx.matchEntire(t.joinToString(" ")) ?: return null
        val nums = r.from.filter { isSlot(it) }.map { slotNo(it)!! }
        return nums.mapIndexed { idx, n -> n to m.groupValues[idx + 1].split(' ') }.toMap()
    }

    /** Edit-distance alignment where slots absorb one or more words for free. Returns (cost, captures). */
    private fun loose(p: List<String>, t: List<String>): Pair<Int, Map<Int, List<String>>>? {
        val memo = HashMap<Long, Pair<Int, Map<Int, List<String>>>?>()
        fun go(i: Int, j: Int): Pair<Int, Map<Int, List<String>>>? {
            val key = i.toLong() * 1000 + j
            if (memo.containsKey(key)) return memo[key]
            val res: Pair<Int, Map<Int, List<String>>>? = when {
                i == p.size && j == t.size -> 0 to emptyMap()
                i == p.size -> go(i, j + 1)?.let { (c, m) -> c + 1 to m }                // extra word in what was said
                isSlot(p[i]) -> {
                    var best: Pair<Int, Map<Int, List<String>>>? = null
                    for (end in j + 1..t.size) {
                        val rest = go(i + 1, end) ?: continue
                        if (best == null || rest.first < best.first) best = rest.first to (rest.second + (slotNo(p[i])!! to t.subList(j, end)))
                    }
                    best
                }
                j == t.size -> go(i + 1, j)?.let { (c, m) -> c + 1 to m }                 // a pattern word missing
                else -> listOfNotNull(
                    go(i + 1, j + 1)?.let { (c, m) -> (if (same(p[i], t[j])) c else c + 1) to m },
                    go(i, j + 1)?.let { (c, m) -> c + 1 to m },
                    go(i + 1, j)?.let { (c, m) -> c + 1 to m },
                ).minByOrNull { it.first }
            }
            memo[key] = res
            return res
        }
        return go(0, 0)
    }

    private fun same(a: String, b: String) = a == b || (a.length > 3 && b.length > 3 && Fuzzy.similarity(a, b) >= 0.8)

    companion object {
        private val STOP = setOf("the", "a", "an", "to", "on", "in", "of", "my", "me", "and", "is", "it", "for", "with", "at", "i", "you", "please", "now", "so", "just", "that", "this")
        fun isSlot(t: String) = t.length >= 3 && t.startsWith("{") && t.endsWith("}")
        private fun slotNo(t: String) = if (isSlot(t)) t.substring(1, t.length - 1).toIntOrNull() else null
        fun tokens(s: String): List<String> = Regex("\\{\\d+\\}|[^\\s]+").findAll(
            s.lowercase().replace(Regex("[^a-z0-9{}'\\s]"), " ").replace(Regex("\\s+"), " ").trim(),
        ).map { it.value }.toList()
    }
}

/** Matching names by how they sound: "Vansika", "Wanshika" and "Vanshika" are the same person. */
object Phonetic {
    fun key(name: String): String {
        var s = name.lowercase().replace(Regex("[^a-z ]"), "")
        val subs = listOf("sch" to "s", "sh" to "s", "ch" to "c", "ph" to "f", "kh" to "k", "gh" to "g", "th" to "t", "dh" to "d", "bh" to "b",
            "w" to "v", "z" to "j", "q" to "k", "ck" to "k", "x" to "ks", "ee" to "i", "oo" to "u", "aa" to "a", "ii" to "i", "ou" to "u", "y " to "i ")
        for ((a, b) in subs) s = s.replace(a, b)
        s = s.replace(Regex("y$"), "i").replace(Regex("(.)\\1+"), "$1").replace(Regex("(?<=[^aeiou ])h"), "")
        return s.trim()
    }

    /** 0..1: how alike two names sound. */
    fun similarity(a: String, b: String): Double = maxOf(Fuzzy.similarity(key(a), key(b)), Fuzzy.similarity(a.lowercase(), b.lowercase()))
}
