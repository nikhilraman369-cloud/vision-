package ai.nexus.core

import ai.nexus.core.exec.Battery
import ai.nexus.core.exec.CalendarItem
import ai.nexus.core.exec.CallState
import ai.nexus.core.exec.Global
import ai.nexus.core.exec.IntentSpec
import ai.nexus.core.exec.MediaCmd
import ai.nexus.core.exec.MediaInfo
import ai.nexus.core.exec.Notice
import ai.nexus.core.exec.Perm
import ai.nexus.core.exec.Phone
import ai.nexus.core.exec.TextOp
import ai.nexus.core.screen.Bounds
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import java.time.LocalDate
import java.time.LocalDateTime

/** Builds screens for tests: a root frame with children, ids handed out automatically. */
object Ui {
    private var next = 1
    fun node(
        text: String? = null, desc: String? = null, id: String? = null, b: Bounds = Bounds(0, 0, 200, 100),
        click: Boolean = false, edit: Boolean = false, focused: Boolean = false, hint: String? = null, scroll: Boolean = false,
        checkable: Boolean = false, checked: Boolean = false, cls: String = if (edit) "android.widget.EditText" else "android.widget.TextView",
        state: String? = null, password: Boolean = false, selected: Boolean = false, kids: List<UiNode> = emptyList(),
    ) = UiNode(
        id = next++, className = cls, text = text, contentDescription = desc, hintText = hint, viewId = id?.let { if (':' in it) it else "app:id/$it" },
        bounds = b, clickable = click, scrollable = scroll, editable = edit, focused = focused, checkable = checkable, checked = checked,
        state = state, password = password, selected = selected, children = kids,
    )

