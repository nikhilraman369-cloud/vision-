package ai.nexus.core.mind

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

class OwnWordsTest {
    @Test fun `timeline`() {
        assumeTrue(Bench.ready)
        val out = StringBuilder()
        for (said in File("build/say.txt").takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() } ?: return) {
            val t = Bench.say(said)
            out.append("\n$said   (${t.words} words, speech ends at ${t.endOfSpeech} ms, ${t.drafts} drafts)\n")
            val ws = said.split(' ')
            if (System.getProperty("brain.trace") != null) for (n in 1..ws.size) { val r = Bench.mind.read(ws.take(n).joinToString(" ")); out.append("      $n ${ws[n - 1]}: " + r.parts.joinToString(" | ") { p -> "${p.intent} sure %.2f more %.2f ${p.slots.map { it.slot + "=" + r.said(it.from, it.to) }} [${p.from},${p.to})".format(p.sure, p.more) } + "\n") }
            for (f in t.fired) out.append("   ${f.at} ms, word ${f.wordsHeard} (+${f.at - f.wordsHeard * 330 - 200}): ${Live.sign(f.command)}\n")
        }
        File("build/say-out.txt").writeText(out.toString())
    }
}
