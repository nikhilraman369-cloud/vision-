package ai.nexus.core.exec

import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import java.time.LocalDate
import java.time.LocalDateTime

/** An Android Intent described as plain data, so every flow can be tested without a phone. */
data class IntentSpec(
    val action: String? = null,
    val data: String? = null,
    val type: String? = null,
    val pkg: String? = null,
    /** "package/class" when one exact screen must open. */
    val component: String? = null,
    /** String, Int, Long, Boolean, IntArray or List<String> values. */
    val extras: Map<String, Any> = emptyMap(),
    val categories: List<String> = emptyList(),
) {
    /** The app this opens, when it says so itself. */
    val target: String? get() = pkg ?: component?.substringBefore('/')

    /** Done by a clock app without showing anything. */
    val unseen: Boolean get() = extras[Intents.EXTRA_SKIP_UI] == true

    override fun toString(): String = buildString {
        append(action?.substringAfterLast('.') ?: "VIEW?")
        data?.let { append(' ').append(it) }
        pkg?.let { append(" @").append(it) }
        component?.let { append(" #").append(it) }
        if (extras.isNotEmpty()) append(' ').append(extras.entries.joinToString(",", "{", "}") { "${it.key.substringAfterLast('.')}=${it.value}" })
    }
}

/** System-wide buttons an accessibility service can press. */
enum class Global { HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, DISMISS_SHADE, LOCK, SCREENSHOT, POWER_DIALOG, SPLIT_SCREEN }

enum class CallState { IDLE, RINGING, IN_CALL }

/** The media session that would answer play/pause right now. */
data class MediaInfo(
    val pkg: String,
    val playing: Boolean,
    val title: String? = null,
    val artist: String? = null,
    val positionMs: Long = -1,
    val durationMs: Long = -1,
)

enum class MediaCmd { PLAY, PAUSE, TOGGLE, NEXT, PREVIOUS, STOP }

data class Battery(val percent: Int, val charging: Boolean, val minutesToFull: Int? = null)

/** A notification. [isMessage] for chats and SMS; [canReply] when it carries a reply box. */
data class Notice(
    val key: String,
    val pkg: String,
    val title: String,
    val text: String,
    val time: Long,
    val isMessage: Boolean,
    val canReply: Boolean,
)

data class CalendarItem(val title: String, val start: LocalDateTime, val allDay: Boolean)

enum class TextOp { COPY, PASTE, CUT, SELECT_ALL, ENTER }

/** Things only the user can allow; flows ask before relying on them. */
enum class Perm { CALL, SMS, CALENDAR, LOCATION, CONTACTS, MEDIA_FILES, WRITE_SETTINGS, DND, NOTIFICATIONS, CALL_LOG }

/**
 * Everything the executor may ask of the phone. The Android app implements it on top of an accessibility service,
 * system services and intents; tests implement it with a scripted fake. Calls block and run off the main thread.
 */
interface Phone {
    // ---------------------------------------------------------------- what is going on
    fun now(): LocalDateTime
    /** Milliseconds on a clock that only moves forward. */
    fun clock(): Long
    /** Waits until anything on screen changes, at most [ms]; true when it did. A change since the last call counts at once. */
    fun awaitChange(ms: Long): Boolean
    /** The screen as accessibility sees it, without Jarvis's own overlay. Null when that is off or unavailable. */
    fun screen(): ScreenSnapshot?
    fun foreground(): String?
    /** The app used before the one in front (not the launcher, not Jarvis). */
    fun previousApp(): String?
    fun isLauncher(pkg: String?): Boolean
    /** When the owner last touched something other than Jarvis, on [clock] (0: not lately); null when Jarvis can't tell. */
    fun touchedAt(): Long? = 0
    fun locked(): Boolean
    /** Asks the system to dismiss the lock screen; true once it is gone (instantly when Smart Lock trusts the earbuds). */
    fun unlock(): Boolean
    fun callState(): CallState
    fun media(): MediaInfo?
    fun battery(): Battery
    /** Free and total bytes of the phone's own storage. */
    fun storage(): Pair<Long, Long>?
    /** Free and total bytes of memory (RAM). */
    fun ram(): Pair<Long, Long>?
    /** Current notifications, newest first. */
    fun notices(): List<Notice>
    fun installed(pkg: String): Boolean
    fun canStart(spec: IntentSpec): Boolean
    fun has(perm: Perm): Boolean
    fun alarmRinging(): Boolean
    fun timerRinging(): Boolean

    // ---------------------------------------------------------------- buttons and apps
    fun global(action: Global): Boolean
    fun start(spec: IntentSpec): Boolean
    fun openApp(pkg: String): Boolean

