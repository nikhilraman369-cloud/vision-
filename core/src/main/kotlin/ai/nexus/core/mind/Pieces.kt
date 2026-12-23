package ai.nexus.core.mind

import java.text.Normalizer

/** One spoken word: [w] is what the model reads, [start] and [end] say where it sits in the transcript. */
data class Spoken(val w: String, val start: Int, val end: Int)

/** Cuts a transcript into words exactly the way the model's training data was cut (tools/brain/data.py). */
object Speech {
    private const val LEFT = "\"'([{<*“”‘’.,;:!?-–—…"
    private const val RIGHT = "\"')]}>*“”‘’.,;:!?-–—…"

    fun words(raw: String): List<Spoken> {
        val out = ArrayList<Spoken>()
        var i = 0
        while (i < raw.length) {
            if (raw[i].isWhitespace()) { i++; continue }
            var j = i
            while (j < raw.length && !raw[j].isWhitespace()) j++
            var a = i
            var b = j
            while (a < b && raw[a] in LEFT) a++
            while (b > a && raw[b - 1] in RIGHT) b--
            if (b > a) {
                var w = raw.substring(a, b).lowercase().replace('’', '\'')
                if (w == "a.m" || w == "p.m") w = w[0] + "m"
                out += Spoken(w, a, b)
            }
            i = j
        }
        return out
    }
}

/** What the model takes in: word-piece ids, and where each word's first piece is. */
class Coded(val ids: IntArray, val first: IntArray)

/** BERT word pieces (tools/brain/tok.py is the same thing in Python; a test compares the two). */
class Pieces(vocab: List<String>) {
    private val ids = HashMap<String, Int>(vocab.size * 2).also { m -> vocab.forEachIndexed { i, w -> m[w] = i } }
    private val unk = ids.getValue("[UNK]")
    private val cls = ids.getValue("[CLS]")
    private val sep = ids.getValue("[SEP]")
    private val cache = object : LinkedHashMap<String, IntArray>(256, 0.75f, true) {
        override fun removeEldestEntry(e: Map.Entry<String, IntArray>) = size > 2000
    }

    private fun isPunct(c: Char): Boolean = c in '!'..'/' || c in ':'..'@' || c in '['..'`' || c in '{'..'~' || when (Character.getType(c).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
        Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION -> true
        else -> false
    }

    @Synchronized
    fun word(w: String): IntArray = cache.getOrPut(w) {
        val plain = Normalizer.normalize(w, Normalizer.Form.NFD).filter { Character.getType(it).toByte() != Character.NON_SPACING_MARK }
        val out = ArrayList<Int>()
        var i = 0
        while (i < plain.length) {
            if (isPunct(plain[i])) { piece(plain.substring(i, i + 1), out); i++; continue }
            var j = i
            while (j < plain.length && !isPunct(plain[j])) j++
            piece(plain.substring(i, j), out)
            i = j
        }
        if (out.isEmpty()) out += unk
        out.toIntArray()
    }

    private fun piece(part: String, out: MutableList<Int>) {
        val from = out.size
        var i = 0
        while (i < part.length) {
            var j = part.length
            var id = -1
            while (j > i) {
                id = ids[(if (i > 0) "##" else "") + part.substring(i, j)] ?: -1
                if (id >= 0) break
                j--
            }
            if (id < 0) { while (out.size > from) out.removeAt(out.size - 1); out += unk; return }
            out += id
            i = j
        }
    }

    fun encode(words: List<String>): Coded {
        val all = ArrayList<Int>(words.size * 2 + 2)
        val first = IntArray(words.size)
        all += cls
        words.forEachIndexed { k, w -> first[k] = all.size; for (p in word(w)) all += p }
        all += sep
        return Coded(all.toIntArray(), first)
    }
}
