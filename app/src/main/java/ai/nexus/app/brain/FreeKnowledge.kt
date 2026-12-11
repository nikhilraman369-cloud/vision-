package ai.nexus.app.brain

import android.content.Context
import ai.nexus.app.device.AndroidSystemActions
import ai.nexus.core.agent.Knowledge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Real answers, free, no API key and no account:
 *  - Wikipedia (who / what is …)       en.wikipedia.org
 *  - Open-Meteo (weather)              api.open-meteo.com, geocoding-api.open-meteo.com
 *  - Free Dictionary (define …)        api.dictionaryapi.dev
 *  - Google News RSS (headlines)       news.google.com
 * Only the question goes out, never anything personal.
 */
class FreeKnowledge(private val context: Context, private val system: AndroidSystemActions) {
    @Volatile private var lastCity: Triple<String, Double, Double>? = null

    private fun get(url: String): String? = runCatching {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 6000
            setRequestProperty("User-Agent", "Jarvis-Assistant/4 (Android)")
            setRequestProperty("Accept", "application/json, application/xml, text/xml, */*")
        }
        if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun answer(text: String): String? = withContext(Dispatchers.IO) {
        when (val q = Knowledge.classify(text)) {
            is Knowledge.Q.Weather -> weather(q)
            is Knowledge.Q.Define -> define(q.word)
            is Knowledge.Q.Wiki -> wiki(q.topic)
            Knowledge.Q.News -> news()
            null -> null
        }
    }

    private suspend fun weather(q: Knowledge.Q.Weather): String? {
        val asked = q.place
        val place: Triple<String, Double, Double> = if (asked != null) {
            val g = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=${enc(asked)}") ?: return null
            val r = JSONObject(g).optJSONArray("results")?.optJSONObject(0) ?: return "I couldn't find a place called $asked."
            Triple(r.optString("name", asked), r.getDouble("latitude"), r.getDouble("longitude"))
        } else {
            val loc = runCatching { system.currentLocation() }.getOrNull()
            if (loc != null) Triple(cityName(loc.first, loc.second) ?: "your area", loc.first, loc.second)
            else lastCity ?: return "Which city? Say, for example, \"weather in Delhi\"."
        }
        lastCity = place
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.second}&longitude=${place.third}" +
            "&current=temperature_2m,apparent_temperature,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code&timezone=auto&forecast_days=2"
        val j = JSONObject(get(url) ?: return null)
        val cur = j.getJSONObject("current"); val d = j.getJSONObject("daily")
        val day = if (q.tomorrow) 1 else 0
        return Knowledge.weatherLine(
            place.first, cur.getDouble("temperature_2m"), cur.getDouble("apparent_temperature"),
            if (q.tomorrow) d.getJSONArray("weather_code").getInt(1) else cur.getInt("weather_code"),
            d.optJSONArray("precipitation_probability_max")?.optInt(day), d.getJSONArray("temperature_2m_max").getDouble(day), d.getJSONArray("temperature_2m_min").getDouble(day), q.tomorrow,
        )
    }

    private fun cityName(lat: Double, lng: Double): String? = runCatching {
        @Suppress("DEPRECATION")
        android.location.Geocoder(context).getFromLocation(lat, lng, 1)?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
    }.getOrNull()

    private fun define(word: String): String? {
        val body = get("https://api.dictionaryapi.dev/api/v2/entries/en/${enc(word)}") ?: return null
        val m = runCatching { JSONArray(body).getJSONObject(0).getJSONArray("meanings").getJSONObject(0) }.getOrNull() ?: return null
        val def = m.getJSONArray("definitions").getJSONObject(0).optString("definition").takeIf { it.isNotBlank() } ?: return null
        val pos = m.optString("partOfSpeech")
        return "${word.replaceFirstChar { it.uppercase() }}${if (pos.isNotBlank()) ", $pos" else ""}: $def"
    }

    private fun wiki(topic: String): String? {
        val s = get("https://en.wikipedia.org/w/api.php?action=opensearch&limit=1&namespace=0&format=json&search=${enc(topic)}") ?: return null
        val title = runCatching { JSONArray(s).getJSONArray(1).getString(0) }.getOrNull() ?: return null
        val sum = JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/${enc(title.replace(' ', '_')).replace("+", "%20")}") ?: return null)
        if (sum.optString("type") == "disambiguation") return "\"$title\" could mean a few things. Be a little more specific?"
        val extract = sum.optString("extract").takeIf { it.isNotBlank() } ?: return null
        return Knowledge.shorten(extract)
    }

    private fun news(): String? {
        val rss = get("https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en") ?: return null
        val titles = Regex("<item>.*?<title>(?:<!\\[CDATA\\[)?(.*?)(?:]]>)?</title>", RegexOption.DOT_MATCHES_ALL).findAll(rss)
            .map { it.groupValues[1].substringBeforeLast(" - ").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").trim() }
            .filter { it.isNotBlank() }.take(3).toList()
        if (titles.isEmpty()) return null
        return "Top headlines. One: ${titles[0]}." + (titles.getOrNull(1)?.let { " Two: $it." } ?: "") + (titles.getOrNull(2)?.let { " Three: $it." } ?: "")
    }
}
