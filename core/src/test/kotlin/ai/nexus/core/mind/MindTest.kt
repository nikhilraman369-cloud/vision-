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

    /** Every example the old phrasebook understood, with what it did (phrases.txt): the model has to manage without any list. */
    @Test fun `still understands everything the old phrasebook did`() {
        assumeTrue(Bench.ready)
        val log = StringBuilder()
        val lines = javaClass.getResource("/phrases.txt")!!.readText().lines().filter { " => " in it }
        val ok = lines.count { line ->
            val (said, want) = line.split(" => ", limit = 2)
            val got = Bench.plainly(Bench.effect(Bench.meaning.steps(Bench.mind.read(said), Scene(null)).map { it.command }))
            val was = Bench.plainly(want.split(" | "))
            // A question is googled as it was said, however much of it the old matcher called the query.
            (got == was || was == listOf("GOOGLE[]") && got.size == 1 && got[0].startsWith("GOOGLE[")).also { if (!it) log.append("$said\n    got  ${got.joinToString(" | ")}\n    was  ${was.joinToString(" | ")}\n") }
        }
        File("build/phrases.txt").writeText("$ok of ${lines.size}\n$log")
        println("old phrases: $ok of ${lines.size}")
        assertTrue(ok >= lines.size * 0.80, "only $ok of ${lines.size}")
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
            // One phone per speaker: it learns how late its words are.
            val lag = Lag()
            for (q in qs) {
                val want = Bench.effect(Bench.right(q).filter { it.act != Act.NOTHING })
                val talk = Bench.say(q.said, sp.wordMs, sp.lag, bunch = sp.bunch, hush = sp.hush, learned = lag)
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

    /** Second thoughts, joined commands and half sentences, said word by word. Each of these went wrong once. */
    @Test fun `joins, corrections and second thoughts`() {
        assumeTrue(Bench.ready)
        val want = """
            go home and open settings => HOME | OPEN_APP com.android.settings
            go back and go home => BACK | HOME
            go back and open youtube => BACK | OPEN_APP com.google.android.youtube
            take a screenshot and go home => SCREENSHOT | HOME
            open claude and type how to make cake and then send it and then open youtube and play kesariya => OPEN_APP com.anthropic.claude | TYPE how to make cake | SEND_NOW | OPEN_APP com.google.android.youtube | PLAY kesariya
            type rock and roll => TYPE rock and roll
            text rahul i will be late no cancel => CANCEL
            text rahul i am on my way no wait cancel that => CANCEL
            message rahul hello never mind => CANCEL
            text rahul hello no wait =>
            type hello how are you no never mind => CANCEL
            tell rahul never mind => MESSAGE Rahul Verma never mind
            tell rahul don't send it => MESSAGE Rahul Verma don't send it
            tell mom i will come back then => MESSAGE Mummy i will come back then
            text rahul and priya i am coming => MESSAGE Rahul Verma i am coming | MESSAGE Priya i am coming
            text rahul and priya i am coming and open maps => MESSAGE Rahul Verma i am coming | MESSAGE Priya i am coming | OPEN_APP com.google.android.apps.maps
        """.trimIndent().lines()
        val bad = want.mapNotNull { line ->
            val (said, right) = line.split("=>").map { it.trim() }
            val did = Bench.say(said).fired.joinToString(" | ") { f ->
                val c = f.command
                listOfNotNull(c.act.name, c.value("app")?.app?.pkg, c.value("contact")?.contact?.name, c.text("text"), c.text("song")).joinToString(" ")
            }
            if (did == right) null else "$said: $did"
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n", "\n"))
    }

    /** The words that call everything off, and what only sounds like them. */
    @Test fun `knows when it is called off`() {
        fun off(s: String) = Mind.callOff(Speech.words(s))
        for (s in listOf("text rahul i will be late no cancel", "play something wait no never mind", "cancel", "never mind", "set an alarm for 7 no don't")) assertTrue(off(s) != null, s)
        for (s in listOf("cancel my alarm", "tell him the trip is on cancel", "don't cancel", "tell mom i forget", "open whatsapp")) assertTrue(off(s) == null, s)
    }
}
