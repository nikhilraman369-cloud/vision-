package ai.nexus.core.agent

import ai.nexus.core.nlu.Command
import ai.nexus.core.nlu.CommandDsl
import ai.nexus.core.screen.ScreenClassifier
import ai.nexus.core.screen.ScreenSnapshot

/** Any text-completion engine: the on-device model on Android, a fake in tests. */
fun interface TextGenerator {
    suspend fun generate(prompt: String): String
}

/**
 * Streaming generation: [onText] receives the full text so far, as it grows,
 * and returns false to stop early. Returns the final text.
 */
fun interface TextStreamer {
    suspend fun stream(prompt: String, onText: (String) -> Boolean): String
}

/**
 * The free, offline "brain". A small on-device model translates rough or
 * unusual commands into NEXUS action lines (short output = fast), using
 * what is visible on screen. It is only consulted when the built-in rules
 * don't understand a request; the result is cached so the same phrase is
 * instant next time.
 */
class PhoneBrain(private val gen: TextGenerator, private val streamer: TextStreamer? = null) {

    /** Visible, meaningful labels – the model picks from these for "tap". */
    fun screenSummary(s: ScreenSnapshot?, max: Int = 28): String {
        if (s == null) return "(screen unknown)"
        val kind = ScreenClassifier.classify(s)
        val labels = s.nodes.asSequence()
            .filter { it.bounds.area > 0 && it.visible && (it.clickable || s.clickableTarget(it).clickable || it.editable) }
            .map { n -> (if (n.editable) "[field] " else "") + n.label.replace('\n', ' ').take(40) }
            .filter { it.isNotBlank() }
            .distinct().take(max).toList()
        return "app: ${s.packageName.substringAfterLast('.')} ($kind)\nvisible: " + labels.joinToString(" ; ")
    }

    private fun prompt(utterance: String, screen: String, task: String) = buildString {
        append("<|im_start|>system\n")
        append(SYSTEM)
        append("<|im_end|>\n<|im_start|>user\n")
        append(screen).append("\n").append(task).append(": ").append(utterance)
        append("<|im_end|>\n<|im_start|>assistant\n")
    }

    /** Rough command → actions. Null when the model couldn't produce anything usable. */
    private val busyFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    /** True while the model is still working on an earlier request. */
    val busy: Boolean get() = busyFlag.get()

    suspend fun translate(utterance: String, screen: ScreenSnapshot?): List<Command>? {
        if (!busyFlag.compareAndSet(false, true)) return null
        try { return translateNow(utterance, screen) } finally { busyFlag.set(false) }
    }

    private suspend fun translateNow(utterance: String, screen: ScreenSnapshot?): List<Command>? {
        val out = gen.generate(prompt(utterance, screenSummary(screen), "command"))
        val cmds = CommandDsl.parse(out.substringBefore("<|im_end|>").lines().take(8).joinToString("\n"))
        return cmds.takeIf { it.isNotEmpty() }
    }

    /**
     * Jarvis's own brain, free and offline: conversation, explaining and planning with the
     * on-device model. Answers in English, or in Hinglish written in English letters when
     * the user speaks Hinglish. With a streaming engine, each finished sentence (or list
     * line) goes to [onSentence] the moment it is written, so Jarvis starts talking after
     * the first one instead of waiting for the whole answer. Null if busy or empty.
     */
    suspend fun answer(
        question: String, facts: String, history: List<Pair<String, String>>, boss: String, now: String,
        onSentence: ((String) -> Unit)? = null,
    ): String? {
        if (!busyFlag.compareAndSet(false, true)) return null
        try {
            val listy = LISTY.containsMatchIn(question)
            return speak(conversationPrompt(question, facts, history, boss, now, listy), if (listy) MAX_LIST_LINES else MAX_SENTENCES, onSentence)
        } finally { busyFlag.set(false) }
    }

    /**
     * "Summarize this" / "catch me up on this chat", on the phone, when there's no online brain. The model holds
     * 1280 tokens (prompt + answer), so the text is cut to fit: the latest part of a chat, the start of a page.
     */
    suspend fun summarize(text: String, chat: Boolean, app: String, boss: String, onSentence: ((String) -> Unit)? = null): String? {
        if (!busyFlag.compareAndSet(false, true)) return null
        try { return speak(summaryPrompt(text, chat, app, boss), MAX_SUMMARY_SENTENCES, onSentence) } finally { busyFlag.set(false) }
    }

