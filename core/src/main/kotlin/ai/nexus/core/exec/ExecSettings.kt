package ai.nexus.core.exec

import ai.nexus.core.command.Command
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode

// Settings & toggles: direct where Android allows, quick-settings tiles where it doesn't, the settings page as a last resort.

internal class SettingSpec(
    val name: String,
    /** Quick-settings tile names, most likely first. */
    val tiles: List<String>,
    /** Words that mean a different tile ("Data saver" isn't "Data"). */
    val avoid: List<String> = emptyList(),
    /** Tiles whose ON means the setting is OFF ("Portrait" lock vs auto-rotate). */
    val inverted: List<String> = emptyList(),
    val page: String? = null,
    val switchLabels: List<String> = emptyList(),
    /** Android lets apps change this one directly. */
    val direct: Boolean = false,
)

internal val settingSpecs: Map<String, SettingSpec> = mapOf(
    "wifi" to SettingSpec("Wi-Fi", listOf("Wi-Fi", "WLAN", "Wi Fi", "Wifi", "Internet"), avoid = listOf("hotspot", "calling", "direct"), page = "wifi", switchLabels = listOf("Wi-Fi", "WLAN", "Use Wi-Fi")),
    "bluetooth" to SettingSpec("Bluetooth", listOf("Bluetooth"), page = "bluetooth", switchLabels = listOf("Bluetooth", "Use Bluetooth")),
    "data" to SettingSpec("Mobile data", listOf("Mobile data", "Data", "Cellular data", "Mobile network", "Cellular"), avoid = listOf("saver", "usage", "roaming", "limit"), page = "data", switchLabels = listOf("Mobile data", "Data", "Cellular data")),
    "airplane" to SettingSpec("Airplane mode", listOf("Airplane mode", "Aeroplane mode", "Flight mode", "Airplane"), page = "airplane", switchLabels = listOf("Airplane mode", "Aeroplane mode", "Flight mode")),
    "hotspot" to SettingSpec("Hotspot", listOf("Hotspot", "Personal hotspot", "Mobile hotspot", "Portable hotspot", "Wi-Fi hotspot"), page = "hotspot", switchLabels = listOf("Personal hotspot", "Wi-Fi hotspot", "Portable hotspot", "Mobile hotspot", "Hotspot")),
    "location" to SettingSpec("Location", listOf("Location", "GPS", "Location services"), avoid = listOf("share"), page = "location", switchLabels = listOf("Use location", "Location", "Location services", "Access to my location")),
    "nfc" to SettingSpec("NFC", listOf("NFC"), page = "nfc", switchLabels = listOf("NFC", "Use NFC")),
    "torch" to SettingSpec("Torch", listOf("Flashlight", "Torch", "Flash light"), direct = true),
    "dnd" to SettingSpec("Do not disturb", listOf("Do not disturb", "DND", "Do Not Disturb"), page = "dnd", switchLabels = listOf("Do not disturb", "Turn on now", "Do Not Disturb"), direct = true),
    "rotate" to SettingSpec("Auto-rotate", listOf("Auto-rotate", "Auto rotate", "Autorotate", "Auto rotation", "Screen rotation", "Rotate", "Rotation"), avoid = listOf("lock"),
        inverted = listOf("Portrait", "Rotation lock", "Lock rotation", "Portrait lock"), page = "display", switchLabels = listOf("Auto-rotate screen", "Auto-rotate", "Auto rotate"), direct = true),
    "dark" to SettingSpec("Dark mode", listOf("Dark mode", "Dark theme", "Night mode", "Dark"), page = "display", switchLabels = listOf("Dark mode", "Dark theme", "Night mode")),
    "saver" to SettingSpec("Battery saver", listOf("Battery saver", "Power saving mode", "Power saving", "Power saver", "Low power mode", "Battery Saver", "Saver"), avoid = listOf("data", "ultra"), page = "battery", switchLabels = listOf("Battery saver", "Use Battery Saver", "Power saving mode", "Power saving")),
    "eye" to SettingSpec("Eye comfort", listOf("Eye protection", "Eye comfort", "Night Light", "Eye care", "Reading mode", "Blue light filter", "Comfort view", "Night light"), page = "display", switchLabels = listOf("Eye protection", "Eye comfort", "Night Light", "Eye care", "Reading mode")),
    "autobright" to SettingSpec("Auto brightness", listOf("Auto brightness", "Adaptive brightness", "Auto-brightness"), page = "display", switchLabels = listOf("Adaptive brightness", "Auto brightness", "Automatic brightness"), direct = true),
    "aod" to SettingSpec("Always-on display", listOf("Always-on display", "Always on display", "AOD", "Always-on"), page = "display", switchLabels = listOf("Always-on display", "Always on display", "Always show time and info")),
    "sync" to SettingSpec("Auto sync", listOf("Sync", "Auto sync", "Auto-sync"), page = "accounts", switchLabels = listOf("Automatically sync app data", "Auto sync", "Auto-sync data"), direct = true),
    "datasaver" to SettingSpec("Data saver", listOf("Data saver", "Data Saver"), page = "datausage", switchLabels = listOf("Data saver", "Use Data Saver")),
    "haptics" to SettingSpec("Touch vibration", emptyList(), page = "sound", switchLabels = listOf("Touch vibration", "Haptic feedback", "Vibrate on touch", "Touch feedback", "Vibration & haptics")),
)

