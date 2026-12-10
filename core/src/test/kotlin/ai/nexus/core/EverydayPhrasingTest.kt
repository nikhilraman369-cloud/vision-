package ai.nexus.core

import ai.nexus.core.agent.Calc
import ai.nexus.core.agent.Knowledge
import ai.nexus.core.agent.OfflineChat
import ai.nexus.core.agent.Wit
import ai.nexus.core.nlu.Command
import ai.nexus.core.nlu.IntentParser
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Natural, everyday ways of asking for things ("Can you turn on the flashlight?",
 * "It's too loud", "Did Mom message me?"). A phrase passes when it becomes the
 * expected phone action, or, when the expectation allows CHAT, when Jarvis can
 * answer it in conversation (small talk, facts, weather, maths).
 */
class EverydayPhrasingTest {
    private val contacts = setOf("rahul", "rahul sharma", "mom", "papa", "priya", "arjun", "dad", "john", "ankit", "vansika pandey", "mummy")
    private val parser = IntentParser(knownContact = { it.lowercase() in contacts })

    @Test fun everydayEnglishIsUnderstood() = check("everyday_phrasing.txt")
    @Test fun heldOutEverydayEnglishIsUnderstood() = check("heldout_phrasing.txt")

    private fun check(file: String) {
        val lines = javaClass.classLoader.getResource(file)!!.readText().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val failures = ArrayList<String>()
        val t0 = System.nanoTime()
        for (l in lines) {
            val phrase = l.substringBefore("=>").trim()
            val expect = l.substringAfter("=>", "").trim()
            val parsed = runCatching { parser.parse(phrase).steps }
            if (parsed.isFailure) { failures += "CRASH $phrase :: ${parsed.exceptionOrNull()}"; continue }
            val steps = parsed.getOrThrow()
            val cmds = steps.map { it.command }
            val shown = steps.joinToString(" | ") { it.command.toString() }
            val vague = cmds.isEmpty() || cmds.any { it is Command.Chat || it is Command.Agentic }
            if (!vague) {
                if (!matches(shown, expect)) failures += "WRONG $phrase -> $shown (want $expect)"
                continue
            }
            val answered = Wit.chat(phrase, "Boss", "Nikhil", 0L) != null || OfflineChat.factual(phrase) || OfflineChat.handles(phrase) ||
                Knowledge.classify(phrase) != null || Calc.evaluate(phrase) != null
            if (!answered || !(expect.isEmpty() || expect.split("||").any { it.trim() == "CHAT" })) failures += "MISS $phrase -> $shown (want $expect)"
        }
        val msPer = (System.nanoTime() - t0) / 1e6 / lines.size
        assertTrue(failures.isEmpty(), "${failures.size}/${lines.size} not understood:\n" + failures.joinToString("\n"))
        assertTrue(msPer < 50, "understanding should be fast, took ${"%.1f".format(msPer)} ms per phrase")
    }

    private fun matches(shown: String, expect: String): Boolean = expect.isEmpty() || expect.split("||").any { alt ->
        var from = 0
        alt.split("&&").map { it.trim() }.all { part ->
            val i = shown.indexOf(part, from, ignoreCase = true)
            if (i < 0) false else { from = i + part.length; true }
        }
    }
}
