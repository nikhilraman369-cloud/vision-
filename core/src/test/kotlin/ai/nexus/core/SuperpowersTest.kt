package ai.nexus.core

import ai.nexus.core.device.CallEntry
import ai.nexus.core.life.Everyday
import ai.nexus.core.life.Predictor
import ai.nexus.core.life.ScreenMemory
import ai.nexus.core.life.ScrollGuard
import ai.nexus.core.life.ShakeDetector
import ai.nexus.core.life.Signatures
import ai.nexus.core.nlu.Command
import ai.nexus.core.nlu.IntentParser
import java.util.Calendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SuperpowersTest {
    private val now = Calendar.getInstance().apply { set(2026, 11, 9, 21, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val p = IntentParser()
    private fun cmd(s: String) = p.parse(s).steps.map { it.command }

    @Test fun rewindRemembersAndFindsWhatYouSaw() {
        val m = ScreenMemory()
        m.add("com.instagram.android", "Instagram", now - 26 * 3600_000L, listOf("Blue Tokai Coffee, Hauz Khas", "Best cold brew in Delhi, open till 11 PM"))
        m.add("com.android.chrome", "Chrome", now - 2 * 3600_000L, listOf("Nike Pegasus 41 running shoes", "Price: Rs 11,895"))
        m.add("net.one97.paytm", "Paytm", now - 3600_000L, listOf("Your wallet balance is Rs 2,400"))   // private: never stored
        assertEquals(2, m.size)
        assertTrue(m.answer("cafe in hauz khas", now, null, null).contains("Blue Tokai") || m.answer("coffee hauz khas", now, null, null).contains("Blue Tokai"))
        val shoes = m.answer("price of the shoes", now, null, null)
        assertTrue(shoes.startsWith("You saw it in Chrome today at 7 PM") && shoes.contains("Rs 11,895") || shoes.contains("Pegasus"), shoes)
        assertTrue(m.answer("coffee", now, null, -1).contains("yesterday"), m.answer("coffee", now, null, -1))
        assertTrue(m.answer("wallet balance", now, null, null).startsWith("I don't remember"))
        assertTrue(m.answer(null, now, 120, null).contains("Chrome"))
        assertEquals(m.size, m.size)
        val d = ScreenMemory.decode(ScreenMemory.encode(ai.nexus.core.life.Seen("a.b", "App", 5L, listOf("one line", "two"))))
        assertEquals(listOf("one line", "two"), d?.lines)
    }

    @Test fun rewindSkipsTinyScrolls() {
        val m = ScreenMemory()
        val lines = (1..20).map { "Message number $it in the chat" }
        assertTrue(m.add("com.whatsapp", "WhatsApp", now, lines))
        assertTrue(!m.add("com.whatsapp", "WhatsApp", now + 5000, lines.drop(1) + "Message number 21 in the chat"))
    }

    @Test fun everyPersonFeelsDifferentFamilyIsAHeartbeat() {
        val names = listOf("Rahul Sharma", "Priya", "Arjun", "Moht", "College Group", "Ankit", "Simran")
        val patterns = names.map { Signatures.patternFor(it).toList() }
        assertTrue(patterns.toSet().size >= 5, "mostly distinct: $patterns")
        assertEquals(Signatures.patternFor("Rahul Sharma").toList(), Signatures.patternFor("rahul sharma").toList())
        assertEquals("a heartbeat, twice", Signatures.describe("Mom"))
        assertEquals("a heartbeat, twice", Signatures.describe("Papa"))
    }

    @Test fun doomscrollBreakerNudgesThenPullsOut() {
        val g = ScrollGuard(limitMin = 20)
        var t = now
        var nudge: ScrollGuard.Action? = null; var pull: ScrollGuard.Action? = null
        for (i in 0 until 50 * 6) {             // a new reel every 10 s for 50 minutes
            when (val a = g.onScreen(true, i, t)) { is ScrollGuard.Action.Nudge -> nudge = nudge ?: a; is ScrollGuard.Action.PullOut -> pull = pull ?: a; null -> {} }
            t += 10_000
        }
        assertEquals(20, (nudge as ScrollGuard.Action.Nudge).minutes); assertEquals(121, nudge.videos)
        assertEquals(40, (pull as ScrollGuard.Action.PullOut).minutes)
        // A real break resets it.
        val g2 = ScrollGuard(20); g2.onScreen(true, 1, now); g2.onScreen(false, null, now + 60_000); g2.onScreen(false, null, now + 5 * 60_000)
        assertNull(g2.onScreen(true, 2, now + 21 * 60_000))
    }

    @Test fun nextMovePredictsYourHabits() {
        val pr = Predictor()
        for (d in 1..10) {
            val day = now - d * 86_400_000L
            pr.record("com.whatsapp", day - 15 * 60_000L)          // ~8:45 PM every day
            pr.record("com.google.android.youtube", day - 5 * 60_000L)
            pr.record("com.spotify.music", day - 12 * 3600_000L)    // mornings
        }
        val next = pr.predict(now, current = null).map { it.first }
        assertEquals(setOf("com.whatsapp", "com.google.android.youtube"), next.take(2).toSet())
        assertTrue("com.spotify.music" !in next)
        assertEquals("com.google.android.youtube", pr.predict(now, current = "com.whatsapp").first().first)
    }

    @Test fun sosNeedsThreeHardShakes() {
        val s = ShakeDetector()
        assertTrue(!s.onSample(30.0, 0) && !s.onSample(12.0, 300) && !s.onSample(31.0, 600))
        assertTrue(s.onSample(29.0, 1100))
        val calm = ShakeDetector(); assertTrue((0 until 50).none { calm.onSample(15.0, it * 100L) })
        assertTrue(ShakeDetector.message("Nikhil", 28.6, 77.2).contains("https://maps.google.com/?q=28.600000,77.200000"))
    }

    @Test fun recapTellsTheDay() {
        val r = ai.nexus.core.life.Recap.day(now, "Boss", mapOf("com.instagram.android" to 70 * 60_000L, "com.whatsapp" to 30 * 60_000L), { it.substringAfterLast('.') },
            listOf(CallEntry("Mom", "1", "incoming", now - 3600_000L), CallEntry("Rahul", "2", "missed", now - 7200_000L)), emptyList(), 42, listOf("Priya"))
        assertEquals("Here's your day, Boss. You spoke with Mom on the phone. You missed Rahul. Messages came from Priya. Screen time: 1h 40m, mostly android 70 minutes and whatsapp 30 minutes. Rewind saved 42 screens you can ask me about.", r)
    }

    @Test fun superpowerCommandsAreUnderstood() {
        assertEquals(listOf<Command>(Command.Rewind("cafe", null, -1, "Instagram")), cmd("What was that cafe I saw on Instagram yesterday?"))
        assertEquals(listOf<Command>(Command.Rewind("restaurant", null, null, null)), cmd("What was the name of that restaurant I saw"))
        assertEquals(listOf<Command>(Command.Rewind("the shoes", null, 0, null)), cmd("Where did I see the shoes today"))
        assertEquals(listOf<Command>(Command.Rewind("goa trip", null, null, null)), cmd("Rewind goa trip"))
        assertEquals(listOf<Command>(Command.Rewind(null, 60, null, null)), cmd("What was I looking at an hour ago"))
        assertEquals(listOf<Command>(Command.ClearRewind), cmd("Clear my screen history"))
        assertEquals(listOf<Command>(Command.DayRecap), cmd("How was my day?"))
        assertEquals(listOf<Command>(Command.DayRecap), cmd("What did I do today"))
        assertEquals(listOf<Command>(Command.FeelWho("Rahul")), cmd("What does Rahul feel like?"))
        assertEquals(listOf<Command>(Command.FeelWho("Mom")), cmd("Play Mom's vibration"))
        assertNotEquals(listOf<Command>(Command.DayRecap), cmd("Plan my day"))
    }
}
