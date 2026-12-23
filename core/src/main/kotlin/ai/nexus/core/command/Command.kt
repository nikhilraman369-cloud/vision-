package ai.nexus.core.command

import ai.nexus.core.text.Calc
import ai.nexus.core.text.ClockTime
import ai.nexus.core.text.Moment

/** What filled one slot: the words as said, plus what they were resolved to. */
data class Value(
    val kind: Kind,
    val raw: String,
    val words: List<String>,
    val score: Double,
    val from: Int = 0,
    val to: Int = 0,
    val key: String? = null,
    val keys: List<String> = emptyList(),
    val num: Double? = null,
    val app: AppInfo? = null,
    val contact: ContactInfo? = null,
    val contactConf: Double = 0.0,
    val clock: ClockTime? = null,
    val moment: Moment? = null,
    val seconds: Long? = null,
    val calc: Calc.Result? = null,
)

/** One understood command, ready to run. */
data class Command(
    val act: Act,
    val slots: Map<String, Value> = emptyMap(),
    val fixed: Map<String, String> = emptyMap(),
    val heard: String = "",
    val score: Double = 0.0,
    val template: String? = null,
    val fallback: Boolean = false,
) {
    fun has(name: String) = name in slots || name in fixed
    fun value(name: String): Value? = slots[name]
    fun text(name: String): String? = slots[name]?.raw ?: fixed[name]
    fun key(name: String): String? = slots[name]?.key ?: fixed[name]
    fun keys(name: String): List<String> = slots[name]?.keys?.takeIf { it.isNotEmpty() } ?: listOfNotNull(key(name))
    fun num(name: String): Double? = slots[name]?.num ?: fixed[name]?.toDoubleOrNull()
    fun flag(name: String): Boolean = fixed[name] == "1" || fixed[name] == "true"
    /** Every value of [name] when several were said: "when", "when2", "when3". */
    fun all(name: String): List<Value> = listOfNotNull(slots[name]) + generateSequence(2) { it + 1 }.map { slots["$name$it"] }.takeWhile { it != null }.filterNotNull()

    override fun toString(): String = buildString {
        append(act)
        val parts = slots.map { (k, v) -> "$k=" + (v.keys.takeIf { it.size > 1 }?.joinToString("+") ?: v.key ?: v.app?.label ?: v.contact?.name ?: v.calc?.answer ?: v.num?.let { Calc.format(it) } ?: v.clock?.toString() ?: v.seconds?.let { "${it}s" } ?: v.moment?.at?.toString() ?: v.raw) } +
            fixed.map { (k, v) -> "$k=$v" }
        if (parts.isNotEmpty()) append(parts.joinToString(", ", "(", ")"))
    }
}
