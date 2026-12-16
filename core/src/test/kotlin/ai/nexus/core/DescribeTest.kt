package ai.nexus.core

import ai.nexus.core.command.Brain
import ai.nexus.core.command.Describe
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The live preview lines and the follow-up suggestions. */
class DescribeTest {
    private val world = FakeWorld()
    private val brain = Brain(world)

    private fun line(said: String): String? = Describe.plan(brain.understand(said), world.clock)

    @Test
    fun linesReadNaturally() {
        val expect = linkedMapOf(
            "message priya saying I'm on my way" to "Message Priya · “I'm on my way”",
            "whatsapp papa that dinner is ready" to "Message Papa on WhatsApp · “dinner is ready”",
            "call mummy" to "Call Mummy",
            "play kesariya on youtube music" to "Play “kesariya” on YouTube Music",
            "turn on wifi" to "Turn on Wi-Fi",
            "turn off bluetooth" to "Turn off Bluetooth",
            "open instagram" to "Open Instagram",
            "set a timer for 10 minutes" to "Timer · 10 min",
            "turn on wifi and open youtube" to "Turn on Wi-Fi  →  Open YouTube",
        )
        val wrong = expect.filter { (said, want) -> line(said) != want }.map { (said, want) -> "$said: got ${line(said)}, want $want" }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test
    fun everyExampleHasALine() {
        val out = StringBuilder()
        var missing = 0
        for (e in ai.nexus.core.command.Phrasebook.entries) for (ex in e.examples.take(2)) {
            val l = line(ex)
            if (l == null && e.act != ai.nexus.core.command.Act.ANYTHING) missing++
            out.append(ex).append("  ⇒  ").append(l ?: "—").append('\n')
        }
        File("build/describe-out.txt").writeText(out.toString())
        // Examples that are guesses by design (tap / open / search whatever was said) have no line; real commands all do.
        assertTrue(missing < 6, "$missing examples have no preview line; see build/describe-out.txt")
    }

    @Test
    fun followUpsAreRealCommands() {
        val said = listOf("play kesariya", "pause", "message priya saying hi", "call mummy", "set an alarm for 7 am", "set a timer for 5 minutes",
            "volume up", "brightness down", "take a screenshot", "take a photo")
        for (s in said) {
            val cmd = brain.understand(s).commands.first()
            for (f in Describe.followUps(cmd)) {
                val p = brain.understand(f)
                val c = p.commands.firstOrNull()
                assertNotNull(c, "follow-up \"$f\" (after \"$s\") isn't understood")
                assertTrue(!c.fallback && Describe.real(p).isNotEmpty(), "follow-up \"$f\" (after \"$s\") is only a guess: $c")
            }
        }
        assertEquals(listOf("call Priya"), Describe.followUps(brain.understand("message priya saying hi").commands.first()))
    }
}
