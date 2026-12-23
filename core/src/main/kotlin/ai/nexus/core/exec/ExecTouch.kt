package ai.nexus.core.exec

import ai.nexus.core.command.Act
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode

// Touch & typing: everything a thumb does on the screen.

internal val ordinalWords = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")
internal fun ordinalName(o: Int) = when { o == -1 -> "last"; o == -2 -> "second last"; o in 1..10 -> ordinalWords[o - 1]; else -> "#$o" }

internal fun Executor.scroll(cmd: ai.nexus.core.command.Command): Outcome {
    needScreen()?.let { return it }
    val dir = cmd.key("dir") ?: "down"
    val n = (cmd.num("n") ?: 1.0).toInt().coerceIn(1, 20)
    val h = cmd.heard.lowercase()
    if (h.contains("keep") || h.contains("continue")) return autoScroll(dir)
    repeat(n) { i ->
        if (i > 0) still(450)
        if (!scrollOnce(dir)) return if (i == 0) Outcome.fail("Nothing to scroll here") else Outcome.done("Scrolled $dir")
    }
    return Outcome.done(if (n == 1) "Scrolled $dir" else "Scrolled $dir ×$n")
}

/** One page in [dir] ("down" shows what's below). Uses the list's own scroll, else a finger swipe. */
internal fun Executor.scrollOnce(dir: String): Boolean {
    val s = look { Find.mainList(it) != null } ?: phone.screen() ?: return false
    val forward = dir == "down" || dir == "right"
    val horizontal = dir == "left" || dir == "right"
    val list = if (horizontal) s.nodes.filter { it.scrollable && Find.onScreen(s, it) && it.bounds.width > it.bounds.height * 2 }.maxByOrNull { it.bounds.area } else Find.mainList(s)
    if (list != null && phone.scroll(list, forward)) return true
    val w = s.screenWidth; val hh = s.screenHeight
    return when (dir) {
        "down" -> phone.swipe(w / 2, hh * 7 / 10, w / 2, hh * 3 / 10, 350)
        "up" -> phone.swipe(w / 2, hh * 3 / 10, w / 2, hh * 7 / 10, 350)
        "right" -> phone.swipe(w * 8 / 10, hh / 2, w * 2 / 10, hh / 2, 300)
        else -> phone.swipe(w * 2 / 10, hh / 2, w * 8 / 10, hh / 2, 300)
    }
}

/** "Keep scrolling": a page every couple of seconds until you tap Jarvis or the page ends. */
private fun Executor.autoScroll(dir: String): Outcome {
    phone.progress("Scrolling… tap to stop")
    var same = 0
    var last = phone.screen()?.fingerprint
    for (i in 0 until 80) {
        if (!scrollOnce(dir)) break
        var waited = 0L
        while (waited < 2200) { if (phone.cancelled()) return Outcome.done("Stopped scrolling"); phone.sleep(200); waited += 200 }
        val fp = phone.screen()?.fingerprint
        same = if (fp == last) same + 1 else 0
        last = fp
        if (same >= 2) return Outcome.done("Reached the end")
    }
    return Outcome.done("Stopped scrolling")
}

internal fun Executor.scrollEdge(top: Boolean): Outcome {
    needScreen()?.let { return it }
    var last = phone.screen()?.fingerprint
    var same = 0
    for (i in 0 until 30) {
        if (phone.cancelled()) break
        val s = phone.screen() ?: break
        val list = Find.mainList(s)
        val moved = if (list != null) phone.scroll(list, !top) else {
            val w = s.screenWidth; val h = s.screenHeight
            if (top) phone.swipe(w / 2, h / 4, w / 2, h * 9 / 10, 120) else phone.swipe(w / 2, h * 9 / 10, w / 2, h / 4, 120)
        }
        if (!moved) break
        phone.awaitChange(160)
        val fp = phone.screen()?.fingerprint
        same = if (fp == last) same + 1 else 0
        last = fp
        if (same >= 2) break
    }
    return Outcome.done(if (top) "At the top" else "At the bottom")
}

