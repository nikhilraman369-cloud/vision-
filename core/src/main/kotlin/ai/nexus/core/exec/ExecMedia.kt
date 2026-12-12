package ai.nexus.core.exec

import ai.nexus.core.command.Command
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode

// Music, video, volume and the camera.

internal fun line(m: MediaInfo?): String? = m?.let { listOfNotNull(it.title, it.artist).joinToString(" · ").ifBlank { null } }

/** The music app "play X" uses when none is named. */
internal fun Executor.defaultMusic(): String? {
    settings.musicApp?.takeIf { phone.installed(it) }?.let { return it }
    val music = Intents.musicPreference
    // The music app you used last, then the phone's own default, then the usual favourites.
    phone.media()?.pkg?.takeIf { it in music && phone.installed(it) }?.let { return it }
    brain.world.defaultApp("music")?.takeIf { it in music && phone.installed(it) }?.let { return it }
    return music.firstOrNull { phone.installed(it) }
}

/** Waits until [pkg] (any app when null) is playing something new. */
internal fun Executor.startedPlaying(pkg: String?, before: MediaInfo?, ms: Long): Boolean {
    var waited = 0L
    while (waited <= ms) {
        if (phone.cancelled()) return false
        val m = phone.media()
        if (m != null && m.playing && (pkg == null || m.pkg == pkg) &&
            (before == null || !before.playing || before.pkg != m.pkg || before.title != m.title)) return true
        phone.sleep(250); waited += 250
    }
    return false
}

internal fun Executor.play(cmd: Command): Outcome {
    val q = cmd.text("song")?.trim()?.takeIf { it.isNotEmpty() } ?: return resume()
    val key = cmd.key("musicapp")
    if (key == "youtube") return playYoutube(q)
    val pkg = if (key != null) installedFirst(Intents.musicApps[key] ?: emptyList()) ?: return Outcome.fail("${cap(key)} isn't installed") else defaultMusic()
    if (pkg == null || pkg == Intents.YOUTUBE) return playYoutube(q)
    return playMusic(pkg, q, Intents.musicApps.entries.firstOrNull { pkg in it.value }?.key)
}

private fun Executor.playMusic(pkg: String, q: String, key: String?): Outcome {
    val name = appLabel(pkg)
    val before = phone.media()
    // 1. Ask the app's player directly: works even with the phone in your pocket.
    if (phone.playFromSearch(pkg, q) && startedPlaying(pkg, before, 4500)) return Outcome.done("Playing $q", line(phone.media()) ?: name)
    // 2. The standard "play from search" request.
    if (phone.start(Intents.playFromSearch(pkg, q)) && startedPlaying(pkg, before, 7000)) {
        backToStart()
        return Outcome.done("Playing $q", line(phone.media()) ?: name)
    }
    // 3. Search in the app and tap the first result, like you would.
    needScreen()?.let { return Outcome.fail("Couldn't start $q", it.detail ?: it.text) }
    val link = key?.let { Intents.siteSearch(it, q) }?.copy(pkg = pkg)
    if (link == null || !phone.start(link)) { phone.openApp(pkg); waitApp(pkg, 5000); settle(800); inAppSearch(q) }
    waitApp(pkg, 6000) { Find.items(it).isNotEmpty() } ?: return Outcome.done("Searched $q in $name", "Tap a song to play.")
    settle(900)
    tapNth(1)
    if (startedPlaying(pkg, before, 5000)) { backToStart(); return Outcome.done("Playing $q", line(phone.media()) ?: name) }
    return Outcome.done("Opened $q in $name", "Tap play if it didn't start.")
}

private fun Executor.playYoutube(q: String): Outcome {
    val yt = installedFirst(listOf(Intents.YOUTUBE))
    val id = phone.youtubeVideoId(q)
    if (id != null && (phone.start(Intents.view("vnd.youtube:$id", yt)) || phone.start(Intents.view("https://www.youtube.com/watch?v=$id")))) return Outcome.done("Playing $q", "YouTube")
    needScreen()?.let { return it }
    if (!phone.start(Intents.siteSearch("youtube", q)!!.copy(pkg = yt))) return google("$q youtube")
    if (yt != null) { waitApp(yt, 6000) { Find.items(it).isNotEmpty() } ?: return Outcome.done("Searched $q on YouTube"); settle(1200); tapNth(1) }
    return Outcome.done("Playing $q", "YouTube")
}

