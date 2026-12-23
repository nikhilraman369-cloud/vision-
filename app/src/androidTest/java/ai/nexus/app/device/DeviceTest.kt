package ai.nexus.app.device

import ai.nexus.app.JarvisApp
import ai.nexus.app.listen.Ears
import ai.nexus.app.listen.Session
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Source
import ai.nexus.app.listen.Stage
import ai.nexus.app.phone.Reminders
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.service.JarvisService
import ai.nexus.app.sys
import android.app.Instrumentation
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Runs the real app on a real Android system (CI's emulator): a scripted voice speaks to it through Android's own speech
 * interface, and the log shows what opened and how long Jarvis took. Uses nothing but the platform.
 */
class DeviceTest : Instrumentation() {
    private lateinit var ui: UiAutomation
    private val app get() = targetContext.applicationContext as JarvisApp
    private val session: Session get() = app.session
    private val main = Handler(Looper.getMainLooper())
    private val failures = ArrayList<String>()
    private val states = ArrayList<Pair<Long, SessionState>>()

    override fun onCreate(args: Bundle?) { super.onCreate(args); start() }

    override fun onStart() {
        super.onStart()
        try { everything() } catch (t: Throwable) { fail("crashed: " + Log.getStackTraceString(t)) }
        say("FAILURES ${failures.size}" + failures.joinToString("") { "\n  - $it" })
        finish(-1, Bundle().apply { putString("failures", failures.size.toString()) })
    }

    private fun say(s: String) { s.lines().forEach { Log.i(TAG, it) } }
    private fun fail(s: String) { failures += s.lines().first(); say("FAIL $s") }
    private fun check(ok: Boolean, what: String) { if (ok) say("ok   $what") else fail(what) }

    /** A command as adb would run it; its output. */
    private fun sh(cmd: String): String = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { String(it.readBytes()) }.trim()

    private fun until(ms: Long, f: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (runCatching(f).getOrDefault(false)) return true; Thread.sleep(20) }
        return runCatching(f).getOrDefault(false)
    }

    private var shot = 0
    private fun shoot(name: String) { sh("screencap -p /data/local/tmp/shots/%02d-%s.png".format(++shot, name)) }

    private fun front() = JarvisAccessibility.instance?.foreground()

    // ================================================================

    private fun everything() {
        ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        say("Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.first()}, ${Runtime.getRuntime().availableProcessors()} cores")
        sh("mkdir -p /data/local/tmp/shots")
        sh("setprop log.tag.JarvisTrace DEBUG")
        sh("settings put secure voice_recognition_service ai.nexus.app.test/ai.nexus.app.device.FakeEars")
        sh("settings put secure enabled_accessibility_services ai.nexus.app/ai.nexus.app.service.JarvisAccessibility")
        sh("settings put secure accessibility_enabled 1")
        check(until(20_000) { JarvisAccessibility.instance != null }, "phone control connects")
        val t = SystemClock.uptimeMillis()
        val mind = app.understanding.mind()
        check(mind != null, "the language model loads (${app.understanding.problem ?: "waited ${SystemClock.uptimeMillis() - t} ms"})")
        say("one reading of a long sentence: %.1f ms".format(app.understanding.speed() ?: -1.0))
        useFakeEars()
        session.observe { s -> synchronized(states) { states += SystemClock.uptimeMillis() to s } }
        say("apps: " + app.world.apps().joinToString { it.label })
        say("contacts: " + app.world.contacts().joinToString { it.name })
        check(until(5_000) { JarvisService.running }, "the ready service runs in the background")
        val providers = targetContext.packageManager.getPackageInfo("ai.nexus.app", PackageManager.GET_PROVIDERS).providers.orEmpty().map { it.name }
        check(providers.none { "onnxruntime" in it }, "the engine's usage reporting is not in the app ($providers)")
        say(sh("dumpsys activity services ai.nexus.app").lines().filter { "isForeground" in it || "ServiceRecord" in it }.joinToString("\n"))
        part("the app itself") { itself() }
        part("app after app") { manyApps() }
        part("home, then an app") { afterHome() }
        part("ask Claude, then YouTube") { comprehensive() }
        part("settings") { settings() }
        part("clock") { clock() }
        part("screen") { screen() }
        part("message") { message() }
        part("volume key") { volumeKey() }
        part("power button") { powerButton() }
        part("screen off") { screenOff() }
        say("usage reports in the log: " + sh("logcat -d").lines().filter { "elemetry" in it && "JarvisTest" !in it }.take(5).joinToString("\n"))
    }

    private fun part(name: String, f: () -> Unit) {
        say("==== $name")
        try { f() } catch (t: Throwable) { fail("$name crashed: " + Log.getStackTraceString(t)) }
        until(6_000) { session.state.stage == Stage.IDLE }
        if (session.state.stage != Stage.IDLE) { session.cancel(); Thread.sleep(300) }
    }

    /** The app looks for Google's recogniser by name; here it has to take the one that is set. */
    private fun useFakeEars() {
        val d = Session::class.java.getDeclaredField("ears\$delegate").apply { isAccessible = true }.get(session) as Lazy<*>
        runOnMainSync {
            val ears = d.value!!
            Ears::class.java.getDeclaredField("plain").apply { isAccessible = true }.set(ears, true)
            Ears::class.java.getDeclaredMethod("renew").apply { isAccessible = true }.invoke(ears)
            (ears as Ears).warm()
        }
    }

    /** What the fake recogniser will hear as soon as it is asked to listen. */
    private fun script(text: String, gap: Long = 330, lead: Long = 250) {
        val done = CountDownLatch(1)
        targetContext.sendOrderedBroadcast(
            Intent().setComponent(ComponentName("ai.nexus.app.test", "ai.nexus.app.device.FakeEars\$Script")).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra("text", text).putExtra("gap", gap).putExtra("lead", lead),
            null, object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { done.countDown() } }, main, 0, null, null,
        )
        if (!done.await(10, TimeUnit.SECONDS)) fail("the script never arrived")
    }

    /** Taps the bubble (or whatever [begin] does), speaks, and waits until everything is over. Returns the last steps shown. */
    /** When listening ended the last time. */
    private var ended = 0L

    private fun talk(text: String, gap: Long = 330, shots: List<Pair<Long, String>> = emptyList(), begin: () -> Unit = { main.post { session.toggle(Source.TAP) } }): SessionState? {
        say("---- \"$text\"")
        script(text, gap)
        synchronized(states) { states.clear() }
        val from = SystemClock.uptimeMillis()
        begin()
        for ((at, name) in shots) { val left = from + at - SystemClock.uptimeMillis(); if (left > 0) Thread.sleep(left); shoot(name) }
        check(until(3_000) { synchronized(states) { states.any { it.second.listening } } }, "listening starts")
        until(30_000) { synchronized(states) { states.lastOrNull()?.second }.let { it != null && !it.listening && it.stage != Stage.WORKING && it.stage != Stage.LISTENING && it.stage != Stage.CONFIRM && it.stage != Stage.CHOOSE } }
        val all = synchronized(states) { states.toList() }
        val end = all.firstOrNull { (at, s) -> at > from && !s.listening && all.any { it.first < at && it.second.listening } }
        ended = end?.first ?: 0
        say("listening ended ${end?.let { it.first - from }} ms after the tap; ${text.split(' ').size} words took ${250 + gap * (text.split(' ').size - 1)} ms")
        val last = all.lastOrNull { it.second.steps.isNotEmpty() }?.second
        last?.steps?.forEach { say("step ${it.progress}: ${it.title}${it.note?.let { n -> "  [$n]" } ?: ""}") }
        all.lastOrNull { it.second.stage == Stage.RESULT }?.second?.let { say("result ok=${it.ok}: ${it.title} ${it.detail ?: ""}") }
        return last
    }

    private fun allDone(s: SessionState?, n: Int) {
        val p = s?.steps.orEmpty()
        check(p.size == n && p.all { it.progress == ai.nexus.app.listen.Progress.DONE }, "$n steps done (${p.joinToString { "${it.title}: ${it.progress}" }})")
    }

    // ================================================================ what is tried

    private fun itself() {
        say(sh("am start -W -n ai.nexus.app/.ui.MainActivity"))
        Thread.sleep(1_500); shoot("jarvis")
        val m = targetContext.resources.displayMetrics
        repeat(2) { sh("input swipe ${m.widthPixels / 2} ${m.heightPixels * 3 / 4} ${m.widthPixels / 2} ${m.heightPixels / 4} 300"); Thread.sleep(700); shoot("jarvis-lower") }
    }

    private fun manyApps() {
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(6_000)
        shoot("home")
        val s = talk("open chrome open youtube open settings open maps", shots = listOf(1_500L to "talking", 2_700L to "talking-more"))
        shoot("after-apps")
        allDone(s, 4)
        // Chrome shows its welcome page seconds after it was opened; it must not stay on top of what was opened later.
        Thread.sleep(2_000)
        check(until(6_000) { front() == "com.google.android.apps.maps" }, "Maps is in front at the end (${front()})")
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1_500)
        // Fast talk: about four words a second.
        talk("open settings open clock open calendar open contacts open chrome", gap = 240)
        check(until(6_000) { front() == "com.android.chrome" }, "Chrome is in front at the end (${front()})")
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1_500)
        talk("i want to use settings")
        check(until(4_000) { front() == "com.android.settings" }, "Settings is in front (${front()})")
    }

    private fun afterHome() {
        talk("go home and open settings")
        check(until(8_000) { front() == "com.android.settings" }, "Settings opens right after Home (${front()})")
        talk("go home then open chrome then go home then open clock")
        check(until(8_000) { front() == "com.google.android.deskclock" }, "Clock opens right after Home (${front()})")
    }

    private fun comprehensive() {
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1_500)
        talk("open claude and type how to make cake and then send it and then open youtube and play kesariya", shots = listOf(3_300L to "typing", 5_200L to "sent"))
        Thread.sleep(3_000)
        shoot("youtube")
        check(front() == "com.google.android.youtube", "YouTube is in front at the end (${front()})")
        val first = sent()
        check(first == listOf("how to make cake"), "exactly the right words were sent ($first)")
        talk("open claude and type hello and send it and then type how are you and send it")
        val then = sent().drop(first.size)
        check(then == listOf("hello", "how are you"), "two messages one after the other ($then)")
        say(sh("dumpsys activity activities").lines().filter { "ResumedActivity" in it }.joinToString("\n"))
    }

    /** What the pretend chat app was given to send, oldest first. */
    private fun sent() = sh("logcat -d -v raw -s FakeChat:I").lines().filter { it.startsWith("sent: ") }.map { it.removePrefix("sent: ") }

    private fun settings() {
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1_000)
        val audio = targetContext.sys<AudioManager>()
        talk("set the volume to 40 percent and turn on do not disturb")
        val v = audio.getStreamVolume(AudioManager.STREAM_MUSIC); val top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        check(kotlin.math.abs(v * 100 / top - 40) <= 8, "volume is $v of $top")
        // Something that is put off waits, and then happens by itself.
        talk("set the volume to 90 percent in 12 seconds", shots = listOf(4_600L to "later"))
        check(audio.getStreamVolume(AudioManager.STREAM_MUSIC) == v, "the volume waits (${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}, it was $v)")
        check(until(14_000) { audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / top >= 80 }, "and changes by itself (${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} of $top)")
        say("do not disturb: " + Settings.Global.getInt(targetContext.contentResolver, "zen_mode", -1))
        // It is done at its last word, so a change of mind has to take it back.
        val was = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        talk("set the volume to 20 percent no cancel", shots = listOf(3_600L to "cancelled"))
        check(until(3_000) { audio.getStreamVolume(AudioManager.STREAM_MUSIC) == was }, "no, cancel: the volume is back (${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}, it was $was)")
        talk("turn off do not disturb and set the brightness to 70 percent")
        say("brightness: " + Settings.System.getInt(targetContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1))
        talk("set an alarm for 7 am and start a timer for 5 minutes", shots = listOf(4_200L to "alarm"))
        shoot("timer")
        talk("what's my battery", shots = listOf(1_700L to "battery"))
    }

    private fun clock() {
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1_000)
        talk("set an alarm for 6 and 7 am", shots = listOf(3_400L to "alarms"))
        say("alarms: " + sh("dumpsys alarm").lines().filter { "triggerTime=" in it }.distinct().take(6).joinToString("\n"))
        talk("show my alarms")
        Thread.sleep(1_500); shoot("alarm-list")
        for (t in listOf("6:00", "7:00")) check(until(3_000) { ui.rootInActiveWindow?.findAccessibilityNodeInfosByText(t).orEmpty().isNotEmpty() }, "the clock has an alarm at $t")
        // A reminder that comes back, and the button that ends it.
        val nm = targetContext.sys<NotificationManager>()
        fun shown() = nm.activeNotifications.firstOrNull { it.notification.extras.getString(Notification.EXTRA_TEXT) == "Drink water" }
        check(Reminders.schedule(targetContext, "Drink water", System.currentTimeMillis() + 1_000, emptyList(), 2), "a reminder every two seconds is set")
        check(until(15_000) { shown() != null }, "it is shown")
        val first = shown()?.postTime ?: 0
        check(until(15_000) { (shown()?.postTime ?: 0) > first }, "it comes back")
        shown()?.notification?.actions?.firstOrNull()?.actionIntent?.send()
        check(until(3_000) { shown() == null }, "its button ends it")
        Thread.sleep(8_000)
        check(shown() == null, "for good")
    }

    private fun screen() {
        talk("open settings then scroll down then scroll up then tap on battery")
        Thread.sleep(800); shoot("battery-page")
        talk("go back and go home", shots = listOf(900L to "going-back"))
        check(until(4_000) { JarvisAccessibility.instance?.isLauncher(front()) == true }, "back on the home screen (${front()})")
        // Android takes a moment to save it; what opens has to be the new one all the same.
        val old = app.phone.latestMedia("screenshot")
        allDone(talk("take a screenshot and open it"), 2)
        Thread.sleep(1_500); shoot("screenshot-open")
        check(app.phone.latestMedia("screenshot").let { it != null && it != old }, "the new screenshot opens (${front()}, ${app.phone.latestMedia("screenshot")}, before it $old)")
    }

    private fun message() {
        talk("text rahul i am on my way", shots = listOf(3_000L to "message"))
        Thread.sleep(1_500)
        say("sms: " + sh("content query --uri content://sms --projection address:body:type").take(300))
        // "Send" with a name goes to that person, and without one to nobody while no chat is open.
        talk("send rahul see you soon")
        check(until(4_000) { sh("content query --uri content://sms --projection address:body:type").lines().any { "address=5556" in it && "body=see you soon" in it } }, "the message went to the one who was named")
        // Changed your mind before the pause: nothing may go out.
        talk("text rahul i will be late no cancel")
        Thread.sleep(500)
        check("be late" !in sh("content query --uri content://sms --projection address:body:type"), "a cancelled message is not sent")
    }

    // ================================================================ keys, pressed like a finger would (needs root)

    private val nodes by lazy {
        val out = HashMap<Int, String>()
        var dev = ""
        for (l in sh("getevent -pl").lines()) {
            Regex("add device \\d+: (\\S+)").find(l)?.let { dev = it.groupValues[1] }
            if ("KEY_VOLUMEUP" in l) out.putIfAbsent(115, dev)
            if (Regex("KEY_POWER\\b").containsMatchIn(l)) out.putIfAbsent(116, dev)
        }
        say("keys: $out")
        out
    }

    private fun key(code: Int, down: Boolean) { val d = nodes[code] ?: return fail("no key $code here"); sh("sendevent $d 1 $code ${if (down) 1 else 0}"); sh("sendevent $d 0 0 0") }

    private fun hold(code: Int, ms: Long) { key(code, true); Thread.sleep(ms); key(code, false) }

    private fun volumeKey() {
        val audio = targetContext.sys<AudioManager>()
        var longest = 0L
        // Short presses, first handled by Android alone and then by Jarvis: nobody may notice a difference.
        fun presses(ms: Long): Int {
            sh("input keyevent KEYCODE_HOME"); Thread.sleep(4_500)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 4, 0)
            repeat(3) { hold(115, ms); Thread.sleep(450); longest = maxOf(longest, JarvisAccessibility.instance?.lastPress ?: 0) }
            Thread.sleep(400)
            return audio.getStreamVolume(AudioManager.STREAM_MUSIC) - 4
        }
        app.prefs.holdVolume = false
        val plain = presses(50)
        app.prefs.holdVolume = true
        val mine = presses(50)
        check(mine == plain && plain > 0, "short presses change the volume as always ($mine steps, without Jarvis $plain)")
        // Held a moment too long for a tap, too short to say anything. A busy test machine can stretch a press until it
        // really is a long one, so what counts is how long the key was down.
        var slow = 0
        for (n in 1..4) { longest = 0; slow = presses(220); say("slow presses: up to $longest ms"); if (longest < JarvisAccessibility.BRIEF_MS) break }
        if (longest < JarvisAccessibility.BRIEF_MS) check(slow == plain, "slow presses change the volume too ($slow steps)")
        else say("this machine can't press a key briefly enough to test slow presses")
        fun idle() = until(4_000) { session.state.stage == Stage.IDLE && !session.state.listening }
        check(idle(), "and leave nothing behind (${session.state.stage})")
        // Jarvis is busy drawing for longer than Android waits for an answer: nobody may notice that either.
        val top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        fun busy(who: Handler, ms: Long): Pair<Int, Int> {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
            who.post { Thread.sleep(900) }
            hold(115, ms); Thread.sleep(1_200)
            val first = audio.getStreamVolume(AudioManager.STREAM_MUSIC); Thread.sleep(700)
            return first to audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        val jarvis = JarvisAccessibility.instance!!
        for ((what, who) in listOf("drawing" to Handler(Looper.getMainLooper()), "waiting for an app" to jarvis.events)) {
            val brief = busy(who, 50)
            check(idle() && brief.first == brief.second && brief.first in 2..3, "a short press while Jarvis is $what is one step at most ($brief from 2, ${jarvis.lastPress} ms)")
            val long = busy(who, 1_800)
            check(idle() && long == 2 to 2, "a long one doesn't touch the volume ($long from 2)")
        }
        // Even the thread for the keys stands still, so Android takes the key: one step and one more every 50 ms, as long as
        // it was down. Counting them out can take a slow machine a while, but it has to end there.
        busy(jarvis.keys, 50)
        fun level() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        var now = level()
        val settled = until(8_000) { Thread.sleep(900); val before = now; now = level(); now == before }
        val most = 2 + 2 + jarvis.lastPress.toInt() / 50
        if (most < top) check(idle() && settled && now <= most, "the volume doesn't run away when Jarvis can't answer (2 to $now of $top, ${jarvis.lastPress} ms)")
        else say("this machine can't press a key briefly enough to test a key without an answer (2 to $now of $top, ${jarvis.lastPress} ms)")
        talk("open settings", begin = { Thread { hold(115, 1_600); say("key let go") }.start() })
        check(session.source == Source.VOLUME, "came from the volume key")
        check(until(4_000) { front() == "com.android.settings" }, "Settings is in front (${front()})")
        say("volume after holding: ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}")
    }

    private fun powerButton() {
        say("recogniser before: " + sh("settings get secure voice_recognition_service"))
        say("role: " + sh("cmd role add-role-holder android.app.role.ASSISTANT ai.nexus.app"))
        Thread.sleep(2_500)
        say("assistant: " + sh("settings get secure assistant") + ", voice: " + sh("settings get secure voice_interaction_service") + ", recogniser: " + sh("settings get secure voice_recognition_service"))
        say("holders: " + sh("cmd role get-role-holders android.app.role.ASSISTANT"))
        say("long press power does: " + sh("settings get global power_button_long_press"))
        sh("settings put global power_button_long_press 5")
        sh("settings put secure voice_recognition_service ai.nexus.app.test/ai.nexus.app.device.FakeEars")
        sh("input keyevent KEYCODE_HOME"); Thread.sleep(1_000)
        talk("open chrome", begin = { Thread { hold(116, 1_500); say("power let go") }.start() }, shots = listOf(1_900L to "power"))
        check(session.source == Source.POWER, "came from the power button (${session.source})")
        check(until(5_000) { front() == "com.android.chrome" }, "Chrome is in front (${front()})")
    }

    private fun screenOff() {
        val power = targetContext.sys<PowerManager>()
        val lock = targetContext.sys<KeyguardManager>()
        fun off() { sh("input keyevent KEYCODE_SLEEP"); check(until(4_000) { !power.isInteractive }, "the screen is off"); Thread.sleep(1_500) }
        // A lock screen that only wants a swipe.
        say("no lock screen: ${sh("locksettings get-disabled").trim()} ${sh("locksettings set-disabled false").trim()}")
        off()
        say("locked: ${lock.isKeyguardLocked}, needs a PIN: ${lock.isDeviceLocked}")
        // An app turns the screen on while the key is still held, and Android tells somebody else that it is let go.
        val up = java.util.concurrent.atomic.AtomicLong()
        fun held(ms: Long): () -> Unit = { up.set(0); Thread { hold(115, ms); up.set(SystemClock.uptimeMillis()); say("key let go") }.start() }
        fun endsWithKey(what: String, late: Long = 1_200) {
            until(8_000) { up.get() != 0L }
            check(ended - up.get() in -400..late, "$what: listening ends when the key is let go (${ended - up.get()} ms after)")
        }
        talk("open chrome", begin = held(2_300))
        check(power.isInteractive && !lock.isKeyguardLocked, "opening an app lights the screen and leaves the lock screen (${power.isInteractive}, ${lock.isKeyguardLocked})")
        shoot("from-dark")
        // Android keeps the release for the app that is opening, until that is ready for keys. If it takes longer than a
        // pause does, the pause ends listening.
        endsWithKey("the screen came on", 3_200)
        check(until(5_000) { front() == "com.android.chrome" }, "Chrome is in front (${front()})")
        // From here on another app plays music, and Android would give it the volume keys.
        val music = MediaSession(targetContext, "music").apply { isActive = true }
        fun plays() { for (s in listOf(PlaybackState.STATE_PAUSED, PlaybackState.STATE_PLAYING)) music.setPlaybackState(PlaybackState.Builder().setState(s, 0, 1f).build()) }
        plays()
        // The other way round: the screen goes off while the key is held.
        talk("take me home and turn off the screen", begin = held(4_200))
        check(until(4_000) { !power.isInteractive }, "the screen went off")
        until(8_000) { up.get() != 0L }
        check(until(4_000) { !session.state.listening }, "and listening is over")
        Thread.sleep(1_500)
        // The next song.
        plays()
        val song = AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(44_100).build()
        song.write(ByteArray(44_100), 0, 44_100); song.play()
        Thread.sleep(2_500)
        val audio = targetContext.sys<AudioManager>()
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        talk("set the volume to 80 percent", begin = { Thread { hold(115, 3_000); say("key let go") }.start() })
        say("volume $before to ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}, screen on: ${power.isInteractive}")
        check(audio.getStreamVolume(AudioManager.STREAM_MUSIC) >= audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 7 / 10, "holding Volume Up works with the screen off and music playing")
        music.release(); song.release()
        // With the screen on the next press comes through accessibility again, which saw the key go down before, but never up.
        sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard"); Thread.sleep(1_500)
        talk("open settings", begin = held(1_800))
        endsWithKey("back with the screen on")
        off()
        talk("open settings", begin = { Thread { hold(116, 1_800); say("power let go") }.start() })
        check(power.isInteractive && !lock.isKeyguardLocked && front() == "com.android.settings", "and so does the power button (${power.isInteractive}, ${lock.isKeyguardLocked}, ${front()})")
        shoot("from-off")
        sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard")
        sh("locksettings set-disabled true")
    }

    private companion object { const val TAG = "JarvisTest" }
}
