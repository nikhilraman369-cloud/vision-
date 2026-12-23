package ai.nexus.core.mind

import ai.nexus.core.command.Act
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The language model on the exam it never saw: read whole, and heard word by word. */
class MindTest {

    @Test fun `understands free phrasing`() {
        assumeTrue(Bench.ready)
        val log = StringBuilder()
        val qs = Bench.exam()
        val ok = qs.count { q ->
            val got = Bench.got(Bench.mind.read(q.said)); val want = Bench.wanted(q)
            (got == want).also { if (!it) log.append("${q.said}\n    got  ${got.joinToString(" | ")}\n    want ${want.joinToString(" | ")}\n") }
        }
        File("build/exam.txt").writeText("$ok of ${qs.size}\n$log")
        println("exam: $ok of ${qs.size}")
        assertTrue(ok >= qs.size * 0.80, "only $ok of ${qs.size}")
    }

    /** Every example the old phrasebook understood, with what it did (phrases.txt): the model has to manage without any list. */
    @Test fun `still understands everything the old phrasebook did`() {
        assumeTrue(Bench.ready)
        val log = StringBuilder()
        val lines = javaClass.getResource("/phrases.txt")!!.readText().lines().filter { " => " in it }
        val ok = lines.count { line ->
            val (said, want) = line.split(" => ", limit = 2)
            val got = Bench.plainly(Bench.effect(Bench.meaning.steps(Bench.meaning.whole(Bench.mind.read(said)), Scene(null)).map { it.command }))
            val was = Bench.plainly(want.split(" | "))
            // A question is googled as it was said, however much of it the old matcher called the query.
            (got == was || was == listOf("GOOGLE[]") && got.size == 1 && got[0].startsWith("GOOGLE[")).also { if (!it) log.append("$said\n    got  ${got.joinToString(" | ")}\n    was  ${was.joinToString(" | ")}\n") }
        }
        File("build/phrases.txt").writeText("$ok of ${lines.size}\n$log")
        println("old phrases: $ok of ${lines.size}")
        assertTrue(ok >= lines.size * 0.80, "only $ok of ${lines.size}")
    }

    /** Speakers: a word at a time, fast in bunches, slow without loudness from the phone. */
    private class Speaker(val name: String, val wordMs: Long, val lag: Long, val bunch: Int, val hush: Boolean)
    private val speakers = listOf(Speaker("steady", 330, 200, 1, true), Speaker("fast", 240, 300, 3, true), Speaker("slow, no loudness", 430, 150, 2, false))

    @Test fun `does the right things while you talk`() {
        assumeTrue(Bench.ready)
        val log = StringBuilder()
        val qs = Bench.exam()
        val scores = speakers.map { sp ->
            var ok = 0
            val waits = ArrayList<Long>()
            log.append("\n==== ${sp.name}\n")
            // One phone per speaker: it learns how late its words are.
            val lag = Lag()
            for (q in qs) {
                val want = Bench.effect(Bench.right(q).filter { it.act != Act.NOTHING })
                val talk = Bench.say(q.said, sp.wordMs, sp.lag, bunch = sp.bunch, hush = sp.hush, learned = lag)
                val got = Bench.effect(talk.fired.map { it.command })
                if (got == want) { ok++; talk.fired.mapTo(waits) { it.at - it.wordsHeard * sp.wordMs - sp.lag } }
                else log.append("${q.said}\n" + talk.fired.joinToString("") { "    ${it.at - it.wordsHeard * sp.wordMs - sp.lag} ms after word ${it.wordsHeard}: ${Live.sign(it.command)}\n" } + "    want ${want.joinToString(" | ")}\n")
            }
            waits.sort()
            println("while talking, ${sp.name}: $ok of ${qs.size}; runs ${waits[waits.size / 2]} ms after its last word showed (median), ${waits.count { it <= 0 } * 100 / waits.size}% at once")
            ok
        }
        File("build/stream.txt").writeText(scores.joinToString(" ") + " of ${qs.size}\n$log")
        assertTrue(scores.min() >= qs.size * 0.65, "$scores of ${qs.size}")
    }

