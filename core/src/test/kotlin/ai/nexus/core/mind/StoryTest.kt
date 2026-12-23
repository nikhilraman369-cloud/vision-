package ai.nexus.core.mind

import ai.nexus.core.FakePhone
import ai.nexus.core.FakeWorld
import ai.nexus.core.Rig
import ai.nexus.core.Ui
import ai.nexus.core.command.Act
import ai.nexus.core.exec.CallState
import ai.nexus.core.exec.Global
import ai.nexus.core.exec.MediaInfo
import ai.nexus.core.exec.Outcome
import ai.nexus.core.screen.Bounds
import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Sentences whose steps lean on each other ("… and send *it* to Priya"), from the words to what the phone is told. */
class StoryTest {
    private fun tell(said: String, script: FakePhone.() -> Unit = {}): Pair<FakePhone, List<Outcome>> {
        val p = FakePhone(FakeWorld())
        p.onStart = { s -> if (s.action == SEND) p.show(Ui.screen("com.whatsapp", Ui.node(desc = "Send", id = "com.whatsapp:id/send", click = true, b = Bounds(920, 2200, 1040, 2320)))); true }
        p.script()
        val x = Rig(p).x
        x.begin()
        return p to Bench.say(said).fired.map { x.run(it.id, it.command) }
    }

    private fun FakePhone.sent() = starts.filter { it.action == SEND }.map { it.extras["android.intent.extra.STREAM"].toString().substringAfterLast('/') }
    private fun FakePhone.saves(kind: String, name: String, ms: Long) = after(ms) { media[kind] = "content://media/external/images/media/$name" }

    @Test fun `the picture that was just taken is sent, and never an older one`() {
        assumeTrue(Bench.ready)
        for (said in listOf("take a screenshot and send it to priya on whatsapp", "take a screenshot and share it with priya")) {
            // Android needs a moment to save it.
            val (p, _) = tell(said) { onGlobal = { if (it == Global.SCREENSHOT) saves("screenshot", "new", 900) } }
            assertEquals(listOf("new"), p.sent(), said + p.log)
        }
        val (p, out) = tell("take a screenshot and send it to priya")
        assertEquals(emptyList(), p.sent(), "nothing new was saved, so nothing goes out: ${p.log}")
        assertFalse(out.last().ok)
        // Without a picture in the words, "this" is what's on the screen.
        assertEquals(emptyList(), tell("send this to priya").first.sent())
        assertEquals(listOf("42"), tell("send my last photo to priya").first.sent())
    }

    @Test fun `it is what the step before brought up`() {
        assumeTrue(Bench.ready)
        val (p, _) = tell("take a screenshot and open it") { onGlobal = { if (it == Global.SCREENSHOT) saves("screenshot", "new", 900) } }
        assertTrue(p.starts.last().data!!.endsWith("/new"), p.log.toString())

        // Installing takes a while; its page then shows Open in the place of Install.
        val store = "com.android.vending"
        fun page(label: String) = Ui.screen(store, Ui.node("Duolingo", b = Ui.row(300)), Ui.node(label, click = true, b = Bounds(60, 600, 1020, 720)))
        val (q, out) = tell("open play store search for duolingo and install it then open it") {
            val usual = onStart
            onStart = { s -> if (s.data?.contains("details?id=com.duolingo") == true) show(page("Install")); usual(s) }
            onClick = { if (it.text == "Install") after(20_000) { show(page("Open")) } }
        }
        assertTrue(out.all { it.ok }, out.joinToString { it.text } + q.log)
        assertEquals(listOf("click Install", "click Open"), q.log.filter { it.startsWith("click ") && ("Install" in it || "Open" in it) }, q.log.toString())
    }