    fun summaryPrompt(text: String, chat: Boolean, app: String, boss: String) = buildString {
        val body = (if (chat) text.takeLast(SUMMARY_CHARS) else text.take(SUMMARY_CHARS)).trim()
        append("<|im_start|>system\n")
        append("You are Jarvis, a calm, witty British-butler assistant, talking out loud to ").append(boss).append(". ")
        append("Reply in simple English in 2-4 short spoken sentences. No markdown, emojis or lists. Only use what the text says.<|im_end|>\n")
        append("<|im_start|>user\n")
        append(if (chat) "Catch me up on this chat from $app: who said what that matters, and anything I need to reply to or do."
            else "Summarize this screen from $app, then mention anything I need to act on.")
        append("\n\n").append(body).append("<|im_end|>\n<|im_start|>assistant\n")
    }

    /** Runs [p] and hands each finished sentence to [onSentence] as it streams in (or all at once without streaming). */
    private suspend fun speak(p: String, limit: Int, onSentence: ((String) -> Unit)?): String? {
        val st = streamer
        if (st != null && onSentence != null) {
            var emitted = 0
            var consumed = 0
            val out = st.stream(p) { soFar ->
                val body = visible(soFar)
                val ended = soFar.contains("<|im_end|>") || soFar.contains("<|im_start|>")
                // Emit every sentence or line that is complete (followed by more text).
                while (emitted < limit) {
                    val rest = body.substring(consumed.coerceAtMost(body.length))
                    val end = sentenceEnd(rest) ?: break
                    consumed += end
                    speakable(rest.substring(0, end))?.let { onSentence(it); emitted++ }
                }
                !(ended || emitted >= limit)
            }
            val body = visible(out)
            if (emitted < limit) speakable(body.substring(consumed.coerceAtMost(body.length)))?.let { onSentence(it); emitted++ }
            return if (emitted == 0) null else body.trim()
        }
        val body = visible(gen.generate(p))
        val parts = ArrayList<String>()
        var rest = body
        while (rest.isNotBlank() && parts.size < limit) {
            val end = sentenceEnd(rest) ?: rest.length
            speakable(rest.substring(0, end))?.let { parts += it }
            rest = rest.substring(end)
        }
        return parts.joinToString(" ").takeIf { it.isNotBlank() }?.take(900)
    }

    /** Short on purpose: the phone reads a shorter prompt faster, so the first word comes sooner. */
    fun conversationPrompt(question: String, facts: String, history: List<Pair<String, String>>, boss: String, now: String, listy: Boolean = LISTY.containsMatchIn(question)) = buildString {
        append("<|im_start|>system\n")
        append("You are Jarvis, a smart, warm personal assistant with a calm, witty British-butler manner, talking out loud to ").append(boss).append(". ")
        append("Always reply in simple English, even if the user mixes in Hindi words. ")
        if (listy) append("Give a short plan or list: at most 6 short lines, one item per line, with times if useful. ")
        else append("Answer in 1-3 short spoken sentences. ")
        append("No markdown, emojis or headings. You cannot see live news, weather or prices: say so instead of guessing. ")
        append("You only talk here; never claim you did something on the phone. Now: ").append(now).append(".\n")
        if (facts.isNotBlank()) append("About ").append(boss).append(": ").append(facts.take(300).replace('\n', ';')).append('\n')
        append("<|im_end|>\n")
        for ((role, text) in history.takeLast(4)) {
            append("<|im_start|>").append(if (role == "user") "user" else "assistant").append('\n').append(text.take(200)).append("<|im_end|>\n")
        }
        append("<|im_start|>user\n").append(question.take(400)).append("<|im_end|>\n<|im_start|>assistant\n")
    }

    /** The model's text up to its end marker, without thinking tags. */
    private fun visible(raw: String) = raw.substringBefore("<|im_end|>").substringBefore("<|im_start|>").substringBefore("<|endoftext|>")
        .replace(THINK, "").replace('\r', '\n')

