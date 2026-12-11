package ai.nexus.core.agent

import ai.nexus.core.device.SystemActions
import ai.nexus.core.memory.LongTermMemory
import ai.nexus.core.nlu.Fuzzy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small talk and simple facts that work with no network or AI key. */
object OfflineChat {
    private val jokes = listOf(
        "I'd tell you a UDP joke, but you might not get it.",
        "My phone battery and I have one thing in common: we both drain fastest when you open Instagram.",
        "I asked the Wi-Fi for a date. It said we have no connection.",
    )

    private val known = Regex("^(hi|hello|hey|namaste|hii+|yo)\\b|how are you|kaise ho|thank|shukriya|dhanyavaad|\\btime\\b|\\bdate\\b|what day|what s today|what is today|today s date|battery|charge left|how much charge|juice left|joke|your name|who are you|what can you do|\\bhelp\\b|talk to me|baat karo|are you there|you there")

    private val factualRx = Regex("\\b(time|date|what day|battery)\\b|kitne baje|^(hi|hello|hey|namaste|hii+)$")
    /** Live facts the language model can't know (time, date, battery) or a bare greeting. */
    fun factual(text: String): Boolean = factualRx.containsMatchIn(Fuzzy.normalize(text))

    /** True when this can be answered offline without any model. */
    fun handles(text: String): Boolean = known.containsMatchIn(Fuzzy.normalize(text))

    /** Null when this isn't really one of those (e.g. "how should I split my study time"): let the brain answer. */
    suspend fun reply(text: String, memory: LongTermMemory, system: SystemActions): String? {
        val t = Fuzzy.normalize(text)
        val short = t.split(' ').count { it.isNotBlank() } <= 7
        val name = memory.settings.name
        val now = Date(system.nowMs())
        return when {
            Regex("^(hi|hello|hey|namaste|hii+|yo)\\b").containsMatchIn(t) -> "Hey${name?.let { " $it" } ?: ""}! What can I do for you?"
            t.contains("how are you") || t.contains("kaise ho") -> "Running smoothly and ready to help. How about you?"
            t.contains("thank") || t.contains("shukriya") || t.contains("dhanyavaad") -> "Anytime!"
            t.contains("time") && short && (t.contains("what") || t.contains("kitne")) -> "It's ${SimpleDateFormat("h:mm a", Locale.ENGLISH).format(now)}."
            short && (Regex("\\bdate\\b").containsMatchIn(t) || t.contains("what day") || t.contains("today")) -> "Today is ${SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(now)}."
            short && (t.contains("battery") || t.contains("charge") || t.contains("juice")) -> system.batteryPercent()?.let { "Your battery is at $it%." } ?: "I can't read the battery level right now."
            t.contains("talk to me") || t.contains("baat karo") || t.contains("are you there") || t.contains("you there") ->
                "Always, ${memory.settings.addressAs}. I'm right here. What's on your mind?"
            t.contains("joke") -> jokes.random()
            t.contains("your name") || t.contains("who are you") -> "I'm Jarvis, your personal assistant, at your service. I run your phone, remember what matters to you, and answer your questions."
            t.contains("what can you do") || Regex("^(?:help|help me|i need help|how can you help(?: me)?)$").containsMatchIn(t) -> "I can open apps, search YouTube, like and save Reels, write comments, message people on WhatsApp, make calls, change settings, read your screen and notifications — just tell me what you want in your own words."
            else -> null
        }
    }
}
