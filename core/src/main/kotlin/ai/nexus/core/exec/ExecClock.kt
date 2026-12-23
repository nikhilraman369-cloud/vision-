package ai.nexus.core.exec

import ai.nexus.core.text.Moment

import ai.nexus.core.command.Command
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.text.When
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// Alarms, timers, stopwatch, reminders and the calendar.

internal fun fmtTime(t: LocalDateTime): String = t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))

/** "today at 6:00 PM", "tomorrow at 9:00 AM", "in 20 minutes", "Fri 18 Dec at 3:00 PM". */
internal fun Executor.whenText(at: LocalDateTime, allDay: Boolean = false): String {
    val now = phone.now()
    val mins = Duration.between(now, at).toMinutes()
    if (!allDay && mins in 0..59 && at.toLocalDate() == now.toLocalDate()) return "in ${duration((mins.coerceAtLeast(1)) * 60)}"
    val day = when (at.toLocalDate()) {
        now.toLocalDate() -> "today"
        now.toLocalDate().plusDays(1) -> "tomorrow"
        else -> at.format(DateTimeFormatter.ofPattern(if (at.toLocalDate().isBefore(now.toLocalDate().plusDays(7))) "EEEE" else "EEE d MMM", Locale.ENGLISH))
    }
    return if (allDay) day else "$day at ${fmtTime(at)}"
}

private val clockPackages = listOf("com.google.android.deskclock", "com.android.deskclock", "com.android.BBKClock", "com.sec.android.app.clockpackage", "com.oneplus.deskclock", "com.coloros.alarmclock", "com.miui.clock")
private fun Executor.clockApp(): String? = world.defaultApp("clock")?.takeIf { phone.installed(it) } ?: installedFirst(clockPackages)
private fun isClock(pkg: String) = pkg in clockPackages || pkg.contains("clock", ignoreCase = true)

internal fun Executor.alarm(cmd: Command): Outcome {
    val now = phone.now()
    // "Set an alarm for 30 minutes" means half an hour from now.
    val m = cmd.value("when")?.moment ?: cmd.value("dur")?.seconds?.let { Moment(now.plusSeconds(it).withSecond(0).withNano(0), hasDate = false, hasTime = true) }
        ?: return started(IntentSpec(Intents.SET_ALARM), "New alarm", "Pick a time.")
    var at = m.at
    // "Wake me up at 6:30" means the morning, even said in the afternoon; so does "an alarm for 5 tomorrow".
    if (m.ambiguous && at.hour >= 12 && (cmd.flag("wake") || (m.hasDate && at.hour in 16..18))) {
        at = at.minusHours(12); if (at.isBefore(now)) at = at.plusDays(1)
    }
    val label = cmd.text("text")?.let { cap(it) }
    if (Duration.between(now, at).toHours() >= 24) {
        // Clock apps only take a time of day; days ahead become a reminder instead.
        return if (phone.remind(label ?: "Alarm", at)) Outcome.done("Reminder set for ${whenText(at)}", "Alarms only work within a day, so this is a reminder.")
        else Outcome.fail("Couldn't set it")
    }
    if (!phone.start(Intents.alarm(at.hour, at.minute, label))) return Outcome.fail("No clock app for alarms")
    // A clock that shows its editor anyway: save it, once nothing else is waiting.
    fun save(s: ScreenSnapshot) = if (isClock(s.packageName)) Find.byLabels(s, listOf("Save", "Done", "OK", "✓", "Tick")) { !it.editable } else null
    if (!phone.locked()) later += { waitFor(700) { save(it) != null }?.let { s -> press(s, save(s)!!); still(400); backToStart() } }
    val h = at.hour; val min = at.minute
    return Outcome.done("Alarm set for ${fmtTime(at)}", whenText(at).substringBefore(" at ").let { d -> if (d.startsWith("in ")) d else cap(d) } + (label?.let { " · $it" } ?: ""),
        undo = { phone.start(Intents.dismissAlarm("android.time", h, min)); Outcome.done("Alarm removed") })
}

internal fun Executor.timer(cmd: Command): Outcome {
    val secs = cmd.value("dur")?.seconds ?: cmd.num("dur")?.toLong() ?: return started(IntentSpec(Intents.SET_TIMER), "New timer", "Pick a length.")
    val label = cmd.text("text")?.let { cap(it) }
    if (!phone.start(Intents.timer(secs, label))) return Outcome.fail("No clock app for timers")
    return Outcome.done("Timer: ${duration(secs)}", label)
}

internal fun Executor.stopwatch(stop: Boolean): Outcome {
    val actions = if (stop) listOf("com.android.deskclock.action.STOP_STOPWATCH") else listOf("com.android.deskclock.action.START_STOPWATCH")
    if (actions.any { a -> IntentSpec(a).let { phone.canStart(it) && phone.start(it) } }) return Outcome.done(if (stop) "Stopwatch stopped" else "Stopwatch running")
    val clock = clockApp() ?: return Outcome.fail("No clock app")
    phone.openApp(clock)
    needScreen()?.let { return it }
    // The timer's page has a Start button too, so let the stopwatch's page come first.
    if (pressLabel(listOf("Stopwatch", "STOPWATCH"), 2500)) still(600, quiet = 150)
    val ok = pressLabel(if (stop) listOf("Pause", "Stop", "Pause stopwatch") else listOf("Start", "Play", "Start stopwatch", "Resume"), 2500)
    return if (ok) Outcome.done(if (stop) "Stopwatch stopped" else "Stopwatch running") else Outcome.done("Stopwatch open", "Tap start.")
}

