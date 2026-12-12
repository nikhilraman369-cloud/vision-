package ai.nexus.core.exec

import ai.nexus.core.command.Command
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode

// Apps & navigation: open, close, home, back, recents, panels, lock, screenshot, power, app info.

internal fun Executor.openApp(cmd: Command): Outcome {
    val app = cmd.value("app")?.app
    val pkg = app?.pkg ?: cmd.key("app") ?: return Outcome.fail("Which app?")
    val name = app?.label ?: appLabel(pkg)
    if (!phone.openApp(pkg)) return Outcome.fail("Couldn't open $name", "It may be disabled or not installed.")
    // Wait until it's in front, so "open X and search for Y" searches inside X.
    if (!phone.locked()) waitApp(pkg, 3000)
    return Outcome.done("Opened $name")
}

internal fun Executor.openRole(role: String, label: String, fallbacks: List<String>): Outcome {
    val pkg = brain.world.defaultApp(role)?.takeIf { phone.installed(it) } ?: installedFirst(fallbacks)
        ?: brain.directory.findApp(listOf(role))?.first?.pkg
        ?: return Outcome.fail("No $label app found")
    return if (phone.openApp(pkg)) Outcome.done(label) else Outcome.fail("Couldn't open $label")
}

private val clearAllLabels = listOf("Clear all", "Close all", "Remove all", "Clear", "Close all apps", "Clear recents", "Clean up", "Clean", "Dismiss all", "Kill all")

internal fun Executor.closeApp(pkg: String?, label: String?): Outcome {
    if (pkg == null) return Outcome.fail("Which app?")
    val name = label ?: appLabel(pkg)
    needScreen()?.let { return it }
    val wasFront = phone.foreground() == pkg
    if (wasFront) { phone.global(Global.HOME); settle(450) }
    if (!phone.global(Global.RECENTS)) return Outcome.fail("Couldn't open recent apps")
    var hit: UiNode? = null
    val s = waitFor(2500) { sc -> sc.packageName != pkg && Find.best(sc, name, 0.85).also { hit = it } != null }
    if (s == null || hit == null) {
        phone.global(Global.HOME)
        return if (wasFront) Outcome.done("Closed $name") else Outcome.done("$name wasn't open")
    }
    val removed = dismissCard(s, hit!!, name)
    phone.global(Global.HOME)
    return if (removed || wasFront) Outcome.done("Closed $name") else Outcome.fail("Couldn't close $name", "Swipe it away in recent apps.")
}

/** Swipes a recent-apps card away (or uses the launcher's own Remove action) and checks it's gone. */
private fun Executor.dismissCard(s: ScreenSnapshot, label: UiNode, name: String): Boolean {
    val card = s.ancestors(label).filter { it.bounds.height >= s.screenHeight / 4 && it.bounds.width < s.screenWidth * 0.98 }.minByOrNull { it.bounds.area }
        ?: s.ancestors(label).firstOrNull { it.bounds.height >= s.screenHeight / 4 }
    for (a in listOf("Dismiss", "Remove", "Close", "Remove from recents", "Clear")) {
        if (phone.customAction(card ?: label, a)) { settle(400); if (gone(name)) return true }
    }
    val x = card?.bounds?.centerX ?: label.bounds.centerX
    val y = card?.bounds?.centerY ?: (label.bounds.bottom + s.screenHeight / 5).coerceAtMost(s.screenHeight * 4 / 5)
    phone.swipe(x, y, x, s.screenHeight / 30, 220)
    settle(450)
    if (gone(name)) return true
    // Vertical card lists dismiss sideways.
    phone.swipe(x, y, s.screenWidth - 10, y, 220)
    settle(450)
    return gone(name)
}

private fun Executor.gone(name: String): Boolean = phone.screen()?.let { Find.best(it, name, 0.85) == null } ?: true

internal fun Executor.closeCurrent(): Outcome {
    val pkg = startApp ?: phone.foreground()
    if (pkg == null || phone.isLauncher(pkg) || pkg == Intents.JARVIS) return Outcome.done("Nothing open")
    return closeApp(pkg, null)
}