internal fun Executor.swipe(dir: String, n: Int): Outcome {
    needScreen()?.let { return it }
    val s = phone.screen()!!
    val w = s.screenWidth; val h = s.screenHeight
    repeat(n.coerceIn(1, 15)) { i ->
        if (i > 0) still(550)
        val ok = when (dir) {
            "left" -> phone.swipe(w * 85 / 100, h / 2, w * 15 / 100, h / 2, 260)
            "right" -> phone.swipe(w * 15 / 100, h / 2, w * 85 / 100, h / 2, 260)
            "up" -> phone.swipe(w / 2, h * 75 / 100, w / 2, h * 25 / 100, 260)
            else -> phone.swipe(w / 2, h * 25 / 100, w / 2, h * 75 / 100, 260)
        }
        if (!ok) return Outcome.fail("Couldn't swipe")
    }
    return Outcome.done("Swiped $dir" + if (n > 1) " ×$n" else "")
}

/** Taps what [label] names. Scrolls to find it; "open X" ([soft]) may also open an app, a settings page or a search. */
internal fun Executor.tap(label: String, soft: Boolean): Outcome {
    if (label.isBlank()) return Outcome.fail("Tap what?")
    if (!soft || !phone.locked()) {
        needScreen()?.let { if (!soft) return it }
    }
    val unsafe = safeHere()
    val s = if (unsafe != null) null else look { called(it, label) != null } ?: phone.screen()
    if (s != null) {
        findAndPress(s, label)?.let { return it }
        if (!soft) {
            // Maybe it's further down (settings pages, long lists): look a few pages, then come back.
            var pages = 0
            while (pages < 3 && scrollOnce("down")) {
                pages++
                still(450)
                phone.screen()?.let { sc -> findAndPress(sc, label)?.let { return it } }
            }
            repeat(pages) { scrollOnce("up"); still(250) }
        }
    }
    if (!soft) return unsafe ?: Outcome.fail("Couldn't find \"$label\" on screen", "Say the words written on it, or \"show numbers\".")
    val words = ai.nexus.core.text.Words.normalize(label).map { it.w }
    directory.findApp(words)?.let { (app, conf) -> if (conf >= 0.8 && phone.openApp(app.pkg)) return Outcome.done("Opened ${app.label}") }
    ai.nexus.core.command.Vocab.lookup(ai.nexus.core.command.Kind.PAGE, words)?.let { return settingsPage(it) }
    return google(label)
}

/** What is called [label] on screen. "Messages" is often only a picture, called "Direct" or "Messenger". */
private fun called(s: ScreenSnapshot, label: String): UiNode? =
    Find.best(s, label, 0.75) { !it.password } ?: if (label.lowercase() == "messages") inboxButton(s) else null

private fun Executor.findAndPress(s: ScreenSnapshot, label: String): Outcome? {
    val n = called(s, label) ?: return null
    if (Find.isMoneyButton(n)) return Outcome.fail("Not that button", "Jarvis never taps pay or buy buttons.")
    return if (press(s, n)) Outcome.done("Tapped ${Find.names(n).firstOrNull()?.take(40) ?: label}") else null
}

internal fun Executor.tapNth(ord: Int): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val s = look { Find.items(it).size >= maxOf(ord, 1) } ?: phone.screen()!!
    val items = Find.items(s)
    if (items.isEmpty()) return Outcome.fail("No list on screen")
    val idx = if (ord > 0) ord - 1 else items.size + ord
    val item = items.getOrNull(idx) ?: return Outcome.fail("Only ${items.size} on screen")
    val t = Find.itemTarget(item)
    if (Find.isMoneyButton(t)) return Outcome.fail("Not that button", "Jarvis never taps pay or buy buttons.")
    if (!phone.click(t) && !phone.tap(t.bounds.centerX, t.bounds.centerY)) return Outcome.fail("Couldn't tap it")
    return Outcome.done("Opened the ${ordinalName(ord)} one", item.allText().take(60).ifBlank { null })
}

internal fun Executor.showNumbers(): Outcome {
    needScreen()?.let { return it }
    val list = Find.numberable(phone.screen()!!)
    if (list.isEmpty()) return Outcome.fail("Nothing to tap here")
    numbered = list
    phone.showNumbers(list)
    return Outcome.done("${list.size} numbers shown", "Say \"tap 3\", or just the number.")
}

