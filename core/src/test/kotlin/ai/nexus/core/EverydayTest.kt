package ai.nexus.core

import ai.nexus.core.agent.Nexus
import ai.nexus.core.agent.NexusEvent
import ai.nexus.core.device.CalEvent
import ai.nexus.core.device.CallEntry
import ai.nexus.core.device.Contact
import ai.nexus.core.device.SysResult
import ai.nexus.core.life.Everyday
import ai.nexus.core.memory.InMemoryStorage
import ai.nexus.core.memory.LongTermMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Calendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The 2.14 everyday helpers, end to end on a simulated phone. */
class EverydayTest {
    class HelperPhone : CatAPhone() {
        var calls: List<CallEntry>? = emptyList()
        var events: List<CalEvent>? = emptyList()
        var usage: Map<String, Long>? = emptyMap()
        var location: Pair<Double, Double>? = 28.613939 to 77.209021
        var saved: Pair<String?, String?>? = null
        var answered: Boolean? = null
        override suspend fun callLog(limit: Int) = calls
        override suspend fun calendarEvents(fromMs: Long, toMs: Long) = events
        override suspend fun appUsage(fromMs: Long, toMs: Long) = usage
        override suspend fun currentLocation() = location
        override suspend fun saveContact(name: String?, number: String?): SysResult { saved = name to number; return SysResult.Done("") }
        override suspend fun answerCall(accept: Boolean): SysResult { answered = accept; return SysResult.Done("") }
        override suspend fun batteryPercent() = 24
        override fun onUri(uri: String, pkg: String?): Boolean = if (uri.startsWith("https://meet.google.com/")) { foreground = "com.google.android.apps.meetings"; true } else super.onUri(uri, pkg)
    }