    /** Length of the first complete sentence or line in [s], or null if none is complete yet. */
    private fun sentenceEnd(s: String): Int? {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\n') { if (s.substring(0, i).isNotBlank()) return i + 1 }
            else if ((c == '.' || c == '!' || c == '?' || c == '।') && i + 1 < s.length && s[i + 1].isWhitespace()) {
                val before = s.substring(0, i).trimEnd().substringAfterLast(' ').substringAfterLast('\n')
                // "1." starts a list item and "Mr." / "e.g." don't end a sentence.
                val notAnEnd = c == '.' && (before.all { it.isDigit() } || before.lowercase() in ABBREV || (before.length == 1 && before[0].isLetter()))
                if (!notAnEnd) return i + 1
            }
            i++
        }
        return null
    }

    /** What can be said aloud: no list markers or markdown; null for empty or Hindi-script text (it comes out garbled). */
    private fun speakable(raw: String): String? {
        val t = raw.replace(Regex("[*#_`]+"), "").replace(Regex("\\s+"), " ").trim()
            .replace(Regex("^(?:[-•]|\\d{1,2}[.)])\\s+"), "").trim()
        if (t.isEmpty() || t.none { it.isLetterOrDigit() }) return null
        if (t.any { it in '\u0900'..'\u097F' }) return null
        return t
    }
    /** Step-by-step screen agent for unfamiliar screens: one action per call. */
    fun startAgent(goal: String, first: ScreenSnapshot?): AgentSession = object : AgentSession {
        private val done = ArrayList<String>()
        private var screen = first

        override suspend fun next(feedback: ActionFeedback?): AgentAction {
            feedback?.screen?.let { screen = it }
            if (done.size >= 6) return AgentAction.Fail("I couldn't finish that on this screen.")
            val history = if (done.isEmpty()) "" else "\nalready done: " + done.joinToString(", ")
            val out = gen.generate(prompt(goal, screenSummary(screen) + history, "next single action for goal (or 'done')"))
            val line = out.substringBefore("<|im_end|>").lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return AgentAction.Fail("No idea what to do next.")
            if (line.lowercase().startsWith("done")) return AgentAction.Done("")
            if (line.lowercase().startsWith("unknown")) return AgentAction.Fail("I'm not sure how to do that here.")
            done += line
            val cmd = CommandDsl.parseLine(line) ?: return AgentAction.Fail("I'm not sure how to do that here.")
            val s = screen
            return when (cmd) {
                is Command.Tap -> s?.let { snap ->
                    ai.nexus.core.screen.ElementFinder(snap).byLabel(cmd.label, minScore = 0.6)?.let { AgentAction.Tap(it.id) }
                } ?: AgentAction.Fail("I can't see \"${cmd.label}\" on screen.")
                is Command.Write -> AgentAction.Type(null, cmd.text, cmd.submit == true)
                is Command.OpenApp -> AgentAction.OpenApp(cmd.app)
                is Command.Scroll -> AgentAction.Scroll(null, cmd.direction)
                Command.NextItem -> AgentAction.Swipe(ai.nexus.core.device.Direction.UP)
                is Command.Navigate -> if (cmd.action == ai.nexus.core.device.GlobalAction.HOME) AgentAction.Home else AgentAction.Back
                else -> AgentAction.Fail("I'm not sure how to do that here.")
            }
        }
    }

    companion object {
        private const val MAX_SENTENCES = 3
        private const val MAX_SUMMARY_SENTENCES = 4
        /** About 750 tokens of text: with the instructions and a 4-sentence answer it stays inside the 1280-token window. */
        const val SUMMARY_CHARS = 2600
        private const val MAX_LIST_LINES = 7
        /** Plans, steps and lists get a few short lines instead of 1–3 sentences. */
        val LISTY = Regex("\\b(?:plan|schedule|steps?|list|routine|timetable|split|ideas|tips|how (?:do|should|can) i|kaise)\\b", RegexOption.IGNORE_CASE)
        private val THINK = Regex("<think>[\\s\\S]*?(?:</think>|$)")
        private val ABBREV = setOf("mr", "mrs", "ms", "dr", "st", "vs", "etc", "e.g", "i.e", "approx")
        val SYSTEM = """
Turn the phone command (English/Hindi/Hinglish, may be rough) into action lines, one per line, nothing else.
Actions: open_app NAME, tap LABEL, type TEXT, type_send TEXT, send, search Q, open_result N, goto reels|shorts|home|messages|profile, next, previous, like, save, follow, subscribe, comments, comment TEXT, play SONG, pause, resume, next_track, back, home, scroll down|up, message NAME | TEXT, call NAME, toggle wifi|bluetooth|flashlight on|off, volume N|up|down, brightness N|up|down, read_screen, alarm H:MM, timer SECONDS, note TEXT, autoscroll up|down slow|normal|fast, every SECONDS: WORDS, after SECONDS: WORDS, at TIME: WORDS, unknown
If the user names something in "visible", use tap with that exact label. Keep typed text exactly.
Example: visible: Editorial Team ; Family | command: editorial wala group kholo
tap Editorial Team
Example: visible: Believer ; Thunder | command: thunder chala de
tap Thunder
Example: visible: Chats ; Rahul | command: chat ko upar karte raho
autoscroll up normal
Example: visible: Phone ; Camera | command: insta pe reels dikha aur like kar
open_app Instagram
goto reels
like
""".trimIndent()
    }
}