/** The settings page a switch lives on ("battery saver" → battery). */
internal fun settingPage(key: String): String? = settingSpecs[key]?.page

internal fun Executor.toggle(cmd: Command): Outcome {
    val keys = cmd.keys("setting").ifEmpty { return Outcome.fail("Turn what on?") }
    val onoff = cmd.key("onoff") ?: "toggle"
    val results = keys.map { setting(it, onoff) }
    if (results.size == 1) return results[0]
    val okAll = results.all { it.ok }
    return Outcome(okAll, results.joinToString(" · ") { it.text }, results.mapNotNull { it.detail }.firstOrNull(), undo = results.mapNotNull { it.undo }.takeIf { it.isNotEmpty() }?.let { us -> { us.map { it() }.last() } })
}

internal fun Executor.setting(key: String, onoff: String): Outcome {
    val spec = settingSpecs[key] ?: return Outcome.fail("Can't change $key")
    val cur = phone.settingState(key)
    val want = when (onoff) { "on" -> true; "off" -> false; else -> cur?.not() ?: true }
    val word = if (want) "on" else "off"
    if (cur == want) return Outcome.done("${spec.name} is already $word")
    val undo = { setting(key, if (want) "off" else "on") }
    if (spec.direct && phone.setSetting(key, want)) return Outcome.done("${spec.name} $word", undo = undo)
    if (key == "torch") return Outcome.fail("Couldn't switch the torch", "The camera may be in use.")
    if (spec.tiles.isNotEmpty()) {
        when (qsToggle(spec, want)) {
            true -> return Outcome.done("${spec.name} $word", undo = undo)
            false -> return Outcome.done("${spec.name} is already $word")
            null -> {}
        }
    }
    if (needScreen() != null) return Outcome.fail("Couldn't switch ${spec.name}", "Unlock your phone and try again.")
    if (spec.page != null && pageSwitch(spec, want)) return Outcome.done("${spec.name} $word", undo = undo)
    spec.page?.let { settingsPage(it) }
    return Outcome.fail("Couldn't switch ${spec.name} by myself", "Its settings are open: flip it there.")
}

/** Opens quick settings, finds the tile (paging if needed), flips it. True = flipped, false = already right, null = not found. */
internal fun Executor.qsToggle(spec: SettingSpec, want: Boolean): Boolean? {
    val tile = openTile(spec.tiles, spec.avoid, spec.inverted) ?: run { phone.global(Global.DISMISS_SHADE); return null }
    val (s, node, inverted) = tile
    val raw = Find.stateOf(s, node)
    val cur = raw?.let { if (inverted) !it else it }
    if (cur == want) { closeShade(); return false }
    // Some tiles open a panel with the real switch (Pixel's Internet tile, some Bluetooth tiles).
    fun panel(after: ScreenSnapshot): UiNode? = if (Find.tile(after, spec.tiles, spec.avoid) != null) null
        else after.nodes.firstOrNull { it.checkable && Find.onScreen(after, it) && it.bounds.top > after.screenHeight / 5 && after.ancestors(it).none { a -> a.id == node.id } }
    fun flipped(after: ScreenSnapshot): Boolean = (Find.tile(after, spec.tiles, spec.avoid)?.let { Find.stateOf(after, it) }
        ?: (if (spec.inverted.isEmpty()) null else Find.tile(after, spec.inverted)?.let { Find.stateOf(after, it) }?.not())) == want
    press(s, node)
    waitFor(700) { flipped(it) || panel(it) != null }?.let { after ->
        panel(after)?.let { sw ->
            if (sw.checked != want) { press(after, sw); still(400) }
            phone.global(Global.BACK)
        }
    }
    closeShade()
    return true
}

