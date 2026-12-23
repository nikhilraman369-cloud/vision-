package ai.nexus.core.exec

import ai.nexus.core.command.Act
import ai.nexus.core.command.Command
import ai.nexus.core.command.ContactInfo
import ai.nexus.core.command.Directory
import ai.nexus.core.command.World
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import ai.nexus.core.text.Calc
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What happened, in a few words for the screen. Jarvis never speaks; this is all the user sees. */
data class Outcome(
    val ok: Boolean,
    val text: String,
    val detail: String? = null,
    /** An answer to read (time, maths, battery…), so the card stays up a little longer. */
    val answer: Boolean = false,
    val undo: (() -> Outcome)? = null,
) {
    companion object {
        fun done(text: String, detail: String? = null, undo: (() -> Outcome)? = null) = Outcome(true, text, detail, undo = undo)
        fun answer(text: String, detail: String? = null) = Outcome(true, text, detail, answer = true)
        fun fail(text: String, detail: String? = null) = Outcome(false, text, detail)
    }
}

data class ExecSettings(
    /** Seconds to show "Sending… tap to cancel" before messages and calls go out (0 = straight away). */
    val confirmSeconds: Int = 0,
    /** "whatsapp" or "sms": where "message Rahul …" goes when no app is named. */
    val messagingApp: String = "whatsapp",
    /** Package for "play …" when no app is named; null picks the first music app installed. */
    val musicApp: String? = null,
    /** After sending a message from somewhere else, go back to the app you were in. */
    val returnAfterSend: Boolean = true,
)

/**
 * Runs understood commands on the phone. One place per [Act]; flows that need the screen look at it, act, and check
 * that it worked. Nothing here talks: results come back as [Outcome]s for the screen and haptics.
 *
 * Steps arrive one at a time while the owner is still talking: [begin], then any number of [draft]s and [run]s, and
 * [idle] whenever nothing is waiting. No step waits for its own effect; the next one that needs the screen does.
 */
class Executor(real: Phone, val world: World, val directory: Directory, @Volatile var settings: ExecSettings = ExecSettings()) {
    val phone = Motion(real)

    /** What this utterance did so far, and what the one before it did ("do that again"). */
    private var doing = LinkedHashMap<Int, Command>()
    private var before: List<Command> = emptyList()

    /** The number of the step that is running. */
    internal var step = 0

    /** The app in front when the owner started talking: "close this", "back to where I was". */
    internal var startApp: String? = null

    /** Where to go once a step that took over the screen is done: the app the owner was in, or had asked for, before it. */
    private var backTo: String? = null
    private val left = HashSet<Int>()

    /** What "show numbers" put on screen, so "tap 5" hits the same thing the user saw. */
    internal var numbered: List<UiNode> = emptyList()

    /** What steps are writing right now, so a longer version replaces the shorter one. */
    internal val writing = HashMap<Int, Writing>()

    /** How to take back what each step of this utterance did, and those of the last one that did anything. */
    private val undos = LinkedHashMap<Int, () -> Outcome>()
    private var undosBefore: List<() -> Outcome> = emptyList()

    /** The words that were in the box when Send was pressed, and when that was. */
    internal var justSent: Pair<String, Long>? = null

    /** A picture that was just taken: its kind, the newest one before it, and when. */
    internal class Shot(val kind: String, val before: String?, val at: Long)
    internal var shot: Shot? = null
    /** The call Jarvis declined last: when, and which call was the newest in the call history until then. */
    internal class Declined(val at: Long, val before: Long?)
    internal var declined: Declined? = null

    /**
     * The newest "photo", "screenshot" or "video". One that was just taken is waited for until it is saved; an older one
     * is never handed out in its place.
     */
    internal fun newest(kind: String): String? {
        val s = shot?.takeIf { it.kind == kind && phone.clock() - it.at < 60_000 } ?: return phone.latestMedia(kind)
        // The camera may have missed the first press; the check for that has to happen now.
        while (later.isNotEmpty()) later.removeFirst()()
        return if (until(8000) { phone.latestMedia(kind) != s.before }) phone.latestMedia(kind) else null
    }

    /** Another step is already waiting behind this one. */
    @Volatile var waiting: () -> Boolean = { false }

    /** Checks that can wait until nothing else has to be done. */
    internal val later = ArrayDeque<() -> Unit>()
    private var idling = false

    /** The step that didn't get where it was going: nothing may be typed or pressed until it does after all, or another one does. */
    private var lost: Int? = null

