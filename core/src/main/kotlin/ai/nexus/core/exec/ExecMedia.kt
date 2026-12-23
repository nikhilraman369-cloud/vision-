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
    world.defaultApp("music")?.takeIf { it in music && phone.installed(it) }?.let { return it }
    return music.firstOrNull { phone.installed(it) }
}

/** Waits until [pkg] (any app when null) is playing something new. Null when another step came in meanwhile and can't wait. */
internal fun Executor.startedPlaying(pkg: String?, before: MediaInfo?, ms: Long): Boolean? {
    fun playing() = phone.media().let { m ->
        m != null && m.playing && (pkg == null || m.pkg == pkg) && (before == null || !before.playing || before.pkg != m.pkg || before.title != m.title)
    }
    until(ms) { playing() || waiting() }
    return if (playing()) true else if (waiting()) null else false
}

internal fun Executor.playsOnYoutube(cmd: Command): Boolean =
    cmd.key("musicapp").let { key -> key == "youtube" || key == null && defaultMusic().let { it == null || it == Intents.YOUTUBE } }

internal fun Executor.play(cmd: Command): Outcome {
    val q = cmd.text("song")?.trim()?.takeIf { it.isNotEmpty() } ?: return resume()
    if (playsOnYoutube(cmd)) return if (q == Intents.LIKED) playLiked(Intents.YOUTUBE, "youtube") else playYoutube(q)
    val key = cmd.key("musicapp")
    val pkg = if (key != null) installedFirst(Intents.musicApps[key] ?: emptyList()) ?: return Outcome.fail("${cap(key)} isn't installed") else defaultMusic()!!
    val which = Intents.musicApps.entries.firstOrNull { pkg in it.value }?.key
    return if (q == Intents.LIKED) playLiked(pkg, which) else playMusic(pkg, q, which)
}

/** Your own liked songs: opens their page in the app and presses its Play button. */
private fun Executor.playLiked(pkg: String, key: String?): Outcome {
    val link = Intents.liked[key]?.let { Intents.view(it, pkg) } ?: return playMusic(pkg, Intents.LIKED, key)
    needScreen()?.let { return it }
    val before = phone.media()
    if (!phone.start(link)) return if (pkg == Intents.YOUTUBE) Outcome.fail("YouTube isn't installed") else playMusic(pkg, Intents.LIKED, key)
    // The small player at the bottom has a Play button of its own, for the song that was on before.
    fun start(s: ScreenSnapshot) = Find.byLabels(s, listOf("Play all", "Play playlist", "Shuffle play", "Play", "Shuffle")) { !it.editable && it.bounds.centerY < s.screenHeight * 3 / 4 }
    waitApp(pkg, 6000) { start(it) != null || Find.items(it).isNotEmpty() } ?: return Outcome.done("Opened your liked songs", "Tap play to start.")
    still(900, quiet = 200)
    val s = phone.screen()
    if (s == null || start(s)?.let { press(s, it) } != true) tapNth(1)
    return when (startedPlaying(pkg, before, 5000)) {
        false -> Outcome.done("Opened your liked songs", "Tap play if they didn't start.")
        else -> Outcome.done("Playing your liked songs", line(phone.media()) ?: appLabel(pkg))
    }
}

private fun Executor.playMusic(pkg: String, q: String, key: String?): Outcome {
    val before = phone.media()
    // Ask the app's player directly: works even with the phone in your pocket, and nothing has to open.
    if (!phone.playFromSearch(pkg, q)) return playInApp(pkg, q, key, before)
    return when (startedPlaying(pkg, before, 4500)) {
        true -> Outcome.done("Playing $q", line(phone.media()) ?: appLabel(pkg))
        false -> playInApp(pkg, q, key, before)
        null -> { checkMusic(pkg, q, key, before); Outcome.done("Playing $q", appLabel(pkg)) }
    }
}

/** Another step is waiting: look whether the music really started once there is time, and if not, start it the long way. */
private fun Executor.checkMusic(pkg: String, q: String, key: String?, before: MediaInfo?) {
    later += {
        when (startedPlaying(pkg, before, 3500)) {
            true -> {}
            null -> checkMusic(pkg, q, key, before)
            false -> { val front = here(); playInApp(pkg, q, key, before); if (front != null && front != pkg && !phone.isLauncher(front)) phone.openApp(front) }
        }
    }
}