/** Taps a quick-settings tile by name (screen recorder, scanner…). */
internal fun Executor.qsTap(names: List<String>): Boolean {
    val (s, node, _) = openTile(names, emptyList(), emptyList()) ?: run { phone.global(Global.DISMISS_SHADE); return false }
    press(s, node)
    return true
}

private fun Executor.closeShade() { if (!phone.global(Global.DISMISS_SHADE)) phone.global(Global.BACK) }

/** Quick settings open and showing the tile: (screen, tile, inverted?). Swipes through tile pages to find it. */
private fun Executor.openTile(names: List<String>, avoid: List<String>, inverted: List<String>): Triple<ScreenSnapshot, UiNode, Boolean>? {
    if (!phone.global(Global.QUICK_SETTINGS)) return null
    fun look(s: ScreenSnapshot): Triple<ScreenSnapshot, UiNode, Boolean>? {
        Find.tile(s, names, avoid)?.let { return Triple(s, it, false) }
        if (inverted.isNotEmpty()) Find.tile(s, inverted)?.let { return Triple(s, it, true) }
        return null
    }
    var found: Triple<ScreenSnapshot, UiNode, Boolean>? = null
    // Tiles fill in one after another. Once the panel has been at rest for a moment, the tile is on another page.
    var rest = 0
    waitFor(1800) { s ->
        look(s).also { found = it } != null || s.packageName == Executor.SYSTEM_UI && !phone.awaitChange(150) && ++rest >= 2
    }
    if (found != null) return found
    // More tiles on the next pages.
    for (page in 0 until 4) {
        val s = phone.screen() ?: return null
        val pager = s.nodes.filter { it.scrollable && Find.onScreen(s, it) }.maxByOrNull { it.bounds.area }
        val moved = (pager != null && phone.scroll(pager, true)) ||
            phone.swipe(s.screenWidth * 85 / 100, s.screenHeight * 30 / 100, s.screenWidth * 15 / 100, s.screenHeight * 30 / 100, 250)
        if (!moved) break
        still(450)
        phone.screen()?.let { look(it) }?.let { return it }
    }
    return null
}

/** The switch on the setting's own page. */
private fun Executor.pageSwitch(spec: SettingSpec, want: Boolean): Boolean {
    val pages = Intents.settingsPages[spec.page] ?: return false
    if (!startFirst(pages) || needScreen() != null) return false
    val s = waitFor(3500) { sc -> Find.byLabels(sc, spec.switchLabels) != null } ?: return false
    val sw = Find.switchFor(s, spec.switchLabels) ?: return false
    val cur = Find.stateOf(s, sw)
    if (cur != want) { press(s, sw); still(500) }
    phone.global(Global.BACK)
    return true
}

internal fun Executor.ringer(mode: String): Outcome {
    val cur = phone.ringer()
    val name = when (mode) { "silent" -> "Silent"; "vibrate" -> "Vibrate"; else -> "Ring" }
    if (cur == mode) return Outcome.done("Already on ${name.lowercase()}")
    val undo = { ringer(cur) }
    if (phone.setRinger(mode)) return Outcome.done("$name mode", undo = undo)
    val tiles = when (mode) { "silent" -> listOf("Silent", "Mute", "Silent mode", "Sound off"); "vibrate" -> listOf("Vibrate", "Vibration", "Vibrate mode"); else -> listOf("Sound", "Ring", "Ringer") }
    if (qsTap(tiles)) { closeShade(); return Outcome.done("$name mode", undo = undo) }
    if (mode == "silent" && phone.setSetting("dnd", true)) return Outcome.done("Do not disturb on", "Allow Jarvis to use Do Not Disturb for true silent mode.")
    return Outcome.fail("Couldn't switch to $name", if (mode == "silent") "Allow Do Not Disturb access for Jarvis in Setup." else null)
}

internal fun Executor.brightness(cmd: Command): Outcome {
    val cur = phone.brightness()
    val pct = cmd.num("pct")?.toInt()
    val base = cur ?: 50
    val target = when (cmd.text("op")) {
        "up" -> base + (pct ?: 15)
        "down" -> base - (pct ?: 15)
        "max" -> 100
        "min" -> 1
        else -> pct ?: 50
    }.coerceIn(1, 100)
    if (phone.setBrightness(target)) return Outcome.done("Brightness $target%", undo = cur?.let { c -> { phone.setBrightness(c); Outcome.done("Brightness back to $c%") } })
    // No permission to change it directly: drag the slider in quick settings.
    if (phone.global(Global.QUICK_SETTINGS)) {
        val s = waitFor(1800) { sc -> sc.nodes.any { it.className.contains("SeekBar") || it.className.contains("Slider") } }
        val slider = s?.nodes?.filter { it.className.contains("SeekBar") || it.className.contains("Slider") }?.let { list -> list.firstOrNull { n -> Find.names(n).any { it.contains("bright", true) } } ?: list.firstOrNull() }
        if (s != null && slider != null && phone.setProgress(slider, target / 100f)) { closeShade(); return Outcome.done("Brightness $target%") }
        closeShade()
    }
    return Outcome.fail("Couldn't change brightness", "Allow \"Modify system settings\" for Jarvis in Setup.")
}

