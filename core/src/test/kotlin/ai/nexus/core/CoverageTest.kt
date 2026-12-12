package ai.nexus.core

import ai.nexus.core.command.Act
import ai.nexus.core.command.Brain
import ai.nexus.core.exec.ExecSettings
import ai.nexus.core.exec.Executor
import ai.nexus.core.exec.Notice
import ai.nexus.core.exec.Perm
import ai.nexus.core.exec.Report
import ai.nexus.core.exec.dictation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Everyday phrasings found by probing hundreds of real ways people talk to their phone. Each one once fell through
 * to a web search or meant the wrong thing; these keep them right.
 */
class CoverageTest {
    private val brain = Brain(FakeWorld())

    private fun reads(said: String, vararg acts: Act) {
        val got = brain.understand(said).commands
        assertEquals(acts.toList(), got.map { it.act }, "\"$said\" → $got")
        assertTrue(got.none { it.fallback }, "\"$said\" fell through: $got")
    }

    @Test
    fun readings() {
        reads("turn the volume down a bit", Act.VOLUME)
        reads("volume to 50 percent", Act.VOLUME)
        reads("shuffle my music", Act.SHUFFLE)
        reads("read the last message", Act.SHOW_MESSAGES)
        reads("what did priya say", Act.SHOW_MESSAGES)
        reads("who messaged me", Act.SHOW_MESSAGES)
        reads("did mummy message me", Act.SHOW_MESSAGES)
        reads("send rahul a text", Act.OPEN_CHAT)
        reads("send a voice note to rahul", Act.OPEN_CHAT)
        reads("whatsapp video call neha", Act.VIDEO_CALL)
        reads("call the last person who called me", Act.CALL_BACK)
        reads("light mode", Act.TOGGLE)
        reads("rotate the screen", Act.ROTATE)
        reads("landscape mode", Act.ROTATE)
        reads("brightness to 30 percent", Act.BRIGHTNESS)
        reads("set brightness to maximum", Act.BRIGHTNESS)
        reads("increase font size", Act.SETTINGS_PAGE)
        reads("check for system updates", Act.SETTINGS_PAGE)
        reads("pull down the notification bar", Act.NOTIFICATIONS)
        reads("update all apps", Act.STORE)
        reads("install telegram", Act.STORE)
        reads("convert 100 dollars to rupees", Act.GOOGLE)
        reads("torch jalao", Act.TOGGLE)
        reads("alarm laga do 6 baje", Act.ALARM)
        reads("alarm lagao 6 baje ka", Act.ALARM)
        reads("lock screen", Act.LOCK)
        reads("is wifi on", Act.STATUS)
        reads("is my phone on silent", Act.STATUS)
        reads("how much storage do i have", Act.STORAGE)
        reads("how much ram is free", Act.STORAGE)
        reads("how far is the airport", Act.NAVIGATE)
        reads("open the message", Act.OPEN_NOTICE)
        reads("mark as read", Act.OPEN_NOTICE)
        reads("refresh the page", Act.REFRESH)
        reads("take a long screenshot", Act.SCREENSHOT)
        reads("reject the call and send a message", Act.REJECT)
        reads("mute the call", Act.MIC)
        reads("put the call on hold", Act.TAP)
        reads("add this song to my playlist", Act.BUTTON)
        reads("forward this to amit", Act.SHARE)
        reads("back twice", Act.BACK)
        reads("set an alarm for 30 minutes", Act.ALARM)
        reads("alarm in 2 hours", Act.ALARM)
        reads("start timer 10 minutes", Act.TIMER)
        reads("turn off my 6 am alarm", Act.DISMISS_ALARM)
        reads("silent kar do", Act.RINGER)
        reads("which day is today", Act.DATE)
        reads("search on youtube", Act.SITE_SEARCH)
        reads("turn on wifi and bluetooth", Act.TOGGLE)
        reads("open youtube and search lofi", Act.OPEN_APP, Act.SEARCH)
        reads("open reels on instagram", Act.TAP)
        reads("check whatsapp status", Act.TAP)
        reads("search in settings for battery", Act.SEARCH)
        reads("switch camera", Act.BUTTON)
        reads("switch to front camera", Act.SELFIE)
        reads("delete this photo", Act.BUTTON)
        reads("set this as wallpaper", Act.BUTTON)
        reads("volume up 3 times", Act.VOLUME)
        reads("press the home button", Act.HOME)
        reads("hold the power button", Act.POWER_MENU)
        reads("open rahul on whatsapp", Act.OPEN_CHAT)
        reads("open google maps", Act.OPEN_APP)
        reads("open youtube music", Act.OPEN_APP)
        reads("delete instagram", Act.UNINSTALL)
    }

    @Test
    fun valuesComeOutRight() {
        val both = brain.understand("turn on wifi and bluetooth").commands.single()
        assertEquals(listOf("wifi", "bluetooth"), both.keys("setting"))
        assertEquals(50.0, brain.understand("put the volume at half").commands.single().num("pct"))
        assertEquals("Meeting", brain.understand("add meeting tomorrow at 3").commands.single().text("kind"))
        assertEquals(1800L, brain.understand("set an alarm for 30 minutes").commands.single().value("dur")?.seconds)
    }

