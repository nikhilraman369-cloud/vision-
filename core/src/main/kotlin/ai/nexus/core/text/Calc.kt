package ai.nexus.core.text

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/** Spoken arithmetic: "25 times 4", "15 percent of 2400", "square root of 144", "1200 divided by 7". */
object Calc {
    data class Result(val value: Double, val shown: String) {
        val answer: String get() = format(value)
    }

    private sealed class T
    private data class Num(val v: Double) : T()
    private data class Op(val o: Char) : T()       // + - * / ^ %(of)
    private data class Fn(val f: String) : T()     // sqrt cbrt
    private data class Post(val f: String) : T()   // sq cube pct

    private val phrases: List<Pair<List<String>, T>> = listOf(
        "to the power of" to Op('^'), "raised to the power of" to Op('^'), "raised to" to Op('^'), "to the power" to Op('^'),
        "multiplied by" to Op('*'), "multiplied with" to Op('*'), "multiply by" to Op('*'), "divided by" to Op('/'), "divide by" to Op('/'),
        "percent of" to Op('%'), "% of" to Op('%'), "per cent of" to Op('%'), "percentage of" to Op('%'),
        "square root of" to Fn("sqrt"), "square root" to Fn("sqrt"), "cube root of" to Fn("cbrt"), "cube root" to Fn("cbrt"),
        "root of" to Fn("sqrt"), "sqrt of" to Fn("sqrt"), "sqrt" to Fn("sqrt"), "root" to Fn("sqrt"),
        "squared" to Post("sq"), "square" to Post("sq"), "cubed" to Post("cube"), "cube" to Post("cube"),
        "plus" to Op('+'), "+" to Op('+'), "add" to Op('+'), "minus" to Op('-'), "-" to Op('-'), "less" to Op('-'),
        "times" to Op('*'), "x" to Op('*'), "×" to Op('*'), "*" to Op('*'), "into" to Op('*'), "multiply" to Op('*'),
        "by" to Op('/'), "over" to Op('/'), "/" to Op('/'), "÷" to Op('/'), "power" to Op('^'), "^" to Op('^'),
        "mod" to Op('m'), "modulo" to Op('m'), "percent" to Post("pct"), "%" to Post("pct"),
    ).map { (k, v) -> k.split(' ') to v }.sortedByDescending { it.first.size }

    fun parse(words: List<String>): Result? {
        if (words.isEmpty() || words.size > 24) return null
        val toks = lex(words) ?: return null
        if (toks.none { it is Op || it is Fn || it is Post }) return null
        if (toks.count { it is Num } == 0) return null
        val p = P(toks)
        val v = p.expr() ?: return null
        if (p.i != toks.size || v.isNaN() || v.isInfinite()) return null
        return Result(v, show(toks) + " = " + format(v))
    }

    private fun lex(words: List<String>): List<T>? {
        val out = ArrayList<T>()
        var i = 0
        while (i < words.size) {
            // numbers: digits, "2 point 5", number words ("twenty five")
            val w = words[i]
            if (w.endsWith("%") && w.length > 1 && w.dropLast(1).toDoubleOrNull() != null) {
                out += Num(w.dropLast(1).toDouble()); out += Post("pct"); i++; continue
            }
            var matched = false
            for ((ph, t) in phrases) {
                if (i + ph.size <= words.size && ph.indices.all { words[i + it] == ph[it] }) {
                    // "x" and "into" and "by" only between numbers
                    if (t is Op && (ph == listOf("by") || ph == listOf("x")) && (out.lastOrNull() !is Num && out.lastOrNull() !is Post)) break
                    out += t; i += ph.size; matched = true; break
                }
            }
            if (matched) continue
            var j = i
            while (j < words.size && (Numbers.isNumberWord(words[j]) || (words[j] == "point" && j > i) || (words[j] == "and" && j > i && j + 1 < words.size && Numbers.isNumberWord(words[j + 1]) && words[j + 1] !in setOf("a", "an")))) j++
            if (j == i) {
                if (w == "what" || w == "is" || w == "the" || w == "of" || w == "equals" || w == "equal" || w == "=" || w == "to") { i++; continue }
                return null
            }
            val span = words.subList(i, j)
            val pi = span.indexOf("point")
            val v = if (pi > 0) {
                val whole = Numbers.parse(span.subList(0, pi)) ?: return null
                val digits = span.subList(pi + 1, span.size).map { d -> Numbers.parseInt(listOf(d)) ?: -1 }
                if (digits.isEmpty() || digits.any { it < 0 }) return null
                "${whole.toLong()}.${digits.joinToString("")}".toDoubleOrNull() ?: return null
            } else Numbers.parse(span.filter { it != "and" || span.size > 2 }) ?: return null
            if (span.size == 1 && (span[0] == "a" || span[0] == "an")) return null
            out += Num(v)
            i = j
        }
        return out
    }

    private class P(val t: List<T>) {
        var i = 0
        fun expr(): Double? {
            var v = term() ?: return null
            while (i < t.size) {
                val o = (t[i] as? Op)?.o ?: break
                if (o != '+' && o != '-') break
                i++
                val r = term() ?: return null
                v = if (o == '+') v + r else v - r
            }
            return v
        }
        fun term(): Double? {
            var v = power() ?: return null
            while (i < t.size) {
                val o = (t[i] as? Op)?.o ?: break
                if (o != '*' && o != '/' && o != '%' && o != 'm') break
                i++
                val r = power() ?: return null
                v = when (o) { '*' -> v * r; '/' -> if (r == 0.0) return null else v / r; '%' -> v / 100.0 * r; else -> if (r == 0.0) return null else v % r }
            }
            return v
        }
        fun power(): Double? {
            val b = unary() ?: return null
            if (i < t.size && (t[i] as? Op)?.o == '^') { i++; val e = power() ?: return null; return b.pow(e) }
            return b
        }
        fun unary(): Double? {
            if (i < t.size && (t[i] as? Op)?.o == '-') { i++; return unary()?.let { -it } }
            if (i < t.size && t[i] is Fn) {
                val f = (t[i] as Fn).f; i++
                val a = unary() ?: return null
                return if (f == "sqrt") { if (a < 0) null else sqrt(a) } else cbrt(a)
            }
            val n = (t.getOrNull(i) as? Num)?.v ?: return null
            i++
            var v = n
            while (i < t.size && t[i] is Post) {
                v = when ((t[i] as Post).f) { "sq" -> v * v; "cube" -> v * v * v; else -> if (i + 1 < t.size && t[i + 1] is Num) { (t[i] as Post); v / 100.0 } else v / 100.0 }
                // "15 percent 2400" is not valid, "15 percent of" was handled as an operator
                i++
            }
            return v
        }
    }

    private fun show(toks: List<T>): String = toks.joinToString(" ") {
        when (it) {
            is Num -> format(it.v)
            is Op -> when (it.o) { '*' -> "×"; '/' -> "÷"; '%' -> "% of"; 'm' -> "mod"; else -> it.o.toString() }
            is Fn -> if (it.f == "sqrt") "√" else "∛"
            is Post -> when (it.f) { "sq" -> "²"; "cube" -> "³"; else -> "%" }
        }
    }.replace("√ ", "√").replace("∛ ", "∛").replace(" ²", "²").replace(" ³", "³").replace(" %", "%")

    fun format(v: Double): String {
        if (abs(v) >= 1e15) return "%.6g".format(v)
        if (v == floor(v)) return "%,d".format(v.toLong())
        val s = "%,.6f".format(v).trimEnd('0').trimEnd('.')
        return s
    }
}