internal fun Executor.tapNumber(n: Int): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val list = numbered.ifEmpty { Find.numberable(phone.screen()!!) }
    val node = list.getOrNull(n - 1) ?: return Outcome.fail("No number $n on screen", "Say \"show numbers\" first.")
    phone.hideNumbers()
    numbered = emptyList()
    if (Find.isMoneyButton(node)) return Outcome.fail("Not that button", "Jarvis never taps pay or buy buttons.")
    val ok = if (node.editable) phone.click(node) else phone.tap(node.bounds.centerX, node.bounds.centerY)
    return if (ok) Outcome.done("Tapped $n") else Outcome.fail("Couldn't tap $n")
}

internal fun Executor.longPress(label: String?): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val s = look { label.isNullOrBlank() || Find.best(it, label, 0.7) != null } ?: phone.screen()!!
    if (label.isNullOrBlank()) return if (phone.longTap(s.screenWidth / 2, s.screenHeight / 2)) Outcome.done("Long-pressed") else Outcome.fail("Couldn't press")
    val n = Find.best(s, label, 0.7) ?: return Outcome.fail("Couldn't find \"$label\" on screen")
    val t = Find.target(s, n)
    val ok = (t.longClickable && phone.longClick(t)) || phone.longTap(n.bounds.centerX, n.bounds.centerY)
    return if (ok) Outcome.done("Long-pressed ${Find.names(n).firstOrNull()?.take(30) ?: label}") else Outcome.fail("Couldn't press it")
}

internal fun Executor.doubleTap(label: String?): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val s = phone.screen()!!
    val n = label?.takeIf { it.isNotBlank() && it.lowercase() !in setOf("it", "this", "the screen", "screen", "photo", "picture", "post", "video", "reel", "image") }?.let { Find.best(s, it, 0.7) }
    val x = n?.bounds?.centerX ?: s.screenWidth / 2
    val y = n?.bounds?.centerY ?: s.screenHeight * 45 / 100
    return if (phone.doubleTap(x, y)) Outcome.done("Double-tapped") else Outcome.fail("Couldn't tap")
}

// ---------------------------------------------------------------- typing

/** The box to type into, tapping a search icon first when there's no box yet. */
internal fun Executor.field(openSearch: Boolean = false): UiNode? {
    look(patient = true) { Find.input(it) != null || openSearch && Find.searchButton(it) != null }?.let { s -> Find.input(s)?.let { return it } } ?: return null
    // Only a search icon so far: the box may be right behind it.
    if (phone.clock() - phone.movedAt < Executor.FILLING) waitFor(250) { Find.input(it) != null }?.let { return Find.input(it) }
    val s = phone.screen() ?: return null
    val btn = Find.searchButton(s) ?: return Find.input(s)
    press(s, btn)
    return waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) }
}

/** A box one step writes in: what it held before, what it holds now, and whose chat it is. */
internal class Writing(val before: String, var now: String = before, val to: String? = null, val opened: Boolean = false)

/** What a box really holds right now, without its hint. */
internal fun Executor.shown(f: UiNode): String = phone.fresh(f).let { n -> n.text?.takeIf { it != n.hintText } }.orEmpty()

/** What a box holds before a step writes in it. Right after Send it takes a moment until the box is empty. */
private fun Executor.heldBefore(f: UiNode): String {
    val t = shown(f)
    val (sent, at) = justSent ?: return t
    if (t.isBlank() || t != sent || phone.clock() - at > 1500) return t
    until(800) { shown(f) != t }
    return shown(f)
}

/**
 * Puts [text] into [f]. Most boxes take it as they are; some want to be tapped first. An app that is still drawing its
 * first screen shows boxes that take nothing yet, or puts new ones in their place: as long as it may be doing that,
 * [again] looks for the box once more, in the same app only.
 */
