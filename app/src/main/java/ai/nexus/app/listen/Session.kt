package ai.nexus.app.listen

import ai.nexus.app.sys
import ai.nexus.app.trace
import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import ai.nexus.app.HistoryItem
import ai.nexus.app.JarvisApp
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.ui.MainActivity
import ai.nexus.core.command.Act
import ai.nexus.core.command.Cat
import ai.nexus.core.command.Command
import ai.nexus.core.command.Describe
import ai.nexus.core.command.Packed
import ai.nexus.core.exec.Outcome
import ai.nexus.core.exec.Runner
import ai.nexus.core.mind.Choice
import ai.nexus.core.mind.Lag
import ai.nexus.core.mind.Live
import ai.nexus.core.mind.Loudness
import ai.nexus.core.mind.Order
import ai.nexus.core.mind.Scene
import ai.nexus.core.mind.Speech
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The ways to talk to Jarvis: the bubble, the power button, the volume key, the earbuds, and Jarvis's own screen. */
enum class Source { TAP, POWER, VOLUME, HEADSET, APP }

enum class Stage { IDLE, LISTENING, WORKING, CONFIRM, CHOOSE, RESULT }

/** How far a step is. OFF: you took it back. */
enum class Progress { HEARD, READY, RUNNING, DONE, FAILED, OFF }

/** One step of what you said: its place in the words, what it does and how far it is. */
data class StepView(val start: Int, val end: Int, val title: String, val cat: Cat, val progress: Progress, val note: String? = null)

/** Everything the bubble, the card and the app show. */
data class SessionState(
    val stage: Stage = Stage.IDLE,
    /** The microphone is open. Steps may already be running, or a question may be showing. */
    val listening: Boolean = false,
    /** A key is held down: letting go ends listening. */
    val held: Boolean = false,
    val heard: String = "",
    val steps: List<StepView> = emptyList(),
    /** Confirm and choose: the question. Result: what happened. */
    val title: String = "",
    val detail: String? = null,
    val ok: Boolean = true,
    val options: List<String> = emptyList(),
    /** Confirm: seconds left before it goes ahead by itself. */
    val countdown: Int = 0,
    val countdownTotal: Int = 0,
    val canUndo: Boolean = false,
    /** The result is something to read. */
    val answer: Boolean = false,
    /** Listening through the earbuds' microphone. */
    val earbuds: Boolean = false,
)

/**
 * From your voice to the phone moving. The recogniser's words go straight to the language model on a thread of their own,
 * and every step it is sure of starts at once on another, while you keep talking. Listening ends by itself when you pause,
 * when you let go of the key, or with a second tap.
 */