/** Types [q] into the search box of the app in front, opening its search first if needed. */
internal fun Executor.inAppSearch(q: String): Boolean {
    val s = phone.screen() ?: return false
    var box = Find.searchBox(s)
    if (box == null) {
        val btn = Find.searchButton(s) ?: return false
        press(s, btn)
        box = waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) } ?: return false
    } else phone.click(box)
    if (!phone.setText(box, q)) return false
    settle(300)
    if (!phone.textOp(box, TextOp.ENTER)) {
        // No enter key: tap the first suggestion that matches.
        val r = waitFor(1500) { sc -> Find.best(sc, q, 0.8) { !it.editable } != null } ?: return true
        Find.best(r, q, 0.8) { !it.editable }?.let { press(r, it) }
    }
    return true
}

internal fun Executor.resume(): Outcome {
    val m = phone.media()
    if (m != null) {
        if (m.playing) return Outcome.done("Already playing", line(m))
        phone.media(MediaCmd.PLAY)
        return Outcome.done("Playing", line(m) ?: appLabel(m.pkg))
    }
    phone.media(MediaCmd.PLAY) // the last app that played music picks this up
    if (startedPlaying(null, null, 2500)) return Outcome.done("Playing", line(phone.media()))
    val pkg = defaultMusic() ?: return Outcome.fail("Nothing to play", "Say \"play\" and a song.")
    phone.start(Intents.playFromSearch(pkg, ""))
    if (startedPlaying(pkg, null, 6000)) { backToStart(); return Outcome.done("Playing", line(phone.media()) ?: appLabel(pkg)) }
    phone.openApp(pkg)
    return Outcome.done("Opened ${appLabel(pkg)}", "Pick something to play.")
}

internal fun Executor.pause(): Outcome {
    val m = phone.media()
    phone.media(MediaCmd.PAUSE)
    return Outcome.done(if (m == null || m.playing) "Paused" else "Already paused", line(m))
}

internal fun Executor.stop(): Outcome {
    if (phone.alarmRinging()) return stopRingingAlarm()
    if (phone.timerRinging()) return cancelTimer()
    val fg = phone.foreground()
    if (fg != null && isCameraApp(fg)) {
        if (pressLabel(listOf("Stop", "Stop recording", "Stop video"), 400)) return Outcome.done("Stopped recording")
        phone.screen()?.let { s -> shutter(s)?.let { press(s, it); return Outcome.done("Stopped recording") } }
    }
    val m = phone.media()
    if (m != null && m.playing) { phone.media(MediaCmd.PAUSE); return Outcome.done("Stopped", line(m)) }
    return Outcome.done("Nothing to stop")
}

private fun isGallery(pkg: String) = pkg.contains("gallery") || pkg.contains("photos") || pkg.contains("album")
internal fun isCameraApp(pkg: String) = pkg.contains("camera") || pkg == "com.google.android.GoogleCamera"

/** Plain "next"/"previous": the next song, unless you're flicking through reels or photos. */
internal fun Executor.nextContext(next: Boolean): Outcome {
    val fg = startApp ?: phone.foreground()
    val m = phone.media()
    val visual = fg != null && (fg in verticalVideoApps || isGallery(fg))
    if (!visual && m != null) return track(next)
    if (fg != null && !phone.isLauncher(fg) && !phone.locked() && phone.screen() != null) {
        if (visual) return nextItem(if (fg in verticalVideoApps) "reel" else "photo", next)
        if (pressLabel(if (next) listOf("Next", "Continue", "Next page") else listOf("Previous", "Back", "Prev"), 300) { !it.editable && !Find.isMoneyButton(it) }) return Outcome.done(if (next) "Next" else "Previous")
        return nextItem("item", next)
    }
    return track(next)
}

internal fun Executor.track(next: Boolean): Outcome {
    val m = phone.media()
    if (!next && m != null && m.positionMs > 4000) { phone.seekTo(0); settle(250) }
    phone.media(if (next) MediaCmd.NEXT else MediaCmd.PREVIOUS)
    settle(900)
    return Outcome.done(if (next) "Next song" else "Previous song", line(phone.media()))
}

internal fun Executor.restartTrack(): Outcome {
    if (phone.seekTo(0)) return Outcome.done("From the start", line(phone.media()))
    phone.media(MediaCmd.PREVIOUS)
    return Outcome.done("From the start")
}

