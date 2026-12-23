package ai.nexus.core.mind

import ai.nexus.core.FakePhone
import ai.nexus.core.FakeWorld
import ai.nexus.core.Rig
import ai.nexus.core.Ui
import ai.nexus.core.command.Act
import ai.nexus.core.command.Describe
import ai.nexus.core.command.Packed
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

    /** What to look for, and where. */
    @Test fun `a search goes to the place it was meant for`() {
        assumeTrue(Bench.ready)
        val want = """
            open youtube and search how to cook rice => OPEN_APP com.google.android.youtube | SEARCH com.google.android.youtube how to cook rice
            open youtube and look up how to tie a tie => OPEN_APP com.google.android.youtube | SEARCH com.google.android.youtube how to tie a tie
            open youtube then search how to cook rice on google => OPEN_APP com.google.android.youtube | GOOGLE how to cook rice
            open youtube and google how to cook rice => OPEN_APP com.google.android.youtube | GOOGLE how to cook rice
            open youtube and search how to cook rice and play the first one => OPEN_APP com.google.android.youtube | SEARCH com.google.android.youtube how to cook rice | TAP_NTH
            open chrome and search how to cook rice => OPEN_APP com.android.chrome | SEARCH com.android.chrome how to cook rice
            search youtube for how to tie a tie => SEARCH com.google.android.youtube how to tie a tie
            open whatsapp and google virat kohli => OPEN_APP com.whatsapp | GOOGLE virat kohli
            open google and open youtube => OPEN_APP com.google.android.googlequicksearchbox | OPEN_APP com.google.android.youtube
            search how to cook rice => GOOGLE how to cook rice
            google how to cook rice => GOOGLE how to cook rice
            google maps => OPEN_APP com.google.android.apps.maps
            open gmail and search for the amazon invoice => OPEN_APP com.google.android.gm | SEARCH com.google.android.gm amazon invoice
            open amazon and search spotify gift card => OPEN_APP in.amazon.mShop.android.shopping | SEARCH in.amazon.mShop.android.shopping spotify gift card
            search spotify gift card on amazon => SEARCH in.amazon.mShop.android.shopping spotify gift card
            open instagram and find the netflix page => OPEN_APP com.instagram.android | SEARCH com.instagram.android netflix
            open claude and look up how to tie a tie => OPEN_APP com.anthropic.claude | ASK_AI com.anthropic.claude how to tie a tie
            open claude and search how to make cake => OPEN_APP com.anthropic.claude | ASK_AI how to make cake
        """.trimIndent().lines()
        for (word in listOf(240L, 330L)) {
            val bad = want.mapNotNull { line ->
                val (said, right) = line.split("=>").map { it.trim() }
                val did = Bench.say(said, word, 200).fired.joinToString(" | ") { f ->
                    val c = f.command
                    listOfNotNull(c.act.name, c.value("app")?.app?.pkg, c.text("query")).joinToString(" ")
                }
                // Claude was opened just before: asking it by name or asking what is open is the same.
                if (did.replace("ASK_AI com.anthropic.claude ", "ASK_AI ") == right.replace("ASK_AI com.anthropic.claude ", "ASK_AI ")) null else "$said: $did"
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

    @Test fun `a message goes to the one who was named and to nobody else`() {
        assumeTrue(Bench.ready)
        val want = """
            open whatsapp and send mom i'll be home late then open youtube music and play kesariya => Mummy: i'll be home late
            send mom i'm coming => Mummy: i'm coming
            send rahul i'm coming and call mom => Rahul Verma: i'm coming
            send priya kya kar rahi ho => Priya: kya kar rahi ho
            send preeya i'm coming => Priya: i'm coming
            reply rahul i'm busy => Rahul Verma: i'm busy
            text mom thanks => Mummy: thanks
            send rahul okay => Rahul Verma: okay
            send rahul okay and open youtube => Rahul Verma: okay
            text rahul thanks bro => Rahul Verma: thanks bro
            send rahul thanks => Rahul Verma: thanks
            send mom ok => Mummy: ok
            send dad yes and lock the phone => Papa: yes
            text rahul no priya i'm coming => Priya: i'm coming
            text rahul no priya is coming => Rahul Verma: no priya is coming
            tell rahul's mom i'm coming => rahul's mom: i'm coming
            send good night to mom and dad => Mummy: good night | Papa: good night
            say hi to mom => Mummy: hi
            send mom is not home => chat: mom is not home
            send hello => chat: hello
            open mom's chat and send hello => chat: hello
            message i'm on my way => chat: i'm on my way
            reply i'm busy => last: i'm busy
            reply mom is at home => last: mom is at home
            say okay => last: okay
        """.trimIndent().lines()
        for (word in listOf(240L, 330L)) {
            val bad = want.mapNotNull { line ->
                val (said, right) = line.split("=>").map { it.trim() }
                val did = final(said, word).filter { it.act == Act.MESSAGE || it.act == Act.REPLY || it.act == Act.REPLY_TO }.joinToString(" | ") { c ->
                    (c.value("contact")?.let { it.contact?.name ?: it.raw } ?: if (c.flag("here")) "chat" else "last") + ": " + c.text("text")
                }
                if (did == right) null else "$said => $did"
            }
            assertTrue(bad.isEmpty(), bad.joinToString("\n", "$word ms a word\n"))
        }
        // However the words arrive, nobody is called or written to who was taken back while they did.
        for (said in listOf("call mom no call dad", "call mom no dad", "call mom actually call dad", "call mom no wait", "text rahul no priya i'm coming", "take a screenshot and send it to rahul on whatsapp"))
            for (bunch in 1..4) for (k in 0L..4L) {
                val did = Bench.say(said, 330, 450, bunch = bunch, dice = java.util.Random(k * 7919)).fired.associateBy({ it.id }, { it.command }).values.filter { it.act != Act.CANCEL }
                val right = when { said.endsWith("wait") -> emptyList(); said.startsWith("call") -> listOf("CALL Papa"); said.startsWith("text") -> listOf("MESSAGE Priya"); else -> listOf("SCREENSHOT null", "SEND_PHOTO Rahul Verma") }
                assertEquals(right, did.map { "${it.act} ${it.value("contact")?.contact?.name}" }, "$said, bunches of $bunch, cut $k")
            }
        // No chat is open: "send hello" goes to nobody, however many messages are waiting for an answer.
        val (p, out) = tell("send hello")
        assertFalse(out.single().ok, p.log.toString())
        assertTrue(p.starts.isEmpty() && p.log.none { it.startsWith("sms") || it.startsWith("reply") }, p.log.toString())
    }

    @Test fun `a no in a message is part of it, or puts it right`() {
        assumeTrue(Bench.ready)
        val want = """
            text rahul i'm coming no problem => MESSAGE Rahul Verma: i'm coming no problem
            text rahul i can come no need to pick me up => MESSAGE Rahul Verma: i can come no need to pick me up
            tell dad the train is late no idea when it comes => MESSAGE Papa: the train is late no idea when it comes
            text rahul on whatsapp no i can't come today => MESSAGE Rahul Verma: no i can't come today
            text rahul i'm actually at home => MESSAGE Rahul Verma: i'm actually at home
            text rahul i'm late sorry bro => MESSAGE Rahul Verma: i'm late sorry bro
            text rahul i have no class and then open youtube => MESSAGE Rahul Verma: i have no class
            text rahul are you coming or no => MESSAGE Rahul Verma: are you coming or no
            text mom no => MESSAGE Mummy: no
            text mom no thanks => MESSAGE Mummy: no thanks
            text rahul ok thanks => MESSAGE Rahul Verma: ok thanks
            tell mom thank you => MESSAGE Mummy: thank you
            message priya okay thanks bro => MESSAGE Priya: okay thanks bro
            reply no thanks => REPLY null: no thanks
            reply thanks bro => REPLY null: thanks bro
            reply thanks to rahul => REPLY_TO Rahul Verma: thanks
            text rahul i'm coming no wait i'm not coming => MESSAGE Rahul Verma: i'm not coming
            text rahul i'm coming with priya no wait with mom => MESSAGE Rahul Verma: i'm coming with mom
            text mom i'm coming at 5 no 6 => MESSAGE Mummy: i'm coming at 6
            text mom i'm coming at 5 tomorrow no 6 => MESSAGE Mummy: i'm coming at 6 tomorrow
            tell rahul the meeting is at 4 no at 5 => MESSAGE Rahul Verma: the meeting is at 5
            text rahul i will be there in 10 minutes no 20 minutes => MESSAGE Rahul Verma: i will be there in 20 minutes
            text rahul i'm coming no =>
            text rahul i'm coming no never mind =>
            text rahul i'm coming no don't send it =>
            text rahul i'm coming no open youtube =>
            text rahul i'm coming no text priya i'm coming => MESSAGE Priya: i'm coming
        """.trimIndent().lines()
        val writes = setOf(Act.MESSAGE, Act.REPLY, Act.REPLY_TO)
        for ((word, lag, bunch) in listOf(Triple(240L, 200L, 1), Triple(330L, 200L, 1), Triple(330L, 500L, 3), Triple(300L, 300L, 100))) {
            val bad = want.mapNotNull { line ->
                val (said, right) = line.split("=>").map { it.trim() }
                val did = Bench.say(said, word, lag, bunch = bunch).fired.associateBy({ it.id }, { it.command }).values.filter { it.act in writes }
                    .joinToString(" | ") { c -> "${c.act} ${c.value("contact")?.contact?.name}: ${c.text("text")}" }
                if (did == right) null else "$said => $did"
            }
            assertTrue(bad.isEmpty(), bad.joinToString("\n", "$word ms a word, $lag ms late, $bunch at a time\n"))
        }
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

    /** What is left of [said] once every step has its final form. */
    private fun final(said: String, word: Long = 330) = Bench.say(said, word, 200).fired.associateBy({ it.id }, { it.command }).values

    @Test fun `what is meant for later is done later`() {
        assumeTrue(Bench.ready)
        val want = """
            stop the music in 30 minutes => Stop the music · 3:00 PM
            stop the music in an hour and a half => Stop the music · 4:00 PM
            pause the music after 20 minutes => Stop the music · 2:50 PM
            turn off the music 20 minutes later => Stop the music · 2:50 PM
            after 20 minutes lock my phone => Lock the phone · 2:50 PM
            lock my phone in 5 minutes => Lock the phone · 2:35 PM
            lock the phone after 10 minutes => Lock the phone · 2:40 PM
            turn off the screen in 10 minutes => Lock the phone · 2:40 PM
            in 30 minutes stop the music and lock the phone => Stop the music · 3:00 PM | Lock the phone · 3:00 PM
            in half an hour turn off the wifi => Turn off Wi-Fi · 3:00 PM
            at 11 pm turn on do not disturb => Turn on Do Not Disturb · 11:00 PM
            turn on do not disturb every night at 11 => Turn on Do Not Disturb · 11:00 PM · every day
            turn off the wifi at midnight => Turn off Wi-Fi · 12:00 AM
            set the volume to 20 in 5 minutes => Volume to 20 · 2:35 PM
            open youtube at 9 => Open YouTube · 9:00 PM
            open youtube 10 minutes from now => Open YouTube · 2:40 PM
            play music at 6 am => Play music · 6:00 AM
            play kesariya at 7 => Play “kesariya” · 7:00 PM
            take a photo in 10 seconds => Take a photo · 2:30 PM
            set a sleep timer for 30 minutes => Stop the music · 3:00 PM
            sleep timer 20 minutes => Stop the music · 2:50 PM
            set a 30 minute sleep timer => Stop the music · 3:00 PM
            cancel the sleep timer => Cancel the sleep timer
            stop the music when this song ends => Stop the music · after this song
            stop after this song => Stop the music · after this song
            turn on do not disturb for an hour => Turn on Do Not Disturb | Turn off Do Not Disturb · 3:30 PM
            turn off the wifi for 10 minutes => Turn off Wi-Fi | Turn on Wi-Fi · 2:40 PM
            put the phone on silent for 2 hours => Put the phone on silent | Sound back on · 4:30 PM
            silent mode till 6 pm => Silent mode | Sound back on · 6:00 PM
            turn on do not disturb until tomorrow morning => Turn on Do Not Disturb | Turn off Do Not Disturb · tomorrow 9:00 AM
            play lofi for 30 minutes => Play “lofi” | Stop the music · 3:00 PM
            pause the music for 5 minutes => Pause | Play music · 2:35 PM
            unmute after 5 minutes => Unmute · 2:35 PM
            stop the music in 10 minutes no 20 minutes => Stop the music · 2:50 PM
            open spotify and play kesariya for 20 minutes => Open Spotify | Play “kesariya” on Spotify | Stop the music · 2:50 PM
            open youtube and play lofi for 30 minutes => Open YouTube | Play “lofi” on YouTube | Stop the music · 3:00 PM
            open whatsapp and lock the phone in 10 minutes => Open WhatsApp | Lock the phone · 2:40 PM
            call mom in 10 minutes => Remind you · “Call Mummy” · 2:40 PM
            at 5 call mom => Remind you · “Call Mummy” · 5:00 PM
            call mom in the evening => Remind you · “Call Mummy” · 6:00 PM
        """.trimIndent().lines()
        for (word in listOf(240L, 330L)) {
            val bad = want.mapNotNull { line ->
                val (said, right) = line.split("=>").map { it.trim() }
                val did = final(said, word).joinToString(" | ") { Describe.line(it, NOW) }
                if (did == right) null else "$said => $did"
            }
            assertTrue(bad.isEmpty(), bad.joinToString("\n", "$word ms a word\n"))
        }
    }

    @Test fun `a time that belongs to the words stays there`() {
        assumeTrue(Bench.ready)
        fun did(said: String) = final(said).joinToString(" | ") { c -> listOfNotNull(c.act.name, c.text("text"), c.text("query"), c.text("song"), c.value("dur")?.seconds?.toString()).joinToString(" ") }
        assertEquals("MESSAGE i will be there in 10 minutes", did("text rahul i will be there in 10 minutes"))
        assertEquals("MESSAGE i'll be home at 7", did("tell mom i'll be home at 7"))
        assertEquals("TIMER 600 | RESUME", did("set a timer for 10 minutes and play some music"))
        assertEquals("SCREEN_TIMEOUT 300", did("set the screen timeout to 5 minutes"))
        assertEquals("SEEK_FWD 30", did("skip 30 seconds"))
        assertEquals("REMINDER call mom", did("in 10 minutes remind me to call mom"))
        assertEquals("PLAY summer of 69", did("play summer of 69"))
        assertEquals("VOLUME", did("set volume at 20"))
    }

    @Test fun `what was done too early is taken back`() {
        assumeTrue(Bench.ready)
        // "Stop the music" is done the moment it is said, and then come the words "in 30 minutes".
        val (p, out) = tell("stop the music in 30 minutes") { mediaNow = MediaInfo("com.spotify.music", true, "Believer", "Imagine Dragons") }
        assertTrue(p.mediaNow!!.playing, p.log.toString())
        assertEquals(listOf("later Stop the music @ 2026-12-12T15:00"), p.log.filter { it.startsWith("later") })
        assertEquals("Stop the music in 30 minutes", out.last().text)
        // Nothing was playing, so nothing starts now.
        assertTrue(tell("stop the music in 30 minutes") { mediaNow = MediaInfo("com.spotify.music", false, "Believer", "Imagine Dragons") }.first.log.none { it == "media PLAY" })
        val (q, _) = tell("turn on do not disturb at 11 pm")
        assertTrue(q.settingsNow["dnd"] != true, q.log.toString())
        assertEquals(1, q.log.count { it.startsWith("later") }, q.log.toString())
        // Only as long as the song goes on.
        val (r, _) = tell("stop after this song") { mediaNow = MediaInfo("com.spotify.music", true, "Believer", "Imagine Dragons", 60_000, 204_000) }
        assertEquals(listOf("later Stop the music @ 2026-12-12T14:32:24"), r.log.filter { it.startsWith("later") })
        val (s, o) = tell("cancel the sleep timer") { waitingNow += "Stop the music" to NOW.plusMinutes(20); waitingNow += "Lock the phone" to NOW.plusMinutes(20) }
        assertEquals("Sleep timer off", o.single().text)
        assertEquals(listOf("Lock the phone"), s.waitingNow.map { it.first })
        // "No, cancel" takes back the step before it, and only that one.
        assertEquals(emptyList(), tell("lock the phone in 10 minutes no cancel").first.waitingNow.toList())
        assertEquals(listOf("set torch true", "set torch false"), tell("turn on the torch no cancel").first.log.toList())
        assertEquals(listOf("volume music 80", "volume music 50"), tell("set the volume to 80 no cancel that").first.log.toList())
        assertEquals(listOf("set dnd true"), tell("turn on do not disturb and don't turn on bluetooth").first.log.toList())
        assertEquals(listOf("set dnd true"), tell("turn on do not disturb and text mom i'm late no cancel").first.log.toList())
    }

    @Test fun `a step keeps its meaning while it waits`() {
        assumeTrue(Bench.ready)
        for (said in listOf("turn on do not disturb", "set the volume to 20", "open youtube", "play kesariya", "put the phone on silent", "lock the phone", "close whatsapp")) {
            val c = final(said).single()
            assertEquals(Live.sign(c), Live.sign(Packed.read(Packed.write(c))!!), said)
        }
        // Whatever else is in there, it never calls or writes to anybody by itself.
        for (said in listOf("call mom", "text mom i'm late", "uninstall whatsapp", "send it")) assertEquals(null, Packed.read(Packed.write(final(said).single())), said)
        assertEquals(null, Packed.read("nonsense"))
    }

    @Test fun `steps inside an app stay inside it`() {
        assumeTrue(Bench.ready)
        fun did(said: String) = final(said).drop(1).joinToString(" | ") { c -> listOfNotNull(c.act.name, c.value("app")?.app?.label, c.text("query") ?: c.text("label") ?: c.text("text") ?: c.text("place") ?: c.key("url") ?: c.key("btn")).joinToString(" ") }
        assertEquals("SEARCH Netflix stranger things", did("open netflix and play stranger things"))
        // Maps opens at once, and the search takes the place of that step.
        assertEquals("coffee shops", final("open maps and search for coffee shops").single().also { assertEquals(Act.MAP_SEARCH, it.act) }.text("place"))
        assertEquals("OPEN_URL https://www.youtube.com/playlist?list=WL", did("open youtube and play my watch later"))
        assertEquals("BUTTON like", did("open instagram and like the first post"))
        assertEquals("TAP new chat | TYPE hello", did("open claude start a new chat and type hello"))
        assertEquals("SEARCH Chrome weather in delhi | TAP_NTH", did("open chrome and search weather in delhi then open the first result"))
        // Said twice in one go, and done once.
        assertEquals(1, Bench.say("open instagram and go to reels and scroll").fired.count { it.command.act == Act.TAP })
    }

    private companion object {
        const val SEND = "android.intent.action.SEND"
        val NOW: java.time.LocalDateTime = FakePhone(FakeWorld()).now()
    }
}
