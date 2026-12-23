package ai.nexus.core

import ai.nexus.core.exec.CallState
import ai.nexus.core.exec.ExecSettings
import ai.nexus.core.exec.Global
import ai.nexus.core.exec.MediaInfo
import ai.nexus.core.exec.Notice
import ai.nexus.core.exec.Perm
import ai.nexus.core.screen.Bounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The flows, end to end, on a scripted phone: what Jarvis presses, starts and sends for each command. */
class ExecutorTest {
    private fun rig(settings: ExecSettings = ExecSettings(), f: FakePhone.() -> Unit = {}): Pair<FakePhone, Rig> {
        val p = FakePhone(FakeWorld()).apply(f)
        return p to Rig(p, settings)
    }

    private fun why(p: FakePhone, r: Report) = "\n" + r.steps.joinToString("\n") { "${it.command} → ${it.outcome.ok} ${it.outcome.text} / ${it.outcome.detail}" } + "\n--- log\n" + p.log.joinToString("\n")

    private fun ok(p: FakePhone, r: Report) = assertTrue(r.ok, why(p, r))

    // ================================================================== messages

    @Test
    fun whatsappMessageIsSentAndJarvisGoesBack() {
        val (p, x) = rig(ExecSettings(confirmSeconds = 3))
        p.onStart = { s -> if (s.data.orEmpty().startsWith("https://api.whatsapp.com/send")) p.show(Ui.waChat("Priya", "I'm coming")); true }
        val r = x.run("message Priya on WhatsApp saying I'm coming")
        ok(p, r)
        assertTrue(p.starts.any { it.data == "https://api.whatsapp.com/send?phone=919999912345&text=I%27m+coming" && it.pkg == "com.whatsapp" }, why(p, r))
        assertTrue(p.did("click Send"), why(p, r))
        assertEquals("global HOME", p.log.last(), why(p, r))
        assertEquals("WhatsApp to Priya | I'm coming", p.confirms.single())
    }

    @Test
    fun cancelledConfirmSendsNothing() {
        val (p, x) = rig(ExecSettings(confirmSeconds = 3)) { confirmAnswer = false }
        val r = x.run("text Priya see you soon")
        assertEquals("Cancelled", r.last!!.text, why(p, r))
        assertFalse(p.did("start"), why(p, r))
        assertFalse(p.did("sms"), why(p, r))
    }

    @Test
    fun notOnWhatsAppFallsBackToSms() {
        val (p, x) = rig()
        p.onStart = { s ->
            if (s.data.orEmpty().contains("api.whatsapp.com")) p.show(Ui.screen("com.whatsapp",
                Ui.node("The phone number +91 90000 33333 isn't on WhatsApp.", b = Ui.row(1000)), Ui.node("OK", click = true, b = Bounds(800, 1300, 1000, 1400))))
            true
        }
        val r = x.run("send a whatsapp to Rohan saying I'll be late")
        ok(p, r)
        assertTrue(p.did("sms 90000 33333: I'll be late"), why(p, r))
        assertEquals("Texted Rohan", r.last!!.text)
    }

    @Test
    fun smsGoesStraightOutWithPermission() {
        val (p, x) = rig()
        val r = x.run("send an sms to papa saying call me when free")
        ok(p, r)
        assertTrue(p.did("sms +91 98100 22222: call me when free"), why(p, r))
    }

    @Test
    fun replyFromThePocketUsesTheNotification() {
        val (p, x) = rig {
            locked = true; unlockable = false
            noticesNow += Notice("k1", "com.whatsapp", "Amit Kumar", "Where are you?", 1L, isMessage = true, canReply = true)
        }
        val r = x.run("reply on my way")
        ok(p, r)
        assertTrue(p.did("reply Amit Kumar: on my way"), why(p, r))
        assertFalse(p.did("unlock") && p.did("start"), why(p, r))
    }

    @Test
    fun replyToNamedPersonPicksTheirNotification() {
        val (p, x) = rig {
            noticesNow += Notice("k1", "com.whatsapp", "Neha Singh", "Lunch?", 2L, isMessage = true, canReply = true)
            noticesNow += Notice("k2", "com.whatsapp", "Amit Kumar", "Where are you?", 1L, isMessage = true, canReply = true)
        }
        val r = x.run("reply to Amit saying 10 minutes")
        ok(p, r)
        assertTrue(p.did("reply Amit Kumar: 10 minutes"), why(p, r))
    }

    @Test
    fun replyInsideAnOpenChatTypesAndSends() {
        val (p, x) = rig { screenNow = Ui.waChat("Neha Singh") }
        val r = x.run("reply sure, see you there")
        ok(p, r)
        assertTrue(p.did("settext sure, see you there"), why(p, r))
        assertTrue(p.did("click Send"), why(p, r))
    }

