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
    val name = brain.directory.findContacts(listOf(number)).firstOrNull()?.first?.name?.takeIf { it != number } ?: number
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
    settle(700)
    phone.screen()?.let { sc -> Find.byLabels(sc, listOf("Call", "Start call", "Video call", "Voice call", "OK")) { !it.editable }?.takeIf { sc.packageName == wa && it.bounds.top > sc.screenHeight / 3 }?.let { press(sc, it) } }
    return Outcome.done("$what ${c.name}")
}

internal fun Executor.answer(): Outcome {
    if (phone.callState() != CallState.RINGING) return Outcome.fail("No call ringing")
    if (phone.answer()) return Outcome.done("Answered")
    return if (pressLabel(listOf("Answer", "Accept", "Pick up", "Swipe up to answer"), 1200)) Outcome.done("Answered") else Outcome.fail("Couldn't answer", "Allow Jarvis to manage calls in Setup.")
}

internal fun Executor.reject(): Outcome {
    if (phone.callState() == CallState.IDLE) return Outcome.fail("No call ringing")
    if (phone.endCall()) return Outcome.done("Declined")
    return if (pressLabel(listOf("Decline", "Reject", "Dismiss", "Swipe down to reject"), 1200)) Outcome.done("Declined") else Outcome.fail("Couldn't decline", "Allow Jarvis to manage calls in Setup.")
}

internal fun Executor.hangUp(): Outcome {
    if (phone.callState() == CallState.IDLE) return Outcome.fail("No call right now")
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

/** Opens [c]'s WhatsApp chat (by number when we have one, else by searching their name). */
internal fun Executor.openWhatsAppChat(c: ContactInfo, wa: String, text: String?): ScreenSnapshot? {
    val num = c.whatsapp ?: numberOf(c)?.let { Intents.waNumber(it) }
    if (num != null) {
        val url = "https://api.whatsapp.com/send?phone=$num" + (text?.let { "&text=" + Intents.encPlus(it) } ?: "")
        if (phone.start(Intents.view(url, wa))) return waitApp(wa, 8000) { Find.byId(it, "entry") != null || notOnWhatsApp(it) }
    }
    return chatInApp(wa, c.name)
}

/** Opens a chat in any messaging app the way you would: search the name, tap the right row. */
internal fun Executor.chatInApp(pkg: String, name: String): ScreenSnapshot? {
    if (!phone.openApp(pkg)) return null
    waitApp(pkg, 7000) ?: return null
    settle(700)
    if (pkg == Intents.INSTAGRAM) {
        val s = phone.screen() ?: return null
        (Find.byId(s, "action_bar_inbox_button", "direct_tab", "inbox_button") ?: Find.byLabels(s, listOf("Messenger", "Direct", "Messages", "Message")) { !it.editable })?.let { press(s, it); settle(900) }
    }
    val s = phone.screen() ?: return null
    if (isChatScreen(s) && (Find.byId(s, "conversation_contact_name")?.let { Find.score(it, name) >= 0.8 } == true)) return s
    var box = Find.searchBox(s)
    if (box == null) {
        val btn = Find.searchButton(s) ?: return null
        press(s, btn)
        box = waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) } ?: return null
    } else phone.click(box)
    phone.setText(box, name)
    var row: UiNode? = null
    val r = waitFor(3500) { sc -> resultRow(sc, name).also { row = it } != null } ?: return null
    press(r, row!!)
    return waitFor(4500) { sc -> sc.packageName == pkg && chatBox(sc) != null && !Find.isSearchBox(chatBox(sc)!!) }
}

internal fun resultRow(s: ScreenSnapshot, name: String): UiNode? {
    val box = s.nodes.firstOrNull { it.editable && it.focused } ?: Find.input(s)
    val below = box?.bounds?.bottom ?: 0
    return s.nodes.filter { n -> !n.editable && Find.onScreen(s, n) && n.bounds.top >= below - 4 && Find.names(n).isNotEmpty() }
        .map { it to Find.score(it, name) }.filter { it.second >= 0.75 }
        .sortedWith(compareByDescending<Pair<UiNode, Double>> { it.second }.thenBy { it.first.bounds.top })
        .firstOrNull()?.first
}

internal fun Executor.pressSend(s0: ScreenSnapshot?): Boolean {
    val s = waitFor(2500) { Find.sendButton(it) != null } ?: s0 ?: return false
    val b = Find.sendButton(s) ?: return false
    return press(s, b)
}