private fun Executor.playInApp(pkg: String, q: String, key: String?, before: MediaInfo?): Outcome {
    val name = appLabel(pkg)
    // 1. The standard "play from search" request.
    if (phone.start(Intents.playFromSearch(pkg, q))) when (startedPlaying(pkg, before, 7000)) {
        true -> { backToStart(); return Outcome.done("Playing $q", line(phone.media()) ?: name) }
        null -> return Outcome.done("Playing $q", name)
        false -> {}
    }
    // 2. Search in the app and tap the first result, like you would.
    val link = key?.let { Intents.siteSearch(it, q) }?.copy(pkg = pkg)
    if (link == null || !phone.start(link)) { phone.openApp(pkg); needScreen()?.let { return Outcome.fail("Couldn't start $q", it.detail ?: it.text) }; inAppSearch(q) }
    needScreen()?.let { return Outcome.fail("Couldn't start $q", it.detail ?: it.text) }
    waitApp(pkg, 6000) { Find.items(it).isNotEmpty() } ?: return Outcome.done("Searched $q in $name", "Tap a song to play.")
    still(900, quiet = 200)
    tapNth(1)
    return when (startedPlaying(pkg, before, 5000)) {
        true -> { backToStart(); Outcome.done("Playing $q", line(phone.media()) ?: name) }
        null -> Outcome.done("Playing $q", name)
        false -> Outcome.done("Opened $q in $name", "Tap play if it didn't start.")
    }
}

private fun Executor.playYoutube(q: String): Outcome {
    val yt = installedFirst(listOf(Intents.YOUTUBE))
    val id = phone.youtubeVideoId(q)
    if (id != null && (phone.start(Intents.view("vnd.youtube:$id", yt)) || phone.start(Intents.view("https://www.youtube.com/watch?v=$id")))) return Outcome.done("Playing $q", "YouTube")
    needScreen()?.let { return it }
    if (!phone.start(Intents.siteSearch("youtube", q)!!.copy(pkg = yt))) return google("$q youtube")
    if (yt != null) {
        needScreen()?.let { return it }
        waitApp(yt, 6000) { Find.items(it).isNotEmpty() } ?: return Outcome.done("Searched $q on YouTube")
        still(1200, quiet = 250)
        tapNth(1)
    }
    return Outcome.done("Playing $q", "YouTube")
}

/** Types [q] into the search box of the app in front, opening its search first if needed. */
internal fun Executor.inAppSearch(q: String): Boolean {
    val s = look { Find.searchBox(it) != null || Find.searchButton(it) != null } ?: return false
    var box = Find.searchBox(s)
    if (box == null) {
        press(s, Find.searchButton(s)!!)
        box = waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) } ?: return false
    } else if (!box.focused) phone.click(box)
    if (!fill(box, q)) return false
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
    if (startedPlaying(null, null, 2500) != false) return Outcome.done("Playing", line(phone.media()))
    val pkg = defaultMusic() ?: return Outcome.fail("Nothing to play", "Say \"play\" and a song.")
    phone.start(Intents.playFromSearch(pkg, ""))
    when (startedPlaying(pkg, null, 6000)) {
        true -> { backToStart(); return Outcome.done("Playing", line(phone.media()) ?: appLabel(pkg)) }
        null -> return Outcome.done("Playing", appLabel(pkg))
        false -> {}
    }
    phone.openApp(pkg)
    return Outcome.done("Opened ${appLabel(pkg)}", "Pick something to play.")
}

internal fun Executor.pause(): Outcome {
    val m = phone.media()
    silenced = m?.playing == true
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
    if (m != null && m.playing) { silenced = true; phone.media(MediaCmd.PAUSE); return Outcome.done("Stopped", line(m)) }
    silenced = false
    return Outcome.done("Nothing to stop")
}

private fun isGallery(pkg: String) = pkg.contains("gallery") || pkg.contains("photos") || pkg.contains("album")
internal fun isCameraApp(pkg: String) = pkg.contains("camera") || pkg == "com.google.android.GoogleCamera"