    @Test
    fun readingMessagesHidesOtps() {
        val (p, x) = rig {
            noticesNow += Notice("a", "com.whatsapp", "Priya", "Reached home", 3L, isMessage = true, canReply = true)
            noticesNow += Notice("b", "com.google.android.apps.messaging", "AX-HDFCBK", "Your OTP is 482913", 2L, isMessage = true, canReply = false)
        }
        val r = x.run("show my messages")
        ok(p, r)
        assertEquals("1 new message", r.last!!.text, why(p, r))
        assertFalse(r.last!!.detail.orEmpty().contains("482913"))
    }

    @Test
    fun emailToANamesakeWithAnAddress() {
        val (p, x) = rig()
        p.onStart = { s -> if (s.data.orEmpty().startsWith("mailto:")) p.show(Ui.screen("com.google.android.gm", Ui.node(desc = "Send", id = "com.google.android.gm:id/send", click = true, b = Bounds(900, 80, 1000, 180)))); true }
        val r = x.run("email Rahul about the project update")
        ok(p, r)
        assertTrue(p.starts.any { it.data.orEmpty().startsWith("mailto:rahul.sharma%40gmail.com?subject=The%20project%20update") }, why(p, r))
        assertTrue(p.did("click Send"), why(p, r))
    }

    // ================================================================== calls

    @Test
    fun callingAStarredContact() {
        val (p, x) = rig()
        val r = x.run("call mummy")
        ok(p, r)
        assertTrue(p.did("call +91 98100 11111"), why(p, r))
    }

    @Test
    fun namesakesAreSettledByWhoYouCallMost() {
        val (p, x) = rig { affinities["98111 00000"] = 9; affinities["98765 43210"] = 2 }
        val r = x.run("call Rahul")
        ok(p, r)
        assertTrue(p.did("call 98111 00000"), why(p, r))
        assertTrue(p.asked.isEmpty())
    }

    @Test
    fun namesakesWithoutHistoryAreAskedOnScreen() {
        val (p, x) = rig { chooseAnswer = 1 }
        val r = x.run("call Rahul")
        ok(p, r)
        assertEquals(1, p.asked.size, why(p, r))
        assertTrue(p.did("call ${if (p.asked[0].second[1] == "Rahul Verma") "98111 00000" else "98765 43210"}"), why(p, r))
    }

    @Test
    fun whatsappVideoCall() {
        val (p, x) = rig()
        val r = x.run("video call Neha")
        ok(p, r)
        assertTrue(p.did("wacall Neha Singh video"), why(p, r))
    }

    @Test
    fun answerAndHangUp() {
        val (p, x) = rig { callStateNow = CallState.RINGING }
        ok(p, x.run("answer the call"))
        assertEquals(CallState.IN_CALL, p.callStateNow)
        ok(p, x.run("put it on speaker"))
        assertTrue(p.did("speaker true"), p.log.toString())
        ok(p, x.run("hang up"))
        assertEquals(CallState.IDLE, p.callStateNow)
    }

    // ================================================================== music

    @Test
    fun playASongFromThePocket() {
        val (p, x) = rig { locked = true; unlockable = false; screenNow = null }
        val r = x.run("play Kesariya")
        ok(p, r)
        assertTrue(p.did("playsearch com.spotify.music Kesariya"), why(p, r))
    }

    @Test
    fun playOnYoutube() {
        val (p, x) = rig()
        val r = x.run("play lofi beats on youtube")
        ok(p, r)
        assertTrue(p.starts.any { it.data == "vnd.youtube:dQw4w9WgXcQ" }, why(p, r))
    }

    @Test
    fun pauseNextAndVolume() {
        val (p, x) = rig { mediaNow = MediaInfo("com.spotify.music", true, "Kesariya", "Arijit Singh") }
        ok(p, x.run("pause"))
        assertFalse(p.mediaNow!!.playing)
        ok(p, x.run("next song"))
        ok(p, x.run("volume up"))
        assertEquals(60, p.volumes["music"], p.log.toString())
        ok(p, x.run("set volume to 30 percent"))
        assertEquals(30, p.volumes["music"], p.log.toString())
        ok(p, x.run("undo"))
        assertEquals(60, p.volumes["music"], p.log.toString())
    }

    /** Undo takes back all that the last sentence did, not just the end of it. */
    @Test
    fun undoTakesBackTheWholeSentence() {
        val (p, x) = rig { volumes["music"] = 50 }
        ok(p, x.run("set volume to 30 percent and turn on the flashlight"))
        assertEquals(30 to true, p.volumes["music"] to p.settingsNow["torch"])
        ok(p, x.run("undo"))
        assertEquals(50 to false, p.volumes["music"] to p.settingsNow["torch"], p.log.toString())
        assertFalse(x.run("undo").ok && p.volumes["music"] != 50, "nothing older is touched")
    }

