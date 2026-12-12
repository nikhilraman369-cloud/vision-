package ai.nexus.core

import ai.nexus.core.command.Brain
import ai.nexus.core.command.Phrasebook
import kotlin.test.Test

/** Writes every example's reading to build/readings.txt for eyeballing (not an assertion). */
class DumpTest {
    @Test
    fun dump() {
        val brain = Brain(FakeWorld())
        val sb = StringBuilder()
        for (e in Phrasebook.entries) for (ex in e.examples) {
            val p = brain.understand(ex)
            sb.append(ex).append("  →  ").append(p.commands.joinToString(" + ")).append('\n')
        }
        java.io.File("build/readings.txt").writeText(sb.toString())
        println("phrasings: " + Phrasebook.phrasingCount() + ", templates: " + Phrasebook.entries.sumOf { it.templates.size } + ", commands: " + Phrasebook.entries.size)
    }
}
