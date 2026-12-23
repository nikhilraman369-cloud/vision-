package ai.nexus.core.mind

import kotlin.math.exp

/** Runs the language model. On the phone this is ONNX Runtime; tests run the same model file on a PC. */
fun interface Net {
    fun run(ids: IntArray, first: IntArray): Marks
}

/** The model's scores for every word, laid out word after word: step mark, slot tag, and what to do. */
class Marks(val seg: FloatArray, val slot: FloatArray, val intent: FloatArray)

/** The words the model was trained to answer with, in its own order, and what each intent can't do without. */
class Labels(val intents: List<String>, val tags: List<String>, needs: Map<String, String> = emptyMap()) {
    val more: Int = intents.indexOf("more")
    /** For every intent the kind of slot it makes no sense without ("open" what?), if there is exactly one. */
    val need: List<String?> = intents.map { needs[it] }

    companion object {
        /** labels.txt: the intents on the first line, the slot tags on the second, "intent:SLOT" pairs on the third. */
        fun parse(text: String): Labels = text.trim().lines().map { it.trim().split(' ') }.let { l ->
            Labels(l[0], l[1], l.getOrNull(2).orEmpty().filter { ':' in it }.associate { it.substringBefore(':') to it.substringAfter(':') })
        }
    }
}

/** Some words of a step that fill a slot ("APP" = words 1 to 2). [to] is exclusive. */
data class Span(val slot: String, val from: Int, val to: Int)

/** One step the model found: what to do, with which words, and how sure it is. */
data class Part(
    val intent: String,
    /** How sure the model is of [intent], once it is certain the step is finished. */
    val sure: Float,
    /** How likely it is that this step isn't finished yet ("remind me to …"). */
    val more: Float,
    val slots: List<Span>,
    val from: Int,
    val to: Int,
) {
    fun slot(name: String): Span? = slots.firstOrNull { it.slot == name }
}

/** A transcript as the model read it. */
class Reading(val text: String, val words: List<Spoken>, val parts: List<Part>) {
    /** The transcript's own words from [from] up to [to], with their capitals. */
    fun said(from: Int, to: Int): String = if (from >= to) "" else text.substring(words[from].start, words[to - 1].end)
}

/** The language model: a sentence in, steps out. One pass reads the whole sentence, however many steps it has. */
class Mind(private val net: Net, private val pieces: Pieces, private val labels: Labels) {
    private val tags = labels.tags.size
    private val intents = labels.intents.size
    private val recent = object : LinkedHashMap<String, Reading>(16, 0.75f, true) {
        override fun removeEldestEntry(e: Map.Entry<String, Reading>) = size > 12
    }

    @Synchronized
    fun read(text: String): Reading {
        recent[text]?.let { return it }
        val words = Speech.words(text)
        val r = if (words.isEmpty()) Reading(text, words, emptyList()) else {
            // The model takes about 120 pieces at once. Very long talk keeps its end, where the news is.
            var from = 0
            var coded = pieces.encode(words.map { it.w })
            while (coded.ids.size > MAX) { from += 8; coded = pieces.encode(words.drop(from).map { it.w }) }
            val marks = net.run(coded.ids, coded.first)
            Reading(text, words, parts(marks, words, from))
        }
        recent[text] = r
        return r
    }

    private fun best(a: FloatArray, row: Int, n: Int): Int {
        var k = 0
        for (i in 1 until n) if (a[row * n + i] > a[row * n + k]) k = i
        return k
    }

    private fun parts(m: Marks, words: List<Spoken>, offset: Int): List<Part> {
        val n = words.size - offset
        // Words of a step can have "please" or "um" between them, so a step is a list of words, not one stretch.
        val groups = ArrayList<MutableList<Int>>()
        for (i in 0 until n) when (best(m.seg, i, 3)) {
            1 -> groups += mutableListOf(i)
            2 -> if (groups.isEmpty()) groups += mutableListOf(i) else groups.last() += i
        }
        return groups.flatMap { g ->
            val sum = FloatArray(intents)
            for (i in g) for (k in 0 until intents) sum[k] += m.intent[i * intents + k]
            var top = Float.NEGATIVE_INFINITY
            for (k in 0 until intents) { sum[k] /= g.size; if (sum[k] > top) top = sum[k] }
            var total = 0.0
            for (k in 0 until intents) total += exp((sum[k] - top).toDouble())
            val more = if (labels.more < 0) 0.0 else exp((sum[labels.more] - top).toDouble()) / total
            var k = -1
            for (j in 0 until intents) if (j != labels.more && (k < 0 || sum[j] > sum[k])) k = j
            val sure = exp((sum[k] - top).toDouble()) / total / (1.0 - more).coerceAtLeast(1e-6)
            val slots = ArrayList<Span>()
            for (i in g) {
                val t = labels.tags[best(m.slot, i, tags)]
                if (t == "O") continue
                val kind = t.substring(2)
                val w = i + offset
                // A step names each thing once, so pieces of the same kind next to each other are one thing. In a
                // time or a text even a single unmarked word between them belongs to it.
                val before = slots.lastOrNull()
                val gap = if (kind in long) 1 else 0
                if (before != null && before.slot == kind && w - before.to <= gap) slots[slots.size - 1] = before.copy(to = w + 1)
                else slots += Span(kind, w, w + 1)
            }
            val need = labels.need[k]
            if (need != null && slots.none { it.slot == need }) likeliest(m, g, need, offset)?.let { slots += it }
            val part = Part(labels.intents[k], sure.toFloat(), more.toFloat(), slots, g.first() + offset, g.last() + offset + 1)
            if (need != null && part.intent in each && slots.count { it.slot == need } > 1) apart(part, need, words) else mended(part, words).flatMap { perPerson(it, words) }
        }
    }

