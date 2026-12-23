package ai.nexus.core

import ai.nexus.core.command.Brain
import ai.nexus.core.command.Command
import ai.nexus.core.exec.ExecSettings
import ai.nexus.core.exec.Executor
import ai.nexus.core.exec.Outcome

class Done(val command: Command, val outcome: Outcome)

/** What an utterance did. [ms] is how long the phone's owner waited for Jarvis itself. */
class Report(val steps: List<Done>, val ms: Long) {
    val ok: Boolean get() = steps.isNotEmpty() && steps.all { it.outcome.ok }
    val last: Outcome? get() = steps.lastOrNull()?.outcome
}

/** Jarvis on a scripted phone. The old phrasebook reads the test sentences, so these tests need no language model. */
class Rig(val phone: FakePhone, settings: ExecSettings = ExecSettings()) {
    private val brain = Brain(phone.world)
    val x = Executor(phone, phone.world, brain.directory, settings)

    fun commands(said: String): List<Command> = brain.understand(said).commands

    fun run(said: String): Report {
        val from = phone.t
        x.begin()
        val steps = commands(said).mapIndexed { i, c -> Done(c, x.run(i, c)) }
        val ms = phone.t - from
        x.idle()
        return Report(steps, ms)
    }
}