    /** 25 Nov 2026, 3:00 PM */
    private val now = Calendar.getInstance().apply { set(2026, 10, 25, 15, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun t(h: Int, m: Int = 0, day: Int = 0) = Everyday.at(now, h, m, false) + day * 86_400_000L

    private fun setup(p: HelperPhone = HelperPhone()): Triple<HelperPhone, Nexus, MutableList<String>> {
        p.now = now
        p.contactsDb = listOf(Contact("Mom", listOf("9812345678"), "12"), Contact("Rahul Sharma", listOf("+919876543210"), "11"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val n = Nexus(p, p, LongTermMemory(InMemoryStorage()), brain = null, scope = scope)
        n.refreshVocabulary(p.contactsDb.map { it.name }, p.contactsDb.map { it.name })
        val r = java.util.Collections.synchronizedList(ArrayList<String>())
        scope.launch { n.events.collect { if (it is NexusEvent.Reply) r += it.text } }
        return Triple(p, n, r)
    }
    private fun run(n: Nexus, s: String, wait: Long = 150) = runBlocking { withTimeout(15_000) { n.process(s) }; delay(wait) }

    // 1
    @Test fun whatsappAnUnsavedNumber() {
        val (p, n, r) = setup()
        run(n, "WhatsApp 99887 76655 saying I'm at the gate")
        assertTrue(p.log.any { it.startsWith("uri:https://wa.me/919988776655?text=I%27m%20at%20the%20gate") }, p.log.toString())
        assertEquals(listOf("I'm at the gate"), p.waSent, "replies=$r")
    }

    @Test fun whatsappTheNumberOnScreen() {
        val (p, n, r) = setup()
        p.foreground = "com.android.chrome"; p.pages = listOf(listOf("Sharma PG for boys", "Call the owner on 99887 76655 for rooms"))
        run(n, "WhatsApp this number saying is a room available")
        assertEquals("+919988776655", p.waChat, "log=${p.log} r=$r")
        assertEquals(listOf("is a room available"), p.waSent)
    }

    // 2
    @Test fun saveTheNumberOnScreen() {
        val (p, n, r) = setup()
        p.foreground = "com.android.chrome"; p.pages = listOf(listOf("Plumber: Ramesh, phone +91 99887-76655"))
        run(n, "Save this number as Plumber")
        assertEquals("Plumber" to "+919988776655", p.saved, r.toString())
        assertTrue(r.any { it.contains("Tap Save") }, r.toString())
    }

    // 3
    @Test fun missedCallsAndCallBack() {
        val (p, n, r) = setup()
        p.calls = listOf(
            CallEntry("Mom", "9812345678", "missed", now - 20 * 60_000L),
            CallEntry("Mom", "9812345678", "missed", now - 40 * 60_000L),
            CallEntry(null, "9988776655", "missed", now - 3 * 3600_000L),
            CallEntry("Rahul Sharma", "+919876543210", "outgoing", now - 60_000L),
        )
        run(n, "who called me")
        assertTrue(r.any { it.startsWith("You missed 3 calls: Mom 2 times, last 20 minutes ago; 99887 76655 at 12 PM.") }, r.toString())
        run(n, "call back")
        assertTrue(p.log.contains("call:9812345678"), p.log.toString())
    }

    // 4
    @Test fun answerAndDecline() {
        val (p, n, _) = setup()
        run(n, "pick up"); assertEquals(true, p.answered)
        run(n, "decline"); assertEquals(false, p.answered)
        assertEquals("Mom, WhatsApp video call.", Everyday.callerAnnouncement("Mom", whatsapp = true, video = true))
        assertEquals("Rahul calling.", Everyday.callerAnnouncement("Rahul", whatsapp = false, video = false))
    }

    // 5
    @Test fun calendarAgendaFreeAndJoin() {
        val (p, n, r) = setup()
        p.events = listOf(
            CalEvent("Physics lecture", t(16), t(17), "Room 4"),
            CalEvent("Editorial meeting", t(18), t(19), "https://meet.google.com/abc-defg-hij"),
            CalEvent("Dentist", t(10, 30, 1), t(11, 30, 1)),
        )
        run(n, "what's my next meeting"); assertTrue(r.last() == "Next: Physics lecture in Room 4, at 4 PM.", r.toString())
        run(n, "what's on my calendar today"); assertTrue(r.last().startsWith("2 things today: Physics lecture at 4 PM in Room 4; Editorial meeting at 6 PM, online."), r.toString())
        run(n, "what do I have tomorrow"); assertTrue(r.last() == "1 thing tomorrow: Dentist at 10:30 AM.", r.toString())
        run(n, "am I free at 4"); assertTrue(r.last().startsWith("No, you have Physics lecture then, until 5 PM."), r.toString())
        run(n, "am I free at 5:30 pm"); assertTrue(r.last().startsWith("Yes, you're free at 5:30 PM. Next after that: Editorial meeting at 6 PM."), r.toString())
        run(n, "join my meeting"); assertTrue(r.last().startsWith("No online meeting right now. Your next one is Editorial meeting at 6 PM."), r.toString())
        p.now = t(17, 50)
        run(n, "join my meeting")
        assertTrue(p.log.contains("uri:https://meet.google.com/abc-defg-hij"), p.log.toString())
        assertTrue(r.last() == "Joining Editorial meeting.", r.toString())
    }

    @Test fun calendarWithoutPermissionSaysHowToFix() {
        val (p, n, r) = setup(); p.events = null
        run(n, "what's on my calendar today")
        assertTrue(r.last().contains("calendar permission") && r.last().contains("Self-check"), r.toString())
    }

    // 6
    @Test fun screenTime() {
        val (p, n, r) = setup()
        p.usage = mapOf("com.instagram.android" to 95 * 60_000L, "com.google.android.youtube" to 40 * 60_000L, "com.whatsapp" to 25 * 60_000L, "com.android.settings" to 10_000L)
        run(n, "how long was I on Instagram today"); assertEquals("1 hour 35 minutes on Instagram today.", r.last())
        run(n, "what's my screen time"); assertEquals("2 hours 40 minutes of screen time today. Most: Instagram 1 hour 35 minutes, YouTube 40 minutes, WhatsApp 25 minutes.", r.last())
    }

    // 7
    @Test fun sendMyLocation() {
        val (p, n, r) = setup()
        run(n, "send my location to Mom")
        assertEquals(listOf("Here's where I am: https://maps.google.com/?q=28.613939,77.209021"), p.waSent, "log=${p.log} r=$r")
        assertEquals("Mom", p.waChat)
    }

    // 8
    @Test fun earbudsBriefing() {
        val (p, n, _) = setup()
        p.events = listOf(CalEvent("Physics lecture", t(16), t(17), "Room 4"))
        p.calls = listOf(CallEntry("Mom", "9812345678", "missed", now - 30 * 60_000L))
        val text = runBlocking { n.briefingText() }
        assertEquals("Good afternoon, Boss. It's 3 PM. Next: Physics lecture in Room 4 at 4 PM. You missed a call from Mom. Battery is at 24 percent.", text)
    }

    // 9
    @Test fun summarizeSendsTheArticleAndRefusesPaymentScreens() {
        val (p, n, r) = setup()
        val talker = TalkTest.FakeTalker(listOf("The article says exams move to March. Nothing for you to do."))
        n.talker = talker
        p.foreground = "com.android.chrome"; p.pages = listOf(listOf("University exams postponed to March this year, says the notice.", "Students will get new admit cards by February."))
        run(n, "summarize this")
        assertTrue(talker.asked.single().contains("University exams postponed to March") && talker.asked.single().contains("new admit cards"), talker.asked.toString())
        assertTrue(r.contains("The article says exams move to March."), r.toString())
        p.foreground = "net.one97.paytm"; p.pages = listOf(listOf("Your wallet balance is 2,450 rupees today."))
        run(n, "summarize this")
        assertEquals(1, talker.asked.size, "a payment app must never be sent")
        assertTrue(r.last().contains("private"), r.toString())
    }

    // 9b: no online brain: the phone brain summarizes, and a long chat is cut to its latest part so it fits the model.
    @Test fun summarizeWorksOfflineOnThePhoneBrain() {
        val (p, n, r) = setup()
        val model = JarvisBrainTest.FakeModel("Exams move to March. New admit cards come in February.<|im_end|>")
        n.phoneBrain = model.brain
        p.foreground = "com.android.chrome"; p.pages = listOf(listOf("University exams postponed to March this year, says the notice.", "Students will get new admit cards by February."))
        run(n, "summarize this")
        assertEquals(1, model.prompts.size, r.toString())
        assertTrue(model.prompts.single().contains("University exams postponed to March"), model.prompts.single())
        assertEquals(listOf("Exams move to March.", "New admit cards come in February."), r.takeLast(2), r.toString())
        p.foreground = "net.one97.paytm"; p.pages = listOf(listOf("Your wallet balance is 2,450 rupees today."))
        run(n, "summarize this")
        assertEquals(1, model.prompts.size, "a payment app is never summarized, even on the phone")
    }

    @Test fun phoneBrainSummaryPromptFitsTheModel() {
        val brain = JarvisBrainTest.FakeModel("ok").brain
        val chat = "FIRST-LINE " + (1..400).joinToString(" ") { "message $it said something" } + " LAST-LINE"
        val pc = brain.summaryPrompt(chat, chat = true, app = "WhatsApp", boss = "Boss")
        assertTrue(pc.contains("LAST-LINE") && !pc.contains("FIRST-LINE"), "a chat keeps its latest messages")
        val pp = brain.summaryPrompt(chat, chat = false, app = "Chrome", boss = "Boss")
        assertTrue(pp.contains("FIRST-LINE") && !pp.contains("LAST-LINE"), "a page keeps its start")
        // ~3.3 characters per token for this kind of text: the prompt must leave room for the answer in 1280 tokens.
        assertTrue(pc.length < 3300 && pp.length < 3300, "prompt too long: ${pc.length} / ${pp.length}")
    }

    // 10
    @Test fun readAloudReadsEveryPageThenStops() {
        val (p, n, r) = setup()
        p.foreground = "com.android.chrome"
        p.pages = listOf(
            listOf("Chapter one begins on a rainy morning in Delhi.", "The streets were quiet and the shops were still closed."),
            listOf("The streets were quiet and the shops were still closed.", "By noon the sun was out and everyone was outside."),
        )
        run(n, "read this to me", wait = 2500)
        val said = r.joinToString(" | ")
        assertTrue(said.contains("Chapter one begins") && said.contains("By noon the sun was out"), said)
        assertEquals(1, Regex("The streets were quiet").findAll(said).count(), "no repeats: $said")
        assertTrue(r.last() == "That's the end.", said)
        assertTrue(r.none { it.contains("Tabs") }, "buttons are not read: $said")
    }
}