internal fun Executor.seek(cmd: Command, forward: Boolean): Outcome {
    val secs = cmd.value("dur")?.seconds ?: cmd.num("dur")?.toLong() ?: if (forward) 30L else 10L
    val m = phone.media()
    val what = if (forward) "Skipped ${duration(secs)}" else "Back ${duration(secs)}"
    if (m != null && m.positionMs >= 0) {
        var target = m.positionMs + (if (forward) secs else -secs) * 1000
        if (m.durationMs > 0) target = target.coerceAtMost(m.durationMs - 1000)
        if (phone.seekTo(target.coerceAtLeast(0))) return Outcome.done(what)
    }
    // Video players: double-tap the side, 10 seconds a time.
    val s = phone.screen() ?: return Outcome.fail("Couldn't skip")
    val landscape = s.screenWidth > s.screenHeight
    val y = if (landscape) s.screenHeight / 2 else s.screenHeight * 15 / 100
    val x = if (forward) s.screenWidth * 80 / 100 else s.screenWidth * 20 / 100
    repeat((secs / 10).toInt().coerceIn(1, 6)) { phone.doubleTap(x, y); settle(380) }
    return Outcome.done(what)
}

internal fun Executor.shuffle(on: Boolean): Outcome {
    if (phone.shuffle(on)) return Outcome.done(if (on) "Shuffle on" else "Shuffle off")
    return if (pressLabel(listOf("Shuffle", "Shuffle on", "Shuffle off", "Enable shuffle", "Disable shuffle", "Shuffle play"), 600)) Outcome.done("Shuffle switched") else Outcome.fail("Couldn't switch shuffle")
}

internal fun Executor.repeat(mode: String): Outcome {
    val text = when (mode) { "off" -> "Repeat off"; "all" -> "Repeat all"; else -> "Repeating this song" }
    if (phone.repeat(mode)) return Outcome.done(text)
    return if (pressLabel(listOf("Repeat", "Repeat one", "Repeat all", "Repeat off", "Loop", "Enable repeat"), 600)) Outcome.done("Repeat switched") else Outcome.fail("Couldn't switch repeat")
}

internal fun Executor.nowPlaying(cmd: Command): Outcome {
    val m = phone.media()
    if (m != null && m.playing && !m.title.isNullOrBlank()) return Outcome.answer(m.title, listOfNotNull(m.artist, appLabel(m.pkg)).joinToString(" · "))
    // Nothing playing here: listen for the song around you.
    if (phone.start(IntentSpec("com.google.android.googlequicksearchbox.MUSIC_SEARCH"))) return Outcome.done("Listening for the song…", "Google song search")
    val shazam = "com.shazam.android"
    if (phone.installed(shazam) && (phone.start(IntentSpec("com.shazam.android.intent.actions.START_TAGGING", pkg = shazam)) || phone.openApp(shazam))) return Outcome.done("Shazam is listening…")
    return Outcome.fail("Nothing playing", "Install Shazam or the Google app to name songs around you.")
}

internal fun Executor.volume(cmd: Command): Outcome {
    val stream = cmd.key("stream") ?: when (phone.callState()) { CallState.IN_CALL -> "call"; CallState.RINGING -> "ring"; else -> "music" }
    val op = cmd.text("op") ?: "up"
    val cur = phone.volume(stream)
    val pct = cmd.num("pct")?.toInt()
    // "Volume up 3 times": three steps of 10%.
    val step = pct ?: (10 * (cmd.num("n")?.toInt() ?: 1))
    val target = when (op) {
        "up" -> cur + step
        "down" -> cur - step
        "max" -> 100
        "min" -> 0
        else -> pct ?: 50
    }.coerceIn(0, 100)
    val name = when (stream) { "music" -> "Volume"; "ring" -> "Ring volume"; "alarm" -> "Alarm volume"; "call" -> "Call volume"; "notification" -> "Notification volume"; else -> "System volume" }
    if (!phone.setVolume(stream, target)) return Outcome.fail("Couldn't change the volume")
    return Outcome.done("$name $target%", undo = { phone.setVolume(stream, cur); Outcome.done("$name back to $cur%") })
}

internal fun Executor.mute(on: Boolean): Outcome {
    if (phone.callState() == CallState.IN_CALL) return mic(!on)
    if (!phone.mute("music", on)) return Outcome.fail("Couldn't ${if (on) "mute" else "unmute"}")
    return if (on) Outcome.done("Muted", undo = { phone.mute("music", false); Outcome.done("Unmuted") }) else Outcome.done("Unmuted")
}

