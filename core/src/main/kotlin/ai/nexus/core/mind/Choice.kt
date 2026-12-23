package ai.nexus.core.mind

import ai.nexus.core.text.Fuzzy

/** Which of the options on screen the owner says: "the second one", "number 3", "Sharma", "last one", "neither". */
object Choice {
    /** Said for none of them. */
    const val NONE = -1

    private val ordinals = mapOf(
        "first" to 1, "1st" to 1, "one" to 1, "1" to 1, "pehla" to 1, "pehli" to 1, "pehle" to 1,
        "second" to 2, "2nd" to 2, "two" to 2, "to" to 2, "2" to 2, "doosra" to 2, "dusra" to 2, "doosri" to 2, "dusri" to 2,
        "third" to 3, "3rd" to 3, "three" to 3, "3" to 3, "teesra" to 3, "tisra" to 3, "teesri" to 3,
        "fourth" to 4, "4th" to 4, "four" to 4, "for" to 4, "4" to 4, "chautha" to 4,
        "fifth" to 5, "5th" to 5, "five" to 5, "5" to 5, "sixth" to 6, "6th" to 6, "six" to 6, "6" to 6,
    )
    private val filler = setOf("the", "a", "wala", "wali", "vala", "vali", "number", "option", "please", "it", "is", "it's", "choose", "pick", "select", "send", "call", "i", "mean", "want", "yes", "haan", "ok", "okay", "um", "uh", "with", "and")
    private val none = setOf("none", "neither", "cancel", "stop", "leave", "nobody", "koi", "nahi", "nahin", "no", "forget", "never")

    /** The index of the option [said] means, [NONE] for "none of them", or null when it doesn't say. */
    fun of(said: String, options: List<String>): Int? {
        val words = Speech.words(said).map { it.w.removeSuffix("'s") }
        if (words.isEmpty() || options.isEmpty()) return null
        // By name first: "Rahul Sharma" when there is also a Rahul Verma. Words every option shares decide nothing.
        val names = options.map { o -> Speech.words(o).map { it.w }.toSet() }
        val shared = names.reduce { a, b -> a intersect b }
        val scores = names.map { n -> (n - shared).sumOf { w -> words.maxOf { heard -> if (heard == w) 1.0 else if (w.length > 3 && heard.length > 3) Fuzzy.word(heard, w).takeIf { it >= 0.8 } ?: 0.0 else 0.0 } } }
        val best = scores.max()
        if (best > 0.0 && scores.count { it == best } == 1) return scores.indexOf(best)
        if (words.any { it in none }) return NONE
        val left = words.filter { it !in filler }
        if ("last" in left || "aakhri" in left) return options.lastIndex
        // "the second one": the first number-word that isn't the "one" after another.
        val n = left.firstNotNullOfOrNull { w -> ordinals[w]?.takeIf { w != "one" || left.none { o -> o != "one" && o in ordinals } } } ?: return null
        return (n - 1).takeIf { it in options.indices }
    }
}
