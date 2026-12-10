package ai.nexus.core

import ai.nexus.core.agent.Nexus
import ai.nexus.core.agent.NexusEvent
import ai.nexus.core.fake.SocialPhone
import ai.nexus.core.memory.Conversations
import ai.nexus.core.memory.InMemoryStorage
import ai.nexus.core.memory.LongTermMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConversationMemoryTest {
    private var clock = 1_000_000_000L
    private val min = 60_000L

    @Test fun weatherAndPronounFollowUps() {
        val c = Conversations(LongTermMemory(InMemoryStorage()), { clock })
        c.start("what's the weather in Mumbai"); c.weather("mumbai"); c.reply("28 degrees and sunny.")
        clock += min
        assertEquals("what's the weather tomorrow in mumbai", c.followUp("And tomorrow?"))
        assertEquals("what's the weather in delhi", c.followUp("What about Delhi?"))
        c.start("who is ratan tata"); c.topic("ratan tata")
        clock += min
        assertEquals("how old is ratan tata", c.followUp("How old is he?"))
        assertEquals("what was ratan tata's company", c.followUp("what was his company"))
        clock += 31 * min
        assertNull(c.followUp("How old is he?"), "too long ago to be a follow-up")
    }

    @Test fun remembersAcrossRestartsAndAnswersAboutThePast() {
        val storage = InMemoryStorage()
        val c = Conversations(LongTermMemory(storage), { clock })
        c.start("play Believer"); c.did(listOf(ai.nexus.core.nlu.Command.PlayMedia("Believer", null)), null) { "play" }
        clock += 5 * min
        c.start("message Rahul saying hi"); c.did(listOf(ai.nexus.core.nlu.Command.SendMessage("Rahul", "hi", null, true)), null) { "message" }
        clock += 3 * 60 * min
        // A new app start reads the same phone storage.
        val again = Conversations(LongTermMemory(storage), { clock })
        assertEquals("Rahul", again.lastContact())
        assertTrue(again.answer("What song did I play last?")!!.contains("Believer"))
        assertTrue(again.answer("Who did I message last?")!!.startsWith("Rahul"))
        val asked = again.answer("What did I ask you earlier?")!!
        assertTrue(asked.contains("message Rahul saying hi") && asked.contains("play Believer"), asked)
        assertEquals("play Believer", again.followUp("play that song again"))
    }

    @Test fun keepsTheLastFiftyAndNothingSensitive() {
        val mem = LongTermMemory(InMemoryStorage())
        val c = Conversations(mem, { clock })
        repeat(70) { clock += 1000; c.start("open app number $it") }
        assertEquals(50, mem.conversations.size)
        assertEquals("open app number 69", mem.conversations.last().said)
        c.start("your OTP is 482913")
        assertTrue(mem.conversations.none { it.said.contains("OTP") })
    }

    private fun nexus(storage: InMemoryStorage): Pair<Nexus, MutableList<NexusEvent>> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val phone = SocialPhone()
        val n = Nexus(phone, phone, LongTermMemory(storage), brain = null, scope = scope)
        val events = java.util.Collections.synchronizedList(ArrayList<NexusEvent>())
        scope.launch { n.events.collect { events += it } }
        return n to events
    }

    private fun run(n: Nexus, s: String) = runBlocking { withTimeout(10_000) { n.process(s) }; kotlinx.coroutines.delay(150) }

    @Test fun jarvisRemembersWhoHimIsAfterARestart() {
        val storage = InMemoryStorage()
        val (first, _) = nexus(storage)
        run(first, "message Rahul saying I'm on my way")
        val (second, events) = nexus(storage)
        assertEquals("Rahul", second.ctx.currentContactName?.substringBefore(' '))
        run(second, "who did I message last?")
        assertTrue(events.filterIsInstance<NexusEvent.Reply>().any { it.text.startsWith("Rahul") }, events.toString())
    }

    @Test fun doneActionsAreSilentWhenConfirmationsAreOff() {
        val (n, events) = nexus(InMemoryStorage())
        n.memory.updateSettings { it.copy(spokenAcks = false) }
        run(n, "turn on the torch")
        assertTrue(events.none { it is NexusEvent.Reply && it.speak }, "nothing spoken: $events")
        assertTrue(events.any { it is NexusEvent.Ack }, "a vibration instead: $events")
        events.clear()
        run(n, "what's 15 percent of 2400")
        assertTrue(events.any { it is NexusEvent.Reply && it.speak && it.text.contains("360") }, "answers are still spoken: $events")
    }
}