    /** What the step right before this one wrote into the box, if that is what it did. */
    internal fun lastTyped(): String? = doing.entries.lastOrNull()?.takeIf { it.value.act == Act.TYPE }?.let { writing[it.key]?.now }

    /** The owner starts talking. */
    fun begin() {
        if (doing.isNotEmpty()) before = doing.values.toList()
        doing = LinkedHashMap()
        writing.clear()
        if (undos.isNotEmpty()) undosBefore = undos.values.toList()
        undos.clear()
        justSent = null
        later.clear()
        lost = null
        phone.landed(false)
        phone.returning = false
        phone.opened.clear()
        tended = null
        startApp = phone.foreground()
        backTo = startApp
        left.clear()
    }

    /** Remembers what is in front before step [id] changes it. */
    private fun leaving(id: Int) {
        if (!left.add(id) || phone.returning) return
        val c = phone.coming
        backTo = if (c != null) c.pkg ?: return else phone.foreground() ?: return
    }

    /**
     * The owner is still saying this step: open the right place and let the words appear as they come. Nothing is sent,
     * played or pressed yet; [run] with the same [id] finishes it, [drop] takes it back.
     */
    fun draft(id: Int, cmd: Command) {
        if (lost != null && lost != id || phone.locked()) return
        step = id
        leaving(id)
        runCatching {
            when (cmd.act) {
                Act.TYPE -> cmd.text("text")?.takeIf { it.isNotBlank() }?.let { write(it) }
                Act.REPLY -> cmd.text("text")?.takeIf { it.isNotBlank() }?.let { draftReply(it) }
                Act.MESSAGE -> draftMessage(cmd)
                Act.ASK_AI -> cmd.text("query")?.takeIf { it.isNotBlank() }?.let { askAi(cmd.key("ai") ?: "chatgpt", it, send = false) }
                Act.PLAY -> cmd.text("song")?.takeIf { it.isNotBlank() && playsOnYoutube(cmd) }?.let { phone.findVideo(it) }
                else -> {}
            }
        }
    }

    /** The step [id] isn't there after all: the words it wrote disappear again. */
    fun drop(id: Int) {
        val w = writing.remove(id) ?: return
        val f = phone.screen()?.let { Find.input(it) } ?: return
        if (shown(f) == w.now) phone.setText(f, w.before)
        if (w.opened) backToStart()
    }

    /** Does one step. The same [id] again is a corrected version of a step that already ran. */
    fun run(id: Int, cmd: Command): Outcome {
        step = id
        leaving(id)
        // An alarm that turns out to be for 7:30 takes the place of the one at 7; one more alarm doesn't.
        val more = cmd.flag("plus")
        val old = undos.remove(id)
        if (cmd.act == Act.LATER) runCatching { tooEarly(doing[id], old) } else if (old != null && !more && cmd.act in replaced) runCatching { old() }
        val adrift = lost != null && lost != id
        if (adrift && cmd.act in onTheSpot) return Outcome.fail("Skipped", "The step before it didn't work.")
        val out = try {
            if (adrift && cmd.act == Act.SEARCH && !cmd.has("app")) google(cmd.text("query") ?: "") else execute(cmd)
        } catch (e: Exception) { Outcome.fail("Couldn't finish that", e.message?.take(120)) }
        if (cmd.act in leads) lost = if (out.ok) null else id
        writing.remove(id)?.let { if (cmd.act == Act.TYPE) writing[id] = it }
        out.undo?.let { u -> undos[id] = if (more && old != null) { { old(); u() } } else u }
        if (cmd.act !in notRepeated) doing[id] = cmd
        return out
    }

    /** The last pause stopped something that was playing. */
    internal var silenced = false

    /** "Stop the music … in 30 minutes": what was done the moment it was said is taken back, because it was meant for later. */
    private fun tooEarly(was: Command?, undo: (() -> Outcome)?) {
        when (was?.act) {
            null -> {}
            Act.PAUSE, Act.STOP -> if (silenced) phone.media(MediaCmd.PLAY)
            Act.PLAY, Act.RESUME -> phone.media(MediaCmd.PAUSE)
            Act.OPEN_APP, Act.HOME -> phone.returning = true
            else -> undo?.invoke()
        }
    }

