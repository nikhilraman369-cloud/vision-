package ai.nexus.core

import ai.nexus.core.agent.Nexus
import ai.nexus.core.agent.NexusEvent
import ai.nexus.core.agent.PhoneBrain
import ai.nexus.core.agent.TextGenerator
import ai.nexus.core.agent.TextStreamer
import ai.nexus.core.fake.SocialPhone
import ai.nexus.core.memory.InMemoryStorage
import ai.nexus.core.memory.LongTermMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Jarvis's on-phone brain: conversation and plans go to it; commands and instant answers never do. */
class JarvisBrainTest {
    /** Pretends to be the model: hands out [reply] a few characters at a time. */
    class FakeModel(private val reply: String) {
        val prompts = ArrayList<String>()
        val brain = PhoneBrain(TextGenerator { p -> prompts += p; reply }, TextStreamer { p, onText ->
            prompts += p
            var i = 0
            while (i < reply.length) {
                i = (i + 7).coerceAtMost(reply.length)
                if (!onText(reply.substring(0, i))) break
            }
            reply.substring(0, i)
        })
    }

    private fun setup(m: FakeModel, on: Boolean = true): Triple<SocialPhone, Nexus, MutableList<NexusEvent.Reply>> {
        val phone = SocialPhone()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val mem = LongTermMemory(InMemoryStorage())
        mem.updateSettings { it.copy(usePhoneBrain = on) }
        val n = Nexus(phone, phone, mem, brain = null, scope = scope)
        n.phoneBrain = m.brain
        val replies = java.util.Collections.synchronizedList(ArrayList<NexusEvent.Reply>())
        scope.launch { n.events.collect { if (it is NexusEvent.Reply) replies += it } }
        return Triple(phone, n, replies)
    }
    private fun run(n: Nexus, s: String) = runBlocking { withTimeout(10_000) { n.process(s) }; delay(150) }

    @Test fun plansStreamLineByLine() {
        val m = FakeModel("Here's your evening:\n1. 6:00 PM - Gym\n2. 7:30 PM - Study for 2 hours\n3. 9:30 PM - Dinner with family<|im_end|>")
        val (_, n, r) = setup(m)
        run(n, "plan my evening, gym at 6, study for 2 hours, dinner with family")
        assertEquals(1, m.prompts.size, m.prompts.joinToString("\n=====\n"))
        assertTrue(m.prompts[0].contains("plan or list"), m.prompts[0])
        assertEquals(listOf("Here's your evening:", "6:00 PM - Gym", "7:30 PM - Study for 2 hours", "9:30 PM - Dinner with family"), r.map { it.text })
    }

    @Test fun conversationIsShortAndSkipsHindiScript() {
        val m = FakeModel("Dr. Strange would approve. नमस्ते दोस्त। Sleep early and keep the alarm across the room. Extra sentence. Another one.<|im_end|>")
        val (_, n, r) = setup(m)
        run(n, "mujhe kal subah jaldi uthna hai, koi tip do yaar")
        assertEquals(1, m.prompts.size, m.prompts.joinToString("\n=====\n"))
        assertTrue(m.prompts[0].contains("Always reply in simple English"))
        assertEquals(listOf("Dr. Strange would approve.", "Sleep early and keep the alarm across the room.", "Extra sentence."), r.map { it.text })
    }

    @Test fun commandsAndInstantAnswersNeverWaitForTheBrain() {
        val m = FakeModel("Should not be used.")
        val (phone, n, _) = setup(m)
        run(n, "turn on the flashlight")
        run(n, "what time is it")
        run(n, "what is 12 times 12")
        run(n, "tell me a joke")
        assertEquals(0, m.prompts.size, m.prompts.joinToString("\n---\n"))
        assertTrue(phone.log.isNotEmpty(), "the flashlight command still ran")
    }

    @Test fun brainSwitchedOffMeansHonestDontKnow() {
        val m = FakeModel("Some answer.")
        val (_, n, r) = setup(m, on = false)
        run(n, "plan my evening, gym at 6 and dinner at 9")
        assertEquals(0, m.prompts.size)
        assertTrue(r.isNotEmpty())
    }

    @Test fun brainRemembersTheConversation() {
        val m = FakeModel("Good choice.<|im_end|>")
        val (_, n, _) = setup(m)
        run(n, "plan my evening, gym at 6 and dinner at 9")
        run(n, "how should I split 3 exams in 5 days")
        assertTrue(m.prompts[1].contains("gym at 6") && m.prompts[1].contains("Good choice."), m.prompts[1])
    }

    @Test fun adviceDraftsAndFeelingsGoToTheBrainButSearchesStaySearches() {
        val m = FakeModel("Okay.<|im_end|>")
        val (phone, n, r) = setup(m)
        for (q in listOf(
            "I have 3 exams in 5 days. How should I split my study time? Keep it short.",
            "write a polite message to my professor asking for a 2 day extension",
            "I had a really bad day",
            "mujhe kal subah 6 baje uthna hai koi tip do",
        )) {
            val before = m.prompts.size
            run(n, q)
            assertEquals(before + 1, m.prompts.size, "\"$q\" should reach the brain; said: " + r.takeLast(2).map { it.text })
            assertTrue(m.prompts.last().contains(q.take(20)), m.prompts.last())
        }
        assertTrue(phone.log.none { it.contains("polite", ignoreCase = true) }, phone.log.toString())
        val before = m.prompts.size
        run(n, "search how to tie a tie")
        run(n, "open whatsapp")
        assertEquals(before, m.prompts.size)
    }

    @Test fun aGuessNeverSendsAMessage() {
        val phone = SocialPhone()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val n = Nexus(phone, phone, LongTermMemory(InMemoryStorage()), brain = null, scope = scope)
        n.phoneBrain = PhoneBrain(TextGenerator { "message Rahul | hi" })
        runBlocking { withTimeout(10_000) { n.process("zorp the blarg thing") } }
        assertTrue(phone.log.none { it.contains("Rahul", ignoreCase = true) }, phone.log.toString())
    }
}