internal fun Executor.screenTimeout(seconds: Long): Outcome {
    val s = seconds.coerceIn(15, 1800)
    if (phone.setScreenTimeout(s)) return Outcome.done("Screen timeout ${duration(s)}")
    settingsPage("display")
    return Outcome.fail("Couldn't change it by myself", "Display settings are open: pick Screen timeout.")
}

internal fun Executor.settingsPage(page: String): Outcome {
    val specs = Intents.settingsPages[page] ?: listOf(Intents.settings("SETTINGS"))
    val name = page.replaceFirstChar { it.uppercase() }.replace("Wifi", "Wi-Fi").replace("Dnd", "Do not disturb").replace("Datausage", "Data usage")
    return if (startFirst(specs) || phone.start(Intents.settings("SETTINGS"))) Outcome.done("$name settings") else Outcome.fail("Couldn't open settings")
}

private val audioWords = listOf("buds", "bud", "airdopes", "pods", "earbuds", "earphones", "headphones", "headset", "speaker", "boat", "jbl", "sony", "oneplus", "realme", "noise", "boult", "soundcore", "nothing", "galaxy buds", "neckband", "bose", "skullcandy", "mivi", "ptron", "zebronics", "tws")

internal fun Executor.connectBluetooth(label: String, disconnect: Boolean): Outcome {
    val paired = phone.pairedDevices()
    val generic = label.lowercase().let { l -> listOf("earbuds", "buds", "headphones", "earphones", "headset", "speaker", "neckband").any { l.contains(it) } }
    val device = paired.map { it to Find.textScore(Find.norm(label).split(' '), it) }.filter { it.second >= 0.7 }.maxByOrNull { it.second }?.first
        ?: if (generic) paired.firstOrNull { d -> audioWords.any { d.lowercase().contains(it) } } else null
    val name = device ?: label
    if (phone.settingState("bluetooth") == false && !disconnect) setting("bluetooth", "on").also { until(2500) { phone.settingState("bluetooth") == true } }
    if (!startFirst(Intents.settingsPages["bluetooth"]!!)) return Outcome.fail("Couldn't open Bluetooth")
    needScreen()?.let { return it }
    var hit: UiNode? = null
    val s = waitFor(5000) { sc -> Find.best(sc, name, 0.75) { !it.editable }.also { hit = it } != null } ?: return Outcome.fail("Couldn't find $name", "Pair it once in Bluetooth settings first.")
    press(s, hit!!)
    if (disconnect) pressLabel(listOf("Disconnect", "OK", "Yes"), 1500)
    backToStart()
    return Outcome.done(if (disconnect) "Disconnecting $name" else "Connecting $name")
}

internal fun Executor.connectWifi(label: String): Outcome {
    if (phone.settingState("wifi") == false) setting("wifi", "on").also { until(2500) { phone.settingState("wifi") == true } }
    if (!startFirst(listOf(IntentSpec("android.settings.panel.action.WIFI"), Intents.settings("WIFI_SETTINGS")))) return Outcome.fail("Couldn't open Wi-Fi")
    needScreen()?.let { return it }
    var hit: UiNode? = null
    // "Connect to my home Wi-Fi": the network may be called just "Home".
    val short = label.replace(Regex(" (wi-?fi|wi fi|network|internet|hotspot)( network)?$", RegexOption.IGNORE_CASE), "")
    val s = waitFor(6000) { sc -> (Find.best(sc, label, 0.75) { !it.editable } ?: Find.best(sc, short, 0.75) { !it.editable }).also { hit = it } != null } ?: return Outcome.fail("Can't see $label", "Is it in range?")
    press(s, hit!!)
    if (waitFor(800) { after -> after.nodes.any { it.password && it.editable } } != null) return Outcome.done("Enter the password for $label", "Jarvis never types passwords.")
    backToStart()
    return Outcome.done("Connecting to $label")
}
