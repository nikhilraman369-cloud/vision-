package ai.nexus.app.listen

import ai.nexus.app.sys
import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import ai.nexus.app.HistoryItem
import ai.nexus.app.JarvisApp
import ai.nexus.app.ui.MainActivity
import ai.nexus.core.command.Act
import ai.nexus.core.command.Cat
import ai.nexus.core.command.Command
import ai.nexus.core.command.Describe
import ai.nexus.core.command.Plan
import ai.nexus.core.exec.Outcome
import ai.nexus.core.exec.Report
import ai.nexus.core.exec.Step
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Where a command came from. */
enum class Source { BUBBLE, KEYS, POCKET, HEADSET, ASSIST, TILE, SHORTCUT, NOTIFICATION, APP }

enum class Stage { IDLE, LISTENING, WORKING, CONFIRM, CHOOSE, RESULT }

/** Everything the bubble, the card and the app show. */
data class SessionState(
    val stage: Stage = Stage.IDLE,
    /** Listening: the words so far. Afterwards: what was heard. */
    val heard: String = "",
    /** Working: what Jarvis is doing. Confirm / choose: the question. Result: what happened. */
    val title: String = "",
    val detail: String? = null,
    val ok: Boolean = true,
    val options: List<String> = emptyList(),
    /** Confirm: seconds left before it goes ahead by itself. */
    val countdown: Int = 0,
    val countdownTotal: Int = 0,
    val canUndo: Boolean = false,
    val answer: Boolean = false,
    /** Listening through the earbuds' microphone. */
    val earbuds: Boolean = false,
    /** Pocket or earbuds: the command ends when you pause. */
    val handsFree: Boolean = false,
    /** Listening and working: what Jarvis will do, read live from your words ("Message Priya · “on my way”"). */
    val preview: String? = null,
    /** The group of what's being done, for its icon. */
    val cat: Cat? = null,
    /** Result: natural next steps, as phrases Jarvis understands (tap to run). */
    val followUps: List<String> = emptyList(),
    /** Working behind the still picture of your screen. */
    val background: Boolean = false,
)

/**
 * One tap starts listening, the next tap stops and runs what you said. While it runs, a tap cancels.
 * Results are shown on the card and felt as vibrations; Jarvis never speaks.
 */