/** Plain "next"/"previous": the next song, unless you're flicking through reels or photos. */
internal fun Executor.nextContext(next: Boolean): Outcome {
    val fg = here()
    val m = phone.media()
    val visual = fg != null && (fg in verticalVideoApps || isGallery(fg))
    if (!visual && m != null) return track(next)
    if (fg != null && !phone.isLauncher(fg) && !phone.locked() && needScreen() == null) {
        if (visual) return nextItem(if (fg in verticalVideoApps) "reel" else "photo", next)
        if (pressLabel(if (next) listOf("Next", "Continue", "Next page") else listOf("Previous", "Back", "Prev"), 300) { !it.editable && !Find.isMoneyButton(it) }) return Outcome.done(if (next) "Next" else "Previous")
        return nextItem("item", next)
    }
    return track(next)
}

internal fun Executor.track(next: Boolean): Outcome {
    val m = phone.media()
    // Players take "previous" as "from the start" once a song has played for a few seconds.
    if (!next && m != null && m.positionMs > 3000 && phone.seekTo(0)) until(250) { (phone.media()?.positionMs ?: 0) < 3000 }
    phone.media(if (next) MediaCmd.NEXT else MediaCmd.PREVIOUS)
    return Outcome.done(if (next) "Next song" else "Previous song")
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
    // Video players: double-tap the side for 10 seconds, and once more for every 10 after that.
    needScreen()?.let { return it }
    val s = phone.screen() ?: return Outcome.fail("Couldn't skip")
    val landscape = s.screenWidth > s.screenHeight
    val y = if (landscape) s.screenHeight / 2 else s.screenHeight * 15 / 100
    val x = if (forward) s.screenWidth * 80 / 100 else s.screenWidth * 20 / 100
    phone.doubleTap(x, y)
    repeat((secs / 10).toInt().coerceIn(1, 6) - 1) { phone.sleep(120); phone.tap(x, y) }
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

internal fun Executor.photo(front: Boolean, shoot: Boolean, app: String? = null): Outcome {
    val locked = phone.locked()
    // "Open Snapchat and take a photo": it is a camera itself, and its photos stay in there.
    if (app != null && !locked) waitFor(4500) { it.packageName == app && shutter(it) != null }?.let { s ->
        return if (press(s, shutter(s)!!)) Outcome.done("Photo taken") else Outcome.fail("Couldn't press the shutter")
    }
    val spec = Intents.camera(front).let { if (locked) it.copy(action = "android.media.action.STILL_IMAGE_CAMERA_SECURE") else it }
    if (!phone.start(spec) && !phone.start(Intents.camera(front))) return Outcome.fail("Couldn't open the camera")
    val s = waitFor(4500) { sc -> sc.packageName != Intents.JARVIS && shutter(sc) != null } ?: return Outcome.done("Camera open", "Tap the shutter.")
    if (front) Find.byLabels(s, listOf("Switch to front camera", "Switch to selfie camera", "Front camera", "Selfie camera"))?.let { press(s, it); still(900, quiet = 200) }
    if (!shoot) return Outcome.done("Front camera")
    val before = phone.latestMedia("photo")
    shot = Executor.Shot("photo", before, phone.clock())
    press(s, shutter(s)!!)
    // A camera that has only just opened can miss the first press: no new photo after a while means press again.
    if (phone.has(Perm.MEDIA_FILES)) later += {
        if (!until(3500) { phone.latestMedia("photo") != before } && !stopped()) phone.screen()?.let { now -> shutter(now)?.let { press(now, it) } }
    }
    return Outcome.done(if (front) "Selfie taken" else "Photo taken")
}

internal fun Executor.video(): Outcome {
    if (!phone.start(Intents.camera(front = false, video = true))) return Outcome.fail("Couldn't open the camera")
    val find = { s: ScreenSnapshot -> Find.byId(s, "video_button", "record_button", "btn_record", "shutter_button", "video_shutter") ?: Find.byLabels(s, listOf("Record", "Start recording", "Record video", "Video shutter", "Shutter")) }
    needScreen()?.let { return it }
    val s = waitFor(4500) { find(it) != null } ?: return Outcome.done("Camera open", "Tap record.")
    still(300) // the camera is ready once its buttons have settled
    shot = Executor.Shot("video", phone.latestMedia("video"), phone.clock())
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
    if (pressLabel(listOf("Stop", "Stop recording", "Tap to stop", "End"), 2500) { !it.editable }) { phone.global(Global.DISMISS_SHADE); return Outcome.done("Screen recording saved") }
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
    val uri = newest(media) ?: return openRole("gallery", "Photos", listOf("com.google.android.apps.photos"))
    return started(IntentSpec(Intents.VIEW, data = uri, type = if (media == "video") "video/*" else "image/*"), "Your last $media")
}