    // ================================================================== settings

    @Test
    fun torchIsDirect() {
        val (p, x) = rig()
        val r = x.run("turn on the flashlight")
        ok(p, r)
        assertTrue(p.did("set torch true"), why(p, r))
        ok(p, x.run("undo"))
        assertEquals(false, p.settingsNow["torch"])
    }

    @Test
    fun alreadyOnSaysSoWithoutTouchingAnything() {
        val (p, x) = rig()
        val r = x.run("turn on wifi")
        assertEquals("Wi-Fi is already on", r.last!!.text, why(p, r))
        assertFalse(p.did("global"))
    }

    @Test
    fun bluetoothThroughQuickSettings() {
        val (p, x) = rig()
        val tile = Ui.node("Bluetooth", state = "Off", click = true, b = Bounds(560, 300, 1040, 460))
        p.qsScreen = Ui.screen("com.android.systemui", Ui.node("Internet", state = "On", click = true, b = Bounds(40, 300, 520, 460)), tile)
        p.onClick = { n -> if (n.id == tile.id) p.settingsNow["bluetooth"] = true }
        val r = x.run("turn on bluetooth")
        ok(p, r)
        assertEquals(true, p.settingsNow["bluetooth"], why(p, r))
        assertTrue(p.did("global DISMISS_SHADE"), why(p, r))
    }

    @Test
    fun twoTogglesInOneBreath() {
        val (p, x) = rig()
        val r = x.run("turn on the torch and turn on do not disturb")
        ok(p, r)
        assertEquals(2, r.steps.size, why(p, r))
        assertEquals(true, p.settingsNow["dnd"])
    }

    @Test
    fun brightnessAndRinger() {
        val (p, x) = rig()
        ok(p, x.run("brightness 80 percent"))
        assertEquals(80, p.brightnessNow)
        ok(p, x.run("put my phone on silent"))
        assertEquals("silent", p.ringerNow, p.log.toString())
    }

    // ================================================================== clock

    @Test
    fun wakeMeUpMeansTheMorning() {
        val (p, x) = rig()
        val r = x.run("wake me up at 6:30")
        ok(p, r)
        val a = p.starts.single { it.action == "android.intent.action.SET_ALARM" }
        assertEquals(6, a.extras["android.intent.extra.alarm.HOUR"], why(p, r))
        assertEquals(30, a.extras["android.intent.extra.alarm.MINUTES"], why(p, r))
    }

    @Test
    fun alarmInTheEvening() {
        val (p, x) = rig()
        val r = x.run("set an alarm for 7 pm")
        ok(p, r)
        assertEquals(19, p.starts.single().extras["android.intent.extra.alarm.HOUR"], why(p, r))
    }

    @Test
    fun timerLength() {
        val (p, x) = rig()
        val r = x.run("set a timer for 5 minutes")
        ok(p, r)
        assertEquals(300, (p.starts.single().extras["android.intent.extra.alarm.LENGTH"] as Number).toInt(), why(p, r))
    }

    @Test
    fun reminderGoesThroughJarvis() {
        val (p, x) = rig()
        val r = x.run("remind me to call the bank tomorrow at 10 am")
        ok(p, r)
        assertTrue(p.did("remind "), why(p, r))
        assertTrue(p.log.any { it.contains("2026-12-13T10:00") }, why(p, r))
    }

    // ================================================================== the screen

    @Test
    fun tapWhatItSays() {
        val (p, x) = rig {
            screenNow = Ui.screen("com.google.android.youtube", Ui.node("Subscribe", click = true, b = Bounds(700, 900, 1000, 1000)), Ui.node("Share", click = true, b = Bounds(100, 900, 300, 1000)))
        }
        val r = x.run("tap subscribe")
        ok(p, r)
        assertTrue(p.did("click Subscribe"), why(p, r))
    }

    @Test
    fun tapTheSecondResult() {
        val rows = (0 until 4).map { i -> Ui.node(click = true, b = Ui.row(400 + i * 200), kids = listOf(Ui.node("Video number ${i + 1}", b = Bounds(200, 420 + i * 200, 1000, 500 + i * 200)))) }
        val (p, x) = rig { screenNow = Ui.screen("com.google.android.youtube", Ui.node(scroll = true, b = Bounds(0, 300, 1080, 2300), kids = rows)) }
        val r = x.run("open the second video")
        ok(p, r)
        assertTrue(p.log.any { it == "click Video number 2" || it.startsWith("click") }, why(p, r))
        assertEquals("Video number 2", r.last!!.detail, why(p, r))
    }

