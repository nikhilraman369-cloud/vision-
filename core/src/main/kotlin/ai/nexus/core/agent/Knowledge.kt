package ai.nexus.core.agent

import ai.nexus.core.nlu.Fuzzy

/**
 * Real answers with no AI key: the app looks them up on free public services (Wikipedia, Open-Meteo weather,
 * a free dictionary, Google News headlines). This decides what kind of question it is and words the answer.
 */
object Knowledge {
    sealed interface Q {
        data class Weather(val place: String?, val tomorrow: Boolean) : Q
        data class Define(val word: String) : Q
        data class Wiki(val topic: String) : Q
        data object News : Q
    }

    fun classify(text: String): Q? {
        val t = Fuzzy.normalize(text).replace(Regex("^(?:jarvis|hey jarvis|ok jarvis|nexus)\\s+"), "")
        if (Regex("\\b(?:weather|temperature|forecast|raining|rain today|rain tomorrow|will it rain|is it hot|is it cold|humid|umbrella|mausam|going to rain|gonna rain|rain later|rain tonight|chance of rain|how hot|how cold|will it be (?:hot|cold|sunny|cloudy)|is it sunny|is it windy|snowing)\\b").containsMatchIn(t)) {
            val place = Regex("\\b(?:in|at|for) ([a-z][a-z ]{1,30}?)(?: today| tomorrow| now| right now| this week)?$").find(t)?.groupValues?.get(1)?.trim()
                ?.takeIf { it !in setOf("the morning", "the evening", "the afternoon", "today", "tomorrow", "here", "my area", "my city") }
            return Q.Weather(place, t.contains("tomorrow") || t.contains("kal"))
        }
        if (Regex("\\b(?:news|headlines|what s happening in the world|khabar)\\b").containsMatchIn(t)) return Q.News
        Regex("^(?:define|definition of|meaning of|what does (\\w+) mean|what is the meaning of|what s the meaning of)\\s*(\\w+)?$").find(t)?.let { m ->
            val w = m.groupValues[1].ifBlank { m.groupValues[2] }
            if (w.isNotBlank()) return Q.Define(w)
        }
        // "How tall is Mount Everest", "when was the Taj Mahal built", "where is Machu Picchu", "who wrote Harry Potter":
        // the encyclopedia article about the subject answers these in its first lines.
        Regex("^how (?:tall|high|big|old|far away|far|long|deep|heavy|large|wide|fast|hot|cold) (?:is|was|are|were) (?:a |an |the )?(.+)$" +
            "|^how many people live in (?:the )?(.+)$" +
            "|^when (?:was|is|were|did) (?:a |an |the )?(.+?) (?:built|born|founded|made|invented|discovered|created|established|released|launched|formed|written|started|die|died|happen|happened|begin|began|end|ended)$" +
            "|^where (?:is|was|are|were) (?:a |an |the )?(.+)$" +
            "|^who (?:wrote|painted|discovered|founded|created|directed|sang|composed|built|invented|made|owns|started|is the founder of|is the ceo of) (?:a |an |the )?(.+)$").find(t)?.let { m ->
            val topic = (1..5).map { m.groupValues[it] }.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (topic.isNotBlank() && topic.split(' ').size <= 6 &&
                !Regex("^(?:my |your |you|me|i |we |it|this|that|here|there|nearest|closest|the nearest)|\\b(?:from here|from me|near me|nearby)\\b").containsMatchIn(topic)) return Q.Wiki(topic)
        }
        Regex("^(?:who|what) (?:is|was|are|were|s) (?:a |an |the )?(.+)$|^(?:tell me about|explain|who invented|search wikipedia for|wikipedia) (?:a |an |the )?(.+)$").find(t)?.let { m ->
            val topic = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
            if (topic.isBlank() || topic.split(' ').size > 8) return null
            // Personal or live questions are not encyclopedia topics.
            if (Regex("^(?:my |your |you|me|i |this|that|it|time|the time|today|the date|date|up|happening|going on|next|on my|on screen|the weather)").containsMatchIn(topic)) return null
            return Q.Wiki(topic)
        }
        return null
    }

    /** WMO weather code → words. */
    fun sky(code: Int): String = when (code) {
        0 -> "clear skies"; 1 -> "mostly clear"; 2 -> "partly cloudy"; 3 -> "overcast"
        45, 48 -> "foggy"; 51, 53, 55 -> "drizzling"; 56, 57 -> "freezing drizzle"
        61 -> "light rain"; 63 -> "rain"; 65 -> "heavy rain"; 66, 67 -> "freezing rain"
        71, 73, 75, 77 -> "snow"; 80, 81 -> "rain showers"; 82 -> "violent showers"
        85, 86 -> "snow showers"; 95 -> "a thunderstorm"; 96, 99 -> "a thunderstorm with hail"
        else -> "mixed weather"
    }

    fun weatherLine(place: String, tempC: Double, feelsC: Double, code: Int, rainChance: Int?, max: Double?, min: Double?, tomorrow: Boolean): String {
        val t = Math.round(tempC); val f = Math.round(feelsC)
        val tip = when {
            (rainChance ?: 0) >= 60 || code in 61..67 || code in 80..82 || code >= 95 -> "Take an umbrella."
            feelsC >= 38 -> "It's brutal out there. Water, sunglasses, shade."
            feelsC >= 32 -> "Hot one. Stay hydrated."
            feelsC <= 10 -> "Wear something warm."
            else -> "Pleasant enough to go outside, for once."
        }
        if (tomorrow && max != null && min != null)
            return "Tomorrow in $place: ${sky(code)}, between ${Math.round(min)} and ${Math.round(max)} degrees" + (rainChance?.let { ", $it percent chance of rain." } ?: ".") + " $tip"
        return "It's $t degrees in $place with ${sky(code)}" + (if (kotlin.math.abs(f - t) >= 3) ", feels like $f" else "") + "." +
            (rainChance?.takeIf { it >= 30 }?.let { " $it percent chance of rain today." } ?: "") + " $tip"
    }

    /** The first one or two sentences of a Wikipedia extract, short enough to say. */
    fun shorten(extract: String, maxChars: Int = 320): String {
        val clean = extract.replace(Regex("\\s*\\([^)]*\\)"), "").replace(Regex("\\s+"), " ").trim()
        val sentences = Regex("(?<=[.!?])\\s+(?=[A-Z])").split(clean)
        val sb = StringBuilder()
        for (s in sentences) { if (sb.isNotEmpty() && sb.length + s.length > maxChars) break; if (sb.isNotEmpty()) sb.append(' '); sb.append(s) }
        return sb.toString().ifBlank { clean.take(maxChars) }
    }
}