    fun screen(pkg: String, vararg kids: UiNode, keyboard: Boolean = false) =
        ScreenSnapshot(pkg, UiNode(next++, "android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400), children = kids.toList()), keyboardVisible = keyboard)

    fun row(top: Int, h: Int = 160) = Bounds(0, top, 1080, top + h)

    const val LAUNCHER = "com.bbk.launcher2"
    fun home() = screen(LAUNCHER, node("YouTube", click = true, b = Bounds(40, 1800, 240, 2000)), node("WhatsApp", click = true, b = Bounds(280, 1800, 480, 2000)))

    /** A WhatsApp chat with the message box (optionally pre-filled) and the send button. */
    fun waChat(name: String, typed: String? = null) = screen(
        "com.whatsapp",
        node(name, id = "com.whatsapp:id/conversation_contact_name", b = Bounds(160, 80, 700, 180)),
        node(desc = "Voice call", id = "com.whatsapp:id/voice_call", click = true, b = Bounds(860, 80, 960, 180)),
        node(desc = "Video call", id = "com.whatsapp:id/video_call", click = true, b = Bounds(740, 80, 840, 180)),
        node(typed, hint = "Message", id = "com.whatsapp:id/entry", edit = true, focused = true, b = Bounds(40, 2200, 900, 2320)),
        node(desc = "Send", id = "com.whatsapp:id/send", click = true, b = Bounds(920, 2200, 1040, 2320)),
    )
}

/**
 * A phone that does what it's told and remembers everything. Tests script how screens change when Jarvis acts
 * ([onStart], [onClick], [onGlobal], at once or [after] a while) and then check [log].
 *
 * Its clock only moves when Jarvis waits, so [t] at the end is exactly how long Jarvis made its owner wait.
 */
open class FakePhone(val world: FakeWorld = FakeWorld()) : Phone {
    val log = ArrayList<String>()
    val starts = ArrayList<IntentSpec>()
    private val back = ArrayDeque<ScreenSnapshot?>()

    var screenNow: ScreenSnapshot? = Ui.home()
        set(s) { field = s; changed = true }
    private var changed = false
    var t = 0L
    private val due = ArrayList<Pair<Long, () -> Unit>>()
    /** How long an app takes to appear after it was opened. */
    var openDelay = 0L

    /** Something the phone does by itself [ms] from now. */
    fun after(ms: Long, f: () -> Unit) { due += t + ms to f }

    private fun pass(until: Long, stopAtChange: Boolean): Boolean {
        while (true) {
            if (stopAtChange && changed) return true
            val next = due.filter { it.first <= until }.minByOrNull { it.first }
            if (next == null) { t = maxOf(t, until); return stopAtChange && changed }
            due.remove(next)
            t = maxOf(t, next.first)
            next.second()
        }
    }

    override fun clock(): Long = t
    override fun awaitChange(ms: Long): Boolean = pass(t + ms, stopAtChange = true).also { changed = false }

    var locked = false
    var unlockable = true
    var callStateNow = CallState.IDLE
    var mediaNow: MediaInfo? = null
    var batteryNow = Battery(64, false)
    val noticesNow = ArrayList<Notice>()
    val installedPkgs = (world.appList.map { it.pkg } + Ui.LAUNCHER).toMutableSet()
    val perms = Perm.entries.toMutableSet()
    var alarmRingingNow = false
    var timerRingingNow = false
    val settingsNow = mutableMapOf<String, Boolean?>(
        "wifi" to true, "bluetooth" to false, "data" to true, "airplane" to false, "hotspot" to null, "location" to true, "nfc" to false,
        "torch" to false, "dnd" to false, "rotate" to false, "dark" to true, "saver" to false, "eye" to false, "autobright" to true,
        "aod" to false, "sync" to true, "datasaver" to false, "haptics" to true,
    )
    val directSettings = mutableSetOf("torch", "dnd", "rotate", "autobright", "sync")
    val volumes = mutableMapOf("music" to 50, "ring" to 70, "alarm" to 80, "call" to 60, "notification" to 60, "system" to 40)
    var ringerNow = "normal"
    var brightnessNow: Int? = 40
    var confirmAnswer = true
    val confirms = ArrayList<String>()
    var chooseAnswer: Int? = 0
    val asked = ArrayList<Pair<String, List<String>>>()
    var cancelledNow = false
    val affinities = mutableMapOf<String, Int>()
    var lastIncoming: String? = "98765 43210"
    var lastIncomingAt: Long? = 1L
    /** What happens after a call ends or is declined. */
    var onEndCall: () -> Unit = {}
    var lastOutgoing: String? = "+91 98100 11111"
    val media = mutableMapOf("photo" to "content://media/external/images/media/42", "screenshot" to "content://media/external/images/media/43")
    var where: Pair<Double, Double>? = 28.6139 to 77.2090
    val web = LinkedHashMap<String, String>()
    val progress = ArrayList<String>()
    var slept = 0L
    var prevApp: String? = "com.google.android.youtube"
    var smsOk = true
    var waCallOk = true
    var events = mutableListOf<CalendarItem>()

    // ---- scripting hooks
    var onStart: (IntentSpec) -> Boolean = { true }
    var onClick: (UiNode) -> Unit = {}
    var onGlobal: (Global) -> Unit = {}
    var onOpen: (String) -> ScreenSnapshot? = { pkg -> Ui.screen(pkg) }
    var whenOpened: (String) -> Unit = {}
    var onType: (UiNode, String) -> Unit = { _, _ -> }
    var qsScreen: ScreenSnapshot? = null
    /** Until then no box takes any words. */
    var takesTextFrom = 0L

    /** Shows [s], remembering the screen before it for BACK. */
    fun show(s: ScreenSnapshot?) { back.addLast(screenNow); screenNow = s }

    /** Rewrites one node of the current screen. */
    fun edit(id: Int, f: (UiNode) -> UiNode) {
        val s = screenNow ?: return
        fun walk(n: UiNode): UiNode = if (n.id == id) f(n) else n.copy(children = n.children.map(::walk))
        screenNow = s.copy(root = walk(s.root))
    }

    fun did(prefix: String) = log.any { it.startsWith(prefix) }
    fun count(prefix: String) = log.count { it.startsWith(prefix) }

    // ================================================================== Phone

    override fun now(): LocalDateTime = world.clock
    override fun screen(): ScreenSnapshot? = screenNow
    override fun foreground(): String? = screenNow?.packageName
    override fun previousApp(): String? = prevApp
    override fun isLauncher(pkg: String?): Boolean = pkg == Ui.LAUNCHER
    override fun locked(): Boolean = locked
    override fun unlock(): Boolean { log += "unlock"; if (unlockable) locked = false; return !locked }
    override fun callState(): CallState = callStateNow
    override fun media(): MediaInfo? = mediaNow
    override fun battery(): Battery = batteryNow
    var storageNow: Pair<Long, Long>? = 41_500_000_000L to 128_000_000_000L
    override fun storage(): Pair<Long, Long>? = storageNow
    override fun ram(): Pair<Long, Long>? = 3_200_000_000L to 8_000_000_000L
    override fun notices(): List<Notice> = noticesNow
    override fun installed(pkg: String): Boolean = pkg in installedPkgs
    override fun canStart(spec: IntentSpec): Boolean = spec.pkg == null || spec.pkg in installedPkgs
    override fun has(perm: Perm): Boolean = perm in perms
    override fun alarmRinging(): Boolean = alarmRingingNow
    override fun timerRinging(): Boolean = timerRingingNow

    override fun global(action: Global): Boolean {
        log += "global $action"
        when (action) {
            Global.HOME -> show(Ui.home())
            Global.BACK -> screenNow = back.removeLastOrNull() ?: Ui.home()
            Global.QUICK_SETTINGS, Global.NOTIFICATIONS -> qsScreen?.let { show(it) }
            Global.DISMISS_SHADE -> if (screenNow?.packageName == "com.android.systemui") screenNow = back.removeLastOrNull() ?: Ui.home()
            else -> {}
        }
        onGlobal(action)
        return true
    }

    override fun start(spec: IntentSpec): Boolean {
        log += "start $spec"
        if (spec.pkg != null && spec.pkg !in installedPkgs) return false
        starts += spec
        return onStart(spec)
    }

    override fun openApp(pkg: String): Boolean {
        log += "open $pkg"
        if (pkg !in installedPkgs) return false
        if (openDelay == 0L) show(onOpen(pkg)) else after(openDelay) { show(onOpen(pkg)) }
        whenOpened(pkg)
        return true
    }

    override fun click(node: UiNode): Boolean {
        log += "click ${node.label}"
        // Send empties the box, unless the test says something else happens.
        val was = screenNow
        onClick(node)
        if (screenNow === was && node.label == "Send") was?.nodes?.firstOrNull { it.editable && !it.text.isNullOrEmpty() }?.let { box -> sent += box.text!!; edit(box.id) { it.copy(text = null) } }
        return true
    }
    /** What left the phone through a Send button. */
    val sent = ArrayList<String>()
    override fun longClick(node: UiNode): Boolean { log += "longclick ${node.label}"; return true }
    override fun tap(x: Int, y: Int): Boolean { log += "tap $x,$y"; return true }
    override fun doubleTap(x: Int, y: Int): Boolean { log += "doubletap $x,$y"; return true }
    override fun longTap(x: Int, y: Int): Boolean { log += "longtap $x,$y"; return true }
    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long): Boolean { log += "swipe $x1,$y1>$x2,$y2"; return true }
    override fun pinch(zoomIn: Boolean): Boolean { log += "pinch ${if (zoomIn) "in" else "out"}"; return true }
    override fun scroll(node: UiNode, forward: Boolean): Boolean { log += "scroll ${if (forward) "down" else "up"}"; return true }
    override fun setText(node: UiNode, text: String): Boolean { if (t < takesTextFrom) return false; log += "settext $text"; edit(node.id) { it.copy(text = text) }; onType(node, text); return true }
    override fun textOp(node: UiNode, op: TextOp): Boolean { log += "textop $op"; return true }
    override fun customAction(node: UiNode, label: String): Boolean { log += "action $label ${node.label}"; return true }
    override fun setProgress(node: UiNode, fraction: Float): Boolean { log += "progress $fraction"; return true }
    override fun showNumbers(nodes: List<UiNode>) { log += "numbers ${nodes.size}" }
    override fun hideNumbers() { log += "numbers hidden" }

    override fun call(number: String, speaker: Boolean): Boolean { log += "call $number" + if (speaker) " speaker" else ""; return CallState.IDLE == callStateNow }
    override fun answer(): Boolean { log += "answer"; callStateNow = CallState.IN_CALL; return true }
    override fun endCall(): Boolean { log += "endcall"; callStateNow = CallState.IDLE; onEndCall(); return true }
    override fun speakerphone(on: Boolean): Boolean { log += "speaker $on"; return true }
    override fun micMute(mute: Boolean): Boolean { log += "micmute $mute"; return true }
    override fun lastCallAt(): Long? = lastIncomingAt
    override fun lastCallNumber(incoming: Boolean, within: Long): String? = if (incoming) lastIncoming else lastOutgoing
    override fun whatsappCall(name: String, numbers: List<String>, video: Boolean): Boolean { log += "wacall $name ${if (video) "video" else "voice"}"; return waCallOk }
    override fun affinity(numbers: List<String>): Int = numbers.sumOf { affinities[it] ?: 0 }

    override fun sendSms(number: String, text: String): Boolean { log += "sms $number: $text"; return smsOk }
    override fun reply(notice: Notice, text: String): Boolean { log += "reply ${notice.title}: $text"; return true }
    override fun clearNotifications(): Boolean { log += "clear notifications"; noticesNow.clear(); return true }
    override fun openNotice(notice: Notice): Boolean { log += "open notice ${notice.title}"; return true }
    override fun noticeAction(notice: Notice, labels: List<String>): Boolean { log += "action ${labels.first()} ${notice.title}"; return true }

    override fun media(cmd: MediaCmd): Boolean {
        log += "media $cmd"
        mediaNow = mediaNow?.let {
            when (cmd) {
                MediaCmd.PLAY -> it.copy(playing = true)
                MediaCmd.PAUSE, MediaCmd.STOP -> it.copy(playing = false)
                MediaCmd.TOGGLE -> it.copy(playing = !it.playing)
                MediaCmd.NEXT -> it.copy(title = "Next song", playing = true)
                MediaCmd.PREVIOUS -> it.copy(title = "Previous song", playing = true)
            }
        }
        return true
    }
    override fun seekTo(ms: Long): Boolean { log += "seek $ms"; mediaNow = mediaNow?.copy(positionMs = ms); return mediaNow != null }
    override fun playFromSearch(pkg: String, query: String): Boolean { log += "playsearch $pkg $query"; mediaNow = MediaInfo(pkg, true, query.replaceFirstChar { it.uppercase() }, "Artist"); return true }
    override fun shuffle(on: Boolean): Boolean { log += "shuffle $on"; return true }
    override fun repeat(mode: String): Boolean { log += "repeat $mode"; return true }
    override fun volume(stream: String): Int = volumes[stream] ?: 50
    override fun setVolume(stream: String, pct: Int): Boolean { log += "volume $stream $pct"; volumes[stream] = pct; return true }
    override fun mute(stream: String, mute: Boolean): Boolean { log += "mute $stream $mute"; return true }
    override fun ringer(): String = ringerNow
    override fun setRinger(mode: String): Boolean { log += "ringer $mode"; ringerNow = mode; return true }
    override fun youtubeVideoId(query: String): String? = "dQw4w9WgXcQ".takeIf { query.isNotBlank() }
    val lookedUp = ArrayList<String>()
    override fun findVideo(query: String) { lookedUp += query }

    override fun settingState(key: String): Boolean? = settingsNow[key]
    override fun setSetting(key: String, on: Boolean): Boolean {
        if (key !in directSettings) return false
        log += "set $key $on"; settingsNow[key] = on; return true
    }
    override fun brightness(): Int? = brightnessNow
    override fun setBrightness(pct: Int): Boolean { log += "brightness $pct"; brightnessNow = pct; return true }
    override fun setScreenTimeout(seconds: Long): Boolean { log += "timeout $seconds"; return true }
    override fun pairedDevices(): List<String> = listOf("boAt Airdopes 141", "Car Audio")
    override fun orientation(mode: String): Boolean { log += "orientation $mode"; return Perm.WRITE_SETTINGS in perms }

    override fun remind(text: String, at: LocalDateTime, days: List<Int>, every: Long, step: String?, say: String?): Boolean {
        log += (if (step == null) "remind" else "later") + " $text @ $at" + (if (days.isEmpty()) "" else " on ${days.joinToString("")}") + (if (every == 0L) "" else " every $every") + if (say == null) "" else " [$say]"
        if (step != null) waitingNow += text to at
        return true
    }
    val waitingNow = ArrayList<Pair<String, LocalDateTime>>()
    override fun putOff(): List<Pair<String, LocalDateTime>> = waitingNow.toList()
    override fun forget(text: String, at: LocalDateTime) { log += "forget $text @ $at"; waitingNow.remove(text to at) }
    override fun addEvent(title: String, start: LocalDateTime, allDay: Boolean): Boolean { log += "event $title @ $start" + if (allDay) " allday" else ""; return true }
    override fun events(day: LocalDate): List<CalendarItem>? = events.filter { it.start.toLocalDate() == day }
    override fun latestMedia(kind: String): String? = media[kind]
    override fun location(): Pair<Double, Double>? = where
    override fun placeName(lat: Double, lon: Double): String? = "Connaught Place, New Delhi"
    override fun fetch(url: String): String? { log += "fetch $url"; return web.entries.firstOrNull { url.startsWith(it.key) }?.value }

    override fun progress(text: String) { progress += text }
    override fun confirm(title: String, detail: String?, seconds: Int): Boolean { confirms += title + (detail?.let { " | $it" } ?: ""); return confirmAnswer }
    override fun choose(title: String, options: List<String>): Int? { asked += title to options; return chooseAnswer }
    override fun cancelled(): Boolean = cancelledNow
    override fun sleep(ms: Long) { slept += ms; pass(t + ms, stopAtChange = false) }
}