class Session(private val app: JarvisApp) : Ears.Listener, Runner.Out {
    private val main = Handler(Looper.getMainLooper())
    /** Everything about what was said, and what became of it, happens on this thread. */
    private val mind = Handler(HandlerThread("jarvis-mind", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper)
    private val ears by lazy { Ears(app, this) }
    private val runner: Runner get() = app.runner
    private val overlay get() = JarvisAccessibility.instance?.overlay

    @Volatile var state = SessionState(); private set
    private val watchers = CopyOnWriteArrayList<(SessionState) -> Unit>()
    private val levelWatchers = CopyOnWriteArrayList<(Float) -> Unit>()

    @Volatile var source = Source.TAP; private set

    /** The app screen, when it is in front, steps aside for commands that work on another app's screen. */
    @Volatile var stepAside: (() -> Unit)? = null

    /** Jarvis's own screen is in front and shows everything itself, so the floating card keeps out of its way. */
    @Volatile var screenInFront = false
        set(v) { if (field != v) { field = v; main.post { watchers.forEach { it(state) } } } }

    fun observe(w: (SessionState) -> Unit): () -> Unit {
        watchers += w
        main.post { w(state) }
        return { watchers -= w }
    }

    fun observeLevel(w: (Float) -> Unit): () -> Unit { levelWatchers += w; return { levelWatchers -= w } }

    // ================================================================ the three ways in (main thread)

    /** The microphone is open. */
    private var open = false
    private val loud = Loudness()
    @Volatile private var quietSince: Long? = null
    @Volatile private var speaking = false
    /** Whether a voice was heard; null while nobody can tell. */
    @Volatile private var voiced: Boolean? = null
    @Volatile private var words = ""
    @Volatile private var wordsAt = 0L
    private val wake by lazy { app.sys<PowerManager>().newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:talk").apply { setReferenceCounted(false) } }

    /** The one button. While Jarvis listens it means "that's all"; while it asks something, "no"; otherwise, listen. */
    fun toggle(src: Source) {
        when {
            state.stage == Stage.CONFIRM -> answerConfirm(false)
            state.stage == Stage.CHOOSE -> answerChoice(null)
            open -> thatsAll()
            else -> listen(src)
        }
    }

    /** A key went down and stays down: listen until [release]. */
    fun press(src: Source) = listen(src, held = true)

    /** The key was let go: whatever was said is all there is. */
    fun release() = thatsAll()

    /**
     * The screen went on or off. If a key is held, Android may tell somebody else when it is let go, so from now on a pause
     * ends listening as well.
     */
    fun mayMissRelease() { mind.post {
        val t = current?.takeIf { it.held } ?: return@post
        t.held = false
        t.live.pauseMs = t.pause
        publish(); schedule()
    } }

    fun listen(src: Source, held: Boolean = false) {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            mind.post { show(Outcome.fail("Jarvis needs the microphone", "Open Jarvis and allow it once."), "") }
            runCatching { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_SETUP, true)) }
            return
        }
        if (open && !askingAloud) {
            if (held) mind.post { current?.let { it.held = true; it.live.pauseMs = HELD; publish(); schedule() } }
            return
        }
        askingAloud = false
        source = src
        val buds = useEarbuds(src)
        openEars(buds, src)
        app.haptics.listen()
        if (app.prefs.background && !screenInFront) overlay?.readyCover()
        val at = SystemClock.uptimeMillis()
        mind.post { start(src, held, buds, at) }
        refreshNames()
    }

    private fun openEars(buds: Boolean, src: Source) {
        open = true
        loud.reset(); quietSince = null; speaking = false; voiced = null; words = ""
        runCatching { wake.acquire(120_000) }
        ears.start(buds, app.prefs.language, names, headsetVr = src == Source.HEADSET && buds)
    }

    private fun closeEars(keepQuiet: Boolean = false) {
        open = false
        askingAloud = false
        ears.close(keepQuiet)
        levelWatchers.forEach { it(0f) }
    }

    /** The second tap, or the key let go: no more words are coming. */
    private fun thatsAll() { mind.post {
        val t = current ?: return@post
        if (t.closing != 0L) return@post
        val now = SystemClock.uptimeMillis()
        val heard = t.live.heardAt
        val done = if (heard == null) voiced == false || now - t.began < 700 else quietSince.let { it != null && now - it >= 400 } || now - heard >= 900
        if (done) { over(t, "that's all"); return@post }
        // The last word may still be on its way.
        t.closing = now + if (heard == null) FIRST_WORDS else LAST_WORDS
        main.post { ears.stop() }
        schedule()
    } }

    /** ListenActivity is in front now, so the microphone is allowed: try again from there. */
    fun resumeFromForeground() { if (open) ears.retryInForeground() }

    /** Connects to the recogniser before it is needed. */
    fun warm() { main.post { if (!open) ears.warm() } }

    /** You touched something other than Jarvis, at [at]. When all you asked for has started and you have stopped talking, you're done. */
    fun touchedElsewhere(at: Long) { mind.post {
        val t = current ?: return@post
        if (t.held || ask != null || t.live.ran == 0 || !t.live.settled || t.live.hanging) return@post
        if (speaking || at - (t.live.heardAt ?: at) < 700) return@post
        over(t, "touched elsewhere")
    } }

    /** Stop everything: the microphone, what is running and what is waiting. */
    fun cancel() { mind.post { callOff(); publish() } }

    fun dismiss() { mind.post { result = null; publish() } }

    fun undo() = runText("undo", source)

    /** A typed command. */
    fun runText(text: String, src: Source = Source.APP) {
        if (text.isBlank()) return
        source = src
        words = text; wordsAt = SystemClock.uptimeMillis()
        if (app.prefs.background && !screenInFront) overlay?.readyCover()
        mind.post {
            current?.let { over(it, "typed instead") }
            val t = talk(src, false, false, SystemClock.uptimeMillis()) ?: return@post
            follow(t, t.live.finish(SystemClock.uptimeMillis(), text))
            over(t, "typed")
        }
    }

    /**
     * "Stop the music in 30 minutes": now it is time. It is done without a word or a card, and after whatever is being
     * said or done right now (any thread).
     */
    fun due(step: String) {
        val c = Packed.read(step) ?: return
        // Long enough to do it with the screen off, and let go by itself.
        runCatching { app.sys<PowerManager>().newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:later").acquire(15_000) }
        mind.post {
            if (current == null && runner.free) runner.begin()
            runner.take(listOf(Order.Run(--byItself, c)))
        }
    }

    /** Steps nobody is waiting for are counted down from zero. */
    private var byItself = 0

    // ================================================================ what the ears hear (main thread)

    private val hear = Runnable { heard(words, 0) }

    override fun onText(text: String) {
        words = text; wordsAt = SystemClock.uptimeMillis()
        mind.removeCallbacks(hear)
        mind.post(hear)
    }

    override fun onSentence(n: Int, before: String, guesses: List<String>) {
        val all = guesses.map { if (before.isEmpty()) it else "$before $it" }
        words = all.first(); wordsAt = SystemClock.uptimeMillis()
        mind.removeCallbacks(hear)
        mind.post {
            val t = current
            val best = if (t == null || ask != null || t.skipped.isNotEmpty()) all.first() else runCatching { t.live.best(all, before.length) }.getOrDefault(all.first())
            val i = all.indexOf(best)
            if (i > 0) main.post { ears.correct(n, guesses[i]) }
            heard(best, SENTENCE_GAP)
        }
    }

    override fun onLevel(db: Float) {
        val now = SystemClock.uptimeMillis()
        loud.level(db, now)
        voiced = loud.heard
        val q = loud.quietSince
        if (q != quietSince || loud.speaking != speaking) {
            quietSince = q
            speaking = loud.speaking
            mind.post { current?.let { t -> follow(t, t.live.voice(q, now)); schedule() } }
        }
        val v = ((db + 2f) / 12f).coerceIn(0f, 1f)
        levelWatchers.forEach { it(v) }
    }

    override fun onEnd() { mind.post { current?.let { over(it, "no more words") } } }

    override fun onNeedForeground() {
        runCatching {
            app.startActivity(Intent(app, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(ListenActivity.EXTRA_RESUME, true))
        }.onFailure { onFailed("The microphone is busy", "Open Jarvis once, then try again.") }
    }

    override fun onFailed(text: String, detail: String?) { mind.post {
        val t = current
        if (t == null) { main.post { closeEars() }; return@post }
        // What was heard before it broke still counts.
        if (t.live.heardAt != null) { over(t, "the recogniser stopped"); return@post }
        callOff()
        show(Outcome.fail(text, detail), "")
    } }

    // ================================================================ from words to steps (mind thread)

    /** What became of one step. */
    private class Note(var progress: Progress = Progress.HEARD, var outcome: Outcome? = null, var doing: String? = null, var orderedAt: Long = 0)

    /** One time you talk to Jarvis, from the tap to the pause. */
    private class Talk(val live: Live, var began: Long, val pause: Long, var held: Boolean, val earbuds: Boolean) {
        val first = live.nextId
        val notes = HashMap<Int, Note>()
        /** No more words are coming; the last ones are awaited until this time. */
        var closing = 0L
        /** Listening ends at `second` instead of after the whole pause, unless more is said than was heard at `first`. */
        var sooner: Pair<Long?, Long>? = null
        /** Something is playing now, so listening must not go on for long: a song's words are not yours. */
        var sound = false
        /** Words (by number, end exclusive) that answered a question and are no command. */
        val skipped = ArrayList<IntRange>()

        fun has(id: Int) = id >= first && id < live.nextId

        fun spoken(text: String): String {
            if (skipped.isEmpty()) return text
            return Speech.words(text).filterIndexed { i, _ -> skipped.none { i in it } }.joinToString(" ") { text.substring(it.start, it.end) }
        }
    }

    private val lag = Lag(app.prefs.lag)
    private var current: Talk? = null
    /** Talks that are over but whose steps aren't all done, oldest first. */
    private val waiting = ArrayDeque<Talk>()
    private var ids = 1
    /** What the last sentence was about, and when it ended. */
    private var lately: Pair<Scene, Long>? = null

    /** Gets everything ready for a new talk. Null when the language model can't run. */
    private fun talk(src: Source, held: Boolean, buds: Boolean, at: Long): Talk? {
        mind.removeCallbacks(hide)
        result = null
        if (runner.free) moved = false
        runner.begin()
        set(SessionState(Stage.LISTENING, listening = open, held = held, earbuds = buds))
        val m = app.understanding.mind()
        if (m == null) {
            main.post { closeEars() }
            show(Outcome.fail("The language model can't start", app.understanding.problem ?: "Restart the phone and try again."), "")
            return null
        }
        val front = app.phone.foreground()?.let { f -> app.world.apps().firstOrNull { it.pkg == f } }
        val pause = app.prefs.pauseSeconds * 1000L
        // "Text Mom I'm late" and, a moment later, "call her": what was just talked about is still known.
        val gone = lately?.let { at - it.second } ?: Long.MAX_VALUE
        val before = lately?.first?.takeIf { gone < REMEMBERED }
        val live = Live(m, app.understanding.meaning, Scene(front, last = before?.last, who = before?.who, shot = before?.shot?.takeIf { gone < JUST_NOW }), if (held) HELD else pause, ids, lag)
        return Talk(live, at, pause, held, buds).also { current = it }
    }

    private fun start(src: Source, held: Boolean, buds: Boolean, at: Long) {
        current?.let { over(it, "talking anew") }
        talk(src, held, buds, at) ?: return
        schedule()
        app.understanding.warm()
    }

    private fun heard(text: String, pausedMs: Long) {
        val q = ask
        if (q is Choosing && answers(q, text)) return
        val t = current ?: return
        follow(t, t.live.heard(t.spoken(text), SystemClock.uptimeMillis(), pausedMs))
        publish()
        schedule()
    }

    /** Hands the orders to the phone before anything else happens. */
    private fun follow(t: Talk, orders: List<Order>) {
        if (orders.isEmpty()) return
        val stop = orders.indexOfLast { it is Order.Run && it.command.act == Act.CANCEL }
        if (stop >= 0) stopRunning(t)
        // Of a cancel the phone only hears when there is a finished step for it to take back.
        runner.take(if (stop < 0) orders else orders.filterIndexed { i, o -> i > stop || o is Order.Drop || i == stop && o is Order.Run && o.command.key("step") != null })
        val now = SystemClock.uptimeMillis()
        for (o in orders) when (o) {
            is Order.Run -> {
                val n = t.notes.getOrPut(o.id) { Note() }
                n.orderedAt = now
                n.outcome = null
                if (o.command.act == Act.CANCEL) n.progress = Progress.DONE
                Log.i(TIMING, "${o.command.act} ordered ${now - wordsAt} ms after its last word was heard")
                endSooner(t, o.command, now)
            }
            is Order.Draft -> t.notes.getOrPut(o.id) { Note() }
            is Order.Drop -> t.notes.remove(o.id)
        }
        publish()
    }

    /**
     * Once a call is ringing the microphone belongs to the call, and once a song plays its words must not be taken for
     * yours: listening ends early unless you go on talking.
     */
    private fun endSooner(t: Talk, c: Command, now: Long) {
        val soon = when (c.act) {
            in handsOver -> 0L
            in plays -> { t.sound = true; 700L }
            Act.CANCEL -> 900L
            else -> return
        }
        t.sooner = t.live.heardAt to now + if (t.live.hanging) 2500L else soon
    }

    // ---------------------------------------------------------------- time

    private fun endOf(t: Talk): Long {
        if (t.closing != 0L) return t.closing
        val heard = t.live.heardAt
        t.sooner?.let { (at, end) -> if (at == heard) return end }
        (ask as? Choosing)?.let { return maxOf(it.at + CHOICE_WAIT, (heard ?: 0) + t.pause) }
        if (t.held) return maxOf(t.began, heard ?: 0L) + HELD
        if (heard == null) return t.began + NOTHING_SAID
        return heard + if (t.sound && t.live.settled) minOf(t.pause, 1500L) else t.pause
    }

    private fun schedule() {
        mind.removeCallbacks(tick)
        val t = current ?: return
        val at = minOf(t.live.wakeAt ?: Long.MAX_VALUE, endOf(t))
        if (at < Long.MAX_VALUE) mind.postAtTime(tick, at)
    }

    private val tick: Runnable = Runnable { onTick() }

    private fun onTick() {
        val t = current ?: return
        val now = SystemClock.uptimeMillis()
        val end = endOf(t)
        if (now < end) { follow(t, t.live.tick(now)); schedule(); return }
        // The voice is still going though no new word came: wait for it, but not forever.
        if (t.closing == 0L && speaking && now < end + 1500) { mind.postDelayed(tick, 100); return }
        over(t, "a pause")
    }

    /** Listening is over. What is left to do runs now. */
    private fun over(t: Talk, why: String) {
        Log.i(TIMING, "listening ends: $why")
        follow(t, t.live.finish(SystemClock.uptimeMillis()))
        val busy = !runner.free
        runner.end()
        current = null
        app.prefs.lag = lag.ms
        ids = t.live.nextId
        if (t.live.ran > 0) lately = t.live.sceneNow to SystemClock.uptimeMillis()
        mind.removeCallbacks(tick)
        waiting.addLast(t)
        main.post { if (open) closeEars(keepQuiet = t.sound) }
        if (t.live.heardAt != null && busy) app.haptics.heard()
        if (t.live.heardAt != null) publish()
    }

    // ================================================================ the steps report back (runner's thread)

    /** The step that is running does its work out of sight (see [leaving]). */
    @Volatile private var unseen = false
    /** A step you can see has already left the screen you started on. */
    @Volatile private var moved = false

    override fun preparing(id: Int, command: Command) {
        makeRoom(command)
        mind.post { mark(id) { if (it.progress == Progress.HEARD) it.progress = Progress.READY } }
    }

    override fun started(id: Int, command: Command) {
        makeRoom(command)
        if (!unseen) overlay?.uncover()
        val now = SystemClock.uptimeMillis()
        mind.post { mark(id) {
            Log.i(TIMING, "${command.act} started ${now - it.orderedAt} ms after it was ordered")
            it.progress = Progress.RUNNING
        } }
    }

    override fun finished(id: Int, command: Command, outcome: Outcome) {
        trace { "${command.act} ${if (outcome.ok) "done" else "failed"}: ${outcome.text}" }
        if (id < 0) { if (!outcome.ok) tell(outcome.text, outcome.detail); return }
        mind.post {
            mark(id) { it.progress = if (outcome.ok) Progress.DONE else Progress.FAILED; it.outcome = outcome; it.doing = null }
            if (outcome.ok && current != null) app.haptics.tick()
        }
    }

    override fun rested() { unseen = false; overlay?.uncover() }

    override fun done() { mind.post { waiting.removeFirstOrNull()?.let { ended(it) } } }

    private fun mark(id: Int, f: (Note) -> Unit) {
        val t = current?.takeIf { it.has(id) } ?: waiting.firstOrNull { it.has(id) } ?: return
        f(t.notes.getOrPut(id) { Note() })
        publish()
    }

    /** Jarvis's own screens get out of the way of a step that needs what is under them. */
    private fun makeRoom(c: Command) {
        unseen = app.prefs.background && app.executor.unseen(c)
        val under = c.act.cat == Cat.SCREEN || c.act in needsScreenUnder
        ListenActivity.leave(wait = under)
        if (!under || !screenInFront) return
        val aside = stepAside ?: return
        main.post(aside)
        val end = SystemClock.uptimeMillis() + 600
        while (app.phone.foreground() == app.packageName && SystemClock.uptimeMillis() < end) app.phone.awaitChange(50)
    }

    /** The phone is about to show something else (called right before it does). */
    fun leaving() {
        if (unseen && !moved) { overlay?.cover(); return }
        moved = true
        overlay?.uncover()
    }

    // ================================================================ how it went (mind thread)

    private class Result(val outcome: Outcome, val heard: String, val steps: List<StepView>)
    private var result: Result? = null
    private val hide = Runnable { result = null; publish() }

    private fun ended(t: Talk) {
        main.post { ears.quietOver(); if (!open) runCatching { wake.release() } }
        if (current == null && waiting.isEmpty()) overlay?.forgetPicture()
        val heard = t.live.transcript
        if (heard.isBlank()) { publish(); return }
        val steps = steps(t)
        val inView = t.live.view().mapNotNull { it.id }.distinct().mapNotNull { t.notes[it]?.outcome }
        val all = inView.ifEmpty { t.notes.toSortedMap().values.mapNotNull { it.outcome } }
        val bad = all.firstOrNull { !it.ok }
        val o = when {
            all.isEmpty() -> if (steps.isEmpty()) Outcome.fail("I didn't get that", "Say it another way.") else Outcome.done("Cancelled")
            bad != null -> bad
            t.live.missed != null -> Outcome.fail("Didn't get “${t.live.missed}”", if (all.size == 1) all[0].text else "The rest is done.")
            all.size == 1 -> all[0]
            else -> Outcome(true, all.map { it.text }.filter { it.isNotBlank() }.distinct().joinToString(" · "), all.lastOrNull { it.answer }?.detail, answer = all.any { it.answer }, undo = all.lastOrNull { it.undo != null }?.undo)
        }
        app.prefs.addHistory(HistoryItem(heard, o.ok, o.text, o.detail, System.currentTimeMillis()))
        // Already listening again: don't talk over it, but let a failure be felt.
        if (current != null) { if (!o.ok) app.haptics.fail(); return }
        show(o, heard, steps)
    }

    /** Something went wrong after the step was done (any thread). */
    fun tell(text: String, detail: String?) { mind.post { if (current == null) show(Outcome.fail(text, detail), "") else app.haptics.fail() } }

    private fun show(o: Outcome, heard: String, steps: List<StepView> = emptyList()) {
        result = Result(o, heard, steps)
        publish()
        if (o.ok) app.haptics.success() else app.haptics.fail()
        val ms = when {
            o.answer -> 5500L + (o.text.length + (o.detail?.length ?: 0)) * 25L
            !o.ok -> 4500L + (o.detail?.length ?: 0) * 25L
            o.undo != null -> 3200L
            else -> 1100L
        }
        mind.removeCallbacks(hide)
        mind.postDelayed(hide, ms)
    }

    private fun steps(t: Talk): List<StepView> = t.live.view().map { m ->
        val n = m.id?.let { t.notes[it] }
        val o = n?.outcome
        StepView(m.start, m.end, Describe.line(m.command), m.command.act.cat,
            n?.progress ?: if (m.ran) Progress.OFF else Progress.HEARD,
            when { o == null -> n?.doing; !o.ok -> o.text; o.answer -> listOfNotNull(o.text, o.detail).joinToString("\n"); else -> null })
    }

    private fun publish() {
        val t = current ?: waiting.lastOrNull()
        val q = ask
        val r = result
        set(when {
            t != null || q != null -> SessionState(
                stage = when (q) { is Confirming -> Stage.CONFIRM; is Choosing -> Stage.CHOOSE; null -> if (current != null) Stage.LISTENING else Stage.WORKING },
                listening = current != null || q is Choosing && askingAloud,
                held = current?.held == true,
                heard = t?.live?.transcript.orEmpty(),
                steps = t?.let { steps(it) }.orEmpty(),
                title = q?.title.orEmpty(), detail = q?.detail,
                options = (q as? Choosing)?.options.orEmpty(),
                countdown = (q as? Confirming)?.left ?: 0, countdownTotal = (q as? Confirming)?.total ?: 0,
                earbuds = t?.earbuds == true,
            )
            r != null -> SessionState(Stage.RESULT, heard = r.heard, steps = r.steps, title = r.outcome.text, detail = r.outcome.detail,
                ok = r.outcome.ok, canUndo = r.outcome.ok && r.outcome.undo != null, answer = r.outcome.answer)
            else -> SessionState()
        })
    }

    private fun set(s: SessionState) {
        if (s == state) return
        state = s
        main.post { if (state === s) watchers.forEach { it(s) } }
    }

    // ---------------------------------------------------------------- calling things off (mind thread)

    /** What was asked before is off; [t] goes on listening. */
    private fun stopRunning(t: Talk) {
        runner.cancel()
        ask?.let { refuse(it) }
        waiting.clear()
        t.notes.values.forEach { if (it.progress == Progress.HEARD || it.progress == Progress.READY || it.progress == Progress.RUNNING) it.progress = Progress.OFF }
    }

    private fun callOff() {
        val t = current
        runner.cancel()
        t?.live?.callOff()?.let { runner.take(it) }
        ask?.let { refuse(it) }
        t?.let { ids = it.live.nextId }
        current = null
        waiting.clear()
        result = null
        mind.removeCallbacks(tick)
        overlay?.uncover()
        overlay?.forgetPicture()
        main.post { if (open) closeEars(); runCatching { wake.release() } }
    }

    // ================================================================ questions

    private sealed class Ask(val title: String, val detail: String?) { val latch = CountDownLatch(1) }
    private class Confirming(title: String, detail: String?, val total: Int) : Ask(title, detail) { var left = total; @Volatile var yes = true }
    private class Choosing(title: String, val options: List<String>) : Ask(title, null) { var at = 0L; var from = 0; @Volatile var chosen: Int? = null }

    private var ask: Ask? = null
    /** The microphone was opened just to hear which one you mean. */
    @Volatile private var askingAloud = false

    private fun settle(q: Ask) {
        if (ask !== q) return
        ask = null
        q.latch.countDown()
        if (q is Choosing) main.post { if (askingAloud) closeEars() }
        publish(); schedule()
    }

    private fun refuse(q: Ask) { if (q is Confirming) q.yes = false; settle(q) }

    /** What a step is doing right now, when it takes a moment (runner's thread). */
    fun progress(text: String) { mind.post {
        val t = current ?: waiting.firstOrNull() ?: return@post
        t.notes.values.firstOrNull { it.progress == Progress.RUNNING }?.let { it.doing = text; publish() }
    } }

    /** Shows what is about to happen; goes ahead by itself after [seconds] unless you stop it (runner's thread). */
    fun confirm(title: String, detail: String?, seconds: Int): Boolean {
        if (runner.cancelled) return false
        if (seconds <= 0) return true
        val q = Confirming(title, detail, seconds)
        mind.post { ask = q; publish(); app.haptics.tick(); mind.removeCallbacks(countdown); mind.postDelayed(countdown, 1000) }
        if (!q.latch.await(seconds + 5L, TimeUnit.SECONDS)) mind.post { settle(q) }
        return q.yes && !runner.cancelled
    }

    private val countdown: Runnable = object : Runnable {
        override fun run() {
            val q = ask as? Confirming ?: return
            if (--q.left <= 0) settle(q) else { publish(); mind.postDelayed(this, 1000) }
        }
    }

    /** "Do it now" (true) or "don't" (false). */
    fun answerConfirm(yes: Boolean) { mind.post { (ask as? Confirming)?.let { it.yes = yes; settle(it) } } }

    /** Asks which one you mean; tap it or say it (runner's thread). */
    fun choose(title: String, options: List<String>): Int? {
        if (runner.cancelled || options.isEmpty()) return null
        val q = Choosing(title, options.take(6))
        mind.post {
            q.at = SystemClock.uptimeMillis()
            q.from = Speech.words(words).size
            ask = q
            publish(); schedule()
            app.haptics.tick()
            if (current == null) main.post { if (!open) { askingAloud = true; openEars(useEarbuds(source), source); mind.post { q.from = 0; publish() } } }
        }
        if (!q.latch.await(20, TimeUnit.SECONDS)) mind.post { settle(q) }
        return q.chosen
    }

    fun answerChoice(i: Int?) { mind.post { (ask as? Choosing)?.let { it.chosen = i; settle(it) } } }

    /** Whether the words since the question say which one. While they don't, they wait: they may be half a name. */
    private fun answers(q: Choosing, text: String): Boolean {
        val all = Speech.words(text)
        if (all.size <= q.from) return current == null
        val i = Choice.of(text.substring(all[q.from].start), q.options) ?: return true
        current?.skipped?.add(q.from until all.size)
        q.chosen = i.takeIf { it != Choice.NONE }
        settle(q)
        return true
    }

    // ================================================================ choices about listening

    /** Earbuds' microphone when the phone is locked, dark or in your pocket (or always / never, as set). */
    private fun useEarbuds(src: Source): Boolean {
        val mode = app.prefs.earbudsMic
        if (mode == "never" || !headsetConnected()) return false
        if (mode == "always" || src == Source.HEADSET) return true
        return !app.sys<PowerManager>().isInteractive || app.sys<KeyguardManager>().isKeyguardLocked
    }

    private fun headsetConnected(): Boolean = runCatching {
        app.sys<AudioManager>().getDevices(AudioManager.GET_DEVICES_INPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }.getOrDefault(false)

    /** Names the recogniser should expect: your contacts and apps (read off the main thread, kept a few minutes). */
    @Volatile private var names: List<String> = emptyList()
    @Volatile private var namesAt = 0L

    fun refreshNames(force: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        if (!force && names.isNotEmpty() && now - namesAt < 300_000) return
        namesAt = now
        Thread({ runCatching {
            val people = app.world.contacts().sortedByDescending { it.starred }.map { it.name }.take(80)
            val apps = app.world.apps().map { it.label }.take(80)
            (people + apps).filter { it.length in 2..40 }.distinct().take(150)
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { names = it } }, "jarvis-names").start()
    }

    companion object {
        /** Tag for how long Jarvis itself takes: act names and milliseconds, never your words. */
        const val TIMING = "JarvisTiming"

        /** While a key is held no pause ends listening. Nobody is silent this long, so then the key was let go unnoticed. */
        private const val HELD = 20_000L
        private const val NOTHING_SAID = 7_000L
        /** How long "her" and "it" can still mean what the last sentence was about, and a picture that was taken in it. */
        private const val REMEMBERED = 120_000L
        private const val JUST_NOW = 20_000L
        /** How long the last word may take to arrive after you stop. */
        private const val LAST_WORDS = 800L
        /** The same when a voice was heard but no word has arrived yet. */
        private const val FIRST_WORDS = 2_500L
        /** The silence behind a sentence the recogniser calls finished. */
        private const val SENTENCE_GAP = 600L
        private const val CHOICE_WAIT = 9_000L

        /** The microphone or the whole phone is somebody else's after these. */
        private val handsOver = setOf(Act.CALL, Act.CALL_SPEAKER, Act.VIDEO_CALL, Act.WA_CALL, Act.REDIAL, Act.CALL_BACK, Act.ANSWER, Act.VIDEO, Act.LOCK, Act.POWER_MENU)
        private val plays = setOf(Act.PLAY, Act.RESUME, Act.NEXT_TRACK, Act.PREV_TRACK, Act.RESTART_TRACK)

        /** Steps that work on whatever is under Jarvis's own screen (besides every tap, scroll and typed word). */
        private val needsScreenUnder = setOf(Act.CLOSE_CURRENT, Act.BACK, Act.SCREENSHOT, Act.APP_INFO, Act.NEXT_ITEM, Act.PREV_ITEM, Act.ANYTHING, Act.LAST_APP, Act.SHARE, Act.BUTTON, Act.COMMENT)

        fun of(c: Context) = JarvisApp.get(c).session
    }
}
