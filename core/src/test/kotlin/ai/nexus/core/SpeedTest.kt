package ai.nexus.core

import ai.nexus.core.command.AppInfo
import ai.nexus.core.exec.CallState
import ai.nexus.core.exec.MediaInfo
import ai.nexus.core.screen.Bounds
import ai.nexus.core.screen.ScreenSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Jarvis itself may never keep its owner waiting. The simulated clock only moves while Jarvis waits, so the time a
 * command took is exactly the time it wasted, plus whatever the phone needed to open an app.
 */
class SpeedTest {
    private fun phone(set: FakePhone.() -> Unit = {}) = FakePhone(FakeWorld().apply { appList += AppInfo("Claude", CLAUDE) }).apply {
        // WhatsApp's own link opens the chat with the words typed in.
        onStart = { s ->
            if (s.data?.startsWith("https://api.whatsapp.com/send") == true) {
                val num = s.data!!.substringAfter("phone=").substringBefore('&')
                val who = world.contactList.first { c -> c.numbers.any { n -> num.endsWith(n.filter { it.isDigit() }.takeLast(10)) } }
                val text = s.data!!.substringAfter("&text=", "").replace("+", " ").ifEmpty { null }
                later(openDelay) { show(Ui.waChat(who.name, text)) }
            } else if (s.action == "android.media.action.STILL_IMAGE_CAMERA") show(Ui.screen("com.android.camera", Ui.node(desc = "Shutter", id = "shutter_button", click = true, b = Bounds(440, 2000, 640, 2200))))
            else s.pkg?.let { p -> later(openDelay) { show(onOpen(p)) } }
            true
        }
        set()
    }

    private fun FakePhone.later(ms: Long, f: () -> Unit) = if (ms == 0L) f() else after(ms, f)

    @Test fun `nothing waits when the phone reacts at once`() {
        val said = listOf(
            "open WhatsApp", "open YouTube", "go home", "go back", "go back twice", "recent apps", "show notifications", "lock the phone", "take a screenshot",
            "volume up", "set volume to 40", "mute", "brightness 70", "torch on", "silent mode", "open Wi-Fi settings", "turn on do not disturb",
            "call Mummy", "WhatsApp Papa", "message Priya I am on my way", "open Amit's chat", "redial",
            "play Kesariya on Spotify", "play lofi on YouTube", "pause", "next song", "previous song", "skip 30 seconds", "shuffle on",
            "set an alarm for 7 am", "set a timer for 5 minutes", "remind me to drink water at 6 pm", "show my alarms",
            "navigate to India Gate", "book an Uber to the airport", "where is the nearest ATM", "show traffic",
            "search YouTube for cooking videos", "search for shoes on Flipkart", "google best phones under 20000", "open github.com", "install Telegram",
            "what time is it", "battery", "what is 24 times 17", "how much storage is left", "take a photo", "open downloads",
        )
        val slow = said.mapNotNull { s ->
            val p = phone { mediaNow = MediaInfo("com.spotify.music", false, "Old song", "Someone", 1000, 200_000) }
            val r = Rig(p).run(s)
            assertTrue(r.ok, "$s: ${r.steps.map { it.outcome }}")
            if (r.ms > 0) "$s: ${r.ms} ms" else null
        }
        assertEquals(emptyList(), slow)
    }

    @Test fun `answering and ending calls is instant`() {
        val p = phone { callStateNow = CallState.RINGING }
        assertEquals(0, Rig(p).run("answer the call").ms)
        assertEquals(0, Rig(p).run("hang up").ms)
        assertTrue(p.did("answer") && p.did("endcall"))
    }

    /** "Open WhatsApp, open YouTube, open Play Store, open YouTube Music": each goes out at once, however slow the apps are. */
    @Test fun `apps open one after another without waiting for each other`() {
        val p = phone { openDelay = 900 }
        val rig = Rig(p)
        rig.x.begin()
        listOf("open WhatsApp", "open YouTube", "open Play Store", "open YouTube Music").forEachIndexed { i, s -> assertTrue(rig.x.run(i, rig.commands(s).single()).ok) }
        assertEquals(listOf("open com.whatsapp", "open com.google.android.youtube", "open com.android.vending", "open com.google.android.apps.youtube.music"), p.log)
        assertEquals(0, p.t)
    }