    /**
     * This step does its work on another app's screen and then puts the owner back: there is nothing to see, so the
     * phone may do it out of sight.
     */
    fun unseen(cmd: Command): Boolean = settings.returnAfterSend && when (cmd.act) {
        Act.MESSAGE, Act.REPLY_TO, Act.REPLY -> !cmd.text("text").isNullOrBlank()
        Act.PLAY -> !cmd.text("song").isNullOrBlank() && !playsOnYoutube(cmd)
        Act.SEND_PHOTO, Act.SEND_LOCATION, Act.RESUME, Act.TOGGLE, Act.CONNECT_BT, Act.CONNECT_WIFI, Act.EVENT, Act.NOTE,
        Act.ALARM, Act.TIMER, Act.DISMISS_ALARM, Act.CANCEL_TIMER, Act.SNOOZE, Act.CLEAR_NOTIFICATIONS -> true
        else -> false
    }

    /** Nothing is waiting: finish what was put off, and go back to where the owner was if a step took over the screen. */
    fun idle() {
        idling = true
        try { while (later.isNotEmpty() && !waiting()) runCatching { later.removeFirst()() } } finally { idling = false }
        if (!phone.returning || waiting()) return
        phone.returning = false
        val start = backTo ?: return
        if (start == Intents.JARVIS || start == phone.foreground()) return
        if (phone.isLauncher(start)) phone.global(Global.HOME) else phone.openApp(start)
    }

    /** The app that was opened last (null: the home screen), and what has been seen of it. */
    private class Tended(val pkg: String?) {
        /** It was in front. */
        var came = false
        /** Since when an app that was opened before it has been in front instead. */
        var covered: Long? = null
        var again = 0
    }
    private var tended: Tended? = null

    /**
     * "Open Chrome, open YouTube, open Maps": Chrome can bring up one more screen of its own and cover Maps. For a few
     * seconds, and only while nothing else is to be done, this looks for that and brings the last one to the front again;
     * never once the owner has touched the screen. Says how soon to look next, or null when it is over.
     */
    fun tend(): Long? {
        val last = phone.opened.lastOrNull() ?: return null
        val before = phone.opened.filter { last.at - it.at < 10_000 && it.pkg != last.pkg }
        if (before.isEmpty()) return null
        val now = phone.clock()
        if (now - last.at > SETTLING || (phone.touchedAt() ?: return null) > last.at || phone.locked()) return null
        val t = tended?.takeIf { it.pkg == last.pkg } ?: Tended(last.pkg).also { tended = it }
        val front = phone.foreground()
        val home = phone.isLauncher(front)
        when {
            if (last.pkg == null) home else front == last.pkg -> { t.came = true; t.covered = null }
            before.any { if (it.pkg == null) home else it.pkg == front } -> {
                val since = t.covered ?: now.also { t.covered = it }
                // It was there and is covered now, or it should have been there long ago.
                if (t.came || now - since >= COVERED shl t.again) {
                    if (++t.again > 3) return null
                    t.came = false; t.covered = null
                    if (last.pkg == null) phone.global(Global.HOME) else phone.openApp(last.pkg)
                }
            }
            // Something else altogether: somebody wanted that.
            t.came -> return null
        }
        return 100
    }