// ---------------------------------------------------------------- camera

internal fun shutter(s: ScreenSnapshot): UiNode? =
    Find.byId(s, "shutter_button", "shutter", "camera_shutter", "capture_button", "btn_shutter", "shutter_btn", "photo_button", "shutter_root", "btn_capture", "camera_capture")
        ?: Find.byLabels(s, listOf("Shutter", "Take photo", "Take picture", "Capture", "Shoot", "Photo shutter", "Camera shutter", "Take a photo", "Shutter button"))
        ?: Find.byIdPart(s, "shutter", "capture")

internal fun Executor.photo(front: Boolean, shoot: Boolean): Outcome {
    val locked = phone.locked()
    val spec = Intents.camera(front).let { if (locked) it.copy(action = "android.media.action.STILL_IMAGE_CAMERA_SECURE") else it }
    if (!phone.start(spec) && !phone.start(Intents.camera(front))) return Outcome.fail("Couldn't open the camera")
    val s = waitFor(4500) { sc -> sc.packageName != Intents.JARVIS && shutter(sc) != null } ?: return Outcome.done("Camera open", "Tap the shutter.")
    if (front) Find.byLabels(s, listOf("Switch to front camera", "Switch to selfie camera", "Front camera", "Selfie camera"))?.let { press(s, it); settle(900) }
    if (!shoot) return Outcome.done("Front camera")
    settle(1100) // let it focus
    val s2 = phone.screen()?.takeIf { shutter(it) != null } ?: s
    press(s2, shutter(s2)!!)
    return Outcome.done(if (front) "Selfie taken" else "Photo taken")
}

internal fun Executor.video(): Outcome {
    if (!phone.start(Intents.camera(front = false, video = true))) return Outcome.fail("Couldn't open the camera")
    val find = { s: ScreenSnapshot -> Find.byId(s, "video_button", "record_button", "btn_record", "shutter_button", "video_shutter") ?: Find.byLabels(s, listOf("Record", "Start recording", "Record video", "Video shutter", "Shutter")) }
    val s = waitFor(4500) { find(it) != null } ?: return Outcome.done("Camera open", "Tap record.")
    settle(900)
    press(s, find(s)!!)
    return Outcome.done("Recording", "Say \"stop\" to finish.")
}

internal fun Executor.screenRecord(on: Boolean): Outcome {
    if (on) {
        if (!qsTap(listOf("Screen record", "Screen recorder", "Screen recording", "Record screen", "Screen Recorder"))) return Outcome.fail("No screen recorder found", "Add the Screen record tile to quick settings.")
        pressLabel(listOf("Start", "Start recording", "Record", "Start now", "OK"), 3000)
        return Outcome.done("Recording the screen", "Say \"stop screen recording\" to save it.")
    }
    phone.global(Global.NOTIFICATIONS)
    if (pressLabel(listOf("Stop", "Stop recording", "Tap to stop", "End"), 2500) { !it.editable }) { settle(300); phone.global(Global.DISMISS_SHADE); return Outcome.done("Screen recording saved") }
    phone.global(Global.DISMISS_SHADE)
    return if (qsTap(listOf("Screen record", "Screen recorder", "Screen recording", "Record screen"))) Outcome.done("Screen recording saved") else Outcome.fail("No screen recording running")
}

internal fun Executor.scan(): Outcome {
    if (phone.installed(Intents.LENS) && phone.openApp(Intents.LENS)) return Outcome.done("Google Lens")
    val lens = listOf(
        IntentSpec(Intents.VIEW, data = "googleapp://lens", pkg = Intents.GOOGLE),
        IntentSpec(component = "${Intents.GOOGLE}/com.google.android.apps.search.lens.LensActivity"),
    )
    if (lens.any { phone.canStart(it) && phone.start(it) }) return Outcome.done("Google Lens")
    if (qsTap(listOf("Scan", "Scan QR code", "QR code scanner", "Code scanner", "QR scanner", "Scanner"))) return Outcome.done("Scanner")
    return if (phone.start(Intents.camera(false))) Outcome.done("Camera open", "Point it at the code.") else Outcome.fail("No scanner found")
}

internal fun Executor.lastPhoto(media: String): Outcome {
    val uri = phone.latestMedia(media) ?: return openRole("gallery", "Photos", listOf("com.google.android.apps.photos"))
    return started(IntentSpec(Intents.VIEW, data = uri, type = if (media == "video") "video/*" else "image/*"), "Your last $media")
}
