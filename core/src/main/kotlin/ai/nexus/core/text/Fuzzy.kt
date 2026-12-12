package ai.nexus.core.text

import org.apache.commons.codec.language.DoubleMetaphone

/** How alike two words or phrases are, from 0 (nothing alike) to 1 (the same). Tolerates recognition slips. */
object Fuzzy {
    private val metaphone = DoubleMetaphone().apply { maxCodeLen = 6 }

    fun lev(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    fun jaroWinkler(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val range = (maxOf(a.length, b.length) / 2 - 1).coerceAtLeast(0)
        val am = BooleanArray(a.length)
        val bm = BooleanArray(b.length)
        var matches = 0
        for (i in a.indices) {
            val lo = maxOf(0, i - range)
            val hi = minOf(b.length - 1, i + range)
            for (j in lo..hi) {
                if (bm[j] || a[i] != b[j]) continue
                am[i] = true; bm[j] = true; matches++; break
            }
        }
        if (matches == 0) return 0.0
        var t = 0
        var k = 0
        for (i in a.indices) {
            if (!am[i]) continue
            while (!bm[k]) k++
            if (a[i] != b[k]) t++
            k++
        }
        val m = matches.toDouble()
        val jaro = (m / a.length + m / b.length + (m - t / 2.0) / m) / 3.0
        var prefix = 0
        while (prefix < 4 && prefix < a.length && prefix < b.length && a[prefix] == b[prefix]) prefix++
        return jaro + prefix * 0.1 * (1 - jaro)
    }

    fun phonetic(w: String): String = try { metaphone.doubleMetaphone(w) ?: "" } catch (_: Exception) { "" }

    /** Word similarity: exact, then sound-alike, then spelling distance. */
    fun word(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        // Plurals and possessives: "song"/"songs", "rahul's"/"rahul".
        val sa = a.removeSuffix("'s").removeSuffix("s")
        val sb = b.removeSuffix("'s").removeSuffix("s")
        if (sa == sb && sa.length >= 3) return 0.96
        val short = minOf(a.length, b.length)
        if (short <= 2) return 0.0
        val d = lev(a, b)
        val lenRatio = 1.0 - d.toDouble() / maxOf(a.length, b.length)
        var s = 0.0
        if (d == 1 && short >= 4) s = 0.9
        else if (d == 2 && short >= 7) s = 0.84
        val ph = if (short >= 3 && a.any { it.isLetter() } && b.any { it.isLetter() }) {
            val pa = phonetic(a); val pb = phonetic(b)
            if (pa.isNotEmpty() && pa == pb && lenRatio >= 0.5) 0.88 else 0.0
        } else 0.0
        val jw = jaroWinkler(a, b)
        val jwScore = if (jw >= 0.93 && short >= 5) jw * 0.92 else 0.0
        return maxOf(s, ph, jwScore)
    }

    /**
     * How well [phrase] (what was said) names [target] (a name we know), word by word, in order or not.
     * Returns (share of the spoken words found in the name, share of the name's words that were said, average quality).
     */
    fun cover(phrase: List<String>, target: List<String>): Triple<Double, Double, Double> {
        if (phrase.isEmpty() || target.isEmpty()) return Triple(0.0, 0.0, 0.0)
        val used = BooleanArray(target.size)
        var found = 0
        var quality = 0.0
        for (w in phrase) {
            var best = 0.0
            var bi = -1
            for (j in target.indices) {
                if (used[j]) continue
                val s = word(w, target[j])
                if (s > best) { best = s; bi = j }
            }
            if (bi >= 0 && best >= 0.84) { used[bi] = true; found++; quality += best }
        }
        if (found == 0) {
            // Words run together or split apart: "whats app" vs "whatsapp", "jiosaavn" vs "jio saavn".
            val a = phrase.joinToString(""); val b = target.joinToString("")
            val s = word(a, b)
            return if (s >= 0.84) Triple(1.0, 1.0, s) else Triple(0.0, 0.0, 0.0)
        }
        return Triple(found.toDouble() / phrase.size, used.count { it }.toDouble() / target.size, quality / found)
    }

    /** Words of a display name, lower case, without punctuation or decorations. */
    fun nameWords(name: String): List<String> =
        name.lowercase()
            .replace('’', '\'')
            .replace(Regex("""[^\p{L}\p{N}'+& ]"""), " ")
            .split(' ')
            .map { it.trim('\'') }
            .filter { it.isNotBlank() }
}