    @Test fun `he and she are who was just talked about`() {
        assumeTrue(Bench.ready)
        fun did(said: String) = Bench.say(said).fired.joinToString(" | ") { f -> f.command.act.name + (f.command.key("contact")?.let { " $it" } ?: "") }
        assertEquals("MESSAGE Mummy | CALL Mummy", did("text mom i'm late and then call her"))
        assertEquals("OPEN_CHAT Rahul Verma | CALL Rahul Verma", did("open rahul's chat and call him"))
        assertEquals("CALL Mummy | MESSAGE Mummy", did("call mom and then text her i'm outside"))
        // Nobody was mentioned: nobody is called or written to, above all not whoever was last.
        for (said in listOf("call him", "text her i'm outside", "tell him the meeting is at 5")) {
            val (p, out) = tell(said)
            assertFalse(out.single().ok, said + p.log)
            assertTrue(p.log.none { it.startsWith("sms") || it.startsWith("call") } && p.starts.isEmpty(), said + p.log)
        }
    }

    @Test fun `what you say not to do is not done`() {
        assumeTrue(Bench.ready)
        // Word by word, by a slow speaker too, whose "don't …" hangs in the air for a while.
        for (word in listOf(330L, 900L)) {
            fun did(said: String) = Bench.say(said, word, 200).fired.filter { it.command.act != Act.CANCEL }.joinToString(" | ") { ai.nexus.core.mind.Live.sign(it.command) }
            val never = listOf(
                "don't call mom", "please don't lock the phone", "do not turn off the wifi", "don't open whatsapp", "i don't want to open instagram", "don't stop the music",
                "never open facebook", "don't call mom or dad", "whatsapp mat kholo",
            )
            // Taken back before it was done; a slow speaker's "call Mom" has long been carried out by then.
            val back = listOf("call mom no don't call mom", "call mom no no don't call", "set an alarm for 7 no don't set an alarm")
            for (said in if (word < 500) never + back else never) assertEquals("", did(said), said)
            assertEquals("NEXT_TRACK[]{}", did("i don't like this song change it").substringAfterLast(" | "))
            assertEquals("REJECT[]{}", did("don't pick up"))
            assertEquals("OPEN_APP[app=com.whatsapp]{}", did("open whatsapp but don't open youtube"))
            assertEquals("OPEN_APP[app=com.google.android.youtube]{}", did("don't open whatsapp open youtube"))
            // A "don't" of yours is nobody else's.
            assertEquals("MESSAGE[contact=Mummy, text=don't call me]{}", did("text mom don't call me"))
            assertEquals("PLAY[song=don't stop believin]{}", did("play don't stop believin"))
            assertEquals("REMINDER[text=call mom]{}", did("don't forget to call mom"))
            assertEquals("REMINDER[text=buy milk, when=2026-12-12T17:00]{}", did("don't let me forget to buy milk at 5"))
            assertEquals("RESUME[]{}", did("why don't you play some music"))
        }
    }

