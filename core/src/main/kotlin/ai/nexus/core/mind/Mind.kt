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
    /** The words that say when, if it isn't now: "… in 30 minutes". */
    val wait: Span? = null,
    /** What to write when it was put right halfway ("at 5, no, 6") and so isn't all in one piece. */
    val text: String? = null,
) {
    fun slot(name: String): Span? = slots.firstOrNull { it.slot == name }

    /** The same step, [n] words further on. */
    fun moved(n: Int): Part {
        fun Span.moved() = copy(from = from + n, to = to + n)
        return copy(slots = slots.map { it.moved() }, from = from + n, to = to + n, wait = wait?.moved())
    }

    /** The step without the words that say when. */
    val own: Part get() {
        val w = wait ?: return this
        return if (w.from <= from && w.to in from + 1 until to) copy(from = w.to, wait = null)
            else if (w.to >= to && w.from in from + 1 until to) copy(to = w.from, wait = null) else copy(wait = null)
    }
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
        val r = Reading(text, words, if (words.isEmpty()) emptyList() else calledOff(tillThen(secondLook(steps(words), words), words), words))
        recent[text] = r
        return r
    }

    /** The steps in [words] as the model marks them. */
    private fun steps(words: List<Spoken>): List<Part> {
        // The model takes about 120 pieces at once. Very long talk keeps its end, where the news is.
        var from = 0
        val ws = unfilled(words.map { it.w })
        var coded = pieces.encode(ws)
        while (coded.ids.size > MAX) { from += 8; coded = pieces.encode(ws.drop(from)) }
        return parts(net.run(coded.ids, coded.first), words, from)
    }

    /** "Let's say, open YouTube": a way to begin, and nothing to say to anybody. */
    private fun unfilled(ws: List<String>): List<String> = ws.mapIndexed { i, w ->
        if ((w == "let's" || w == "lets") && ws.getOrNull(i + 1) == "say") "okay" else if (w == "say" && i > 0 && (ws[i - 1] == "let's" || ws[i - 1] == "lets")) "so" else w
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
        // An "and" at the end leads to what comes next and has no say in what this step is. "See you then" keeps its "then".
        for (g in groups) while (g.size > 1 && words[g.last() + offset].w.let { it in ands || it in joins && labels.tags[best(m.slot, g.last(), tags)] == "O" }) g.removeAt(g.size - 1)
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

    /**
     * Where the whole sentence leaves a doubt, the words are read once more by themselves: a step the model wasn't sure
     * of, and a step with an "and" in the middle ("go home and open Settings"), which is two if both halves are commands.
     */
    private fun secondLook(found: List<Part>, words: List<Spoken>): List<Part> = found.flatMap { p ->
        val and = (p.from + 1 until p.to - 1).firstOrNull { i -> words[i].w in joins && p.slots.none { i >= it.from && i < it.to } }
        val listed = and != null && p.slots.any { a -> a.to <= and && p.slots.any { b -> b.from > and && b.slot == a.slot } }
        if (and != null && !listed) {
            var next = and
            while (next < p.to - 1 && words[next].w in joins) next++
            val a = alone(words, p.from, and)
            val b = alone(words, next, p.to)
            if (a != null && b != null) return@flatMap a + b
        }
        // "take a screenshot and …": whatever comes now, the screenshot is a whole command.
        val linked = p.more > 0.5f && p.to < words.size && words[p.to].w in joins
        val doubt = found.size > 1 && p.sure < 0.8f && p.more < 0.5f
        if (linked || doubt) alone(words, p.from, p.to)?.takeIf { it.minOf { s -> s.sure } >= 0.9f } ?: listOf(p) else listOf(p)
    }

    /** The words from [from] to [to] read by themselves, if they are complete commands beyond doubt. The last one spoken may still grow. */
    private fun alone(words: List<Spoken>, from: Int, to: Int): List<Part>? = steps(words.subList(from, to))
        .takeIf { ps -> ps.isNotEmpty() && ps.all { it.intent != "none" && it.sure >= 0.75f && (it.more <= 0.5f || to == words.size && it === ps.last()) && whole(it) } }
        ?.map { p -> p.copy(slots = p.slots.map { it.copy(from = it.from + from, to = it.to + from) }, from = p.from + from, to = p.to + from) }

    private fun whole(p: Part): Boolean = labels.need[labels.intents.indexOf(p.intent)].let { n -> n == null || p.slots.any { it.slot == n } }

    /** "tell Mom I'll be back then": as long as nothing follows, the "then" is part of the message. */
    private fun tillThen(found: List<Part>, words: List<Spoken>): List<Part> {
        val p = found.lastOrNull() ?: return found
        val end = words.size - 1
        if (p.to != end || end < 1 || words[end].w != "then" || words[end - 1].w in joins) return found
        val said = p.slots.lastOrNull()?.takeIf { it.slot == "TEXT" && it.to == end } ?: return found
        return found.dropLast(1) + p.copy(slots = p.slots.dropLast(1) + said.copy(to = words.size), to = words.size)
    }

    /** "text Rahul I'll be late … no, cancel": the end calls the rest off, however much it sounds like part of the message. */
    private fun calledOff(found: List<Part>, words: List<Spoken>): List<Part> {
        val (at, sorry) = callOff(words) ?: return found
        // "tell Rahul never mind" is a message.
        if (!sorry && found.any { p -> p.slots.any { it.slot == "TEXT" && it.from >= at } }) return found
        return found.filter { it.from < at }.map { p ->
            if (p.to <= at) p else p.copy(more = 0f, slots = p.slots.filter { it.from < at }.map { it.copy(to = minOf(it.to, at)) }, to = at)
        } + Part("cancel", 1f, 0f, emptyList(), at, words.size)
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
        // "text Rahul and Priya I'm on my way": the same text to each of them.
        val people = p.slots.filter { it.slot == "CONTACT" && it.to <= said.from }
        if (people.size > 1 && people.zipWithNext().all { (a, b) -> (a.to until b.from).all { words[it].w in joins } }) return people.mapIndexed { i, c ->
            p.copy(slots = p.slots.filter { it.slot != "CONTACT" || it == c }, from = if (i == 0) p.from else c.from, to = if (i == people.size - 1) p.to else c.to)
        }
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

        private val ands = setOf("and", "aur")

        /** Words that only join two steps. */
        internal val joins = ands + setOf("then", "phir", "fir")

        /** Second thoughts at the very end of a message: "… no wait". Nothing goes out after these. */
        private val doubts = setOf("no wait", "wait no", "oh wait", "actually wait", "actually no", "sorry wait", "wait wait", "no no wait", "hold on", "nahi ruko", "ruko ruko", "no ruko")

        internal fun doubtful(words: List<String>): Boolean = (2..3).any { words.size > it && words.takeLast(it).joinToString(" ") in doubts }

        /** Ways to call everything off that can't be mistaken for the end of a message. */
        private val off = setOf(
            "never mind", "nevermind", "scratch that", "cancel that", "cancel the message", "cancel this message", "cancel that message", "cancel message",
            "don't send it", "don't send that", "don't send this", "dont send it", "do not send it", "do not send that", "mat bhejo", "mat bhejna", "cancel everything",
        )

        /** Ways that count after a "no" or "wait". */
        private val offAfter = off + setOf(
            "cancel", "cancel it", "cancel this", "forget it", "forget that", "leave it", "leave that", "don't", "don't send", "dont send", "do not send", "don't do that", "don't do it",
            "delete it", "delete that", "delete this", "rehne do", "rehne de", "jaane do", "jane do", "chhodo", "chodo", "cancel karo", "cancel kar do", "cancel kardo", "mat bhej", "mat karo",
        )

        /** Words on the way to calling it off. */
        private val hesitant = regret + setOf("uh", "um", "hmm", "oh", "please", "just", "ok", "okay", "no", "arre", "yaar", "hold", "on")

        /** Where the words that call everything off begin, if the sentence ends in such words, and whether a "no" or "wait" leads to them. */
        internal fun callOff(words: List<Spoken>): Pair<Int, Boolean>? {
            for (k in minOf(4, words.size) downTo 1) {
                val said = words.subList(words.size - k, words.size).joinToString(" ") { it.w }
                if (said !in offAfter) continue
                var from = words.size - k
                while (from > 0 && words[from - 1].w in hesitant) from--
                val sorry = (from until words.size - k).any { words[it].w in regret }
                if (sorry || said in off || from == 0) return from to sorry
            }
            return null
        }

        const val MAX = 120
        /** How likely a word must be to stand in for a slot the model left out. */
        private const val HINT = 0.12f
        private val places = setOf("in", "on", "from", "inside", "using", "with", "via", "through", "of")
        /** Steps that come in rows without their verb: "open WhatsApp, YouTube, Play Store". */
        private val each = setOf("open", "close", "install", "update", "uninstall", "on", "off", "toggle")
        private val long = setOf("TEXT", "QUERY", "WHEN", "DUR")
    }
}
