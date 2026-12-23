package ai.nexus.core.exec

import ai.nexus.core.command.Command
import ai.nexus.core.command.Describe
import ai.nexus.core.command.Describe.listed
import ai.nexus.core.command.Describe.repeated
import ai.nexus.core.command.Packed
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
    if (!allDay && mins in 0..59 && at.toLocalDate() == now.toLocalDate()) return "in ${duration(if (mins > 0) mins * 60 else Duration.between(now, at).seconds.coerceAtLeast(1))}"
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

/** The days a step repeats on, 1 for Monday to 7 for Sunday. */
private fun often(cmd: Command): List<Int> = cmd.text("days")?.map { it.digitToInt() }.orEmpty()

internal fun Executor.alarm(cmd: Command): Outcome {
    val now = phone.now()
    val days = often(cmd)
    // "Set an alarm for 30 minutes" means half an hour from now.
    val times = cmd.all("when").mapNotNull { v -> v.moment?.let { if (cmd.flag("wake")) When.settle(it, now, morning = true) else it }?.at }.ifEmpty { cmd.all("dur").mapNotNull { it.seconds }.map { now.plusSeconds(it).withSecond(0).withNano(0) } }
    if (times.isEmpty()) return started(IntentSpec(Intents.SET_ALARM), "New alarm", "Pick a time.")
    val label = cmd.text("text")?.let { cap(it) }
    // Clock apps only take a time of day; days ahead become a reminder instead.
    val (far, near) = times.partition { days.isEmpty() && Duration.between(now, it).toHours() >= 24 }
    if (far.any { !phone.remind(label ?: "Alarm", it) }) return Outcome.fail("Couldn't set it")
    val forget = { far.forEach { phone.forget(label ?: "Alarm", it) } }
    if (near.isEmpty()) return Outcome.done("Reminder set for ${listed(far.map { whenText(it) })}", "Alarms only work within a day, so this is a reminder.", undo = { forget(); Outcome.done("Reminder removed") })
    // A clock that shows its editor anyway: save it.
    fun save(s: ScreenSnapshot) = if (isClock(s.packageName)) Find.byLabels(s, listOf("Save", "Done", "OK", "✓", "Tick")) { !it.editable } else null
    fun saved(ms: Long): Boolean = waitFor(ms) { save(it) != null }?.let { s -> press(s, save(s)!!); still(400); true } ?: false
    near.forEachIndexed { k, at ->
        // The clock takes them one at a time.
        if (k > 0 && (phone.locked() || !saved(350))) phone.sleep(if (phone.locked()) 350 else 50)
        if (!phone.start(Intents.alarm(at.hour, at.minute, label, days))) return Outcome.fail("No clock app for alarms")
    }
    if (!phone.locked()) later += { if (saved(700)) backToStart() }
    val day = if (days.isNotEmpty()) cap(repeated(days)) else near.map { at -> whenText(at).substringBefore(" at ").let { d -> if (d.startsWith("in ")) d else cap(d) } }.distinct().joinToString(", ")
    val more = if (far.isEmpty()) "" else " · reminder ${listed(far.map { whenText(it) })}"
    return Outcome.done("Alarm${if (near.size > 1) "s" else ""} set for ${listed(near.map { fmtTime(it) })}", day + more + (label?.let { " · $it" } ?: ""), undo = {
        val gone = near.mapIndexed { k, at -> if (k > 0) phone.sleep(350); phone.start(Intents.dismissAlarm("android.time", at.hour, at.minute)) }.all { it }
        forget()
        if (gone) Outcome.done(if (near.size > 1) "Alarms removed" else "Alarm removed") else Outcome.fail("Couldn't remove it", "Switch it off in the clock.")
    })
}

internal fun Executor.timer(cmd: Command): Outcome {
    val all = cmd.all("dur").mapNotNull { it.seconds }.ifEmpty { listOfNotNull(cmd.num("dur")?.toLong()) }.ifEmpty { return started(IntentSpec(Intents.SET_TIMER), "New timer", "Pick a length.") }
    val label = cmd.text("text")?.let { cap(it) }
    all.forEachIndexed { k, secs ->
        if (k > 0) phone.sleep(350)
        if (!phone.start(Intents.timer(secs, label))) return Outcome.fail("No clock app for timers")
    }
    return Outcome.done("Timer${if (all.size > 1) "s" else ""}: ${listed(all.map { duration(it) })}", label)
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
    val days = often(cmd)
    val every = cmd.text("every")?.toLongOrNull() ?: 0
    val said = cmd.all("when").mapNotNull { it.moment?.at }.ifEmpty { listOf(if (days.isNotEmpty()) now.withHour(9).withMinute(0) else if (now.hour < 17) now.withHour(18).withMinute(0) else now.plusHours(1)) }
    val times = said.map { t ->
        var at = t.withSecond(0).withNano(0)
        while (!at.isAfter(now) || days.isNotEmpty() && at.dayOfWeek.value !in days) at = at.plusDays(1)
        at
    }
    if (times.any { !phone.remind(text, it, days, every, say = cmd.text("say")) }) return Outcome.fail("Couldn't set the reminder", "Allow Jarvis to post notifications and set alarms in Setup.")
    val at = when {
        every > 0 -> "${Describe.every(every)}, first at ${fmtTime(times.first())}"
        days.isNotEmpty() -> "${repeated(days)} at ${listed(times.map { fmtTime(it) })}"
        else -> listed(times.map { whenText(it) })
    }
    return Outcome.done("Reminder $at", text, undo = { times.forEach { phone.forget(text, it) }; Outcome.done("Reminder removed") })
}

/** "Stop the music in 30 minutes", "turn on do not disturb at 11": kept until then, and done by itself. */
internal fun Executor.later(cmd: Command): Outcome {
    val step = cmd.text("do")?.let(Packed::read) ?: return Outcome.fail("Couldn't set that up")
    val now = phone.now()
    val days = often(cmd)
    var at = if (cmd.text("after") == "song") songEnd() ?: return Outcome.fail("Can't tell when this song ends", "Say \"in 10 minutes\" instead.")
        else cmd.value("when")?.moment?.at ?: return Outcome.fail("Say when, like \"in 10 minutes\"")
    while (!at.isAfter(now) || days.isNotEmpty() && at.dayOfWeek.value !in days) at = at.plusDays(1)
    val what = Describe.later(step)
    if (!phone.remind(what, at, days, step = Packed.write(step))) return Outcome.fail("Couldn't set that up", "Allow Jarvis to post notifications and set alarms in Setup.")
    return Outcome.done("$what ${if (days.isEmpty()) whenText(at) else "${repeated(days)} at ${fmtTime(at)}"}", undo = { phone.forget(what, at); Outcome.done("Called off") })
}

private fun Executor.songEnd(): LocalDateTime? = phone.media()?.takeIf { it.playing && it.positionMs >= 0 && it.durationMs > it.positionMs }?.let { phone.now().plusSeconds((it.durationMs - it.positionMs) / 1000) }

internal fun Executor.endSleepTimer(): Outcome {
    val set = phone.putOff().filter { it.first == Describe.SLEEP }.ifEmpty { return Outcome.fail("No sleep timer running") }
    set.forEach { (text, at) -> phone.forget(text, at) }
    return Outcome.done("Sleep timer off")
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