    fun execute(cmd: Command): Outcome = when (cmd.act) {
        // Apps & navigation
        Act.OPEN_APP -> openApp(cmd)
        Act.CLOSE_APP -> closeApp(cmd.value("app")?.app?.pkg ?: cmd.key("app"), cmd.value("app")?.app?.label)
        Act.CLOSE_CURRENT -> closeCurrent()
        Act.CLOSE_ALL -> closeAll()
        Act.HOME -> globalDone(Global.HOME, "Home")
        Act.BACK -> back((cmd.num("n") ?: 1.0).toInt())
        Act.RECENTS -> globalDone(Global.RECENTS, "Recent apps")
        Act.LAST_APP -> lastApp()
        Act.NOTIFICATIONS -> globalDone(Global.NOTIFICATIONS, "Notifications")
        Act.QUICK_SETTINGS -> globalDone(Global.QUICK_SETTINGS, "Quick settings")
        Act.CLOSE_PANEL -> closePanel()
        Act.CLEAR_NOTIFICATIONS -> clearNotifications()
        Act.LOCK -> globalDone(Global.LOCK, "Locked")
        Act.SCREENSHOT -> if (cmd.flag("long")) longScreenshot() else screenshot()
        Act.POWER_MENU -> powerMenu(cmd.text("power"))
        Act.SPLIT_SCREEN -> globalDone(Global.SPLIT_SCREEN, "Split screen")
        Act.APP_INFO -> appInfo(cmd)
        Act.UNINSTALL -> uninstall(cmd)
        Act.STORE -> store(cmd)

        // Touch & typing
        Act.SCROLL -> scroll(cmd)
        Act.SCROLL_EDGE -> scrollEdge(cmd.text("edge") == "top")
        Act.SWIPE -> swipe(cmd.key("dir") ?: "left", (cmd.num("n") ?: 1.0).toInt())
        Act.TAP -> tapIn(cmd)
        Act.TAP_NTH -> tapNth((cmd.num("ord") ?: 1.0).toInt())
        Act.TAP_NUMBER -> tapNumber((cmd.num("n") ?: 1.0).toInt())
        Act.LONG_PRESS -> longPress(cmd.text("label"))
        Act.DOUBLE_TAP -> doubleTap(cmd.text("label"))
        Act.SHOW_NUMBERS -> showNumbers()
        Act.HIDE_NUMBERS -> { phone.hideNumbers(); Outcome.done("Numbers hidden") }
        Act.TYPE -> type(cmd.text("text") ?: "")
        Act.CLEAR_TEXT -> clearText()
        Act.DELETE_WORD -> deleteLast(cmd.text("unit") == "char", (cmd.num("n") ?: 1.0).toInt())
        Act.SELECT_ALL -> textOp(TextOp.SELECT_ALL, "Selected all")
        Act.COPY -> copy(cmd)
        Act.PASTE -> textOp(TextOp.PASTE, "Pasted")
        Act.CUT -> cut()
        Act.ENTER -> enter()
        Act.SEND_NOW -> sendNow()
        Act.ZOOM -> zoom(cmd.text("dir") != "out")
        Act.REFRESH -> refresh()
        Act.TOGGLE_LABEL -> toggleLabel(cmd.text("label") ?: "", cmd.key("onoff"))
        Act.NEXT_ITEM -> nextItem(cmd.heard, forward = true)
        Act.PREV_ITEM -> nextItem(cmd.heard, forward = false)
        Act.BUTTON -> button(cmd.key("btn") ?: "like", cmd.key("onoff"))
        Act.COMMENT -> comment(cmd.text("text") ?: "")

        // Calls
        Act.CALL -> call(cmd, speaker = false)
        Act.CALL_SPEAKER -> call(cmd, speaker = true)
        Act.WA_CALL -> whatsappCall(cmd, video = false)
        Act.VIDEO_CALL -> whatsappCall(cmd, video = true)
        Act.REDIAL -> callLast(incoming = false)
        Act.CALL_BACK -> callLast(incoming = true)
        Act.ANSWER -> answer()
        Act.REJECT -> rejectAndText(cmd)
        Act.HANG_UP -> hangUp()
        Act.SPEAKER -> speaker(cmd.key("onoff") != "off")
        Act.MIC -> mic(cmd.key("onoff") != "off")
        Act.DIALER -> started(Intents.dial(), "Dial pad")
        Act.CALL_LOG -> started(Intents.callLog(), "Call history")

        // Messages
        Act.MESSAGE -> message(cmd)
        Act.OPEN_CHAT -> openChat(cmd)
        Act.REPLY -> reply(cmd.text("text") ?: "", null, onlyHere = cmd.flag("here"))
        Act.REPLY_TO -> reply(cmd.text("text") ?: "", cmd)
        Act.SEND_PHOTO -> sendPhoto(cmd)
        Act.SEND_LOCATION -> sendLocation(cmd)
        Act.EMAIL -> email(cmd)
        Act.SHOW_MESSAGES -> showMessages(cmd)
        Act.OPEN_NOTICE -> openNotice(cmd)

        // Music & video
        Act.PLAY -> play(cmd)
        Act.RESUME -> resume()
        Act.PAUSE -> pause()
        Act.STOP -> stop()
        Act.NEXT -> nextContext(true)
        Act.PREVIOUS -> nextContext(false)
        Act.NEXT_TRACK -> track(next = true)
        Act.PREV_TRACK -> track(next = false)
        Act.RESTART_TRACK -> restartTrack()
        Act.SEEK_FWD -> seek(cmd, forward = true)
        Act.SEEK_BACK -> seek(cmd, forward = false)
        Act.SHUFFLE -> shuffle(cmd.key("onoff") != "off")
        Act.REPEAT -> repeat(if (cmd.key("onoff") == "off") "off" else cmd.text("mode") ?: "one")
        Act.NOW_PLAYING -> nowPlaying(cmd)
        Act.VOLUME -> volume(cmd)
        Act.MUTE -> mute(true)
        Act.UNMUTE -> mute(false)

        // Camera & photos
        Act.PHOTO -> photo(front = false, shoot = true, app = cmd.value("app")?.app?.pkg)
        Act.SELFIE -> photo(front = true, shoot = cmd.text("shoot") != "0")
        Act.VIDEO -> video()
        Act.SCREEN_RECORD -> screenRecord(cmd.key("onoff") != "off")
        Act.SCAN -> scan()
        Act.PHOTOS -> openRole("gallery", "Photos", listOf("com.google.android.apps.photos"))
        Act.LAST_PHOTO -> lastPhoto(cmd.text("media") ?: "photo")

        // Settings & toggles
        Act.TOGGLE -> toggle(cmd)
        Act.RINGER -> ringer(cmd.key("ringer") ?: "normal")
        Act.BRIGHTNESS -> brightness(cmd)
        Act.SCREEN_TIMEOUT -> screenTimeout(cmd.value("dur")?.seconds ?: 30)
        Act.SETTINGS_PAGE -> settingsPage(cmd.key("page") ?: "system")
        Act.CONNECT_BT -> connectBluetooth(cmd.text("label") ?: "", cmd.key("onoff") == "off")
        Act.CONNECT_WIFI -> connectWifi(cmd.text("label") ?: "")
        Act.ROTATE -> rotate(cmd)

        // Alarms, timers & reminders
        Act.ALARM -> alarm(cmd)
        Act.TIMER -> timer(cmd)
        Act.STOPWATCH -> stopwatch(cmd.text("op") == "stop")
        Act.SHOW_ALARMS -> started(IntentSpec(Intents.SHOW_ALARMS), "Your alarms")
        Act.SHOW_TIMERS -> started(IntentSpec(Intents.SHOW_TIMERS), "Your timers")
        Act.DISMISS_ALARM -> dismissAlarm(cmd)
        Act.SNOOZE -> snooze(cmd)
        Act.CANCEL_TIMER -> if (cmd.flag("sleep")) endSleepTimer() else cancelTimer()
        Act.REMINDER -> reminder(cmd)
        Act.LATER -> later(cmd)
        Act.EVENT -> event(cmd)
        Act.CALENDAR -> calendar(cmd)

        // Maps & travel
        Act.NAVIGATE -> navigate(cmd)
        Act.MAP_SEARCH -> started(Intents.mapSearch(cmd.text("place") ?: ""), "Showing ${cmd.text("place")}")
        Act.NEARBY -> started(Intents.mapSearch((cmd.text("place") ?: "") + " near me"), "${cap(cmd.text("place") ?: "Places")} near you")
        Act.WHERE_AM_I -> whereAmI()
        Act.CAB -> cab(cmd)
        Act.TRAFFIC -> traffic(cmd)

        // Search & answers
        Act.SEARCH -> searchIn(cmd)
        Act.GOOGLE -> google(if (cmd.flag("whole")) cmd.heard else cmd.text("query") ?: cmd.heard)
        Act.SITE_SEARCH -> siteSearch(cmd.key("site") ?: "google", cmd.text("query") ?: "")
        Act.OPEN_URL -> openUrl(cmd.key("url") ?: cmd.text("url") ?: "")
        Act.TRANSLATE -> translate(cmd.text("text") ?: "", cmd.key("lang") ?: "hi")
        Act.CALC -> calc(cmd)
        Act.WEATHER -> weather(cmd)
        Act.NEWS -> news(cmd.text("query"))
        Act.DEFINE -> define(cmd.text("query") ?: "")
        Act.ASK_AI -> askAi(cmd.key("ai") ?: "chatgpt", cmd.text("query") ?: "")

        // Notes & sharing
        Act.NOTE -> note(cmd)
        Act.SHOW_NOTES -> openRole("notes", "Notes", listOf(Intents.KEEP))
        Act.DOWNLOADS -> started(IntentSpec(Intents.VIEW_DOWNLOADS), "Downloads")
        Act.SHARE -> share(cmd)

        // Quick info
        Act.TIME -> Outcome.answer(phone.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)), phone.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)))
        Act.DATE -> Outcome.answer(phone.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)))
        Act.BATTERY -> battery()
        Act.STATUS -> status(cmd)
        Act.STORAGE -> if (cmd.text("what") == "ram") ram() else storage()

        // Jarvis itself
        Act.CANCEL -> callOff(cmd)
        Act.HELP -> Outcome.answer("Say it your way", "“Open Claude, type how to make cake, send it, then play Kesariya.” Jarvis starts while you're still talking.")
        Act.AGAIN -> again()
        Act.UNDO -> undo()
        Act.REFUSE -> Outcome.fail("Money stays with you", "Jarvis never touches payments, banking, passwords or OTPs.")
        Act.NOTHING -> Outcome.done("")
        Act.ANYTHING -> anything(cmd.text("query") ?: cmd.heard)
    }

    // ================================================================== shared helpers

    internal fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** The screen as soon as [cond] holds, looking again whenever it changes, for at most [ms]. */
    internal fun waitFor(ms: Long, cond: (ScreenSnapshot) -> Boolean): ScreenSnapshot? {
        val end = phone.clock() + ms
        while (true) {
            if (stopped()) return null
            val s = phone.screen()
            if (s != null && cond(s)) return s
            val left = end - phone.clock()
            if (left <= 0) return null
            // Some screens change without saying so; look again now and then anyway.
            phone.awaitChange(minOf(left, 200))
        }
    }

    /**
     * Like [waitFor], but looks only once when nothing was opened or pressed lately: then the screen is all there is.
     * With [patient], an app that was just opened gets longer to show it.
     */
    internal fun look(patient: Boolean = false, cond: (ScreenSnapshot) -> Boolean): ScreenSnapshot? =
        waitFor(filled(patient) - phone.clock(), cond)

    /** Until when the screen may still be filling. */
    internal fun filled(patient: Boolean = false): Long = maxOf(phone.movedAt + FILLING, if (patient) phone.arrivedAt + ARRIVING else Long.MIN_VALUE)

    /** Waits until the last press shows and the screen is at rest again, at most [ms]. */
    internal fun still(ms: Long, quiet: Long = 70) {
        val end = phone.clock() + ms
        var more = phone.awaitChange(ms)
        while (more && !stopped()) {
            val left = end - phone.clock()
            more = left > 0 && phone.awaitChange(minOf(quiet, left))
        }
    }

    /** The owner cancelled, or this is only a check for spare time and a real step came in. */
    internal fun stopped(): Boolean = phone.cancelled() || idling && waiting()

    /** Polls something that isn't on screen (the player, a radio) until it is so. */
    internal fun until(ms: Long, cond: () -> Boolean): Boolean {
        val end = phone.clock() + ms
        while (!cond()) {
            if (stopped() || phone.clock() >= end) return false
            phone.sleep(40)
        }
        return true
    }

    /** Lets whatever was just opened or pressed arrive; at once when nothing is on its way. The app that never came, if any. */
    private fun land(): String? {
        val c = phone.coming
        val from = phone.clock()
        var here = false
        if (c != null && c.pkg != c.from) {
            here = waitFor(if (c.pkg == null) 1500 else 6000) { s ->
                if (s.packageName == c.pkg) true
                // Links open whichever app Android picks, and a few apps hand over to another one.
                else s.packageName != c.from && !phone.isLauncher(s.packageName) && s.packageName != SYSTEM_UI && (c.pkg == null || phone.clock() - from > 1500)
            } != null
        } else if (phone.stirred || c != null) still(if (c != null) 1200 else 450)
        phone.landed(here)
        return c?.pkg?.takeIf { it != c.from && !here }
    }

    internal fun waitApp(pkg: String, ms: Long = 6000, also: (ScreenSnapshot) -> Boolean = { true }): ScreenSnapshot? =
        waitFor(ms) { it.packageName == pkg && also(it) }

    /** Null when the screen can be used; otherwise why not. Unlocks first when the phone allows it. */
    internal fun needScreen(): Outcome? {
        if (phone.locked() && !phone.unlock()) return Outcome.fail("Unlock your phone first", "Tip: Smart Lock with your earbuds keeps it unlocked in your pocket.")
        land()?.let { return Outcome.fail("${appLabel(it)} didn't open") }
        // Between two screens there is a moment with none.
        if (look { true } == null) return Outcome.fail("Jarvis can't see the screen", "Turn on Jarvis in Settings → Accessibility.")
        return null
    }

    /** The app the owner means by "here": the one on its way, else the one in front, else where they started. */
    internal fun here(): String? {
        val pkg = phone.coming?.pkg ?: phone.foreground()
        return if (pkg == null || pkg == Intents.JARVIS) startApp else pkg
    }

    /** Null when Jarvis may touch the app in front; refuses inside banking and payment apps. */
    internal fun safeHere(): Outcome? =
        if (Find.isMoneyApp(phone.foreground())) Outcome.fail("Not in this app", "Jarvis never taps or types in banking and payment apps.") else null

    internal fun screen(): ScreenSnapshot? = phone.screen()

    /** Shows what is about to happen with a way out. [atLeast] seconds for what can't be undone, whatever the setting. */
    internal fun confirm(title: String, detail: String?, atLeast: Int = 0): Boolean {
        val seconds = maxOf(settings.confirmSeconds, atLeast)
        return seconds <= 0 || phone.confirm(title, detail, seconds)
    }

    internal fun press(s: ScreenSnapshot, n: UiNode): Boolean {
        val t = Find.target(s, n)
        return if (t.clickable) phone.click(t) || phone.tap(t.bounds.centerX, t.bounds.centerY) else phone.tap(n.bounds.centerX, n.bounds.centerY)
    }

    /** Taps the first of [labels] that appears within [ms]. */
    internal fun pressLabel(labels: List<String>, ms: Long = 2500, accept: (UiNode) -> Boolean = { true }): Boolean {
        var hit: UiNode? = null
        val s = waitFor(ms) { sc -> Find.byLabels(sc, labels, accept).also { hit = it } != null } ?: return false
        return press(s, hit!!)
    }

    internal fun started(spec: IntentSpec, text: String, detail: String? = null): Outcome =
        if (phone.start(spec)) Outcome.done(text, detail) else Outcome.fail("Couldn't open that", spec.toString())

    internal fun startFirst(specs: List<IntentSpec>): Boolean = specs.any { phone.canStart(it) && phone.start(it) } || specs.any { phone.start(it) }

    internal fun globalDone(g: Global, text: String): Outcome = if (phone.global(g)) Outcome.done(text) else Outcome.fail("Couldn't do that", "Turn on Jarvis in Settings → Accessibility.")

    /** Once nothing else is waiting, go back to the app the owner was in before this took over the screen. */
    internal fun backToStart() { phone.returning = settings.returnAfterSend }

    internal fun installedFirst(pkgs: List<String>): String? = pkgs.firstOrNull { phone.installed(it) }

    internal fun appLabel(pkg: String): String = directory.app(pkg)?.label ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }

    // ---------------------------------------------------------------- people

    enum class Need { CALL, SMS, WHATSAPP, EMAIL, ANY }

    /**
     * The person a command names, settling ties between namesakes by how often you talk to them, then by asking.
     * With [ask] off, a tie that would need a question gives nobody.
     */
    internal fun person(cmd: Command, need: Need, ask: Boolean = true): ContactInfo? {
        val v = cmd.value("contact") ?: return null
        val best = v.contact ?: return ContactInfo(v.raw)
        if (v.words.isEmpty()) return best
        val all = directory.findContacts(v.words)
        val top = all.firstOrNull()?.second ?: return best
        var ties = all.filter { it.second >= top - 0.02 }.map { it.first }
        if (ties.size <= 1) return best
        val able = ties.filter { c ->
            when (need) {
                Need.CALL, Need.SMS -> c.numbers.isNotEmpty()
                Need.WHATSAPP -> c.whatsapp != null || c.numbers.isNotEmpty()
                Need.EMAIL -> c.email != null
                Need.ANY -> true
            }
        }
        if (able.size == 1) return able[0]
        if (able.isNotEmpty()) ties = able
        if (need == Need.WHATSAPP) ties.filter { it.whatsapp != null }.takeIf { it.size == 1 }?.let { return it[0] }
        ties.firstOrNull { it.starred }?.takeIf { s -> ties.count { it.starred } == 1 }?.let { return it }
        val scored = ties.map { it to phone.affinity(it.numbers) }.sortedByDescending { it.second }
        if (scored[0].second > 0 && scored[0].second >= 2 * scored.getOrNull(1)?.second.let { it ?: 0 }) return scored[0].first
        if (!ask) return null
        val pick = phone.choose("Which ${v.raw}?", ties.map { it.name }.take(4))
        return ties.getOrNull(pick ?: 0) ?: best
    }

    // ================================================================== meta

    private fun again(): Outcome {
        val what = doing.values.toList().ifEmpty { before }
        if (what.isEmpty()) return Outcome.fail("Nothing to repeat yet")
        var last = Outcome.done("")
        for (c in what) { last = execute(c); if (!last.ok) break }
        return last
    }

    /** "… no, cancel": takes back the step before it, if it was done already and can be taken back. */
    private fun callOff(cmd: Command): Outcome = cmd.key("step")?.toIntOrNull()?.let { undos.remove(it) }?.let { runCatching(it).getOrNull() } ?: Outcome.done("Cancelled")

    private fun undo(): Outcome {
        // "… no, undo that" means the step before it; said by itself, everything the last sentence did.
        val last = undos.keys.lastOrNull()
        val all = if (last != null) listOf(undos.remove(last)!!) else undosBefore.asReversed().also { undosBefore = emptyList() }
        if (all.isEmpty()) return Outcome.fail("Nothing to undo", "Undo works for toggles, volume, brightness, alarms and the ringer.")
        val outs = all.map { it() }
        return outs.firstOrNull { !it.ok } ?: outs.singleOrNull() ?: Outcome.done(outs.asReversed().map { it.text }.distinct().joinToString(" · "))
    }

    private fun calc(cmd: Command): Outcome {
        val r: Calc.Result = cmd.value("math")?.calc ?: return google(cmd.heard)
        return Outcome.answer("${r.shown} = ${r.answer}")
    }

    private fun battery(): Outcome {
        val b = phone.battery()
        val detail = when {
            b.charging && b.minutesToFull != null && b.minutesToFull > 0 -> "Charging · full in about ${duration(b.minutesToFull * 60L)}"
            b.charging -> "Charging"
            b.percent <= 15 -> "Low: plug in soon"
            else -> null
        }
        return Outcome.answer("Battery ${b.percent}%", detail)
    }

    internal fun duration(seconds: Long): String {
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        return listOfNotNull(
            if (h > 0) "$h hour" + (if (h > 1) "s" else "") else null,
            if (m > 0) "$m minute" + (if (m > 1) "s" else "") else null,
            if (s > 0 && h == 0L) "$s second" + (if (s > 1) "s" else "") else null,
        ).joinToString(" ").ifEmpty { "0 seconds" }
    }

    /**
     * Nothing else fits. Never shrug: tap it if it's on screen, open it if it's an app or a settings page, otherwise
     * search it.
     */
    private fun anything(q: String): Outcome {
        val query = q.trim()
        if (query.isEmpty()) return Outcome.fail("Didn't hear anything")
        val s = phone.screen()
        if (s != null && !phone.locked() && safeHere() == null) {
            Find.best(s, query, min = 0.9) { !it.password && !Find.isMoneyButton(it) }?.let { n ->
                if (press(s, n)) return Outcome.done("Tapped ${Find.names(n).firstOrNull() ?: query}")
            }
        }
        val words = ai.nexus.core.text.Words.normalize(query).map { it.w }
        directory.findApp(words)?.let { (app, conf) ->
            if (conf >= 0.75 && phone.openApp(app.pkg)) return Outcome.done("Opened ${app.label}")
        }
        ai.nexus.core.command.Vocab.lookup(ai.nexus.core.command.Kind.PAGE, words)?.let { page -> return settingsPage(page) }
        return google(query)
    }

    internal companion object {
        /** How long an app may take to fill its screen after it was opened or something in it was pressed. */
        const val FILLING = 3000L
        /** How long the first text box may take after an app was started from nothing. */
        const val ARRIVING = 6000L
        /** How long apps opened one right after another are looked after, and how long the wrong one may be in front meanwhile. */
        private const val SETTLING = 6000L
        private const val COVERED = 700L
        const val SYSTEM_UI = "com.android.systemui"
        /** Doing these again with corrected words means taking back what they did the first time. */
        private val replaced = setOf(Act.ALARM, Act.REMINDER)
        private val notRepeated = setOf(Act.AGAIN, Act.UNDO, Act.CANCEL, Act.HELP, Act.NOTHING)

        /** These work on whatever is in front, so they must not run when the step before them didn't get there. */
        private val onTheSpot = setOf(
            Act.TYPE, Act.SEND_NOW, Act.ENTER, Act.TAP, Act.TAP_NTH, Act.TAP_NUMBER, Act.LONG_PRESS, Act.DOUBLE_TAP, Act.SCROLL, Act.SCROLL_EDGE, Act.SWIPE,
            Act.CLEAR_TEXT, Act.DELETE_WORD, Act.SELECT_ALL, Act.COPY, Act.PASTE, Act.CUT, Act.COMMENT, Act.BUTTON, Act.NEXT_ITEM, Act.PREV_ITEM,
            Act.TOGGLE_LABEL, Act.SHARE, Act.REFRESH, Act.ZOOM,
        )
        /** These decide where the next step lands. When a scroll or a "like" fails, the owner is still in the right place. */
        private val leads = setOf(
            Act.OPEN_APP, Act.OPEN_CHAT, Act.OPEN_URL, Act.OPEN_NOTICE, Act.SEARCH, Act.SITE_SEARCH, Act.GOOGLE, Act.ASK_AI, Act.STORE, Act.SETTINGS_PAGE,
            Act.HOME, Act.LAST_APP, Act.PHOTOS, Act.LAST_PHOTO, Act.PLAY,
            Act.TYPE, Act.TAP, Act.TAP_NTH, Act.TAP_NUMBER, Act.LONG_PRESS,
        )
    }
}
