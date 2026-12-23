package ai.nexus.core.mind

import ai.nexus.core.FakePhone
import ai.nexus.core.FakeWorld
import ai.nexus.core.Rig
import ai.nexus.core.Ui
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