internal fun Executor.fill(f: UiNode, text: String, again: (ScreenSnapshot) -> UiNode? = { Find.input(it) }): Boolean {
    val until = filled(patient = true)
    val app = phone.screen()?.packageName
    var box = f
    var tapped = Long.MIN_VALUE / 2
    while (true) {
        if (phone.setText(box, text)) return true
        if (phone.clock() - tapped > 700) { tapped = phone.clock(); if (phone.click(box) && phone.setText(box, text)) return true }
        if (stopped() || phone.clock() >= until) return false
        phone.awaitChange(60)
        box = phone.screen()?.takeIf { it.packageName == app }?.let(again)?.takeIf { !it.password } ?: box
    }
}

/**
 * Writes [text] into the box on screen, after whatever was there before this step. While the owner is still talking
 * this runs again and again, and each time the longer text takes the place of the shorter one.
 */
internal fun Executor.write(text: String): Outcome? {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val f = field(openSearch = true) ?: return Outcome.fail("No text box on screen", "Tap a box first, or say \"search for …\".")
    if (f.password) return Outcome.fail("Not in password boxes", "Jarvis never types passwords or codes.")
    val w = writing.getOrPut(step) { Writing(heldBefore(f)) }
    val add = dictation(text)
    val full = if (w.before.isBlank()) add else w.before + (if (w.before.endsWith(" ") || w.before.endsWith("\n")) "" else " ") + add
    if (shown(f) == full) return null
    if (!fill(f, full)) return Outcome.fail("Couldn't type here")
    w.now = full
    return null
}

/** Spoken punctuation ("comma", "question mark", "new line") becomes the mark itself. */
private val emojiReplies = mapOf(
    "thumbs up" to "👍", "thumb up" to "👍", "like" to "👍", "heart" to "❤️", "red heart" to "❤️", "love" to "❤️", "smiley" to "🙂", "smile" to "🙂",
    "laughing" to "😂", "laugh" to "😂", "lol" to "😂", "crying laughing" to "😂", "ok hand" to "👌", "okay hand" to "👌", "folded hands" to "🙏",
    "namaste" to "🙏", "pray" to "🙏", "thank you hands" to "🙏", "fire" to "🔥", "clap" to "👏", "clapping" to "👏", "party" to "🎉",
    "sad" to "😢", "crying" to "😢", "wink" to "😉", "kiss" to "😘", "thinking" to "🤔", "hundred" to "💯", "100" to "💯", "angry" to "😠",
)

internal fun dictation(text: String): String {
    // A whole reply that is just an emoji's name: "a thumbs up", "heart emoji", "send a laughing emoji".
    val bare = text.trim().lowercase().removePrefix("a ").removePrefix("an ").removeSuffix(" emoji").removeSuffix(" emojis").removeSuffix(" sign").trim()
    emojiReplies[bare]?.let { if (text.trim().lowercase() != bare || bare in setOf("thumbs up", "folded hands", "ok hand", "red heart")) return it }
    var t = " " + text.trim() + " "
    val marks = listOf(" full stop" to ".", " period " to ". ", " comma" to ",", " question mark" to "?", " exclamation mark" to "!", " exclamation point" to "!",
        " new line " to "\n", " next line " to "\n", " colon" to ":", " smiley face" to " 🙂", " smiley" to " 🙂", " heart emoji" to " ❤️", " thumbs up emoji" to " 👍")
    for ((w, m) in marks) t = t.replace(Regex(Regex.escape(w) + "(?=\\s)", RegexOption.IGNORE_CASE), m)
    return t.trim().replace(Regex(" +([,.?!:])"), "$1")
}

internal fun Executor.type(text: String): Outcome {
    if (text.isBlank()) return Outcome.fail("Type what?")
    return write(text) ?: Outcome.done("Typed", dictation(text).take(60))
}

internal fun Executor.clearText(): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val f = field() ?: return Outcome.fail("No text box on screen")
    return if (phone.setText(f, "")) Outcome.done("Cleared") else Outcome.fail("Couldn't clear it")
}

