package ai.nexus.core.text

/** Spoken and written numbers: "25", "twenty five", "2.5", "half", "a couple", "1st", "third". */
object Numbers {
    private val units = mapOf(
        "zero" to 0, "nil" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
        "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
    )
    private val tens = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fourty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )
    private val scales = mapOf("hundred" to 100L, "thousand" to 1000L, "lakh" to 100_000L, "lac" to 100_000L, "million" to 1_000_000L, "crore" to 10_000_000L)
    private val ordinalWords = mapOf(
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7,
        "eighth" to 8, "ninth" to 9, "tenth" to 10, "eleventh" to 11, "twelfth" to 12, "thirteenth" to 13,
        "fourteenth" to 14, "fifteenth" to 15, "sixteenth" to 16, "seventeenth" to 17, "eighteenth" to 18,
        "nineteenth" to 19, "twentieth" to 20, "thirtieth" to 30, "last" to -1, "final" to -1, "top" to 1,
    )
    private val ordinalSuffix = Regex("""^(\d+)(st|nd|rd|th)$""")
    private val plain = Regex("""^[+-]?\d+(\.\d+)?%?$""")

    fun isNumberWord(w: String): Boolean =
        plain.matches(w) || w in units || w in tens || w in scales || w == "half" || w == "a" || w == "an" || w == "couple" || w == "few"

    /** The whole list as one number, or null. */
    fun parse(words: List<String>): Double? {
        if (words.isEmpty()) return null
        var ws = words.filter { it != "and" || words.size == 1 }
        if (ws.isEmpty()) return null
        if (ws.size == 1) return single(ws[0])
        // "a couple (of)", "a few"
        if (ws.first() == "a" && ws.size >= 2 && (ws[1] == "couple" || ws[1] == "few")) ws = ws.drop(1)
        if (ws.size == 2 && ws[1] == "of" && (ws[0] == "couple" || ws[0] == "few")) ws = ws.take(1)
        if (ws.size == 1) return single(ws[0])
        // "one and a half", "2 and a half" (the "and" was removed above)
        if (ws.size >= 3 && ws.takeLast(2) == listOf("a", "half")) {
            val head = parse(ws.dropLast(2)) ?: return null
            return head + 0.5
        }
        if (ws.size == 2 && ws[0] == "a" && ws[1] == "half") return 0.5
        // digit groups said separately: "1 5" is not a number; but "20 5" isn't either. Only words compose.
        if (ws.any { plain.matches(it) }) {
            // "1 lakh", "2 thousand", "1.5 million"
            if (ws.size == 2 && plain.matches(ws[0]) && ws[1] in scales) return ws[0].trimEnd('%').toDouble() * scales.getValue(ws[1])
            return null
        }
        var total = 0L
        var current = 0L
        var any = false
        for (w in ws) {
            when {
                w in units -> { current += units.getValue(w); any = true }
                w in tens -> { current += tens.getValue(w); any = true }
                w == "hundred" -> { current = (if (current == 0L) 1 else current) * 100; any = true }
                w in scales -> { total += (if (current == 0L) 1 else current) * scales.getValue(w); current = 0; any = true }
                w == "a" || w == "an" -> { if (current == 0L) current = 1 else return null }
                else -> return null
            }
        }
        return if (any) (total + current).toDouble() else null
    }

    fun parseInt(words: List<String>): Int? = parse(words)?.let { if (it == Math.floor(it) && it < Int.MAX_VALUE) it.toInt() else null }

    private fun single(w: String): Double? = when {
        plain.matches(w) -> w.trimEnd('%').toDoubleOrNull()
        w in units -> units.getValue(w).toDouble()
        w in tens -> tens.getValue(w).toDouble()
        w == "half" -> 0.5
        w == "couple" -> 2.0
        w == "few" -> 3.0
        w == "a" || w == "an" -> 1.0
        w == "dozen" -> 12.0
        w == "hundred" -> 100.0
        w == "thousand" -> 1000.0
        else -> null
    }

    /** "first", "2nd", "third", "last" (-1), "number 3", and with [strict] false also a bare "3". */
    fun ordinal(words: List<String>, strict: Boolean = false): Int? {
        if (words.isEmpty()) return null
        var ws = words
        if (ws.first() == "the") ws = ws.drop(1)
        var numbered = false
        if (ws.firstOrNull() == "number" || ws.firstOrNull() == "no") { ws = ws.drop(1); numbered = true }
        if (ws.isEmpty()) return null
        if (ws.size == 1) {
            ordinalWords[ws[0]]?.let { return it }
            ordinalSuffix.find(ws[0])?.let { return it.groupValues[1].toInt() }
        }
        // "second last" / "second to last"
        if (ws.size >= 2 && ws.last() == "last" && ws[0] in ordinalWords) {
            val k = ordinalWords.getValue(ws[0])
            if (ws.size == 2 || (ws.size == 3 && ws[1] == "to")) return -k
        }
        // "twenty first"
        if (ws.size == 2 && ws[0] in tens && ws[1] in ordinalWords) return tens.getValue(ws[0]) + ordinalWords.getValue(ws[1])
        if (strict && !numbered) return null
        return parseInt(ws)?.takeIf { it in 1..999 }
    }

    private val digitWords = mapOf(
        "zero" to "0", "oh" to "0", "o" to "0", "one" to "1", "two" to "2", "to" to "2", "too" to "2", "three" to "3", "four" to "4",
        "for" to "4", "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
    )

    /**
     * A phone number said or written in pieces: "98765 43210", "+91 98765 43210", "nine eight seven six…",
     * "double five" → "55". Returns digits (with a leading + if given) when there are at least 3 digits.
     */
    fun phoneNumber(words: List<String>): String? {
        if (words.isEmpty()) return null
        val sb = StringBuilder()
        var i = 0
        var sawWordDigit = false
        while (i < words.size) {
            val w = words[i]
            when {
                Regex("""^\+?\d+$""").matches(w) -> {
                    if (w.startsWith("+") && sb.isNotEmpty()) return null
                    sb.append(w)
                }
                (w == "double" || w == "triple") && i + 1 < words.size && (digitWords[words[i + 1]] ?: words[i + 1].takeIf { it.length == 1 && it[0].isDigit() }) != null -> {
                    val d = digitWords[words[i + 1]] ?: words[i + 1]
                    sb.append(d.repeat(if (w == "double") 2 else 3)); i++; sawWordDigit = true
                }
                w in digitWords && (w !in setOf("to", "too", "for", "o") || sawWordDigit || sb.isNotEmpty()) -> { sb.append(digitWords.getValue(w)); sawWordDigit = true }
                w == "plus" && sb.isEmpty() -> sb.append('+')
                else -> return null
            }
            i++
        }
        val digits = sb.count { it.isDigit() }
        return if (digits >= 3) sb.toString() else null
    }
}
