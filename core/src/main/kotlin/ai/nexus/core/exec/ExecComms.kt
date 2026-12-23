package ai.nexus.core.exec

import ai.nexus.core.command.Command
import ai.nexus.core.command.ContactInfo
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import java.util.Locale

// Calls and messages. Anything that reaches another person gets the confirm window first (tap to cancel).

/** OTPs, bank and card messages: never shown, never read out, never forwarded. */
object Privacy {
    private val codeWords = Regex("""\b(otp|one[- ]time|verification code|security code|passcode|login code|auth(entication)? code|cvv|pin)\b""", RegexOption.IGNORE_CASE)
    private val moneyWords = Regex("""\b(debited|credited|a/c|acct|account no|avl bal|available balance|upi|neft|imps|rtgs|txn|transaction|card ending|statement|emi|loan)\b""", RegexOption.IGNORE_CASE)
    private val bankSender = Regex("""^[A-Z]{2}-[A-Z0-9]{3,8}$""")

    private val codes = Regex("""\b(otp|one[- ]time (password|code|pin)|verification code|security code|login code|cvv|(upi|atm|card|bank) pin)\b""", RegexOption.IGNORE_CASE)

    /** A code that must not leave the phone, not even when its owner is asked to pass it on. */
    fun secret(text: String): Boolean = codes.containsMatchIn(text) && Regex("""\d[\d ]{2,}|(\b(zero|one|two|three|four|five|six|seven|eight|nine)\b\W*){3,}""", RegexOption.IGNORE_CASE).containsMatchIn(text)