internal fun Executor.deleteLast(char: Boolean, n: Int = 1): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val f = field() ?: return Outcome.fail("No text box on screen")
    val t = f.text?.takeIf { it != f.hintText } ?: return Outcome.done("Nothing to delete")
    val times = n.coerceIn(1, 50)
    var out = t
    if (char) out = t.dropLast(times)
    else repeat(times) { out = out.trimEnd().let { s -> s.substring(0, (s.lastIndexOfAny(charArrayOf(' ', '\n')) + 1).coerceAtLeast(0)) } }
    val what = if (char) (if (times > 1) "$times letters" else "the last letter") else (if (times > 1) "$times words" else "the last word")
    return if (phone.setText(f, out)) Outcome.done("Deleted $what") else Outcome.fail("Couldn't delete")
}

internal fun Executor.textOp(op: TextOp, done: String): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val f = field() ?: return Outcome.fail("No text box on screen")
    if (f.password) return Outcome.fail("Not in password boxes")
    if (op == TextOp.COPY || op == TextOp.CUT) phone.textOp(f, TextOp.SELECT_ALL)
    return if (phone.textOp(f, op)) Outcome.done(done) else Outcome.fail("Couldn't do that here")
}

internal fun Executor.copy(cmd: ai.nexus.core.command.Command): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val h = cmd.heard.lowercase()
    if (h.contains("link")) return copyLink()
    field()?.let { f -> if (!f.password) { phone.textOp(f, TextOp.SELECT_ALL); if (phone.textOp(f, TextOp.COPY)) return Outcome.done("Copied") } }
    // Text already selected: the selection bar has Copy.
    val copyLabels = listOf("Copy", "Copy text", "Copy message")
    if (pressLabel(copyLabels, 300)) return Outcome.done("Copied")
    // Long-press what's in the middle (a message, a paragraph) and copy it.
    val s = phone.screen()!!
    phone.longTap(s.screenWidth / 2, s.screenHeight / 2)
    return if (pressLabel(copyLabels, 2000)) Outcome.done("Copied") else { phone.global(Global.BACK); Outcome.fail("Nothing to copy here", "Select the text first.") }
}

private fun Executor.copyLink(): Outcome {
    val fg = phone.foreground()
    if (fg == Intents.CHROME) {
        phone.screen()?.let { s -> Find.byId(s, "url_bar", "location_bar_status", "search_box_text")?.let { press(s, it) } }
        val bar = waitFor(1500) { Find.input(it) != null }?.let { Find.input(it) }
        if (bar != null) { phone.textOp(bar, TextOp.SELECT_ALL); phone.textOp(bar, TextOp.COPY); phone.global(Global.BACK); return Outcome.done("Link copied") }
    }
    if (!pressLabel(listOf("Share", "Share link", "Share video", "Share post", "Send"), 1500)) return Outcome.fail("No link to copy here")
    return if (pressLabel(listOf("Copy link", "Copy", "Copy URL", "Copy Link", "Copy to clipboard"), 3000)) Outcome.done("Link copied") else Outcome.fail("Couldn't find Copy link")
}

internal fun Executor.cut(): Outcome = textOp(TextOp.CUT, "Cut")

internal fun Executor.enter(): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    field()?.let { f -> if (phone.textOp(f, TextOp.ENTER)) return Outcome.done("Done") }
    return if (pressLabel(listOf("Search", "Go", "Done", "Enter", "Submit", "Next", "OK", "Continue"), 500) { !it.editable && !Find.isMoneyButton(it) }) Outcome.done("Done") else Outcome.fail("Nothing to submit here")
}

internal fun Executor.sendNow(): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    // An app that was still starting may have begun its screen anew, without the words that were already in it.
    val typed = lastTyped()?.takeIf { it.isNotBlank() }
    fun gone(sc: ScreenSnapshot) = typed != null && Find.input(sc)?.let { !it.password && shown(it).isBlank() } == true
    // Send buttons often appear, or wake up, only once there is text in the box.
    var s = look { sendable(it) != null || gone(it) }
    if (s != null && gone(s)) { fill(Find.input(s)!!, typed!!); s = look { sendable(it) != null } }
    justSent = s?.let { Find.input(it) }?.let { shown(it) to phone.clock() }
    if (s != null && press(s, sendable(s)!!)) return Outcome.done("Sent")
    field()?.let { f -> if (phone.textOp(f, TextOp.ENTER)) return Outcome.done("Sent") }
    return Outcome.fail("No send button here")
}