    /** Things that don't need the screen don't wait for an app that is still opening. */
    @Test fun `volume and torch don't wait for an app to open`() {
        val p = phone { openDelay = 900 }
        val r = Rig(p).run("open YouTube and turn on the flashlight and set volume to 30 and set a timer for 10 minutes")
        assertTrue(r.ok)
        assertEquals(0, r.ms)
    }

    /** A chat app like the real ones: a splash, then the box, and a send button that shows up once there is text. */
    private fun FakePhone.chatApp(splash: Long, ready: Long, button: Long) {
        fun chat(text: String?, send: Boolean): ScreenSnapshot = Ui.screen(CLAUDE, *listOfNotNull(
            Ui.node(text, hint = "Chat with Claude", edit = true, focused = true, b = Bounds(40, 2100, 900, 2250)),
            if (send) Ui.node(desc = "Send message", click = true, b = Bounds(920, 2100, 1040, 2250)) else null,
        ).toTypedArray())
        onOpen = { pkg -> if (pkg == CLAUDE) Ui.screen(CLAUDE) else Ui.screen(pkg) }
        openDelay = splash
        onType = { _, _ -> if (screenNow?.packageName == CLAUDE) after(button) { screenNow = chat(screenNow!!.nodes.first { it.editable }.text, true) } }
        onClick = { n -> if (n.label == "Send message") { sent += screenNow!!.nodes.first { it.editable }.text!!; screenNow = chat(null, false) } }
        // The box appears [ready] after the app was asked to open.
        whenOpened = { pkg -> if (pkg == CLAUDE) after(ready) { screenNow = chat(null, false) } }
    }

    /** The owner's own example, start to end. The only time spent is Claude's own: its box after 1.1 s, its button 30 ms later. */
    @Test fun `a whole chain takes only the time the apps take`() {
        val p = phone { chatApp(splash = 600, ready = 1100, button = 30) }
        val r = Rig(p).run("open Claude and type how to make cake and then send it and then open YouTube and play Kesariya on YouTube")
        assertTrue(r.ok, r.steps.map { it.outcome }.toString())
        assertEquals(listOf("how to make cake"), p.sent)
        assertEquals(1130, r.ms)
        assertTrue(p.log.indexOf("open com.google.android.youtube") > p.log.indexOf("click Send message"))
        assertTrue(p.starts.last().data!!.startsWith("vnd.youtube:"))
    }

    /** While the words are still being said the app opens and fills in, so at the end only Send is left. */
    @Test fun `spoken words are already in the box when the sentence ends`() {
        val p = phone { chatApp(splash = 600, ready = 1100, button = 30) }
        val rig = Rig(p)
        val open = rig.commands("open Claude").single()
        val type = { t: String -> rig.commands("type $t").single() }
        rig.x.begin()
        rig.x.run(0, open)
        for (t in listOf("how", "how to", "how to make", "how to make cake")) rig.x.draft(1, type(t))
        val ready = p.t
        rig.x.run(1, type("how to make cake"))
        rig.x.run(2, rig.commands("send it").single())
        rig.x.idle()
        assertEquals(1100, ready)
        assertEquals(listOf("how to make cake"), p.sent)
        assertTrue(p.t - ready <= 30, "${p.t - ready} ms after the last word")
    }

    /** Android's picture of the screen follows a moment behind. What a box holds is asked from the box itself. */
    @Test fun `a corrected word is written even when the screen still shows the old one`() {
        val old = ArrayList<ScreenSnapshot?>()
        val p = object : FakePhone(FakeWorld().apply { appList += AppInfo("Claude", CLAUDE) }) {
            /** The screen as it was before the last word was written. */
            override fun screen(): ScreenSnapshot? = old.lastOrNull() ?: screenNow
            override fun setText(node: ai.nexus.core.screen.UiNode, text: String): Boolean { val was = screenNow; return super.setText(node, text).also { old += was } }
            override fun fresh(node: ai.nexus.core.screen.UiNode) = screenNow!!.nodes.first { it.id == node.id }
        }
        p.screenNow = Ui.screen(CLAUDE, Ui.node(hint = "Chat with Claude", edit = true, focused = true, b = Bounds(40, 2100, 900, 2250)))
        val rig = Rig(p)
        rig.x.begin()
        for (t in listOf("how to make", "how to make cake", "how to make cake and")) rig.x.draft(1, rig.commands("type $t").single())
        assertTrue(rig.x.run(1, rig.commands("type how to make cake").single()).ok)
        assertEquals("how to make cake", p.screenNow!!.nodes.first { it.editable }.text)
    }