    fun sensitive(title: String?, text: String?): Boolean {
        val t = "${title.orEmpty()} ${text.orEmpty()}"
        return codeWords.containsMatchIn(t) || moneyWords.containsMatchIn(t) || bankSender.matches(title.orEmpty().trim()) ||
            Regex("""\b\d{4,8}\b""").containsMatchIn(text.orEmpty()) && Regex("""\b(code|otp|is your)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text.orEmpty())
    }
}

internal val chatApps = setOf(
    Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS, Intents.TELEGRAM, "org.telegram.messenger.web", Intents.INSTAGRAM, "com.facebook.orca",
    "org.thoughtcrime.securesms", "com.snapchat.android", "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging",
    "com.discord", "com.linkedin.android",
)

private fun numberOf(c: ContactInfo): String? = c.numbers.firstOrNull()

// ================================================================== calls

internal fun Executor.call(cmd: Command, speaker: Boolean): Outcome {
    val c = person(cmd, Executor.Need.CALL) ?: return Outcome.fail("Call who?")
    val number = numberOf(c) ?: return Outcome.fail("No number for ${c.name}", "They aren't in your contacts.")
    if (!confirm("Calling ${c.name}" + if (speaker) " on speaker" else "", number.takeIf { it != c.name })) return Outcome.done("Cancelled")
    if (phone.call(number, speaker)) return Outcome.done("Calling ${c.name}" + if (speaker) " on speaker" else "")
    return started(Intents.dial(number), "Ready to call ${c.name}", "Allow Jarvis to make calls in Setup, or tap call.")
}

internal fun Executor.callLast(incoming: Boolean): Outcome {
    val number = phone.lastCallNumber(incoming) ?: return Outcome.fail("No recent calls", if (!phone.has(Perm.CALL_LOG)) "Allow call history for Jarvis in Setup." else null)
    val name = directory.findContacts(listOf(number)).firstOrNull()?.first?.name?.takeIf { it != number } ?: number
    if (!confirm("Calling $name", number.takeIf { it != name })) return Outcome.done("Cancelled")
    return if (phone.call(number)) Outcome.done("Calling $name") else started(Intents.dial(number), "Ready to call $name", "Tap call.")
}

internal fun Executor.whatsappCall(cmd: Command, video: Boolean): Outcome {
    val c = person(cmd, Executor.Need.WHATSAPP) ?: return Outcome.fail("Call who?")
    val what = if (video) "Video calling" else "WhatsApp calling"
    val wa = installedFirst(listOf(Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS))
    if (wa == null) {
        val number = numberOf(c) ?: return Outcome.fail("WhatsApp isn't installed")
        if (!confirm("Calling ${c.name}", null)) return Outcome.done("Cancelled")
        return if (phone.call(number)) Outcome.done("Calling ${c.name}", "WhatsApp isn't installed.") else Outcome.fail("Couldn't call ${c.name}")
    }
    if (!confirm("$what ${c.name}", null)) return Outcome.done("Cancelled")
    if ((c.whatsapp != null || c.numbers.isNotEmpty()) && phone.whatsappCall(c.name, listOfNotNull(c.whatsapp) + c.numbers, video)) return Outcome.done("$what ${c.name}")
    needScreen()?.let { return it }
    val s = openWhatsAppChat(c, wa, null) ?: return Outcome.fail("Couldn't find ${c.name} on WhatsApp")
    if (notOnWhatsApp(s)) { phone.global(Global.BACK); return Outcome.fail("${c.name} isn't on WhatsApp") }
    val labels = if (video) listOf("Video call", "Video Call", "Start video call") else listOf("Voice call", "Audio call", "Call", "Start voice call")
    if (!pressLabel(labels, 2500)) return Outcome.fail("Couldn't find the call button")
    // WhatsApp sometimes asks "Start voice call?"
    fun ask(sc: ScreenSnapshot) = Find.byLabels(sc, listOf("Call", "Start call", "Video call", "Voice call", "OK")) { !it.editable && it.bounds.top > sc.screenHeight / 3 }.takeIf { sc.packageName == wa }
    waitFor(700) { ask(it) != null }?.let { sc -> press(sc, ask(sc)!!) }
    return Outcome.done("$what ${c.name}")
}

internal fun Executor.answer(): Outcome {
    if (phone.callState() != CallState.RINGING) return Outcome.fail("No call ringing")
    if (phone.answer()) return Outcome.done("Answered")
    return if (pressLabel(listOf("Answer", "Accept", "Pick up", "Swipe up to answer"), 1200)) Outcome.done("Answered") else Outcome.fail("Couldn't answer", "Allow Jarvis to manage calls in Setup.")
}

internal fun Executor.reject(): Outcome {
    if (phone.callState() == CallState.IDLE) return Outcome.fail("No call ringing")
    declined = Executor.Declined(phone.clock(), phone.lastCallAt())
    if (phone.endCall()) return Outcome.done("Declined")
    return if (pressLabel(listOf("Decline", "Reject", "Dismiss", "Swipe down to reject"), 1200)) Outcome.done("Declined") else Outcome.fail("Couldn't decline", "Allow Jarvis to manage calls in Setup.")
}

internal fun Executor.hangUp(): Outcome {
    if (phone.callState() == CallState.IDLE) return Outcome.fail("No call right now")
    if (phone.callState() == CallState.RINGING) declined = Executor.Declined(phone.clock(), phone.lastCallAt())
    if (phone.endCall()) return Outcome.done("Call ended")
    return if (pressLabel(listOf("End call", "Hang up", "End", "Leave call"), 1200)) Outcome.done("Call ended") else Outcome.fail("Couldn't hang up", "Allow Jarvis to manage calls in Setup.")
}

/** Flips a button on the in-call screen when it shows its state, else asks the system. */
private fun Executor.callButton(labels: List<String>, want: Boolean, api: () -> Boolean, name: String): Outcome {
    if (phone.callState() == CallState.IDLE) return Outcome.fail("No call right now")
    val s = phone.screen()
    val n = s?.let { Find.byLabels(it, labels) }
    if (s != null && n != null) {
        val cur = Find.stateOf(s, n)
        if (cur == want) return Outcome.done("$name already ${if (want) "on" else "off"}")
        if (cur != null && press(s, n)) return Outcome.done("$name ${if (want) "on" else "off"}")
    }
    if (api()) return Outcome.done("$name ${if (want) "on" else "off"}")
    if (s != null && n != null && press(s, n)) return Outcome.done("$name switched")
    return Outcome.fail("Couldn't switch $name")
}

internal fun Executor.speaker(on: Boolean): Outcome =
    callButton(listOf("Speaker", "Speakerphone", "Loudspeaker", "Speaker on", "Audio"), on, { phone.speakerphone(on) }, "Speaker")

internal fun Executor.mic(on: Boolean): Outcome {
    // The in-call "Mute" button is ON when the mic is OFF.
    val r = callButton(listOf("Mute", "Mute microphone", "Microphone", "Unmute"), !on, { phone.micMute(!on) }, "Mute")
    return if (r.ok) Outcome.done(if (on) "Mic on" else "Mic muted") else r
}

// ================================================================== messages

internal fun notOnWhatsApp(s: ScreenSnapshot): Boolean =
    s.containsText("isn't on WhatsApp") || s.containsText("is not on WhatsApp") || s.containsText("not on WhatsApp") || s.containsText("Invite to WhatsApp")

private fun chatBox(s: ScreenSnapshot): UiNode? =
    Find.byId(s, "entry", "compose_message_text", "row_thread_composer_edittext", "messageEditText", "chat_edit_text", "message_input", "compose_text", "embedded_text_editor")
        ?: Find.input(s)?.takeIf { !Find.isSearchBox(it) && it.bounds.top > s.screenHeight / 2 }

/** A conversation is open with a box to write in. */
internal fun isChatScreen(s: ScreenSnapshot): Boolean = chatBox(s) != null && (s.packageName in chatApps || Find.byId(s, "entry") != null)

/** Whose chat is open, as the app writes it at the top. */
private fun chatWith(s: ScreenSnapshot): String? =
    Find.byId(s, "conversation_contact_name", "toolbar_title", "thread_title", "header_title", "conversation_title")?.let { Find.names(it).firstOrNull() }

private fun tail(number: String) = number.filter { it.isDigit() }.takeLast(10)

/** The chat on screen is [c]'s: its title is their name, another name saved for the same number, or the number itself. */
private fun Executor.isChatOf(s: ScreenSnapshot, c: ContactInfo): Boolean {
    val top = chatWith(s) ?: return false
    val mine = (c.numbers + listOfNotNull(c.whatsapp)).map { tail(it) }.filter { it.length >= 8 }
    if (tail(top) in mine) return true
    val names = world.contacts().filter { o -> o.numbers.any { tail(it) in mine } }.map { it.name } + c.name
    return names.any { Find.norm(it).isNotEmpty() && Find.norm(it) == Find.norm(top) }
}

/**
 * Opens [c]'s WhatsApp chat (by number when we have one, else by searching their name) with [text] typed in, and comes
 * back only once that chat is really the one on screen. A chat that merely happened to be open never counts.
 */
internal fun Executor.openWhatsAppChat(c: ContactInfo, wa: String, text: String?): ScreenSnapshot? {
    val now = phone.screen()?.takeIf { it.packageName == wa && chatBox(it) != null }
    // Two people with one name look the same from here, so for them the number has to decide.
    if (now != null && isChatOf(now, c) && world.contacts().count { Find.norm(it.name) == Find.norm(c.name) } <= 1) return now
    val num = c.whatsapp ?: numberOf(c)?.let { Intents.waNumber(it) } ?: return chatInApp(wa, c.name)
    val old = now?.let { chatWith(it) }
    val url = "https://api.whatsapp.com/send?phone=$num" + (text?.let { "&text=" + Intents.encPlus(it) } ?: "")
    if (!phone.start(Intents.view(url, wa))) return chatInApp(wa, c.name)
    val from = phone.clock()
    val unsaved = c.name.none { it.isLetter() }
    return waitFor(8000) { s ->
        if (s.packageName != wa) return@waitFor false
        if (notOnWhatsApp(s)) return@waitFor true
        val box = chatBox(s) ?: return@waitFor false
        val top = chatWith(s)
        isChatOf(s, c) ||
            // The link itself typed the words, and the title is not the one from before.
            text != null && shown(box).trim() == text.trim() && (top == null || top != old) ||
            // A number nobody saved can show up under a business's own name.
            unsaved && top != old && phone.clock() - from > 800
    }.also { if (it != null) phone.landed(true) }
}

/** The way to the messages inside an app that is about something else, like Instagram. */
internal fun inboxButton(s: ScreenSnapshot): UiNode? =
    Find.byId(s, "action_bar_inbox_button", "direct_tab", "inbox_button") ?: Find.byLabels(s, listOf("Messenger", "Direct", "Messages", "Message", "Direct messages", "Messaging", "Inbox", "Chat", "Chats")) { !it.editable }

/** Opens a chat in any messaging app the way you would: search the name, tap the right row. */
internal fun Executor.chatInApp(pkg: String, name: String): ScreenSnapshot? {
    fun open(s: ScreenSnapshot) = isChatScreen(s) && chatWith(s)?.let { Find.norm(it) == Find.norm(name) } == true
    if ((phone.coming != null || phone.foreground() != pkg) && !phone.openApp(pkg)) return null
    if (needScreen() != null) return null
    if (pkg == Intents.INSTAGRAM) look { open(it) || inboxButton(it) != null }?.let { s -> if (open(s)) return s; press(s, inboxButton(s)!!); still(900, quiet = 200) }
    // Someone else's chat is open: its list is one step back.
    phone.screen()?.let { s -> if (isChatScreen(s) && !open(s) && Find.searchBox(s) == null) { phone.global(Global.BACK); still(500) } }
    val s = look { open(it) || Find.searchBox(it) != null || Find.searchButton(it) != null } ?: return null
    if (open(s)) return s
    var box = Find.searchBox(s)
    if (box == null) {
        press(s, Find.searchButton(s)!!)
        box = waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) } ?: return null
    }
    if (!fill(box, name)) return null
    var row: UiNode? = null
    val r = waitFor(3500) { sc -> resultRow(sc, name).also { row = it } != null } ?: return null
    press(r, row!!)
    return waitFor(4500) { sc -> sc.packageName == pkg && chatBox(sc)?.let { !Find.isSearchBox(it) } == true }
}

internal fun resultRow(s: ScreenSnapshot, name: String): UiNode? {
    val box = s.nodes.firstOrNull { it.editable && it.focused } ?: Find.input(s)
    val below = box?.bounds?.bottom ?: 0
    return s.nodes.filter { n -> !n.editable && Find.onScreen(s, n) && n.bounds.top >= below - 4 && Find.names(n).isNotEmpty() }
        .map { it to Find.score(it, name) }.filter { it.second >= 0.75 }
        .sortedWith(compareByDescending<Pair<UiNode, Double>> { it.second }.thenBy { it.first.bounds.top })
        .firstOrNull()?.first
}

/** Presses Send as soon as it can be pressed: most apps show it only once there is something to send. */
internal fun Executor.pressSend(ms: Long = 2500): Boolean {
    val s = waitFor(ms) { sendable(it) != null } ?: return false
    return press(s, sendable(s)!!)
}

/** Presses Send and watches the words leave the box. */
private fun Executor.send(): Boolean {
    if (!pressSend()) return false
    fun gone(s: ScreenSnapshot) = chatBox(s)?.let { shown(it).isBlank() } ?: true
    return waitFor(1500) { gone(it) } != null || pressSend(200) && waitFor(1500) { gone(it) } != null
}

/** A message being spoken: the right chat opens at once and the words appear in it. Only [message] sends them. */
internal fun Executor.draftMessage(cmd: Command) {
    val text = cmd.text("text")?.let { dictation(it) }?.takeIf { it.isNotBlank() } ?: return
    val app = cmd.key("msgapp") ?: settings.messagingApp
    val wa = whatsappFor(app) ?: return
    val c = person(cmd, Executor.Need.WHATSAPP, ask = false) ?: return
    if (needScreen() != null) return
    val s = openWhatsAppChat(c, wa, null) ?: return
    val box = chatBox(s)?.takeIf { !notOnWhatsApp(s) } ?: return
    writeInto(s, box, text, c.name)
}

/** The answer appears in the open chat while it is being said. */
internal fun Executor.draftReply(raw: String) {
    if ((phone.coming?.pkg ?: phone.foreground()) !in chatApps || needScreen() != null || safeHere() != null) return
    val s = look { isChatScreen(it) } ?: return
    writeInto(s, chatBox(s)!!, dictation(raw), null)
}

private fun Executor.writeInto(s: ScreenSnapshot, box: UiNode, text: String, to: String?) {
    val w = writing[step]?.takeIf { it.to == to } ?: Writing(shown(box), to = to, opened = to != null).also { writing[step] = it }
    if (shown(box) != text && fillChat(s, box, text)) w.now = text
}

/** Like [fill], but never in another chat than the one on [s]. */
private fun Executor.fillChat(s: ScreenSnapshot, box: UiNode, text: String): Boolean = fill(box, text) { sc -> chatBox(sc)?.takeIf { chatWith(sc) == chatWith(s) } }

private fun Executor.whatsappFor(app: String): String? = when (app) {
    "whatsapp" -> installedFirst(listOf(Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS))
    "w4b" -> installedFirst(listOf(Intents.WHATSAPP_BUSINESS))
    else -> null
}

internal fun Executor.message(cmd: Command): Outcome {
    val raw = cmd.text("text") ?: return openChat(cmd)
    val text = dictation(raw)
    if (Privacy.secret(text)) return Outcome.fail("Codes stay with you", "Jarvis never passes on OTPs or PINs.")
    val app = cmd.key("msgapp") ?: settings.messagingApp
    if (app == "email") return email(cmd)
    val c = person(cmd, if (app == "sms") Executor.Need.SMS else Executor.Need.WHATSAPP) ?: return Outcome.fail("Message who?")
    return when (app) {
        "sms" -> sms(c, text, confirmFirst = true)
        "whatsapp", "w4b" -> whatsappSend(c, text, app)
        else -> appSend(app, c, text)
    }
}

internal fun Executor.sms(c: ContactInfo, text: String, confirmFirst: Boolean): Outcome {
    val number = numberOf(c) ?: return Outcome.fail("No number for ${c.name}")
    if (confirmFirst && !confirm("Text to ${c.name}", text)) return Outcome.done("Cancelled")
    if (phone.has(Perm.SMS) && phone.sendSms(number, text)) return Outcome.done("Texted ${c.name}", text)
    needScreen()?.let { return it }
    if (!phone.start(Intents.sms(number, text))) return Outcome.fail("Couldn't open messages")
    needScreen()?.let { return it }
    if (!send()) return Outcome.done("Message ready", "Tap send.")
    backToStart()
    return Outcome.done("Texted ${c.name}", text)
}

internal fun Executor.whatsappSend(c: ContactInfo, text: String, app: String): Outcome {
    val wa = whatsappFor(app)
        ?: return if (numberOf(c) != null) sms(c, text, confirmFirst = true) else Outcome.fail("WhatsApp isn't installed")
    if (!confirm("WhatsApp to ${c.name}", text)) { drop(step); return Outcome.done("Cancelled") }
    if (phone.locked()) {
        // Phone in your pocket: answer through their latest notification - no unlocking, nothing on screen.
        phone.notices().firstOrNull { it.canReply && it.pkg == wa && it.title.contains(c.name, ignoreCase = true) }?.let { n ->
            if (phone.reply(n, text)) return Outcome.done("Sent to ${c.name}", text)
        }
    }
    needScreen()?.let { return it }
    val s = openWhatsAppChat(c, wa, text) ?: return Outcome.fail("Couldn't find ${c.name} on WhatsApp")
    if (notOnWhatsApp(s)) {
        Find.byLabels(s, listOf("OK", "Cancel"))?.let { press(s, it) } ?: phone.global(Global.BACK)
        return if (numberOf(c) != null) sms(c, text, confirmFirst = false).let { if (it.ok) Outcome.done("Texted ${c.name}", "Not on WhatsApp, so sent as SMS.") else it } else Outcome.fail("${c.name} isn't on WhatsApp")
    }
    val box = chatBox(s) ?: return Outcome.fail("Couldn't open the chat")
    if (shown(box).trim() != text.trim() && !fillChat(s, box, text)) return Outcome.fail("Couldn't type in WhatsApp")
    if (!send()) return Outcome.fail("Couldn't press Send", "The message is typed: tap send.")
    backToStart()
    return Outcome.done("Sent to ${c.name}", text)
}

private fun Executor.appSend(app: String, c: ContactInfo, text: String): Outcome {
    val pkg = installedFirst(Intents.messagingApps[app] ?: emptyList()) ?: return Outcome.fail("${cap(app)} isn't installed")
    val label = appLabel(pkg)
    if (!confirm("$label to ${c.name}", text)) return Outcome.done("Cancelled")
    needScreen()?.let { return it }
    val s = chatInApp(pkg, c.name) ?: return Outcome.fail("Couldn't find ${c.name} in $label")
    val box = chatBox(s) ?: return Outcome.fail("Couldn't open the chat")
    if (!fillChat(s, box, text)) return Outcome.fail("Couldn't type in $label")
    if (!send()) return Outcome.fail("Couldn't press Send", "The message is typed: tap send.")
    backToStart()
    return Outcome.done("Sent to ${c.name} on $label", text)
}

internal fun Executor.openChat(cmd: Command): Outcome {
    val app = cmd.key("msgapp") ?: settings.messagingApp
    if (!cmd.has("contact")) {
        // "Send a message" with no name: open the messaging app to pick someone.
        val pkg = (if (app == "sms") world.defaultApp("sms") else null) ?: installedFirst(Intents.messagingApps[app] ?: emptyList())
            ?: return Outcome.fail("Message who?")
        return if (phone.openApp(pkg)) Outcome.done(appLabel(pkg), "Say \"message <name> …\" to send straight away.") else Outcome.fail("Couldn't open ${appLabel(pkg)}")
    }
    val c = person(cmd, if (app == "sms") Executor.Need.SMS else Executor.Need.WHATSAPP) ?: return Outcome.fail("Whose chat?")
    needScreen()?.let { return it }
    return when (app) {
        "sms" -> numberOf(c)?.let { started(Intents.sms(it), "Chat with ${c.name}") } ?: Outcome.fail("No number for ${c.name}")
        "whatsapp", "w4b" -> {
            val wa = installedFirst(listOf(Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS)) ?: return Outcome.fail("WhatsApp isn't installed")
            val s = openWhatsAppChat(c, wa, null) ?: return Outcome.fail("Couldn't find ${c.name} on WhatsApp")
            if (notOnWhatsApp(s)) Outcome.fail("${c.name} isn't on WhatsApp") else Outcome.done("Chat with ${c.name}")
        }
        else -> {
            val pkg = installedFirst(Intents.messagingApps[app] ?: emptyList()) ?: return Outcome.fail("${cap(app)} isn't installed")
            if (chatInApp(pkg, c.name) != null) Outcome.done("Chat with ${c.name}") else Outcome.fail("Couldn't find ${c.name} in ${appLabel(pkg)}")
        }
    }
}

private fun sender(n: Notice): String = n.title.substringBefore(" (").substringAfterLast(": ").trim().ifEmpty { "them" }

internal fun Executor.reply(raw: String, cmd: Command?, onlyHere: Boolean = false): Outcome {
    if (raw.isBlank()) return Outcome.fail("Reply what?")
    val text = dictation(raw)
    val who = cmd?.let { person(it, Executor.Need.ANY) }
    // 1. A conversation open on screen.
    if (who == null && !phone.locked() && needScreen() == null) {
        val s = if (phone.foreground() in chatApps) look { isChatScreen(it) } else phone.screen()?.takeIf { isChatScreen(it) }
        if (s != null && safeHere() == null) {
            val name = chatWith(s)
            if (!confirm("Reply" + (name?.let { " to $it" } ?: ""), text)) { drop(step); return Outcome.done("Cancelled") }
            val box = chatBox(s)!!
            if (shown(box) != text && !fillChat(s, box, text)) return Outcome.fail("Couldn't type here")
            return if (send()) Outcome.done("Replied" + (name?.let { " to $it" } ?: ""), text) else Outcome.fail("Couldn't press Send", "The message is typed: tap send.")
        }
    }
    if (onlyHere) return Outcome.fail("Send it to whom?", "Say the name, or open the chat first.")
    // 2. The latest message notification that has a reply box: works with the phone in your pocket.
    val notes = phone.notices().filter { it.isMessage && it.canReply && !Privacy.sensitive(it.title, it.text) }
    val n = if (who != null) notes.firstOrNull { Find.textScore(Find.norm(who.name).split(' '), it.title) >= 0.7 || Find.textScore(Find.norm(who.name).split(' ').take(1), it.title) >= 0.9 } else notes.firstOrNull()
    if (n != null) {
        if (!confirm("Reply to ${sender(n)}", text)) return Outcome.done("Cancelled")
        return if (phone.reply(n, text)) Outcome.done("Replied to ${sender(n)}", text) else Outcome.fail("Couldn't reply to ${sender(n)}")
    }
    // 3. Someone named but no message from them waiting: send a fresh one.
    if (cmd != null && who != null) return message(cmd)
    return Outcome.fail("No message to reply to", "Open the chat, or say \"reply to Rahul saying …\".")
}

internal fun Executor.sendPhoto(cmd: Command): Outcome {
    val c = person(cmd, Executor.Need.WHATSAPP) ?: return Outcome.fail("Send it to whom?")
    val kind = cmd.text("media") ?: "photo"
    val uri = newest(kind) ?: return if (!phone.has(Perm.MEDIA_FILES)) Outcome.fail("Can't see your ${kind}s", "Allow photos for Jarvis in Setup.")
        else if (shot?.kind == kind) Outcome.fail("The new $kind isn't saved yet", "Nothing was sent.") else Outcome.fail("No ${kind}s found")
    if (!confirm("Sending your last $kind to ${c.name}", null)) return Outcome.done("Cancelled")
    needScreen()?.let { return it }
    val wa = installedFirst(listOf(Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS))
    val type = if (kind == "video") "video/*" else "image/*"
    if (wa == null) return started(IntentSpec(Intents.SEND, type = type, extras = mapOf(Intents.EXTRA_STREAM to uri)), "Pick where to send it")
    val num = c.whatsapp ?: numberOf(c)?.let { Intents.waNumber(it) }
    val extras = mutableMapOf<String, Any>(Intents.EXTRA_STREAM to uri)
    if (num != null) extras["jid"] = "$num@s.whatsapp.net"
    if (!phone.start(IntentSpec(Intents.SEND, type = type, pkg = wa, extras = extras))) return Outcome.fail("Couldn't open WhatsApp")
    if (num == null) {
        // WhatsApp's "Send to…" list: search the name and tick it.
        needScreen()?.let { return it }
        val s = look { Find.searchButton(it) != null } ?: return Outcome.fail("Pick ${c.name} in WhatsApp")
        press(s, Find.searchButton(s)!!)
        val box = waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) } ?: return Outcome.fail("Pick ${c.name} in WhatsApp")
        phone.setText(box, c.name)
        var row: UiNode? = null
        val r = waitFor(3000) { sc -> resultRow(sc, c.name).also { row = it } != null } ?: return Outcome.fail("Couldn't find ${c.name}")
        press(r, row!!)
        pressSend()
    }
    // Preview screen with a caption box and Send.
    val s = waitApp(wa, 8000) { sendable(it) != null } ?: return Outcome.fail("Couldn't find Send")
    press(s, sendable(s)!!)
    waitFor(2500) { sendable(it) == null || Find.byId(it, "conversation_contact_name") != null }
    backToStart()
    return Outcome.done("Sent your last $kind to ${c.name}")
}

internal fun Executor.sendLocation(cmd: Command): Outcome {
    val loc = phone.location() ?: return Outcome.fail("Couldn't get your location", if (!phone.has(Perm.LOCATION)) "Allow location for Jarvis in Setup." else "Turn on location.")
    val link = String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", loc.first, loc.second)
    val c = person(cmd, Executor.Need.WHATSAPP) ?: return Outcome.fail("Send it to whom?")
    val app = cmd.key("msgapp") ?: settings.messagingApp
    val text = "My location: $link"
    return when (app) {
        "sms" -> sms(c, text, confirmFirst = true)
        "whatsapp", "w4b" -> whatsappSend(c, text, app)
        else -> appSend(app, c, text)
    }
}

internal fun Executor.email(cmd: Command): Outcome {
    val c = if (cmd.value("contact") != null) person(cmd, Executor.Need.EMAIL) else null
    val text = cmd.text("text")?.let { dictation(it) }
    val to = c?.email
    val subject: String
    val body: String
    if (text == null) { subject = ""; body = "" }
    else if (cmd.text("field") == "subject") { subject = cap(text); body = "" }
    else { subject = cap(text.split(' ').take(6).joinToString(" ")); body = cap(text) }
    val gmail = installedFirst(listOf(Intents.GMAIL))
    val uri = "mailto:" + (to?.let { Intents.enc(it) } ?: "") + "?subject=" + Intents.enc(subject) + "&body=" + Intents.enc(body)
    if (!phone.start(IntentSpec(Intents.SENDTO, data = uri, pkg = gmail, extras = mapOf(Intents.EXTRA_SUBJECT to subject, Intents.EXTRA_TEXT to body)))) {
        if (!phone.start(IntentSpec(Intents.SENDTO, data = uri))) return Outcome.fail("No email app")
    }
    if (c != null && to == null) return Outcome.done("Email ready", "No email saved for ${c.name}: add it and tap send.")
    if (to == null || text == null) return Outcome.done("Email ready", "Add the rest and tap send.")
    if (!confirm("Email to ${c.name}", text)) return Outcome.done("Draft open", "Tap send when you're ready.")
    if (needScreen() != null) return Outcome.done("Email ready", "Tap send.")
    val s = waitFor(6000) { Find.byId(it, "send") != null || Find.byLabels(it, listOf("Send")) { n -> !n.editable } != null } ?: return Outcome.done("Email ready", "Tap send.")
    press(s, Find.byId(s, "send") ?: Find.byLabels(s, listOf("Send")) { !it.editable }!!)
    waitFor(2500) { Find.byId(it, "send") == null }
    backToStart()
    return Outcome.done("Emailed ${c.name}", text)
}

internal fun Executor.showMessages(cmd: Command): Outcome {
    if (cmd.text("kind") == "email") return openRole("email", "Inbox", listOf(Intents.GMAIL))
    val app = cmd.key("msgapp") ?: if (cmd.heard.contains("whatsapp", ignoreCase = true)) "whatsapp" else null
    val pkgs = app?.let { Intents.messagingApps[it] ?: listOf("com.google.android.apps.messaging") }
    val who = cmd.value("contact")
    val notes = phone.notices().filter { it.isMessage && (pkgs == null || it.pkg in pkgs) && !Privacy.sensitive(it.title, it.text) }
        .filter { who == null || fromPerson(it, who.raw, who.contact?.name) }
    // "What did Priya say?" with nothing new from her: her chat has the answer.
    if (who != null && notes.isEmpty()) return openChat(cmd)
    if (notes.isNotEmpty()) {
        val lines = notes.take(6).joinToString("\n") { "${sender(it)}: ${it.text.replace('\n', ' ').take(70)}" }
        val title = if (who != null) "From ${sender(notes[0])}" else "${notes.size} new message" + (if (notes.size > 1) "s" else "")
        return Outcome.answer(title, lines)
    }
    val pkg = pkgs?.let { installedFirst(it) } ?: installedFirst(listOf(Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS))
        ?: world.defaultApp("sms") ?: return Outcome.done("No new messages")
    phone.openApp(pkg)
    return Outcome.done("No new messages", "Opened ${appLabel(pkg)}.")
}