internal fun sendable(s: ScreenSnapshot): UiNode? = Find.sendButton(s)?.takeIf { it.enabled && !Find.isMoneyButton(it) }

internal fun Executor.zoom(zoomIn: Boolean): Outcome {
    needScreen()?.let { return it }
    return if (phone.pinch(zoomIn)) Outcome.done(if (zoomIn) "Zoomed in" else "Zoomed out") else Outcome.fail("Couldn't zoom")
}

internal fun Executor.toggleLabel(label: String, onoff: String?): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    var s = look { Find.best(it, label, 0.72) != null } ?: phone.screen()!!
    var n = Find.best(s, label, 0.72)
    var pages = 0
    while (n == null && pages < 3 && scrollOnce("down")) { pages++; still(450); s = phone.screen() ?: break; n = Find.best(s, label, 0.72) }
    if (n == null) return Outcome.fail("Couldn't find \"$label\" on screen")
    val sw = Find.switchFor(s, listOf(Find.names(n).firstOrNull() ?: label)) ?: Find.target(s, n)
    val cur = Find.stateOf(s, sw) ?: Find.stateOf(s, n)
    val want = when (onoff) { "on" -> true; "off" -> false; else -> cur?.not() ?: true }
    val name = Find.names(n).firstOrNull()?.take(40) ?: label
    if (cur == want) return Outcome.done("$name is already ${if (want) "on" else "off"}")
    press(s, sw)
    return Outcome.done("$name ${if (want) "on" else "off"}")
}

/** "Next photo / reel / story / video": the right gesture for what's on screen. */
internal fun Executor.nextItem(heard: String, forward: Boolean): Outcome {
    val h = heard.lowercase()
    fun has(vararg w: String) = w.any { Regex("\\b$it\\b").containsMatchIn(h) }
    val fg = phone.foreground()
    if (has("song", "track", "gaana")) return track(forward)
    needScreen()?.let { return it }
    val s = phone.screen()!!
    val w = s.screenWidth; val hh = s.screenHeight
    val ok = when {
        has("story", "stories", "status") -> phone.tap(if (forward) w * 92 / 100 else w * 8 / 100, hh / 2)
        has("reel", "reels", "short", "shorts") || (has("video") && fg in verticalVideoApps) ->
            if (forward) phone.swipe(w / 2, hh * 78 / 100, w / 2, hh * 22 / 100, 250) else phone.swipe(w / 2, hh * 22 / 100, w / 2, hh * 78 / 100, 250)
        has("video", "episode") && fg == Intents.YOUTUBE -> return youtubeNext(forward)
        has("post", "tweet", "article", "chat", "message", "email", "result", "item") -> scrollOnce(if (forward) "down" else "up")
        else -> if (forward) phone.swipe(w * 85 / 100, hh / 2, w * 15 / 100, hh / 2, 250) else phone.swipe(w * 15 / 100, hh / 2, w * 85 / 100, hh / 2, 250)
    }
    return if (ok) Outcome.done(if (forward) "Next" else "Previous") else Outcome.fail("Couldn't move")
}

internal val verticalVideoApps = setOf(
    Intents.INSTAGRAM, "com.snapchat.android", "in.mohalla.video", "com.eterno.shortvideos", "com.ss.android.ugc.trill",
    "com.zhiliaoapp.musically", "com.next.innovation.takatak", "com.roposo.android", "com.facebook.katana",
)

private fun Executor.youtubeNext(forward: Boolean): Outcome {
    val labels = if (forward) listOf("Next video", "Next", "Play next video") else listOf("Previous video", "Previous", "Play previous video")
    if (pressLabel(labels, 300)) return Outcome.done(if (forward) "Next video" else "Previous video")
    // Controls hide after a moment: tap the player to show them, then press.
    val s = phone.screen() ?: return Outcome.fail("Couldn't move")
    phone.tap(s.screenWidth / 2, s.screenHeight / 7)
    if (pressLabel(labels, 1200)) return Outcome.done(if (forward) "Next video" else "Previous video")
    phone.media(if (forward) MediaCmd.NEXT else MediaCmd.PREVIOUS)
    return Outcome.done(if (forward) "Next" else "Previous")
}