    /** "open" has to open something: the words most likely to be it, when the model marked none for sure. */
    private fun likeliest(m: Marks, g: List<Int>, kind: String, offset: Int): Span? {
        val b = labels.tags.indexOf("B-$kind")
        val i = labels.tags.indexOf("I-$kind")
        fun chance(w: Int): Float {
            var top = Float.NEGATIVE_INFINITY
            for (t in 0 until tags) top = maxOf(top, m.slot[w * tags + t])
            var all = 0f
            for (t in 0 until tags) all += exp(m.slot[w * tags + t] - top)
            return (exp(m.slot[w * tags + b] - top) + exp(m.slot[w * tags + i] - top)) / all
        }
        val at = g.maxBy { chance(it) }
        if (chance(at) < HINT) return null
        var from = g.indexOf(at)
        var to = from + 1
        while (from > 0 && g[from - 1] == g[from] - 1 && chance(g[from - 1]) >= HINT) from--
        while (to < g.size && g[to] == g[to - 1] + 1 && chance(g[to]) >= HINT) to++
        return Span(kind, g[from] + offset, g[to - 1] + offset + 1)
    }

    /** "open WhatsApp open YouTube open Play Store" said in one breath: one step for each. */
    private fun apart(p: Part, kind: String, words: List<Spoken>): List<Part> {
        val things = p.slots.filter { it.slot == kind }
        // "open Facebook in Chrome" is one thing in a place.
        if (things.drop(1).any { words[it.from - 1].w in places }) return listOf(p)
        return things.mapIndexed { i, t ->
            val from = if (i == 0) p.from else things[i - 1].to
            val to = if (i == things.size - 1) p.to else t.to
            p.copy(more = if (i == things.size - 1) p.more else 0f, slots = p.slots.filter { it.from >= from && it.to <= to }, from = from, to = to)
        }
    }

    /** "call Mom no call Dad", "navigate to work wait home": the correction is a step of its own, and takes the first one's place. */
    private fun mended(p: Part, words: List<Spoken>): List<Part> {
        for (k in 1 until p.slots.size) {
            val a = p.slots[k - 1]
            val b = p.slots[k]
            if (a.slot != b.slot || a.slot in long && a.slot != "QUERY") continue
            val at = (a.to until b.from).firstOrNull { words[it].w in regret } ?: continue
            var from = at
            while (from < b.from && (words[from].w in regret || words[from].w == "i" || words[from].w == "mean")) from++
            return listOf(p.copy(more = 0f, slots = p.slots.take(k), to = at)) + mended(p.copy(slots = p.slots.drop(k), from = from), words)
        }
        return listOf(p)
    }

    /** "tell Neha I'll call later and tell Rahul the meeting moved": another person and another text make another message. */
    private fun perPerson(p: Part, words: List<Spoken>): List<Part> {
        val said = p.slots.firstOrNull { it.slot == "TEXT" } ?: return listOf(p)
        val next = p.slots.firstOrNull { it.slot == "CONTACT" && it.from >= said.to } ?: return listOf(p)
        if (p.slots.none { it.slot == "CONTACT" && it.to <= said.from } || p.slots.none { it.slot == "TEXT" && it.from >= next.to }) return listOf(p)
        var from = said.to
        while (from < next.from && words[from].w in links) from++
        return listOf(p.copy(more = 0f, slots = p.slots.filter { it.to <= said.to }, to = said.to)) +
            perPerson(p.copy(slots = p.slots.filter { it.from >= from }, from = from), words)
    }

    companion object {
        /** Words that start the next step. */
        internal val links = setOf("and", "then", "after", "next", "also", "aur", "phir", "fir", "uske", "or", "followed", "finally", "lastly", "plus")

        /** Words that take back what was just said. */
        internal val regret = setOf("no", "wait", "sorry", "actually", "nahi", "nahin", "ruko", "oops", "instead", "scratch")

        const val MAX = 120
        /** How likely a word must be to stand in for a slot the model left out. */
        private const val HINT = 0.12f
        private val places = setOf("in", "on", "from", "inside", "using", "with", "via", "through", "of")
        /** Steps that come in rows without their verb: "open WhatsApp, YouTube, Play Store". */
        private val each = setOf("open", "close", "install", "update", "uninstall", "on", "off", "toggle")
        private val long = setOf("TEXT", "QUERY", "WHEN", "DUR")
    }
}