    // ---------------------------------------------------------------- the touch screen
    fun click(node: UiNode): Boolean
    fun longClick(node: UiNode): Boolean
    fun tap(x: Int, y: Int): Boolean
    fun doubleTap(x: Int, y: Int): Boolean
    fun longTap(x: Int, y: Int): Boolean
    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long = 300): Boolean
    fun pinch(zoomIn: Boolean): Boolean
    fun scroll(node: UiNode, forward: Boolean): Boolean
    fun setText(node: UiNode, text: String): Boolean
    /** The same box as it is this very moment. A screen lags a little behind what was just written on it. */
    fun fresh(node: UiNode): UiNode = node
    fun textOp(node: UiNode, op: TextOp): Boolean
    /** Runs an accessibility action the app names itself ("Dismiss", "Remove", "Close"). */
    fun customAction(node: UiNode, label: String): Boolean
    /** Moves a slider to [fraction] of its range (0..1). */
    fun setProgress(node: UiNode, fraction: Float): Boolean
    fun showNumbers(nodes: List<UiNode>)
    fun hideNumbers()

    // ---------------------------------------------------------------- calls
    fun call(number: String, speaker: Boolean = false): Boolean
    fun answer(): Boolean
    fun endCall(): Boolean
    fun speakerphone(on: Boolean): Boolean
    fun micMute(mute: Boolean): Boolean
    /** The last number that called you (or that you called), only if that was at most [within] milliseconds ago. */
    fun lastCallNumber(incoming: Boolean, within: Long = Long.MAX_VALUE): String?
    /** When the newest call you got came in, going by the call history. It tells whether the one just declined is in there yet. */
    fun lastCallAt(): Long?
    /** Starts a WhatsApp voice or video call through the contact's WhatsApp entry in Contacts. */
    fun whatsappCall(name: String, numbers: List<String>, video: Boolean): Boolean
    /** How much you talk to these numbers (calls in the log): used to choose between two people with the same name. */
    fun affinity(numbers: List<String>): Int

    // ---------------------------------------------------------------- messages
    fun sendSms(number: String, text: String): Boolean
    fun reply(notice: Notice, text: String): Boolean
    fun clearNotifications(): Boolean
    /** Opens what a notification points at (the chat, the email, the order), like tapping it. */
    fun openNotice(notice: Notice): Boolean
    /** Presses a notification's own button ("Mark as read", "Archive"); the first of [labels] it has. */
    fun noticeAction(notice: Notice, labels: List<String>): Boolean

    // ---------------------------------------------------------------- media and sound
    fun media(cmd: MediaCmd): Boolean
    fun seekTo(ms: Long): Boolean
    fun playFromSearch(pkg: String, query: String): Boolean
    fun shuffle(on: Boolean): Boolean
    fun repeat(mode: String): Boolean
    /** Volume of "music", "ring", "alarm", "call", "notification" or "system", 0..100. */
    fun volume(stream: String): Int
    fun setVolume(stream: String, pct: Int): Boolean
    fun mute(stream: String, mute: Boolean): Boolean
    fun ringer(): String
    fun setRinger(mode: String): Boolean
    /** The best video for [query]; at once when [findVideo] already looked it up. */
    fun youtubeVideoId(query: String): String?
    /** Starts looking [query] up in the background, while it is still being said. */
    fun findVideo(query: String)

    // ---------------------------------------------------------------- settings
    /** True/false when the phone can tell, null when it can't (hotspot, data on some phones). */
    fun settingState(key: String): Boolean?
    /** Changes a setting directly where Android lets apps do it (torch, dnd, rotate, autobright, sync). */
    fun setSetting(key: String, on: Boolean): Boolean
    fun brightness(): Int?
    fun setBrightness(pct: Int): Boolean
    fun setScreenTimeout(seconds: Long): Boolean
    fun pairedDevices(): List<String>
    /** "landscape", "portrait", "flip" (the other way round) or "auto" (follow the phone again). Needs Modify system settings. */
    fun orientation(mode: String): Boolean

    // ---------------------------------------------------------------- time, places, files, web
    /**
     * Shows [text] at [at], and again on every one of [days] (1 for Monday to 7 for Sunday) or [every] so many seconds, if
     * given. With [step] (see [ai.nexus.core.command.Packed]) that is done by itself instead; with [say] there is a button
     * that does what these words say.
     */
    fun remind(text: String, at: LocalDateTime, days: List<Int> = emptyList(), every: Long = 0, step: String? = null, say: String? = null): Boolean
    /** The steps that are waiting to be done by themselves: their text and when. */
    fun putOff(): List<Pair<String, LocalDateTime>> = emptyList()
    /** Takes a reminder back. */
    fun forget(text: String, at: LocalDateTime)
    fun addEvent(title: String, start: LocalDateTime, allDay: Boolean): Boolean
    /** Events on [day], or null without calendar access. */
    fun events(day: LocalDate): List<CalendarItem>?
    /** content:// address of the newest "photo", "screenshot" or "video". */
    fun latestMedia(kind: String): String?
    fun location(): Pair<Double, Double>?
    fun placeName(lat: Double, lon: Double): String?
    /** HTTP GET, or null when offline or slow. */
    fun fetch(url: String): String?

    // ---------------------------------------------------------------- the user (on screen only, never aloud)
    fun progress(text: String)
    /** Shows [title]/[detail] with a cancel button for [seconds]; false when the user cancelled. */
    fun confirm(title: String, detail: String?, seconds: Int): Boolean
    /** Lets the user tap one of [options]; null when they don't choose in time. */
    fun choose(title: String, options: List<String>): Int?
    fun cancelled(): Boolean
    fun sleep(ms: Long)
}