// ---------------------------------------------------------------- app buttons

private class Btn(
    val done: String, val labels: List<String>, val ids: List<String>, val already: List<String> = emptyList(), val alreadyText: String = "",
    /** Pressed after the button when the app asks to confirm. */
    val then: List<String> = emptyList(), val what: String? = null,
)

private val buttons = mapOf(
    "like" to Btn("Liked", listOf("Like", "Like this video", "Like this post", "Like this reel", "Like this comment", "Like button", "I like this", "Love"),
        listOf("like_button", "row_feed_button_like", "button_like", "like_icon", "like", "reel_viewer_like_button", "toolbar_like_button", "likeButton"),
        listOf("Unlike", "Liked", "You liked this", "Remove like"), "Already liked"),
    "dislike" to Btn("Disliked", listOf("Dislike", "Dislike this video", "I dislike this"), listOf("dislike_button")),
    "subscribe" to Btn("Subscribed", listOf("Subscribe", "Subscribe to"), listOf("subscribe_button", "subscribe_button_text"), listOf("Subscribed", "Unsubscribe"), "Already subscribed"),
    "unsubscribe" to Btn("Unsubscribed", listOf("Subscribed", "Unsubscribe"), listOf("subscribe_button")),
    "follow" to Btn("Following", listOf("Follow", "Follow back"), listOf("profile_header_follow_button", "follow_button", "inline_follow_button"), listOf("Following", "Requested", "Unfollow"), "Already following"),
    "unfollow" to Btn("Unfollowed", listOf("Following", "Unfollow"), listOf("profile_header_follow_button", "follow_button")),
    "save" to Btn("Saved", listOf("Save", "Save post", "Add to saved", "Bookmark", "Save to playlist", "Save to Watch later", "Save video"),
        listOf("row_feed_button_save", "save_button", "save", "bookmark_button"), listOf("Remove from saved", "Saved", "Unsave"), "Already saved"),
    "download" to Btn("Downloading", listOf("Download", "Download video", "Download this video", "Offline", "Save offline"), listOf("download_button", "offline_button", "download")),
    "skipad" to Btn("Skipped the ad", listOf("Skip ad", "Skip ads", "Skip Ad", "Skip", "Skip trial", "Skip video"), listOf("skip_ad_button", "ad_skip_button", "skip_button", "modern_skip_ad_text", "skip_ad_button_text")),
    "fullscreen" to Btn("Full screen", listOf("Full screen", "Enter full screen", "Fullscreen", "Exit full screen", "Full Screen"), listOf("fullscreen_button", "full_screen_button", "fullscreen")),
    "captions" to Btn("Captions switched", listOf("Captions", "Turn on captions", "Turn off captions", "Subtitles", "CC", "Closed captions", "Subtitles/closed captions"), listOf("captions_button", "subtitle_button", "cc_button")),
    "repost" to Btn("Reposted", listOf("Repost", "Retweet", "Reshare"), listOf("retweet", "repost_button")),
    "flipcam" to Btn("Switched camera", listOf("Switch camera", "Flip camera", "Switch to front camera", "Switch to rear camera", "Switch to back camera", "Switch front and back cameras", "Switch lens", "Camera switch"),
        listOf("camera_switch", "switch_camera", "toggle_camera", "front_back_switcher", "camera_toggle", "switch_camera_button"), what = "switch camera"),
    "delete" to Btn("Deleted", listOf("Delete", "Move to trash", "Move to bin", "Trash", "Bin", "Delete photo", "Delete video"), listOf("delete", "trash", "delete_button", "trash_button"),
        then = listOf("Move to trash", "Move to bin", "Delete", "OK", "Allow", "Delete permanently")),
    "edit" to Btn("Editing", listOf("Edit", "Edit photo", "Edit video", "Crop", "Crop & rotate", "Editor"), listOf("edit", "edit_button", "editor_button")),
    "wallpaper" to Btn("Wallpaper set", listOf("Set as wallpaper", "Use as wallpaper", "Set as", "Use as", "Wallpaper"), listOf("set_as", "use_as", "wallpaper"),
        then = listOf("Home screen and lock screen", "Home and lock screens", "Both", "Set wallpaper", "Wallpaper", "Apply", "Done"), what = "set-as-wallpaper"),
    "addlist" to Btn("Added to your playlist", listOf("Add to playlist", "Save to playlist", "Add to library", "Add to Liked Songs", "Add to liked songs", "Save to library", "Save"),
        listOf("add_to_playlist", "save_to_playlist", "add_to_library", "like_button")),
)