    // ================================================================== flows

    private fun rig(f: FakePhone.() -> Unit = {}): Pair<FakePhone, Executor> {
        val world = FakeWorld()
        val p = FakePhone(world).apply(f)
        return p to Executor(p, Brain(world), ExecSettings())
    }

    private fun why(p: FakePhone, r: Report) = "\n" + r.steps.joinToString("\n") { "${it.command} → ${it.outcome.ok} ${it.outcome.text} / ${it.outcome.detail}" } + "\n--- log\n" + p.log.joinToString("\n")

    private fun alarmAt(p: FakePhone): Pair<Int, Int> {
        val a = p.starts.single { it.action == "android.intent.action.SET_ALARM" }
        return a.extras["android.intent.extra.alarm.HOUR"] as Int to a.extras["android.intent.extra.alarm.MINUTES"] as Int
    }

    @Test
    fun wakeUpTomorrowMeansTheMorning() {
        val (p, x) = rig()
        val r = x.run("wake me up at 5:30 tomorrow")
        assertTrue(r.ok, why(p, r))
        assertEquals(5 to 30, alarmAt(p), why(p, r))
    }

    @Test
    fun alarmForHalfAnHourIsFromNow() {
        val (p, x) = rig()
        val r = x.run("set an alarm for 30 minutes")
        assertTrue(r.ok, why(p, r))
        assertEquals(15 to 0, alarmAt(p), why(p, r))
    }

    @Test
    fun statusIsAnsweredOnTheCard() {
        val (p, x) = rig()
        val r = x.run("is bluetooth on")
        assertEquals("Bluetooth is off", r.last!!.text, why(p, r))
        assertEquals("No, it's ringing normally", x.run("is my phone on silent").last!!.text)
        assertEquals("41 GB free of 128 GB", x.run("how much storage do i have").last!!.text)
    }

    @Test
    fun whatSomeoneSaidShowsTheirMessagesOnly() {
        val (p, x) = rig {
            noticesNow += Notice("a", "com.whatsapp", "Priya", "Reached home", 3L, isMessage = true, canReply = true)
            noticesNow += Notice("b", "com.whatsapp", "Amit Kumar", "Where are you?", 2L, isMessage = true, canReply = true)
        }
        val r = x.run("what did priya say")
        assertEquals("From Priya", r.last!!.text, why(p, r))
        assertEquals("Priya: Reached home", r.last!!.detail, why(p, r))
    }

    @Test
    fun openTheMessageTapsItsNotification() {
        val (p, x) = rig {
            noticesNow += Notice("a", "com.whatsapp", "Neha Singh", "Lunch?", 3L, isMessage = true, canReply = true)
            noticesNow += Notice("b", "com.whatsapp", "Amit Kumar", "Where are you?", 2L, isMessage = true, canReply = true)
        }
        val r = x.run("open amit's message")
        assertTrue(r.ok, why(p, r))
        assertTrue(p.did("open notice Amit Kumar"), why(p, r))
        val m = x.run("mark all as read")
        assertTrue(m.ok, why(p, m))
        assertEquals(2, p.log.count { it.startsWith("action Mark as read") }, why(p, m))
    }

    @Test
    fun installKnownAppPressesInstall() {
        val (p, x) = rig()
        p.onStart = { s -> if (s.data == "market://details?id=com.discord") p.show(Ui.screen("com.android.vending", Ui.node("Install", click = true, b = Ui.row(600)))); true }
        val r = x.run("install discord")
        assertTrue(r.ok, why(p, r))
        assertEquals("Installing Discord", r.last!!.text, why(p, r))
        assertTrue(p.did("click Install"), why(p, r))
        assertEquals("Telegram is already installed", x.run("install telegram").last!!.text)
    }

    @Test
    fun rotateNeedsSystemSettingsPermission() {
        val (p, x) = rig()
        assertTrue(x.run("landscape mode").ok)
        assertTrue(p.did("orientation landscape"))
        val (p2, x2) = rig { perms -= Perm.WRITE_SETTINGS }
        val r = x2.run("rotate the screen")
        assertEquals("Jarvis can't rotate the screen yet", r.last!!.text, why(p2, r))
    }

    @Test
    fun lockedPhoneMessagesThroughTheirNotification() {
        val (p, x) = rig {
            locked = true; unlockable = false
            noticesNow += Notice("a", "com.whatsapp", "Priya", "Where are you?", 3L, isMessage = true, canReply = true)
        }
        val r = x.run("whatsapp priya on my way")
        assertTrue(r.ok, why(p, r))
        assertTrue(p.did("reply Priya: on my way"), why(p, r))
        assertTrue(p.starts.isEmpty(), why(p, r))
    }

    @Test
    fun emojiRepliesBecomeEmoji() {
        assertEquals("👍", dictation("a thumbs up"))
        assertEquals("❤️", dictation("a heart"))
        assertEquals("ok", dictation("ok"))
        assertEquals("love", dictation("love"))
    }
}
