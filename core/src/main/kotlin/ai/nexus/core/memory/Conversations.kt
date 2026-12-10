package ai.nexus.core.memory

import ai.nexus.core.nlu.Command
import ai.nexus.core.nlu.IntentParser

/**
 * Jarvis's memory of your last 50 conversations (saved with the rest of his memory, on the phone only).
 * Used for follow-ups ("how old is he?", "what about tomorrow?", "play that song again") and for
 * questions about the past ("what did I ask you earlier?", "who did I call last?").
 */
class Conversations(private val memory: LongTermMemory, private val now: () -> Long, val keep: Int = 50) {
    private var current: Exchange? = null

    val all: List<Exchange> get() = memory.conversations

    /** A new request starts a new conversation entry. */
    fun start(said: String) {
        if (!memory.enabled || LongTermMemory.looksSensitive(said)) { current = null; return }
        current = Exchange(atMs = now(), said = said.trim().take(300))
        push()
    }

    fun reply(text: String) {
        if (LongTermMemory.looksSensitive(text)) return
        update { it.copy(reply = (it.reply + " " + text).trim().take(400)) }
    }

    /** What was done, and who/what it involved (the contact as resolved, e.g. "him" → "Rahul"). */
    fun did(cmds: List<Command>, contactNow: String?, describe: (Command) -> String) = update { e ->
        val person = cmds.firstNotNullOfOrNull { c ->
            when (c) {
                is Command.SendMessage -> c.contact; is Command.Call -> c.contact; is Command.OpenChat -> c.contact
                is Command.ReadMessages -> c.contact; else -> null
            }
        }?.let { if (it == IntentParser.SAME_CONTACT || it == IntentParser.SCREEN_NUMBER) contactNow else it }
        e.copy(
            did = cmds.joinToString("; ") { describe(it) }.take(200),
            contact = person ?: e.contact,
            media = cmds.filterIsInstance<Command.PlayMedia>().lastOrNull()?.query ?: e.media,
            app = cmds.filterIsInstance<Command.OpenApp>().lastOrNull()?.app ?: e.app,
        )
    }

    fun topic(topic: String) = update { it.copy(topic = topic) }
    fun weather(place: String?) = update { it.copy(topic = WEATHER, place = place ?: it.place) }

    /** The most recent person you called or messaged (within [withinMs]). */
    fun lastContact(withinMs: Long = DAY): String? = before().lastOrNull { it.contact != null && now() - it.atMs < withinMs }?.contact

    // ------------------------------------------------------------ follow-ups

    /** Rewrites a follow-up so it stands on its own, or null if it isn't one. */
    fun followUp(text: String): String? {
        val t = text.trim().trimEnd('?', '.', '!').trim()
        val l = t.lowercase()
        val past = before()
        val prev = past.lastOrNull()
        // "Play that song again" / "play what I was listening to"
        if (PLAY_AGAIN.matches(l)) past.lastOrNull { it.media != null }?.media?.let { return "play $it" }
        if (prev == null) return null
        val age = now() - prev.atMs
        // Weather: "and tomorrow?", "what about Delhi?"
        if (prev.topic == WEATHER && age < 15 * MIN) {
            WEATHER_DAY.matchEntire(l)?.let { m -> return "what's the weather ${m.groupValues[1]}" + (prev.place?.let { " in $it" } ?: "") }
            WEATHER_PLACE.matchEntire(l)?.let { m -> return "what's the weather in ${m.groupValues[1].trim()}" }
        }
        // A question about the person/thing just discussed: "how old is he?", "where was she born?"
        val topic = prev.topic?.takeIf { it != WEATHER && age < 30 * MIN }
        if (topic != null && QUESTION.containsMatchIn(l) && PRONOUN.containsMatchIn(l)) {
            return PRONOUN.replace(l) { m -> if (m.value in setOf("his", "their", "its")) "$topic's" else topic }
        }
        return null
    }

    // ------------------------------------------------------------ questions about the past

