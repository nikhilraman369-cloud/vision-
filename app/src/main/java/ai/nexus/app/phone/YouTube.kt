package ai.nexus.app.phone

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Finds the top YouTube video for a search, so "play … on YouTube" starts the video instead of a results page. */
object YouTube {
    private val videoRenderer = Regex(""""videoRenderer":\{"videoId":"([A-Za-z0-9_-]{11})"""")
    private val anyVideo = Regex(""""videoId":"([A-Za-z0-9_-]{11})"""")

    fun videoId(query: String): String? = runCatching { innertube(query) }.getOrNull() ?: runCatching { resultsPage(query) }.getOrNull()

    private fun innertube(q: String): String? {
        val body = """{"context":{"client":{"clientName":"WEB","clientVersion":"2.20251120.01.00","hl":"en","gl":"IN"}},"query":${json(q)}}"""
        val c = URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 5000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", UA)
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode !in 200..299) return null
        val text = c.inputStream.bufferedReader().use { it.readText() }
        return videoRenderer.find(text)?.groupValues?.get(1)
    }

    private fun resultsPage(q: String): String? {
        val c = URL("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8")).openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 6000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
        c.setRequestProperty("Cookie", "CONSENT=YES+1")
        if (c.responseCode !in 200..299) return null
        val text = c.inputStream.bufferedReader().use { it.readText() }
        return (videoRenderer.find(text) ?: anyVideo.find(text))?.groupValues?.get(1)
    }

    private fun json(s: String) = buildString {
        append('"')
        s.forEach { ch -> when (ch) { '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append(' '); else -> if (ch < ' ') append(' ') else append(ch) } }
        append('"')
    }

    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
}