internal fun Executor.closeAll(): Outcome {
    needScreen()?.let { return it }
    if (!phone.global(Global.RECENTS)) return Outcome.fail("Couldn't open recent apps")
    var hit: UiNode? = null
    val s = waitFor(2500) { sc ->
        (Find.byLabels(sc, clearAllLabels) ?: Find.byIdPart(sc, "clear_all", "clearall", "dismiss_all", "clean", "kill_all", "remove_all", "clear")).also { hit = it } != null ||
            sc.containsText("No recent") || sc.containsText("No apps")
    }
    if (s != null && hit != null) {
        press(s, hit!!)
        settle(600)
        if (phone.screen()?.let { Find.byLabels(it, clearAllLabels) != null } == true) phone.global(Global.HOME)
        return Outcome.done("Closed all apps")
    }
    phone.global(Global.HOME)
    return if (s != null) Outcome.done("No apps open") else Outcome.fail("Couldn't find Clear all", "Your recent apps screen may hide it.")
}

internal fun Executor.back(n: Int): Outcome {
    val times = n.coerceIn(1, 10)
    repeat(times) { i -> if (i > 0) settle(320); if (!phone.global(Global.BACK)) return Outcome.fail("Couldn't go back", "Turn on Jarvis in Settings → Accessibility.") }
    return Outcome.done(if (times == 1) "Back" else "Back ×$times")
}

internal fun Executor.lastApp(): Outcome {
    val prev = phone.previousApp()
    if (prev != null && prev != startApp && phone.openApp(prev)) return Outcome.done("Back to ${appLabel(prev)}")
    if (!phone.global(Global.RECENTS)) return Outcome.fail("Couldn't switch apps")
    settle(280)
    phone.global(Global.RECENTS)
    return Outcome.done("Switched apps")
}

internal fun Executor.closePanel(): Outcome {
    if (phone.global(Global.DISMISS_SHADE)) return Outcome.done("Closed")
    return globalDone(Global.BACK, "Closed")
}

internal fun Executor.clearNotifications(): Outcome {
    if (phone.clearNotifications()) return Outcome.done("Notifications cleared")
    if (!phone.global(Global.NOTIFICATIONS)) return Outcome.fail("Couldn't open notifications")
    if (pressLabel(listOf("Clear all", "Clear", "Dismiss all", "Clear all notifications", "Manage"), 2500) { !it.editable }) {
        settle(300); phone.global(Global.DISMISS_SHADE)
        return Outcome.done("Notifications cleared")
    }
    return Outcome.fail("No notifications to clear")
}

internal fun Executor.screenshot(): Outcome {
    settle(350) // let Jarvis's own card fade out first
    return if (phone.global(Global.SCREENSHOT)) Outcome.done("Screenshot taken") else Outcome.fail("Couldn't take a screenshot")
}

internal fun Executor.powerMenu(power: String?): Outcome {
    if (!phone.global(Global.POWER_DIALOG)) return Outcome.fail("Couldn't open the power menu")
    if (power == null) return Outcome.done("Power menu")
    val labels = if (power == "restart") listOf("Restart", "Reboot", "Restart phone", "Restart device") else listOf("Power off", "Shut down", "Switch off", "Turn off", "Power Off")
    val what = if (power == "restart") "Restarting" else "Switching off"
    if (!confirm("$what your phone", null)) { phone.global(Global.BACK); return Outcome.done("Cancelled") }
    if (!pressLabel(labels, 2500)) return Outcome.done("Power menu", "Tap ${labels[0]}.")
    // Some phones ask again ("Tap again to restart").
    settle(900)
    phone.screen()?.let { s -> Find.byLabels(s, labels + listOf("Tap again to restart", "Tap again to power off", "OK", "Confirm"))?.let { press(s, it) } }
    return Outcome.done(what)
}

internal fun Executor.appInfo(cmd: Command): Outcome {
    val pkg = cmd.value("app")?.app?.pkg ?: cmd.key("app") ?: startApp ?: return Outcome.fail("Which app?")
    return started(Intents.appDetails(pkg), "App info: ${appLabel(pkg)}")
}

internal fun Executor.uninstall(cmd: Command): Outcome {
    val v = cmd.value("app")
    val pkg = v?.app?.pkg ?: return Outcome.fail("Which app?")
    val name = v.app.label
    if (!phone.installed(pkg)) return Outcome.fail("$name isn't installed")
    val exact = (brain.directory.findApp(v.words)?.second ?: 0.0) >= 0.99
    if (!phone.start(Intents.uninstall(pkg))) return started(Intents.appDetails(pkg), "App info: $name", "Tap Uninstall.")
    if (!exact) return Outcome.done("Confirm to uninstall $name")
    if (!confirm("Uninstalling $name", null)) { phone.global(Global.BACK); return Outcome.done("Cancelled") }
    return if (pressLabel(listOf("OK", "Uninstall", "Yes", "Delete"), 4000)) Outcome.done("Uninstalled $name") else Outcome.done("Confirm to uninstall $name")
}
