package ai.nexus.core.mind

import kotlin.math.exp

/** Runs the language model. On the phone this is ONNX Runtime; tests run the same model file on a PC. */
fun interface Net {
    fun run(ids: IntArray, first: IntArray): Marks
}

/** The model's scores for every word, laid out word after word: step mark, slot tag, and what to do. */
class Marks(val seg: FloatArray, val slot: FloatArray, val intent: FloatArray)

/** The words the model was trained to answer with, in its own order. */
class Labels(val intents: List<String>, val tags: List<String>) {
    val more: Int = intents.indexOf("more")

    companion object {
        /** labels.txt: the intents on the first line, the slot tags on the second. */
        fun parse(text: String): Labels = text.trim().lines().let { Labels(it[0].trim().split(' '), it[1].trim().split(' ')) }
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
            Reading(text, words, parts(marks, words.size - from, from))
        }
        recent[text] = r
        return r
    }

    private fun best(a: FloatArray, row: Int, n: Int): Int {
        var k = 0
        for (i in 1 until n) if (a[row * n + i] > a[row * n + k]) k = i
        return k
    }

    private fun parts(m: Marks, n: Int, offset: Int): List<Part> {
        // Words of a step can have "please" or "um" between them, so a step is a list of words, not one stretch.
        val groups = ArrayList<MutableList<Int>>()
        for (i in 0 until n) when (best(m.seg, i, 3)) {
            1 -> groups += mutableListOf(i)
            2 -> if (groups.isEmpty()) groups += mutableListOf(i) else groups.last() += i
        }
        return groups.map { g ->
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
            Part(labels.intents[k], sure.toFloat(), more.toFloat(), slots, g.first() + offset, g.last() + offset + 1)
        }
    }

    companion object {
        const val MAX = 120
        private val long = setOf("TEXT", "QUERY", "WHEN", "DUR")
    }
}