    /** "type hello and send it and type how are you": the second text doesn't go behind the first while the box is being emptied. */
    @Test fun `the next message starts in an empty box`() {
        val p = phone { chatApp(splash = 0, ready = 0, button = 0) }
        val empties = p.onClick
        p.onClick = { n -> if (n.label == "Send message") p.after(120) { empties(n) } else empties(n) }
        val r = Rig(p).run("open Claude and type hello and then send it and then type how are you and then send it")
        p.awaitChange(1000)
        assertTrue(r.ok, r.steps.map { it.outcome }.toString())
        assertEquals(listOf("hello", "how are you"), p.sent)
    }

    /** On a slow phone the box is on screen before it takes any words, and what it took may be gone when the app is through starting. */
    @Test fun `an app that is still starting gets the words as soon as it takes them`() {
        val p = phone { chatApp(splash = 600, ready = 700, button = 30); takesTextFrom = 1900 }
        val rig = Rig(p)
        rig.x.begin()
        rig.x.run(0, rig.commands("open Claude").single())
        for (t in listOf("how", "how to make")) rig.x.draft(1, rig.commands("type $t").single())
        assertTrue(rig.x.run(1, rig.commands("type how to make cake").single()).ok)
        assertTrue(rig.x.run(2, rig.commands("send it").single()).ok)
        assertEquals(listOf("how to make cake"), p.sent)
        assertTrue(p.t in 1900..2100, "${p.t} ms")
    }

    @Test fun `words an app lost while it was starting are written again before Send`() {
        val p = phone { chatApp(splash = 300, ready = 400, button = 30) }
        val rig = Rig(p)
        rig.x.begin()
        rig.x.run(0, rig.commands("open Claude").single())
        assertTrue(rig.x.run(1, rig.commands("type hello").single()).ok)
        // The app begins its screen anew.
        p.screenNow = Ui.screen(CLAUDE, Ui.node(hint = "Chat with Claude", edit = true, focused = true, b = Bounds(40, 2100, 900, 2250)))
        assertTrue(rig.x.run(2, rig.commands("send it").single()).ok)
        assertEquals(listOf("hello"), p.sent)
    }

    /** The first try failed because the box came late. The corrected words are the same step: they still count, and so does Send. */
    @Test fun `a corrected step runs even though its first try failed`() {
        val p = phone { screenNow = Ui.screen(CLAUDE) }
        val rig = Rig(p)
        rig.x.begin()
        assertTrue(!rig.x.run(1, rig.commands("type how to make").single()).ok)
        assertEquals("Skipped", rig.x.run(2, rig.commands("send it").single()).text)
        p.screenNow = Ui.waChat("Priya", null)
        assertTrue(rig.x.run(1, rig.commands("type how to make cake").single()).ok)
        assertTrue(rig.x.run(2, rig.commands("send it").single()).ok)
        assertEquals(listOf("how to make cake"), p.sent)
    }

    /** When an app never opens, nothing may be typed or sent into whatever is in front instead. */
    @Test fun `a chain stops at the step that failed`() {
        val p = phone { installedPkgs -= CLAUDE; screenNow = Ui.waChat("Priya", "half a message") }
        val r = Rig(p).run("open Claude and type how to make cake and then send it and then volume up")
        assertTrue(p.sent.isEmpty())
        assertEquals(0, p.count("settext"))
        assertTrue(r.steps.last().outcome.ok, "the volume has nothing to do with it")
    }

    /** A scroll that finds nothing to scroll doesn't take the owner anywhere, so the next step still counts. */
    @Test fun `a failed scroll does not stop the rest`() {
        val p = phone { screenNow = Ui.waChat("Priya", null) }
        val r = Rig(p).run("like this and then type hello")
        assertEquals(1, p.count("settext hello"))
        assertTrue(r.steps.last().outcome.ok)
    }

    companion object { const val CLAUDE = "com.anthropic.claude" }
}