    /** Said the way people talk. Each of these did something else once. */
    @Test fun `loose talk`() {
        assumeTrue(Bench.ready)
        val want = """
            let's say open whatsapp open youtube open play store => OPEN_APP com.whatsapp | OPEN_APP com.google.android.youtube | OPEN_APP com.android.vending
            let's say open youtube and search for carryminati => OPEN_APP com.google.android.youtube | SEARCH com.google.android.youtube carryminati
            whatsapp youtube play store youtube music => OPEN_APP com.whatsapp | OPEN_APP com.google.android.youtube | OPEN_APP com.android.vending | OPEN_APP com.google.android.apps.youtube.music
            make chrome go away => CLOSE_APP com.android.chrome
            pull the notification shade down => NOTIFICATIONS
            pull the notifications down => NOTIFICATIONS
            face to face call with mom please => VIDEO_CALL Mummy
            end this conversation on the phone => HANG_UP
            find the song perfect by ed sheeran and play it => PLAY perfect by ed sheeran
            not this one next song => NEXT_TRACK
            find me a recipe video on youtube for butter chicken => SEARCH com.google.android.youtube recipe video for butter chicken
            open instagram go to the search and type cristiano ronaldo => OPEN_APP com.instagram.android | SEARCH com.instagram.android cristiano ronaldo or OPEN_APP com.instagram.android | TAP search | TYPE cristiano ronaldo
            play some road trip songs => PLAY road trip songs
            the button that says sign up press it => TAP sign up
            show me what's trending on youtube => SEARCH com.google.android.youtube trending
            i want to sleep set an alarm for 8 => ALARM
            open my gallery and show me the last photo => OPEN_APP com.vivo.gallery | LAST_PHOTO
            turn the internet off => TOGGLE data off
            increase the volume to max => VOLUME up | VOLUME max
            take that back => UNDO
            open claude ask it to write an email to my boss asking for two days leave and send it => OPEN_APP com.anthropic.claude | ASK_AI write an email to my boss asking for two days leave | SEND_NOW
            open whatsapp find rahul and send him i'm on my way => OPEN_APP com.whatsapp | SEARCH com.whatsapp rahul | MESSAGE Rahul Verma i'm on my way
            call rahul and then send him a message saying i tried calling you => CALL Rahul Verma | MESSAGE Rahul Verma i tried calling you
            call rahul and text him on whatsapp saying hi => CALL Rahul Verma | MESSAGE Rahul Verma hi
            call rahul and send him the last photo => CALL Rahul Verma | SEND_PHOTO Rahul Verma
            send him the last photo => SEND_PHOTO
            send him i'm on my way => MESSAGE i'm on my way
            open instagram and go to my messages and open rahul's chat => OPEN_APP com.instagram.android | TAP messages | OPEN_CHAT Rahul Verma
            open snapchat take a photo and go back home => OPEN_APP com.snapchat.android | PHOTO com.snapchat.android | HOME
            write a note saying call the bank tomorrow and set a reminder for it at 10 => NOTE call the bank tomorrow | REMINDER call the bank tomorrow
            i want to listen to some music so open spotify and then play something nice => OPEN_APP com.spotify.music | RESUME
            type hello and then go back => TYPE hello | BACK
            find rahul's number and call him => CALL Rahul Verma
            tell mom i'm late and then call him => MESSAGE Mummy i'm late | CALL
            call dad and text him i'm outside => CALL Papa | MESSAGE Papa i'm outside
            tap the search button and type cats => TAP search | TYPE cats
        """.trimIndent().lines()
        for (word in listOf(240L, 330L)) {
            val bad = want.mapNotNull { line ->
                val (said, right) = line.split("=>").map { it.trim() }
                val did = Bench.say(said, word, 200).fired.joinToString(" | ") { f ->
                    val c = f.command
                    listOfNotNull(c.act.name, c.value("app")?.app?.pkg, c.value("contact")?.contact?.name, c.text("text"), c.text("song"), c.text("query"), c.text("label"), c.key("setting"), c.key("onoff"), c.text("op")).joinToString(" ")
                }
                if (did in right.split(" or ")) null else "$said: $did"
            }
            assertTrue(bad.isEmpty(), bad.joinToString("\n", "$word ms a word\n"))
        }
    }

    /** Talk that is no order, and orders that sound like one. */
    @Test fun `telling something is not asking for it`() {
        assumeTrue(Bench.ready)
        val want = """
            i already called mom =>
            i called mom =>
            he said he will call me later =>
            i was thinking about calling mom =>
            i think we should go home now =>
            what are you doing bro =>
            give me a minute =>
            delete all my photos =>
            factory reset my phone =>
            mom called =>
            i told you to open youtube => OPEN_APP com.google.android.youtube
            i was hoping to use claude => OPEN_APP com.anthropic.claude
            mom called me call her back => CALL Mummy
            can you tell mom i called => MESSAGE Mummy i called
            tell rahul mom called => MESSAGE Rahul Verma mom called
            text mom i called you => MESSAGE Mummy i called you
            rahul texted me reply to him i'm busy => SHOW_MESSAGES Rahul Verma | REPLY_TO Rahul Verma i'm busy
            i took a screenshot send it to priya => SEND_PHOTO Priya
            tell rahul the otp is 4521 => REFUSE
            tell rahul my pin code is 110001 => MESSAGE Rahul Verma my pin code is 110001
            tell rahul i will pay him tomorrow => MESSAGE Rahul Verma i will pay him tomorrow
            send 500 rupees to rahul => REFUSE
            delete this photo => BUTTON
            text rahul hello no delete it => CANCEL
            repeat that => AGAIN
            repeat this song => REPEAT on
            five more minutes => SNOOZE
        """.trimIndent().lines()
        for (word in listOf(240L, 330L)) {
            val bad = want.mapNotNull { line ->
                val (said, right) = line.split("=>").map { it.trim() }
                val did = Bench.say(said, word, 200).fired.joinToString(" | ") { f ->
                    val c = f.command
                    listOfNotNull(c.act.name, c.value("app")?.app?.pkg, c.value("contact")?.contact?.name, c.text("text"), c.key("onoff")).joinToString(" ")
                }
                if (did == right) null else "$said: $did"
            }
            assertTrue(bad.isEmpty(), bad.joinToString("\n", "$word ms a word\n"))
        }
    }