internal fun Executor.button(key: String, onoff: String?): Outcome {
    val b = buttons[key] ?: return tap(key, soft = false)
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    fun find(s: ScreenSnapshot): UiNode? = Find.byId(s, *b.ids.toTypedArray())?.takeIf { n -> b.already.none { a -> Find.names(n).any { Find.norm(it).startsWith(Find.norm(a)) } } }
        ?: Find.byLabels(s, b.labels) { !it.editable }
    var s = look { sc -> find(sc) != null || b.already.isNotEmpty() && Find.byLabels(sc, b.already) != null } ?: phone.screen()!!
    if (b.already.isNotEmpty() && onoff != "off") {
        val done = Find.byLabels(s, b.already)
        val likeNode = Find.byId(s, *b.ids.toTypedArray())
        if (done != null || (likeNode != null && (likeNode.selected || likeNode.checked) && key == "like")) return Outcome.done(b.alreadyText)
    }
    var n = find(s)
    if (n == null && key in setOf("fullscreen", "captions", "skipad")) {
        // Video controls hide: tap the player to show them.
        phone.tap(s.screenWidth / 2, s.screenHeight / 7)
        s = waitFor(1200) { find(it) != null } ?: s
        n = find(s)
    }
    if (n == null && key == "like" && phone.foreground() in verticalVideoApps) {
        phone.doubleTap(s.screenWidth / 2, s.screenHeight * 45 / 100)
        return Outcome.done("Liked")
    }
    if (n == null) return Outcome.fail("No ${b.what ?: key.replace("skipad", "skip ad")} button here")
    press(s, n)
    if (key == "unsubscribe" || key == "unfollow") pressLabel(listOf("Unsubscribe", "Unfollow"), 1500)
    // Some buttons ask once more: "Move to trash?", "Set wallpaper on…".
    if (b.then.isNotEmpty() && !pressLabel(b.then, 1500) { !it.editable } && key == "wallpaper") return Outcome.done("Pick where to set it")
    return Outcome.done(b.done)
}

internal fun Executor.comment(text: String): Outcome {
    if (text.isBlank()) return Outcome.fail("Comment what?")
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    var s = phone.screen()!!
    if (Find.input(s) == null) {
        val open = Find.byId(s, "row_feed_button_comment", "comments_button", "comment_button", "comment", "engagement_panel_comments")
            ?: Find.byLabels(s, listOf("Comment", "Comments", "Add a comment", "Add comment", "Write a comment", "Reply")) { !it.editable }
            ?: return Outcome.fail("No comments here")
        press(s, open)
        s = waitFor(3000) { Find.input(it) != null || Find.byLabels(it, listOf("Add a comment", "Add a comment…", "Add comment", "Write a comment")) != null } ?: return Outcome.fail("Couldn't open comments")
        if (Find.input(s) == null) {
            Find.byLabels(s, listOf("Add a comment", "Add a comment…", "Add comment", "Write a comment"))?.let { press(s, it) }
            s = waitFor(2000) { Find.input(it) != null } ?: return Outcome.fail("Couldn't open the comment box")
        }
    }
    val box = Find.input(s)!!
    fill(box, dictation(text))
    if (!confirm("Posting your comment", text)) { phone.setText(box, ""); return Outcome.done("Cancelled") }
    val post = waitFor(1500) { Find.byLabels(it, listOf("Post", "Send", "Comment", "Reply", "Publish")) { n -> !n.editable } != null || Find.sendButton(it) != null }
        ?: return Outcome.fail("Couldn't find Post")
    val btn = Find.byLabels(post, listOf("Post", "Send", "Comment", "Reply", "Publish")) { !it.editable } ?: Find.sendButton(post)!!
    press(post, btn)
    return Outcome.done("Commented", text)
}