class Session(private val app: JarvisApp) : Ears.Listener {
    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "jarvis-run").apply { priority = Thread.MAX_PRIORITY - 1 } }
    private val ears by lazy { Ears(app, this) }

    @Volatile var state = SessionState(); private set
    private val watchers = CopyOnWriteArrayList<(SessionState) -> Unit>()
    private val levelWatchers = CopyOnWriteArrayList<(Float) -> Unit>()

    @Volatile private var cancelFlag = false
    @Volatile var source = Source.BUBBLE; private set
    private var hide: Runnable? = null

    private var confirmLatch: CountDownLatch? = null
    @Volatile private var confirmYes = true
    private var ticker: Runnable? = null
    private var chooseLatch: CountDownLatch? = null
    @Volatile private var chosen: Int? = null

    /** The app screen, when it is in front, steps aside for commands that work on another app's screen. */
    @Volatile var stepAside: (() -> Unit)? = null

    /** Jarvis's own screen is in front and shows everything itself, so the floating card keeps out of its way. */
    @Volatile var screenInFront = false
        set(v) { if (field != v) { field = v; main.post { watchers.forEach { it(state) } } } }

    // ---------------------------------------------------------------- watching

    fun observe(w: (SessionState) -> Unit): () -> Unit {
        watchers += w
        main.post { w(state) }
        return { watchers -= w }
    }

    fun observeLevel(w: (Float) -> Unit): () -> Unit { levelWatchers += w; return { levelWatchers -= w } }

    private fun set(s: SessionState) {
        state = s
        if (Looper.myLooper() == Looper.getMainLooper()) watchers.forEach { it(s) } else main.post { if (state === s) watchers.forEach { it(s) } }
    }

    private fun update(f: (SessionState) -> SessionState) = set(f(state))

    // ---------------------------------------------------------------- taps

    /** The one button: start, stop-and-run, or cancel, depending on what is going on. Main thread. */
    fun toggle(src: Source) {
        when (state.stage) {
            Stage.IDLE, Stage.RESULT -> listen(src)
            Stage.LISTENING -> ears.stop()
            Stage.WORKING -> cancel()
            Stage.CONFIRM -> answerConfirm(false)
            Stage.CHOOSE -> answerChoice(null)
        }
    }

    fun listen(src: Source) {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            result(Outcome.fail("Jarvis needs the microphone", "Open Jarvis and allow it once."), "")
            runCatching { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_SETUP, true)) }
            return
        }
        hide?.let { main.removeCallbacks(it) }
        cancelFlag = false
        source = src
        val buds = useEarbuds(src)
        val handsFree = src == Source.POCKET || src == Source.HEADSET
        set(SessionState(Stage.LISTENING, earbuds = buds, handsFree = handsFree))
        app.haptics.listen()
        ears.start(buds, app.prefs.language, biasCache, app.prefs.silenceStop, handsFree, headsetVr = src == Source.HEADSET && buds)
        refreshBias()
    }

    /** ListenActivity is in front now, so the microphone is allowed: try again from there. */
    fun resumeFromForeground() {
        if (state.stage == Stage.LISTENING) ears.retryInForeground()
    }

    fun cancel() {
        cancelFlag = true
        when (state.stage) {
            Stage.LISTENING -> { ears.cancel(); set(SessionState()) }
            Stage.CONFIRM -> answerConfirm(false)
            Stage.CHOOSE -> answerChoice(null)
            Stage.WORKING -> update { it.copy(title = "Stopping…") }
            Stage.RESULT -> dismiss()
            Stage.IDLE -> {}
        }
    }

    fun dismiss() {
        if (state.stage != Stage.RESULT) return
        hide?.let { main.removeCallbacks(it) }
        set(SessionState())
    }

    fun undo() = runText("undo", Source.BUBBLE)

    /** A typed command, or a tapped example. */
    fun runText(text: String, src: Source = Source.APP) {
        if (state.stage == Stage.WORKING || state.stage == Stage.CONFIRM || state.stage == Stage.CHOOSE) return
        if (state.stage == Stage.LISTENING) ears.cancel()
        hide?.let { main.removeCallbacks(it) }
        source = src
        run(listOf(text))
    }

    // ---------------------------------------------------------------- what the ears hear

    override fun onPartial(text: String) {
        if (state.stage != Stage.LISTENING) return
        update { it.copy(heard = text) }
        previewText = text
        main.removeCallbacks(previewJob)
        main.postDelayed(previewJob, 80)
    }

    /** Reads your words as you speak, so the card can show what Jarvis is about to do before you finish. */
    @Volatile private var previewText = ""
    private val previewJob = Runnable {
        val t = previewText
        if (t.isBlank() || state.stage != Stage.LISTENING) return@Runnable
        exec.execute {
            val plan = runCatching { app.brain.understand(t) }.getOrNull() ?: return@execute
            val line = runCatching { Describe.plan(plan) }.getOrNull()
            val cat = runCatching { Describe.cat(plan) }.getOrNull()
            main.post { if (state.stage == Stage.LISTENING && previewText == t) update { it.copy(preview = line, cat = cat ?: it.cat) } }
        }
    }

    override fun onLevel(level: Float) { levelWatchers.forEach { it(level) } }

    override fun onHeard(alternatives: List<String>) {
        if (state.stage != Stage.LISTENING) return
        val alts = alternatives.map { it.trim() }.filter { it.isNotEmpty() }
        if (alts.isEmpty()) {
            ears.release()
            result(Outcome.fail("Didn't catch that", "Tap, speak, then tap again."), "")
            return
        }
        run(alts)
    }

    override fun onNeedForeground() {
        runCatching {
            app.startActivity(Intent(app, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(ListenActivity.EXTRA_RESUME, true))
        }.onFailure { onFailed("Microphone is busy", "Open Jarvis once, then try again.") }
    }

    override fun onFailed(text: String, detail: String?) {
        if (state.stage != Stage.LISTENING) return
        ears.release()
        result(Outcome.fail(text, detail), state.heard)
    }

    // ---------------------------------------------------------------- doing it

    private fun run(alternatives: List<String>) {
        cancelFlag = false
        main.removeCallbacks(previewJob)
        set(SessionState(Stage.WORKING, heard = alternatives.first(), title = state.preview ?: "On it…", cat = state.cat))
        app.haptics.heard()
        exec.execute {
            val plan = runCatching { pick(alternatives) }.getOrElse { Plan(alternatives.first(), emptyList()) }
            val line = runCatching { Describe.plan(plan) }.getOrNull()
            val cat = runCatching { Describe.cat(plan) }.getOrNull()
            update { it.copy(heard = plan.heard, title = line ?: "On it…", cat = cat, preview = line) }
            // Music keeps its pause until the new song starts; everything else gets the music back right away.
            if (plan.commands.none { it.act.cat == Cat.MEDIA }) main.post { ears.release() }
            ListenActivity.close()
            if (source == Source.APP && plan.commands.any { needsOtherScreen(it) }) {
                stepAside?.let { main.post(it); sleep(450) }
            }
            // Work that happens in another app (a WhatsApp message, a song, a Quick Settings switch) runs behind a
            // still picture of your screen, and you're put back where you were.
            val a11y = ai.nexus.app.service.JarvisAccessibility.instance
            val start = runCatching { app.phone.foreground() }.getOrNull()
            // Never over the lock screen or a dark screen: Android's own unlock prompt must stay visible.
            val awake = runCatching { app.sys<PowerManager>().isInteractive && !app.sys<KeyguardManager>().isKeyguardLocked }.getOrDefault(false)
            val covered = app.prefs.background && awake && a11y != null && plan.commands.isNotEmpty() && plan.commands.all { it.act in behindCover } &&
                start != null && start != app.packageName && runCatching { sleep(140); a11y.overlay.coverScreen() }.getOrDefault(false)
            if (covered) update { it.copy(background = true) }
            val report = try { app.executor.run(plan) } catch (e: Throwable) {
                Report(plan.heard, listOf(Step(Command(Act.ANYTHING, heard = plan.heard), Outcome.fail("Something went wrong", e.message?.take(140)))))
            } finally {
                if (covered) runCatching {
                    // Make sure the app you were in is the one under the picture before it lifts.
                    if (start != null && app.phone.foreground() != start) {
                        if (app.phone.isLauncher(start)) app.phone.global(ai.nexus.core.exec.Global.HOME) else app.phone.openApp(start)
                        sleep(450)
                    } else sleep(200)
                    a11y!!.overlay.uncoverScreen()
                }
            }
            main.post { ears.release() }
            finish(report)
        }
    }

    /** Commands that do their work in another app and need nothing from your eyes: done behind the cover. */
    private val behindCover = setOf(
        Act.MESSAGE, Act.SEND_PHOTO, Act.SEND_LOCATION, Act.REPLY_TO, Act.REPLY,
        Act.PLAY, Act.RESUME, Act.PAUSE, Act.NEXT_TRACK, Act.PREV_TRACK, Act.SHUFFLE, Act.REPEAT, Act.VOLUME, Act.MUTE, Act.UNMUTE,
        Act.TOGGLE, Act.RINGER, Act.BRIGHTNESS, Act.SCREEN_TIMEOUT, Act.CONNECT_BT, Act.CONNECT_WIFI, Act.ROTATE,
        Act.ALARM, Act.TIMER, Act.DISMISS_ALARM, Act.CANCEL_TIMER, Act.SNOOZE, Act.REMINDER, Act.EVENT, Act.NOTE,
        Act.CLEAR_NOTIFICATIONS, Act.CLOSE_APP, Act.CLOSE_ALL,
    )

    /** Of what the recogniser thinks you might have said, the first that is a real command. */
    private fun pick(alts: List<String>): Plan {
        val plans = alts.distinct().take(5).map { app.brain.understand(it) }
        return plans.firstOrNull { p -> p.commands.isNotEmpty() && p.commands.none { it.fallback } } ?: plans.first()
    }

    private fun needsOtherScreen(c: Command): Boolean = c.act.cat == Cat.SCREEN || c.act in setOf(
        Act.CLOSE_CURRENT, Act.BACK, Act.SCREENSHOT, Act.APP_INFO, Act.NEXT_ITEM, Act.PREV_ITEM, Act.ANYTHING,
    )

    private fun finish(r: Report) {
        val last = r.last ?: Outcome.fail("Nothing to do")
        val ok = r.ok
        // Several steps: say what each did.
        val text = if (r.steps.size > 1 && ok) r.steps.joinToString(" · ") { it.outcome.text } else last.text
        val canUndo = ok && r.steps.any { it.outcome.undo != null }
        val next = if (!ok) emptyList() else runCatching { r.steps.lastOrNull()?.command?.let { Describe.followUps(it) } }.getOrNull().orEmpty().take(2)
        result(Outcome(ok, text, last.detail, last.answer), r.heard, canUndo, next)
        app.prefs.addHistory(HistoryItem(r.heard, ok, text, last.detail, System.currentTimeMillis()))
    }

    private fun result(o: Outcome, heard: String, canUndo: Boolean = false, followUps: List<String> = emptyList()) {
        set(SessionState(Stage.RESULT, heard = heard, title = o.text, detail = o.detail, ok = o.ok, canUndo = canUndo, answer = o.answer,
            cat = state.cat, followUps = followUps))
        if (o.ok) app.haptics.success() else app.haptics.fail()
        val ms = when {
            o.answer -> 7000L
            !o.ok -> 6000L
            canUndo || followUps.isNotEmpty() -> 4800L
            else -> 2600L
        } + (o.detail?.length ?: 0) * 25L
        val h = Runnable { if (state.stage == Stage.RESULT) set(SessionState()) }
        hide = h
        main.postDelayed(h, ms)
    }

    // ---------------------------------------------------------------- the executor asks (worker thread)

    /** A step of the work ("Opening WhatsApp…"): under the plan's line when there is one, else as the title. */
    fun progress(text: String) {
        if (state.stage == Stage.WORKING && !cancelFlag) update { if (it.preview != null) it.copy(detail = text) else it.copy(title = text) }
    }

    fun confirm(title: String, detail: String?, seconds: Int): Boolean {
        if (seconds <= 0 || cancelFlag) return !cancelFlag
        val latch = CountDownLatch(1)
        confirmLatch = latch
        confirmYes = true
        main.post {
            set(state.copy(stage = Stage.CONFIRM, title = title, detail = detail, countdown = seconds, countdownTotal = seconds, options = emptyList()))
            app.haptics.tick()
            val t = object : Runnable {
                override fun run() {
                    if (state.stage != Stage.CONFIRM) return
                    val left = state.countdown - 1
                    if (left <= 0) { answerConfirm(true); return }
                    update { it.copy(countdown = left) }
                    main.postDelayed(this, 1000)
                }
            }
            ticker = t
            main.postDelayed(t, 1000)
        }
        latch.await(seconds + 60L, TimeUnit.SECONDS)
        if (state.stage == Stage.CONFIRM) answerConfirm(false)
        return confirmYes && !cancelFlag
    }

    /** "Send now" (true) or Cancel (false). */
    fun answerConfirm(yes: Boolean) {
        val latch = confirmLatch ?: return
        ticker?.let { main.removeCallbacks(it) }
        confirmYes = yes
        confirmLatch = null
        set(state.copy(stage = Stage.WORKING, title = if (yes) state.title else "Cancelled", detail = null, countdown = 0))
        latch.countDown()
    }

    fun choose(title: String, options: List<String>): Int? {
        if (cancelFlag || options.isEmpty()) return null
        val latch = CountDownLatch(1)
        chooseLatch = latch
        chosen = null
        set(state.copy(stage = Stage.CHOOSE, title = title, detail = null, options = options.take(6)))
        app.haptics.tick()
        latch.await(20, TimeUnit.SECONDS)
        if (state.stage == Stage.CHOOSE) set(state.copy(stage = Stage.WORKING, title = state.preview ?: "On it…", options = emptyList()))
        chooseLatch = null
        return chosen
    }

    fun answerChoice(i: Int?) {
        val latch = chooseLatch ?: return
        chosen = i
        if (i == null) cancelFlag = true
        set(state.copy(stage = Stage.WORKING, title = if (i == null) "Cancelled" else state.preview ?: "On it…", options = emptyList()))
        latch.countDown()
    }

    fun cancelled(): Boolean = cancelFlag

    fun sleep(ms: Long) {
        var left = ms
        while (left > 0 && !cancelFlag) {
            val step = minOf(left, 40L)
            try { Thread.sleep(step) } catch (_: InterruptedException) { return }
            left -= step
        }
    }

    // ---------------------------------------------------------------- choices about listening

    /** Earbuds' microphone when the phone is in your pocket or locked (or always / never, as set). */
    private fun useEarbuds(src: Source): Boolean {
        val mode = app.prefs.earbudsMic
        if (mode == "never" || !headsetConnected()) return false
        if (mode == "always") return true
        if (src == Source.POCKET || src == Source.HEADSET) return true
        val pm = app.sys<PowerManager>()
        val km = app.sys<KeyguardManager>()
        return !pm.isInteractive || km.isKeyguardLocked
    }

    private fun headsetConnected(): Boolean = runCatching {
        app.sys<AudioManager>().getDevices(AudioManager.GET_DEVICES_INPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }.getOrDefault(false)

    /** Names the recogniser should expect: your contacts and apps (read off the main thread, kept a minute). */
    @Volatile private var biasCache: List<String> = emptyList()
    @Volatile private var biasAt = 0L

    fun refreshBias(force: Boolean = false) {
        val now = android.os.SystemClock.uptimeMillis()
        if (!force && biasCache.isNotEmpty() && now - biasAt < 60_000) return
        biasAt = now
        Thread({ bias().takeIf { it.isNotEmpty() }?.let { biasCache = it } }, "jarvis-bias").start()
    }

    private fun bias(): List<String> = runCatching {
        val contacts = app.world.contacts().sortedByDescending { it.starred }.map { it.name }.take(80)
        val apps = app.world.apps().map { it.label }.take(80)
        (contacts + apps).filter { it.length in 2..40 }.distinct().take(150)
    }.getOrDefault(emptyList())

    companion object {
        fun of(c: Context) = JarvisApp.get(c).session
    }
}
