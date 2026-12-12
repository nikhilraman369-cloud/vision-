package ai.nexus.core

import ai.nexus.core.command.Brain
import java.io.File
import kotlin.test.Test

/** Development aid: reads build/probe.txt (one phrasing per line) and writes how each is understood to build/probe-out.txt. */
class ProbeTest {
    @Test
    fun probe() {
        val input = File("build/probe.txt").takeIf { it.exists() } ?: return
        val brain = Brain(FakeWorld())
        val out = StringBuilder()
        input.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            val p = brain.understand(line)
            val flag = if (p.commands.any { it.fallback }) "?? " else "   "
            out.append(flag).append(line).append("  →  ").append(p.commands.joinToString(" + ")).append('\n')
        }
        File("build/probe-out.txt").writeText(out.toString())
    }
}
