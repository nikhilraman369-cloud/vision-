package ai.nexus.core.voice

/**
 * SentencePiece-style BPE encoder for the offline keyword spotter: turns any phrase ("HEY JARVIS", a name)
 * into the model's tokens ("▁HE Y ▁JA R VI S"), so new wake phrases and names work without retraining.
 * [vocab] lines are "piece<TAB>score" (exported from the model's bpe.model).
 */
class BpeTokenizer(vocab: List<String>) {
    private val score = HashMap<String, Float>()

    init {
        for (l in vocab) {
            val p = l.split('\t')
            if (p.size == 2 && !p[0].startsWith("<")) p[1].toFloatOrNull()?.let { score[p[0]] = it }
        }
    }

    val size: Int get() = score.size

    /** Tokens for [text] (letters and apostrophes; upper-cased), or empty if nothing is encodable. */
    fun encode(text: String): List<String> {
        val words = text.uppercase().replace(Regex("[^A-Z' ]"), " ").split(' ').filter { it.isNotBlank() }
        val out = ArrayList<String>()
        for (w in words) out += encodeWord(w)
        return out
    }

    /** The model is a SentencePiece *unigram* model: the best split is the one with the highest total score (Viterbi). */
    private fun encodeWord(w: String): List<String> {
        val s = "▁$w"
        val n = s.length
        val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val from = IntArray(n + 1) { -1 }
        best[0] = 0.0
        for (i in 0 until n) {
            if (best[i] == Double.NEGATIVE_INFINITY) continue
            var matched = false
            for (j in i + 1..minOf(n, i + maxLen)) {
                val sc = score[s.substring(i, j)] ?: continue
                matched = true
                if (best[i] + sc > best[j]) { best[j] = best[i] + sc; from[j] = i }
            }
            // A character the vocabulary doesn't know: skip it with a heavy penalty.
            if (!matched && best[i] - 20.0 > best[i + 1]) { best[i + 1] = best[i] - 20.0; from[i + 1] = -2 - i }
        }
        val out = ArrayList<String>()
        var j = n
        while (j > 0) {
            val i = from[j]
            if (i <= -2) { j = -2 - i; continue }
            if (i < 0) break
            out += s.substring(i, j); j = i
        }
        return out.reversed()
    }

    private val maxLen: Int by lazy { score.keys.maxOfOrNull { it.length } ?: 1 }

    /** A keyword line for the spotter: "tokens :boost #threshold @LABEL". */
    fun keyword(phrase: String, label: String, boost: Float, threshold: Float): String? {
        val t = encode(phrase)
        if (t.isEmpty()) return null
        return t.joinToString(" ") + " :" + boost + " #" + threshold + " @" + label
    }
}