internal fun Executor.message(cmd: Command): Outcome {
    val raw = cmd.text("text") ?: return openChat(cmd)
    val text = dictation(raw)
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
    val s = waitFor(5000) { Find.sendButton(it) != null } ?: return Outcome.done("Message ready", "Tap send.")
    press(s, Find.sendButton(s)!!)
    settle(500)
    backToStart()
    return Outcome.done("Texted ${c.name}", text)
}

internal fun Executor.whatsappSend(c: ContactInfo, text: String, app: String): Outcome {
    val wa = installedFirst(if (app == "w4b") listOf(Intents.WHATSAPP_BUSINESS) else listOf(Intents.WHATSAPP, Intents.WHATSAPP_BUSINESS))
        ?: return if (numberOf(c) != null) sms(c, text, confirmFirst = true) else Outcome.fail("WhatsApp isn't installed")
    if (!confirm("WhatsApp to ${c.name}", text)) return Outcome.done("Cancelled")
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
    val box = chatBox(s)
    if (box != null && (box.text.isNullOrBlank() || box.text == box.hintText || box.text?.trim() != text.trim())) { phone.click(box); phone.setText(box, text) }
    if (!pressSend(phone.screen())) return Outcome.fail("Couldn't find Send", "The message is typed: tap send.")
    settle(450)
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
    phone.click(box)
    phone.setText(box, text)
    if (!pressSend(phone.screen())) return Outcome.fail("Couldn't find Send", "The message is typed: tap send.")
    settle(450)
    backToStart()
    return Outcome.done("Sent to ${c.name} on $label", text)
}

internal fun Executor.openChat(cmd: Command): Outcome {
    val app = cmd.key("msgapp") ?: settings.messagingApp
    if (!cmd.has("contact")) {
        // "Send a message" with no name: open the messaging app to pick someone.
        val pkg = (if (app == "sms") brain.world.defaultApp("sms") else null) ?: installedFirst(Intents.messagingApps[app] ?: emptyList())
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

internal fun Executor.reply(raw: String, cmd: Command?): Outcome {
    if (raw.isBlank()) return Outcome.fail("Reply what?")
    val text = dictation(raw)
    val who = cmd?.let { person(it, Executor.Need.ANY) }
    // 1. A conversation open on screen.
    if (who == null && !phone.locked()) {
        val s = phone.screen()
        if (s != null && isChatScreen(s) && safeHere() == null) {
            val name = Find.byId(s, "conversation_contact_name", "toolbar_title", "thread_title")?.let { Find.names(it).firstOrNull() }
            if (!confirm("Reply" + (name?.let { " to $it" } ?: ""), text)) return Outcome.done("Cancelled")
            val box = chatBox(s)!!
            phone.click(box)
            phone.setText(box, text)
            return if (pressSend(phone.screen())) Outcome.done("Replied" + (name?.let { " to $it" } ?: ""), text) else Outcome.fail("Couldn't find Send")
        }
    }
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
    val uri = phone.latestMedia(kind) ?: return Outcome.fail("No ${kind}s found", if (!phone.has(Perm.MEDIA_FILES)) "Allow photos for Jarvis in Setup." else null)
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
        val s = waitApp(wa, 6000) ?: return Outcome.fail("WhatsApp didn't open")
        val btn = Find.searchButton(s) ?: return Outcome.fail("Pick ${c.name} in WhatsApp")
        press(s, btn)
        val box = waitFor(2500) { Find.input(it) != null }?.let { Find.input(it) } ?: return Outcome.fail("Pick ${c.name} in WhatsApp")
        phone.setText(box, c.name)
        var row: UiNode? = null
        val r = waitFor(3000) { sc -> resultRow(sc, c.name).also { row = it } != null } ?: return Outcome.fail("Couldn't find ${c.name}")
        press(r, row!!)
        pressSend(null)
    }
    // Preview screen with a caption box and Send.
    val s = waitApp(wa, 8000) { Find.byId(it, "send") != null || Find.sendButton(it) != null } ?: return Outcome.fail("Couldn't find Send")
    press(s, Find.byId(s, "send") ?: Find.sendButton(s)!!)
    settle(900)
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
    settle(500)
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
        ?: brain.world.defaultApp("sms") ?: return Outcome.done("No new messages")
    phone.openApp(pkg)
    return Outcome.done("No new messages", "Opened ${appLabel(pkg)}.")
}