    @Test
    fun typingAppendsToWhatIsThere() {
        val (p, x) = rig { screenNow = Ui.screen("com.google.android.keep", Ui.node("Buy milk", edit = true, focused = true, b = Bounds(0, 300, 1080, 600))) }
        ok(p, x.run("type and eggs comma bread full stop"))
        assertTrue(p.did("settext Buy milk and eggs, bread."), p.log.toString())
        ok(p, x.run("delete the last 2 words"))
        assertTrue(p.did("settext Buy milk and"), p.log.toString())
    }

    @Test
    fun neverTypesPasswords() {
        val (p, x) = rig { screenNow = Ui.screen("com.instagram.android", Ui.node(hint = "Password", edit = true, focused = true, password = true, b = Bounds(0, 800, 1080, 950))) }
        val r = x.run("type hunter2")
        assertFalse(r.ok, why(p, r))
        assertFalse(p.did("settext"))
    }

    @Test
    fun moneyStaysWithTheOwner() {
        val (p, x) = rig()
        val r = x.run("send 500 rupees to Rahul on Google Pay")
        assertFalse(r.ok, why(p, r))
        assertEquals("Money stays with you", r.last!!.text, why(p, r))
        assertTrue(p.starts.isEmpty())

        val (p2, x2) = rig { screenNow = Ui.screen("com.phonepe.app", Ui.node("Pay ₹500", click = true, b = Bounds(100, 2000, 1000, 2150))) }
        val r2 = x2.run("tap pay")
        assertFalse(r2.ok, why(p2, r2))
        assertFalse(p2.did("click"))
    }

    @Test
    fun lockedPhoneSaysUnlockForScreenWork() {
        val (p, x) = rig { locked = true; unlockable = false }
        val r = x.run("scroll down")
        assertFalse(r.ok, why(p, r))
        assertEquals("Unlock your phone first", r.last!!.text)
    }

    @Test
    fun openThenSearchInsideTheApp() {
        val (p, x) = rig()
        p.onOpen = { pkg -> Ui.screen(pkg, Ui.node(desc = "Search", id = "menu_item_search", click = true, b = Bounds(900, 80, 1000, 180))) }
        val r = x.run("open youtube and search for lofi music")
        ok(p, r)
        assertEquals(2, r.steps.size, why(p, r))
        assertTrue(p.did("open com.google.android.youtube"), why(p, r))
        assertTrue(p.starts.any { it.data.orEmpty().contains("youtube.com/results?search_query=lofi") } || p.did("settext lofi music"), why(p, r))
    }

    @Test
    fun closeAnAppFromRecents() {
        val (p, x) = rig { screenNow = Ui.screen("com.instagram.android") }
        val card = Ui.node(desc = "Instagram", click = true, b = Bounds(140, 400, 940, 1900))
        p.onGlobal = { g -> if (g == Global.RECENTS) p.show(Ui.screen(Ui.LAUNCHER, card)) }
        val r = x.run("close instagram")
        ok(p, r)
        assertTrue(p.did("global RECENTS"), why(p, r))
        assertTrue(p.did("action Dismiss") || p.did("swipe"), why(p, r))
    }

    // ================================================================== answers & fallbacks

    @Test
    fun quickAnswers() {
        val (p, x) = rig { batteryNow = ai.nexus.core.exec.Battery(23, true, 75) }
        assertEquals("Battery 23%", x.run("how much battery is left").last!!.text)
        assertEquals("2:30 PM", x.run("what time is it").last!!.text)
        val calc = x.run("what is 25 times 4")
        assertTrue(calc.last!!.text.endsWith("= 100"), why(p, calc))
    }

    @Test
    fun anythingUnknownIsSearchedNeverShrugged() {
        val (p, x) = rig()
        val r = x.run("who won the cricket match yesterday")
        ok(p, r)
        assertTrue(p.starts.any { it.action == "android.intent.action.WEB_SEARCH" || it.data.orEmpty().contains("google.com/search") }, why(p, r))
    }

    @Test
    fun againRepeatsTheLastCommand() {
        val (p, x) = rig()
        ok(p, x.run("volume up"))
        ok(p, x.run("again"))
        assertEquals(70, p.volumes["music"], p.log.toString())
    }

    @Test
    fun sendTheLastPhotoOnWhatsapp() {
        val (p, x) = rig()
        p.onStart = { s -> if (s.action == "android.intent.action.SEND") p.show(Ui.screen("com.whatsapp", Ui.node(desc = "Send", id = "com.whatsapp:id/send", click = true, b = Bounds(920, 2200, 1040, 2320)))); true }
        val r = x.run("send my last photo to Priya")
        ok(p, r)
        val send = p.starts.single { it.action == "android.intent.action.SEND" }
        assertEquals("919999912345@s.whatsapp.net", send.extras["jid"], why(p, r))
        assertTrue(p.did("click Send"), why(p, r))
        assertTrue(Perm.MEDIA_FILES in p.perms)
    }
}