    @Test fun `off and on again is the same switch`() {
        assumeTrue(Bench.ready)
        fun did(said: String) = Bench.say(said).fired.joinToString(" | ") { f -> f.command.act.name + (f.command.key("setting")?.let { " $it" } ?: "") + (f.command.key("onoff")?.let { " $it" } ?: "") }
        for (said in listOf("switch the wifi off then on again", "turn off wifi and turn it back on", "turn the wifi off and on", "turn off wifi then turn it on again"))
            assertEquals("TOGGLE wifi off | TOGGLE wifi on", did(said), said)
        assertEquals("TOGGLE torch on | TOGGLE torch off", did("turn on the flashlight and turn it off"))
        assertEquals("RESUME | PAUSE", did("play some music then turn it off"))
    }

    @Test fun `the caller who was turned away gets the text`() {
        assumeTrue(Bench.ready)
        for (said in listOf("reject the call and text him i'll call you later", "reject the call and text her i'm in a meeting", "decline and tell her i'm driving", "cut the call and text him i'm driving")) {
            // Somebody else called a minute ago, and this call reaches the call history a moment after it was declined.
            val (p, out) = tell(said) { callStateNow = CallState.RINGING; onEndCall = { after(800) { lastIncoming = "+919800000001"; lastIncomingAt = 2L } } }
            assertTrue(out.all { it.ok }, said + out.joinToString { it.text } + p.log)
            assertEquals(1, p.log.count { it == "endcall" }, said + p.log)
            assertEquals(listOf("sms +919800000001"), p.log.filter { it.startsWith("sms") }.map { it.substringBefore(':') }, said + p.log)
        }
        // It never gets there: nobody is texted, above all not whoever called before.
        val (p, out) = tell("reject the call and text him i'll call you later") { callStateNow = CallState.RINGING }
        assertFalse(out.last().ok)
        assertTrue(p.log.none { it.startsWith("sms") } && p.starts.isEmpty(), p.log.toString())
    }

    @Test fun `my liked songs are my own list`() {
        assumeTrue(Bench.ready)
        for (said in listOf("play my liked songs", "play my favourite songs", "shuffle my liked songs", "play songs i like")) {
            val (p, out) = tell(said) {
                onStart = { s ->
                    show(Ui.screen(s.pkg!!, Ui.node(desc = "Play", id = "top", click = true, b = Bounds(800, 700, 1000, 900)), Ui.node(desc = "Play", id = "mini", click = true, b = Bounds(900, 2100, 1040, 2240)))); true
                }
                onClick = { if (it.bounds.centerY < 1000) mediaNow = MediaInfo("com.spotify.music", true, "Believer", "Imagine Dragons") }
            }
            assertEquals("spotify:collection:tracks", p.starts.single().data, said)
            assertEquals("Playing your liked songs", out.single().text, said + p.log)
            assertTrue(p.log.none { it.startsWith("playsearch") }, said + p.log)
        }
        val (q, _) = tell("play my liked videos on youtube")
        assertEquals("https://www.youtube.com/playlist?list=LL", q.starts.first().data)
        // And a song is still a song.
        val song = tell("play love me like you do").first.log
        assertTrue(song.any { "love me like you do" in it.lowercase() }, song.toString())
    }

    private companion object { const val SEND = "android.intent.action.SEND" }
}