internal fun Executor.stopRingingAlarm(): Outcome {
    val s = phone.screen()
    val n = s?.let { Find.byLabels(it, listOf("Stop", "Dismiss", "Turn off", "Close", "Off", "Slide to stop", "Swipe to stop", "Slide to turn off")) }
    if (s != null && n != null) {
        val t = Find.names(n).firstOrNull().orEmpty().lowercase()
        if (t.contains("slide") || t.contains("swipe")) phone.swipe(n.bounds.left + 10, n.bounds.centerY, s.screenWidth - 10, n.bounds.centerY, 300) else press(s, n)
        return Outcome.done("Alarm stopped")
    }
    return if (phone.start(Intents.dismissAlarm())) Outcome.done("Alarm stopped") else Outcome.fail("Couldn't stop the alarm")
}

internal fun Executor.dismissAlarm(cmd: Command): Outcome {
    if (phone.alarmRinging()) return stopRingingAlarm()
    val t = cmd.value("time")?.clock
    val spec = when {
        cmd.flag("all") -> Intents.dismissAlarm("android.all")
        t != null -> Intents.dismissAlarm("android.time", When.nextAlarmHour(t, phone.now().toLocalTime()), t.minute)
        else -> Intents.dismissAlarm("android.next")
    }
    if (!phone.start(spec)) return started(IntentSpec(Intents.SHOW_ALARMS), "Your alarms", "Switch it off there.")
    return Outcome.done(when { cmd.flag("all") -> "All alarms off"; t != null -> "Alarm for $t off"; else -> "Next alarm off" })
}

internal fun Executor.snooze(cmd: Command): Outcome {
    val mins = cmd.value("dur")?.seconds?.let { (it / 60).toInt().coerceAtLeast(1) }
    if (phone.alarmRinging() && mins == null && pressLabel(listOf("Snooze", "SNOOZE"), 800)) return Outcome.done("Snoozed")
    val extras = mins?.let { mapOf<String, Any>(Intents.EXTRA_SNOOZE_DURATION to it) } ?: emptyMap()
    if (phone.start(IntentSpec(Intents.SNOOZE_ALARM, extras = extras))) return Outcome.done("Snoozed" + (mins?.let { " for ${duration(it * 60L)}" } ?: ""))
    return if (pressLabel(listOf("Snooze"), 800)) Outcome.done("Snoozed") else Outcome.fail("No alarm ringing")
}

internal fun Executor.cancelTimer(): Outcome {
    val ringing = phone.timerRinging()
    phone.start(IntentSpec(Intents.DISMISS_TIMER))
    if (ringing) return Outcome.done("Timer stopped")
    if (!phone.start(IntentSpec(Intents.SHOW_TIMERS))) return Outcome.fail("No timer running")
    needScreen()?.let { return it }
    return if (pressLabel(listOf("Delete", "Reset", "Stop", "Cancel", "Remove", "Delete timer"), 2500)) Outcome.done("Timer cancelled") else Outcome.done("Your timers", "Stop it there.")
}

internal fun Executor.reminder(cmd: Command): Outcome {
    val text = cmd.text("text")?.let { cap(dictation(it)) } ?: "Reminder"
    val now = phone.now()
    val m = cmd.value("when")?.moment
    var at = m?.at ?: if (now.hour < 17) now.withHour(18).withMinute(0) else now.plusHours(1)
    at = at.withSecond(0).withNano(0)
    if (at.isBefore(now)) at = at.plusDays(1)
    if (!phone.remind(text, at)) return Outcome.fail("Couldn't set the reminder", "Allow Jarvis to post notifications and set alarms in Setup.")
    return Outcome.done("Reminder ${whenText(at)}", text)
}

internal fun Executor.event(cmd: Command): Outcome {
    val base = cmd.text("text")?.let { cap(it) } ?: cmd.text("kind") ?: "Event"
    val title = cmd.text("prefix")?.let { "$it $base" } ?: base
    val m = cmd.value("when")?.moment ?: return started(IntentSpec(Intents.INSERT, data = "content://com.android.calendar/events", extras = mapOf("title" to title)), "New event", "Pick a time.")
    val allDay = !m.hasTime
    if (phone.addEvent(title, m.at, allDay)) return Outcome.done("Added: $title", cap(whenText(m.at, allDay)))
    if (!phone.start(Intents.insertEvent(title, m.at, allDay))) return Outcome.fail("No calendar app")
    return if (needScreen() == null && pressLabel(listOf("Save", "Done", "SAVE", "OK"), 4500) { !it.editable }) Outcome.done("Added: $title", cap(whenText(m.at, allDay))) else Outcome.done("Event ready", "Tap save.")
}

internal fun Executor.calendar(cmd: Command): Outcome {
    val tomorrow = cmd.text("day") == "1"
    val day = phone.now().toLocalDate().plusDays(if (tomorrow) 1 else 0)
    val word = if (tomorrow) "tomorrow" else "today"
    val items = phone.events(day)
    if (items != null) {
        if (items.isEmpty()) return Outcome.answer("Nothing on your calendar $word")
        val lines = items.sortedBy { it.start }.take(6).joinToString("\n") { (if (it.allDay) "All day" else fmtTime(it.start)) + " · " + it.title }
        return Outcome.answer("${items.size} event" + (if (items.size > 1) "s " else " ") + word, lines)
    }
    return started(Intents.calendarAt(day.atTime(9, 0)), "Calendar")
}