    /** Answers "what did I ask you earlier?", "who did I call last?" from memory, or null. */
    fun answer(text: String): String? {
        val l = text.trim().trimEnd('?', '.', '!').trim().lowercase()
        val past = before()
        return when {
            ASKED.matches(l) -> {
                val last = past.filter { it.said.isNotBlank() }.takeLast(3)
                if (last.isEmpty()) "We haven't talked about anything yet."
                else "You asked me " + last.reversed().joinToString("; then before that, ") { "\"${it.said}\" ${ago(it.atMs)}" } + "."
            }
            SONG.matches(l) -> past.lastOrNull { it.media != null }?.let { "You last played ${it.media}, ${ago(it.atMs)}." }
                ?: "I don't remember you playing anything yet."
            PERSON.matches(l) -> past.lastOrNull { it.contact != null }?.let { "${it.contact}, ${ago(it.atMs)}." }
                ?: "I don't remember you calling or messaging anyone yet."
            DID.matches(l) -> past.lastOrNull { it.did.isNotBlank() }?.let { "Last thing I did: ${it.did}, ${ago(it.atMs)}." }
                ?: "Nothing yet."
            else -> null
        }
    }

    // ------------------------------------------------------------ internals

    /** Past conversations. Follow-ups and questions are checked before the new request starts, so this is all of them. */
    private fun before(): List<Exchange> = memory.conversations

    private fun update(f: (Exchange) -> Exchange) { val c = current ?: return; current = f(c); push() }

    private fun push() {
        val c = current ?: return
        val list = memory.conversations
        val rest = if (list.lastOrNull()?.atMs == c.atMs) list.dropLast(1) else list
        memory.saveConversations((rest + c).takeLast(keep))
    }

    private fun ago(at: Long): String {
        val d = now() - at
        return when {
            d < 2 * MIN -> "just now"
            d < HOUR -> "${d / MIN} minutes ago"
            d < 2 * HOUR -> "an hour ago"
            d < DAY -> "${d / HOUR} hours ago"
            d < 2 * DAY -> "yesterday"
            else -> "${d / DAY} days ago"
        }
    }

    companion object {
        const val WEATHER = "weather"
        private const val MIN = 60_000L
        private const val HOUR = 60 * MIN
        private const val DAY = 24 * HOUR
        private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

        private val PLAY_AGAIN = rx("^(?:play|put on|replay) (?:that|the|my) (?:last |same |previous )?(?:song|track|music|video|one)(?: again| i (?:was )?(?:played|playing|listened to|listening to)(?: earlier| before| last time| yesterday)?)$|^(?:play|put on) (?:the )?(?:last|same) (?:song|track|music|thing)(?: again)?(?: i played)?$|^play what i (?:was )?(?:listening to|played)(?: earlier| before| last time| yesterday)?$")
        private val WEATHER_DAY = rx("^(?:and |what about |how about )?(?:for |on )?(tomorrow|today|tonight)$")
        private val WEATHER_PLACE = rx("^(?:and |what about |how about )(?:in |at |for )?([a-z][a-z .]{1,30})$")
        private val QUESTION = rx("^(?:what|who|where|when|how|which|why|is|was|does|did|tell me)\\b")
        private val PRONOUN = rx("\\b(?:he|she|they|him|her|them|it|his|their|its)\\b")
        private val ASKED = rx("^what (?:did|have) i (?:ask|asked|tell|told|say to|said to) you(?: to do)?(?: earlier| before| last time| today| yesterday| just now| recently)?$|^what were we (?:talking|chatting) about$|^what did we (?:talk|chat) about(?: earlier| before| last time| today| yesterday)?$|^what was the last thing i (?:asked|said|told you)$")
        private val SONG = rx("^what (?:song|music|track) (?:did|was|have) i (?:play|played|playing|listen to|listening to|listened to)(?: last| earlier| before| yesterday| last time)?$|^what was the last (?:song|track)(?: i played| you played)?$|^what (?:song|music) did you (?:play|put on)(?: last| earlier| before)?$")
        private val PERSON = rx("^who (?:did i|have i) (?:last )?(?:call|called|message|messaged|text|texted)(?: last| earlier| today| yesterday)?$|^who was the last person i (?:called|messaged|texted)$")
        private val DID = rx("^what (?:did you do|have you done)(?: last| earlier| for me| today)?$|^what was the last thing you did$")
    }
}
