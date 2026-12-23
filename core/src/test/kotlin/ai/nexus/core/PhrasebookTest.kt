package ai.nexus.core

import ai.nexus.core.command.Act
import ai.nexus.core.command.Brain
import ai.nexus.core.command.Phrasebook
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/** The phrasebook is the contract with the owner: every example in it must do exactly what it says. */
class PhrasebookTest {
    private val brain = Brain(FakeWorld())

    @Test
    fun everyTemplateParses() {
        Phrasebook.entries.forEach { e -> e.templates.forEach { t -> assertTrue(t.els.isNotEmpty(), t.source) } }
    }

    @Test
    fun everyExampleMeansItsCommand() {
        val bad = ArrayList<String>()
        var total = 0
        for (e in Phrasebook.entries) for (ex in e.examples) {
            total++
            val plan = brain.understand(ex)
            val got = plan.commands.map { it.act }
            if (got != listOf(e.act)) bad += "\"$ex\" → ${plan.commands.joinToString(" + ")}   (want ${e.act})"
        }
        if (bad.isNotEmpty()) fail("${bad.size}/$total examples misread:\n" + bad.joinToString("\n"))
    }

    @Test
    fun everyCommandHasExamples() {
        val missing = Phrasebook.entries.filter { it.examples.isEmpty() }.map { it.act }
        assertTrue(missing.isEmpty(), "no examples: $missing")
        val acts = Phrasebook.entries.map { it.act }.toSet()
        val notInBook = Act.entries.filter { it !in acts && it != Act.ANYTHING && it != Act.NOTHING && it != Act.LATER }
        assertTrue(notInBook.isEmpty(), "acts missing from the phrasebook: $notInBook")
    }
}
