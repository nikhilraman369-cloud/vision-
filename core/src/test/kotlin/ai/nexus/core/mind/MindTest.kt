package ai.nexus.core.mind

import ai.nexus.core.command.Act
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** The language model on the exam it never saw: read whole, and heard word by word. */
class MindTest {

    @Test fun `understands free phrasing`() {
        assumeTrue(Bench.ready)
        val log = StringBuilder()
        val qs = Bench.exam()
        val ok = qs.count { q ->
            val got = Bench.got(Bench.mind.read(q.said)); val want = Bench.wanted(q)
            (got == want).also { if (!it) log.append("${q.said}\n    got  ${got.joinToString(" | ")}\n    want ${want.joinToString(" | ")}\n") }
        }
        File("build/exam.txt").writeText("$ok of ${qs.size}\n$log")
        println("exam: $ok of ${qs.size}")
        assertTrue(ok >= qs.size * 0.80, "only $ok of ${qs.size}")
    }

    /** Speakers: a word at a time, fast in bunches, slow without loudness from the phone. */
    private class Speaker(val name: String, val wordMs: Long, val lag: Long, val bunch: Int, val hush: Boolean)
    private val speakers = listOf(Speaker("steady", 330, 200, 1, true), Speaker("fast", 240, 300, 3, true), Speaker("slow, no loudness", 430, 150, 2, false))

    @Test fun `does the right things while you talk`() {
        assumeTrue(Bench.ready)
        val log = StringBuilder()
        val qs = Bench.exam()
        val scores = speakers.map { sp ->
            var ok = 0
            val waits = ArrayList<Long>()
            log.append("\n==== ${sp.name}\n")
            for (q in qs) {
                val want = Bench.effect(Bench.right(q).filter { it.act != Act.NOTHING })
                val talk = Bench.say(q.said, sp.wordMs, sp.lag, bunch = sp.bunch, hush = sp.hush)
                val got = Bench.effect(talk.fired.map { it.command })
                if (got == want) { ok++; talk.fired.mapTo(waits) { it.at - it.wordsHeard * sp.wordMs - sp.lag } }
                else log.append("${q.said}\n" + talk.fired.joinToString("") { "    ${it.at - it.wordsHeard * sp.wordMs - sp.lag} ms after word ${it.wordsHeard}: ${Live.sign(it.command)}\n" } + "    want ${want.joinToString(" | ")}\n")
            }
            waits.sort()
            println("while talking, ${sp.name}: $ok of ${qs.size}; runs ${waits[waits.size / 2]} ms after its last word showed (median), ${waits.count { it <= 0 } * 100 / waits.size}% at once")
            ok
        }
        File("build/stream.txt").writeText(scores.joinToString(" ") + " of ${qs.size}\n$log")
        assertTrue(scores.min() >= qs.size * 0.65, "$scores of ${qs.size}")
    }
}