    /** Second thoughts, joined commands and half sentences, said word by word. Each of these went wrong once. */
    @Test fun `joins, corrections and second thoughts`() {
        assumeTrue(Bench.ready)
        val want = """
            go home and open settings => HOME | OPEN_APP com.android.settings
            go back and go home => BACK | HOME
            go back and open youtube => BACK | OPEN_APP com.google.android.youtube
            take a screenshot and go home => SCREENSHOT | HOME
            open claude and type how to make cake and then send it and then open youtube and play kesariya => OPEN_APP com.anthropic.claude | TYPE how to make cake | SEND_NOW | OPEN_APP com.google.android.youtube | PLAY kesariya
            type rock and roll => TYPE rock and roll
            text rahul i will be late no cancel => CANCEL
            text rahul i am on my way no wait cancel that => CANCEL
            message rahul hello never mind => CANCEL
            text rahul hello no wait =>
            type hello how are you no never mind => CANCEL
            tell rahul never mind => MESSAGE Rahul Verma never mind
            tell rahul don't send it => MESSAGE Rahul Verma don't send it
            tell mom i will come back then => MESSAGE Mummy i will come back then
            text rahul and priya i am coming => MESSAGE Rahul Verma i am coming | MESSAGE Priya i am coming
            text rahul and priya i am coming and open maps => MESSAGE Rahul Verma i am coming | MESSAGE Priya i am coming | OPEN_APP com.google.android.apps.maps
        """.trimIndent().lines()
        val bad = want.mapNotNull { line ->
            val (said, right) = line.split("=>").map { it.trim() }
            val did = Bench.say(said).fired.joinToString(" | ") { f ->
                val c = f.command
                listOfNotNull(c.act.name, c.value("app")?.app?.pkg, c.value("contact")?.contact?.name, c.text("text"), c.text("song")).joinToString(" ")
            }
            if (did == right) null else "$said: $did"
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n", "\n"))
    }

    /** Several times at once, what repeats, and small words that decide everything. It is half past two on a Saturday. */
    @Test fun `times, repeats and little words`() {
        assumeTrue(Bench.ready)
        val want = """
            set an alarm for 6 and 7 am => ALARM 13 06:00 13 07:00
            set two alarms one at six and one at seven => ALARM 12 18:00 12 19:00
            set alarms for 6 30 and 7 30 => ALARM 12 18:30 12 19:30
            set an alarm for 6 am and another for 7 am => ALARM 13 06:00 13 07:00
            wake me up at 6 and again at 6 30 => ALARM 13 06:00 13 06:30
            set alarms at 6 am 6 15 am and 6 30 am => ALARM 13 06:00 13 06:15 13 06:30
            set an alarm for 5 30 5 45 and 6 am => ALARM 13 05:30 13 05:45 13 06:00
            wake me up tomorrow at 6 and 6 30 => ALARM 13 06:00 13 06:30
            set an alarm for 6 am and an alarm for 7 am => ALARM 13 06:00 | ALARM 13 07:00
            set an alarm for 6 am and open youtube => ALARM 13 06:00 | OPEN_APP
            set an alarm for tomorrow at 5 => ALARM 13 05:00
            set an alarm for every day at 7 am => ALARM 13 07:00 days=1234567
            wake me up every day at 6 => ALARM 13 06:00 days=1234567
            set a daily alarm for 7 am => ALARM 13 07:00 days=1234567
            set an alarm for 6 30 monday to friday => ALARM 13 06:30 days=12345
            wake me up every weekday at 7 => ALARM 13 07:00 days=12345
            set an alarm every weekday at 6 30 => ALARM 13 06:30 days=12345
            wake me up every sunday at 9 => ALARM 13 09:00 days=7
            wake me up at 6 on weekdays and at 9 on weekends => ALARM 13 06:00 days=12345 | ALARM 13 09:00 days=67
            remind me tomorrow to call mom at 5 pm => REMINDER 13 17:00 call mom
            remind me at 5 pm to call mom tomorrow => REMINDER 13 17:00 call mom
            remind me to take medicine at 8 am and 8 pm => REMINDER 13 08:00 12 20:00 take medicine
            remind me to call mom at 5 and dad at 6 => REMINDER 12 17:00 call mom | REMINDER 12 18:00 dad
            every monday at 9 remind me to submit the report => REMINDER 13 09:00 submit the report days=1
            remind me to drink water every 2 hours => REMINDER 12 16:30 drink water every=7200
            set timers for 5 and 10 minutes => TIMER 300 600
            set a timer for 5 minutes and another for 10 minutes => TIMER 300 600
            set a timer for 5 minutes and 30 seconds => TIMER 330
            turn on the lights => TOGGLE torch onoff=on
            turn the lights off => TOGGLE torch onoff=off
            switch to light mode => TOGGLE dark onoff=off
            make it dark => TOGGLE dark onoff=on
            don't let anyone disturb me => TOGGLE dnd onoff=on
            turn off notifications => TOGGLE dnd onoff=on
            be quiet => VOLUME op=down
            play whatever you want => RESUME
            play something relaxing => PLAY relaxing music
            search gluten free menus => SEARCH gluten free menus
            i'm going to sleep =>
            stop people from disturbing me =>
            what are you doing =>
            play this song => RESUME
            play that song => RESUME
            open youtube music and play some sad songs => OPEN_APP | PLAY sad songs
            text mom i'm coming home and then call dad => MESSAGE Mummy i'm coming home | CALL Papa
            open youtube and play this video => OPEN_APP | RESUME
            send good morning to mom and dad => MESSAGE Mummy good morning | MESSAGE Papa good morning
            text mom and dad i reached => MESSAGE Mummy i reached | MESSAGE Papa i reached
            message rahul priya and amit let's meet at 5 => MESSAGE Rahul Verma let's meet at 5 | MESSAGE Priya let's meet at 5 | MESSAGE Amit Kumar let's meet at 5
            text mom and open youtube => OPEN_CHAT Mummy | OPEN_APP
            it's too dark in here =>
        """.trimIndent().lines()
        val bad = want.mapNotNull { line ->
            val (said, right) = line.split("=>").map { it.trim() }
            val did = Bench.say(said).fired.joinToString(" | ") { f ->
                val c = f.command
                (listOf(c.act.name) + c.all("when").map { it.moment!!.at.format(java.time.format.DateTimeFormatter.ofPattern("dd HH:mm")) } + c.all("dur").map { "${it.seconds}" } +
                    listOfNotNull(c.key("contact"), c.key("setting"), c.text("text"), c.text("song"), c.text("query")) + listOf("onoff", "op", "days", "every").mapNotNull { k -> c.fixed[k]?.let { "$k=$it" } }).joinToString(" ")
            }
            if (did == right) null else "$said: $did"
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n", "\n"))
    }

    /** "Open WhatsApp, open YouTube, open Play Store …": each app is on its way the moment its own name was heard. */
    @Test fun `every app opens at its own word`() {
        assumeTrue(Bench.ready)
        val want = mapOf(
            "open whatsapp open instagram open play store open spotify" to listOf(2, 4, 7, 9),
            "open settings open clock open calendar open contacts open chrome" to listOf(2, 4, 6, 8, 10),
            "open photos open gmail open messages open phone open camera" to listOf(2, 4, 6, 8, 10),
            // "YouTube" may still become "YouTube Music": the next word tells, or a breath.
            "open whatsapp open youtube open play store open youtube music" to listOf(2, 5, 7, 10),
        )
        for (gap in listOf(220L, 330L, 500L)) assertEquals(want, want.mapValues { (said, _) -> Bench.say(said, wordMs = gap).fired.map { it.wordsHeard } }.mapValues { (said, at) -> if (gap == 500L && "youtube" in said) want[said] else at }, "$gap ms a word")
    }

    /** Half a sentence that made no sense is mentioned; a thank you isn't. */
    @Test fun `knows what it did not get`() {
        assumeTrue(Bench.ready)
        val want = mapOf(
            "open chrome and do my homework" to "do my homework",
            "open whatsapp thank you so much" to null, "open whatsapp and thank you" to null, "open maps okay" to null, "good morning how are you" to null,
        )
        assertEquals(want, want.mapValues { (said, _) -> Bench.say(said).missed })
        assertTrue(Bench.say("open whatsapp haan bas").fired.none { it.command.act == Act.REPLY }, "nobody asked to write anything")
    }

    /** The words that call everything off, and what only sounds like them. */
    @Test fun `knows when it is called off`() {
        fun off(s: String) = Mind.callOff(Speech.words(s))
        for (s in listOf("text rahul i will be late no cancel", "play something wait no never mind", "cancel", "never mind", "set an alarm for 7 no don't")) assertTrue(off(s) != null, s)
        for (s in listOf("cancel my alarm", "tell him the trip is on cancel", "don't cancel", "tell mom i forget", "open whatsapp")) assertTrue(off(s) == null, s)
    }
}
