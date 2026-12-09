package ai.nexus.core

import ai.nexus.core.agent.Knowledge
import ai.nexus.core.agent.Wit
import ai.nexus.core.nlu.Command
import ai.nexus.core.nlu.Cortex
import ai.nexus.core.nlu.IntentParser
import ai.nexus.core.nlu.Phonetic
import ai.nexus.core.voice.BpeTokenizer
import ai.nexus.core.voice.DuckController
import ai.nexus.core.voice.KnockDetector
import ai.nexus.core.voice.WaveDetector
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JarvisTest {
    private fun res(name: String) = javaClass.classLoader.getResource(name)!!.readText()

    @Test fun bpeTokenizerMatchesTheModelsOwnTokenizer() {
        val bpe = BpeTokenizer(res("kws_bpe.vocab").lines())
        assertEquals(497, bpe.size)
        var ok = 0; val bad = ArrayList<String>()
        for (l in res("kws_cases.tsv").lines().filter { it.isNotBlank() }) {
            val (word, expect) = l.split('\t')
            val got = bpe.encode(word).joinToString(" ")
            if (got == expect) ok++ else bad += "$word: got [$got] want [$expect]"
        }
        assertTrue(bad.isEmpty(), "mismatches: $bad")
        assertEquals("▁HE Y ▁JA R VI S :2.0 #0.25 @HEY_JARVIS", bpe.keyword("hey jarvis", "HEY_JARVIS", 2.0f, 0.25f))
    }

    // ------------------------------------------------------------ knock & wave

    private fun feedKnocks(d: KnockDetector, times: List<Long>, base: Long = 10_000, noise: Float = 0.05f): Boolean {
        var fired = false
        var t = 0L
        while (t < base + 2500) {
            var z = 9.81f + noise * sin(t / 7.0).toFloat()
            for (k in times) if (t - (base + k) in 0..9) z += 9f   // a sharp 10 ms tap
            if (d.onSample(0.1f, 0.2f, z, t)) fired = true
            t += 5     // 200 Hz
        }
        return fired
    }

    @Test fun doubleKnockFiresSingleAndTripleDoNot() {
        assertTrue(feedKnocks(KnockDetector(), listOf(0, 300)), "double knock")
        assertTrue(!feedKnocks(KnockDetector(), listOf(0)), "single knock")
        assertTrue(!feedKnocks(KnockDetector(), listOf(0, 250, 500)), "triple = shaking")
        assertTrue(!feedKnocks(KnockDetector(), listOf(0, 1200)), "too far apart")
    }

    @Test fun walkingIsNotKnocking() {
        val d = KnockDetector()
        var fired = false
        var t = 0L
        while (t < 20_000) {     // steps: big slow swings, 2 per second
            val z = 9.81f + 6f * sin(2 * PI * t / 500.0).toFloat()
            if (d.onSample(1f, 2f, z, t)) fired = true
            t += 5
        }
        assertTrue(!fired)
    }

    @Test fun waveSkipsHoldPausesPocketIgnored() {
        val w = WaveDetector()
        w.onProximity(true, 1000); assertEquals(WaveDetector.Action.NEXT, w.onProximity(false, 1300))
        w.onProximity(true, 5000)
        var a: WaveDetector.Action? = null
        var t = 5000L; while (t < 6300) { a = a ?: w.tick(t); t += 100 }
        assertEquals(WaveDetector.Action.PLAY_PAUSE, a); assertNull(w.onProximity(false, 6400))
        w.onProximity(true, 10_000); var p: WaveDetector.Action? = null
        t = 10_000; while (t < 20_000) { p = p ?: if (t > 12_600) w.tick(t) else null; t += 100 }
        assertNull(w.onProximity(false, 20_000), "a pocket is not a wave")
    }

    @Test fun duckingDipsForOthersNotForMe() {
        val d = DuckController()
        assertNull(d.update(0, speech = true, isOwner = true, loud = false))
        assertNull(d.update(500, speech = true, isOwner = true, loud = false))
        assertNull(d.update(1000, speech = true, isOwner = false, loud = false))
        assertEquals(DuckController.Action.DUCK, d.update(1400, speech = true, isOwner = false, loud = false))
        assertNull(d.update(2000, speech = false, isOwner = null, loud = false))
        assertEquals(DuckController.Action.RESTORE, d.update(3100, speech = false, isOwner = null, loud = false))
        assertEquals(DuckController.Action.DUCK, d.update(4000, speech = false, isOwner = null, loud = true))
        assertEquals(DuckController.Action.RESTORE, d.update(6100, speech = false, isOwner = null, loud = false))
    }

    // ------------------------------------------------------------ cortex

    @Test fun cortexLearnsAPatternAndGeneralizes() {
        val c = Cortex()
        val r = c.learn("yo hit up rahul with hi there", "message rahul saying hi there")!!
        assertEquals("yo hit up {1} with {2}", r.pattern()); assertEquals("message {1} saying {2}", r.output())
        assertEquals("message priya saying see you at 9", c.rewrite("Yo hit up Priya with see you at 9"))
        assertEquals("message mom saying on my way", c.rewrite("yo hit up mom with on my way"))
        // loosely: one word different
        assertEquals("message arjun saying ok", c.rewrite("yo hit up arjun wid ok"))
        // a fixed phrase
        c.learn("lights out jarvis", "torch off")
        assertEquals("torch off", c.rewrite("lights out jarvis"))
        assertNull(c.rewrite("what is the weather"))
        assertNull(c.learn("anything", "anything"))
    }

    @Test fun cortexRewritesAreUnderstoodEndToEnd() {
        val c = Cortex(); val p = IntentParser()
        c.learn("fire the song kesariya", "play kesariya")
        val rw = c.rewrite("fire the song tum hi ho")!!
        assertEquals(listOf<Command>(Command.PlayMedia("tum hi ho", null)), p.parse(rw).steps.map { it.command })
    }

    @Test fun namesMatchBySound() {
        assertTrue(Phonetic.similarity("Vansika Pandey", "Vanshika Pandey") >= 0.9)
        assertTrue(Phonetic.similarity("Wanshika", "Vanshika") >= 0.9)
        assertTrue(Phonetic.similarity("Rahul", "Raahul") >= 0.9)
        assertTrue(Phonetic.similarity("Priya", "Rahul") < 0.6)
    }

    // ------------------------------------------------------------ personality & knowledge

    @Test fun witHasAnAnswerForSmallTalk() {
        for (q in listOf("hi", "how are you", "who are you", "tell me a joke", "thanks", "i'm bored", "roast me", "flip a coin", "good night", "what should i eat", "you are useless", "i love you"))
            assertNotNull(Wit.chat(q, "Boss", "Nikhil", 0), q)
        assertNull(Wit.chat("send hello to rahul", "Boss", null, 0))
        val a = Wit.pick("x", listOf("a", "b")); val b = Wit.pick("x", listOf("a", "b")); assertTrue(a != b)
    }

    @Test fun knowledgeKnowsWhatKindOfQuestionItIs() {
        assertEquals(Knowledge.Q.Weather(null, false), Knowledge.classify("what's the weather"))
        assertEquals(Knowledge.Q.Weather("mumbai", true), Knowledge.classify("will it rain in Mumbai tomorrow"))
        assertEquals(Knowledge.Q.Define("ephemeral"), Knowledge.classify("what does ephemeral mean"))
        assertEquals(Knowledge.Q.Define("serendipity"), Knowledge.classify("define serendipity"))
        assertEquals(Knowledge.Q.Wiki("black hole"), Knowledge.classify("what is a black hole"))
        assertEquals(Knowledge.Q.Wiki("elon musk"), Knowledge.classify("who is Elon Musk"))
        assertEquals(Knowledge.Q.News, Knowledge.classify("what's in the news today"))
        assertNull(Knowledge.classify("what is my next meeting"))
        assertNull(Knowledge.classify("what is the time"))
        assertEquals("It's 34 degrees in Delhi with clear skies, feels like 38. It's brutal out there. Water, sunglasses, shade.",
            Knowledge.weatherLine("Delhi", 34.2, 38.4, 0, 10, null, null, false))
        assertEquals("A black hole is a region of spacetime where gravity is so strong that nothing can escape.",
            Knowledge.shorten("A black hole is a region of spacetime (a thing) where gravity is so strong that nothing can escape. It is very dense and also extremely interesting to scientists everywhere around the world today.", 120))
    }

    @Test fun slangAndProtocolsAreUnderstood() {
        val p = IntentParser(knownContact = { it.lowercase() in setOf("rahul", "mom") })
        fun cmds(s: String) = p.parse(s).steps.map { it.command }
        assertEquals(listOf<Command>(Command.SendMessage("rahul", "hi there", null)), cmds("hit up rahul saying hi there"))
        assertEquals(listOf<Command>(Command.Call("mom")), cmds("ring up mom"))
        assertEquals("youtube", (cmds("fire up youtube").first() as Command.OpenApp).app.lowercase())
        assertEquals(listOf<Command>(Command.SetToggle(ai.nexus.core.device.SystemSetting.FLASHLIGHT, false)), cmds("kill the lights"))
        assertEquals(listOf<Command>(Command.Media(ai.nexus.core.device.MediaKey.NEXT)), cmds("change the song"))
        assertEquals(Command.StartMode("Study"), cmds("activate focus protocol").first())
        assertTrue(cmds("engage party protocol").any { it is Command.PlayMedia })
    }
}
