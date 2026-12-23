package ai.nexus.core.exec

import ai.nexus.core.command.Command
import ai.nexus.core.screen.ScreenSnapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import kotlin.math.roundToInt

// Maps, search, quick answers, notes and sharing. Answers show on screen; links open in their apps.

private fun parse(s: String?): JsonElement? = s?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }
private fun JsonElement?.obj(key: String): JsonElement? = (this as? JsonObject)?.get(key)
private fun JsonElement?.at(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)
private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull

internal fun Executor.navigate(cmd: Command): Outcome {
    val place = cmd.text("place") ?: "home"
    val mode = cmd.key("travel")
    val how = when (mode) { "w" -> " (walking)"; "l" -> " (bike)"; "b" -> " (cycle)"; "r" -> " (transit)"; else -> "" }
    // "How far is the airport": the route with its distance and time, without starting turn-by-turn.
    if (cmd.flag("preview")) return started(Intents.view("https://www.google.com/maps/dir/?api=1&destination=${Intents.encPlus(place)}"), "Route to $place")
    if (phone.start(Intents.navigate(place, mode))) return Outcome.done("Navigating to $place$how")
    return started(Intents.view("https://www.google.com/maps/dir/?api=1&destination=${Intents.encPlus(place)}"), "Directions to $place")
}

internal fun Executor.whereAmI(): Outcome {
    val loc = phone.location()
    if (loc != null) {
        val name = phone.placeName(loc.first, loc.second)
        if (name != null) return Outcome.answer("You're near $name", String.format(Locale.US, "%.5f, %.5f", loc.first, loc.second))
        return started(Intents.view(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", loc.first, loc.second, loc.first, loc.second)), "Your location")
    }
    val maps = installedFirst(listOf(Intents.MAPS))
    return if (maps != null && phone.openApp(maps)) Outcome.done("Maps", "You're the blue dot.") else Outcome.fail("Couldn't find your location", "Turn on location.")
}

internal fun Executor.cab(cmd: Command): Outcome {
    val place = cmd.text("place")
    val want = cmd.key("cab") ?: cmd.text("cab")
    val order = when (want) {
        "uber" -> listOf("com.ubercab")
        "ola" -> listOf("com.olacabs.customer")
        "rapido" -> listOf("com.rapido.passenger")
        "auto" -> listOf("com.rapido.passenger", "com.olacabs.customer", "com.ubercab")
        else -> listOf("com.ubercab", "com.olacabs.customer", "com.rapido.passenger")
    }
    val pkg = installedFirst(order)
    val note = "Confirm the ride yourself."
    if (pkg == "com.ubercab") {
        val drop = place?.let { "&dropoff[formatted_address]=${Intents.encPlus(it)}" } ?: ""
        if (phone.start(Intents.view("uber://?action=setPickup&pickup=my_location$drop", pkg))) return Outcome.done("Uber" + (place?.let { " to $it" } ?: ""), note)
    }
    if (pkg != null && phone.openApp(pkg)) return Outcome.done(appLabel(pkg) + (place?.let { " · going to $it" } ?: ""), note)
    return started(Intents.view("https://m.uber.com/ul/?action=setPickup&pickup=my_location" + (place?.let { "&dropoff[formatted_address]=${Intents.encPlus(it)}" } ?: "")), "Book a ride", note)
}

internal fun Executor.traffic(cmd: Command): Outcome {
    val place = cmd.text("place")
    return if (place != null) started(Intents.view("https://www.google.com/maps/dir/?api=1&destination=${Intents.encPlus(place)}&travelmode=driving"), "Traffic to $place")
    else started(Intents.view("https://www.google.com/maps/@?api=1&map_action=map&layer=traffic"), "Traffic map")
}

/** "Search for X": in the app you're in when it has search, else Google. */
internal fun Executor.search(q: String): Outcome {
    if (q.isBlank()) return Outcome.fail("Search for what?")
    val fg = here()
    if (fg != null && !phone.isLauncher(fg) && fg != Intents.JARVIS && !Find.isMoneyApp(fg)) {
        Intents.searchIn(fg, q)?.let { if (phone.start(it)) return Outcome.done("Searching $q", appLabel(fg)) }
        if (!phone.locked() && needScreen() == null && inAppSearch(q)) return Outcome.done("Searching $q", appLabel(fg))
    }
    return google(q)
}

internal fun Executor.google(q: String): Outcome {
    val query = q.trim().ifEmpty { return Outcome.fail("Search for what?") }
    if (phone.start(Intents.googleSearch(query)) || phone.start(Intents.googleUrl(query))) return Outcome.done("Searching Google", query)
    return Outcome.fail("No browser found")
}

private val siteNames = mapOf("ytmusic" to "YouTube Music", "playstore" to "Play Store", "youtube" to "YouTube", "imdb" to "IMDb", "github" to "GitHub", "linkedin" to "LinkedIn", "jiosaavn" to "JioSaavn", "images" to "Google Images", "news" to "Google News", "bigbasket" to "BigBasket", "prime" to "Prime Video")

internal fun Executor.siteSearch(site: String, q: String): Outcome {
    val name = siteNames[site] ?: cap(site)
    if (q.isBlank()) {
        // "Search on YouTube": open it with the search box ready.
        val pkg = Intents.sitePackages[site]?.takeIf { phone.installed(it) } ?: return Outcome.fail("Search $name for what?")
        if (!phone.openApp(pkg)) return Outcome.fail("Couldn't open $name")
        needScreen()?.let { return it }
        look { Find.searchBox(it) != null || Find.searchButton(it) != null }?.let { s -> press(s, Find.searchBox(s) ?: Find.searchButton(s)!!) }
        return Outcome.done("$name search", "Say \"type …\" to search.")
    }
    Intents.siteSearch(site, q)?.let { if (phone.start(it)) return Outcome.done("Searching $q", name) }
    val pkg = Intents.sitePackages[site]?.takeIf { phone.installed(it) }
    if (pkg != null && phone.openApp(pkg)) {
        needScreen()?.let { return it }
        if (inAppSearch(q)) return Outcome.done("Searching $q", name)
        return Outcome.done("Opened $name", "Search for $q there.")
    }
    return google("$q $name")
}

internal fun Executor.openUrl(url: String): Outcome {
    if (url.isBlank()) return Outcome.fail("Which website?")
    val full = if (url.startsWith("http")) url else "https://$url"
    return started(Intents.view(full), "Opened ${url.removePrefix("https://").removePrefix("http://").removePrefix("www.")}")
}

private val langNames = mapOf("hi" to "Hindi", "en" to "English", "mr" to "Marathi", "ta" to "Tamil", "te" to "Telugu", "kn" to "Kannada", "ml" to "Malayalam",
    "bn" to "Bengali", "gu" to "Gujarati", "pa" to "Punjabi", "ur" to "Urdu", "es" to "Spanish", "fr" to "French", "de" to "German", "ja" to "Japanese",
    "zh-CN" to "Chinese", "ko" to "Korean", "ar" to "Arabic", "ru" to "Russian", "it" to "Italian", "pt" to "Portuguese", "ne" to "Nepali", "sa" to "Sanskrit", "or" to "Odia")

internal fun Executor.translate(text: String, lang: String): Outcome {
    if (text.isBlank()) return Outcome.fail("Translate what?")
    val name = langNames[lang] ?: lang
    val json = parse(phone.fetch("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$lang&dt=t&q=${Intents.encPlus(text)}"))
    val out = (json.at(0) as? JsonArray)?.mapNotNull { it.at(0).str() }?.joinToString("")?.trim()
    if (!out.isNullOrBlank()) return Outcome.answer(out, "$text → $name")
    return started(Intents.view("https://translate.google.com/?sl=auto&tl=$lang&text=${Intents.enc(text)}&op=translate"), "Translating to $name", text)
}

private fun weatherWord(code: Int?): String = when (code) {
    0 -> "Clear sky"; 1 -> "Mostly clear"; 2 -> "Partly cloudy"; 3 -> "Cloudy"; 45, 48 -> "Foggy"
    51, 53, 55 -> "Drizzle"; 56, 57 -> "Freezing drizzle"; 61 -> "Light rain"; 63 -> "Rain"; 65 -> "Heavy rain"; 66, 67 -> "Freezing rain"
    71, 73, 75, 77 -> "Snow"; 80 -> "Light showers"; 81 -> "Showers"; 82 -> "Heavy showers"; 85, 86 -> "Snow showers"
    95 -> "Thunderstorm"; 96, 99 -> "Thunderstorm with hail"; else -> "Weather"
}

internal fun Executor.weather(cmd: Command): Outcome {
    val place = cmd.text("place")
    val h = cmd.heard.lowercase()
    val tomorrow = h.contains("tomorrow") || h.contains("kal")
    val rainy = h.contains("rain") || h.contains("umbrella") || h.contains("barish")
    var lat: Double? = null; var lon: Double? = null; var where: String? = place?.let { cap(it) }
    if (place != null) {
        val g = parse(phone.fetch("https://geocoding-api.open-meteo.com/v1/search?name=${Intents.encPlus(place)}&count=1&language=en")).obj("results").at(0)
        lat = g.obj("latitude").num(); lon = g.obj("longitude").num(); g.obj("name").str()?.let { where = it }
    } else phone.location()?.let { lat = it.first; lon = it.second; where = phone.placeName(it.first, it.second) }
    if (lat != null && lon != null) {
        val url = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f", lat, lon) +
            "&current=temperature_2m,apparent_temperature,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2"
        val w = parse(phone.fetch(url))
        val daily = w.obj("daily")
        val i = if (tomorrow) 1 else 0
        val hi = daily.obj("temperature_2m_max").at(i).num()?.roundToInt()
        val lo = daily.obj("temperature_2m_min").at(i).num()?.roundToInt()
        val rain = daily.obj("precipitation_probability_max").at(i).num()?.roundToInt()
        val cur = w.obj("current")
        val temp = cur.obj("temperature_2m").num()?.roundToInt()
        if (temp != null || hi != null) {
            val code = (if (tomorrow) daily.obj("weather_code").at(1) else cur.obj("weather_code")).num()?.toInt()
            val title = when {
                rainy && rain != null -> if (rain >= 50) "Rain likely ($rain%)" else if (rain >= 20) "Maybe rain ($rain%)" else "No rain expected"
                tomorrow -> "Tomorrow: ${weatherWord(code)}, $lo–$hi°"
                else -> "$temp° · ${weatherWord(code)}"
            }
            val parts = listOfNotNull(where, if (!tomorrow && hi != null) "High $hi° Low $lo°" else null, if (!rainy && rain != null) "Rain $rain%" else null,
                if (rainy && rain != null && rain >= 40) "Take an umbrella" else null)
            return Outcome.answer(title, parts.joinToString(" · "))
        }
    }
    return google("weather" + (place?.let { " in $it" } ?: "") + if (tomorrow) " tomorrow" else "")
}

internal fun Executor.news(q: String?): Outcome {
    val tail = "hl=en-IN&gl=IN&ceid=IN:en"
    val url = if (q.isNullOrBlank()) "https://news.google.com/?$tail" else "https://news.google.com/search?q=${Intents.encPlus(q)}&$tail"
    return started(Intents.view(url), if (q.isNullOrBlank()) "Top news" else "News: $q")
}

internal fun Executor.define(q: String): Outcome {
    val word = q.trim().lowercase().removePrefix("the word ").trim()
    if (word.isEmpty()) return Outcome.fail("Define what?")
    val j = parse(phone.fetch("https://api.dictionaryapi.dev/api/v2/entries/en/${Intents.enc(word)}")).at(0)
    val meaning = j.obj("meanings").at(0)
    val def = meaning.obj("definitions").at(0).obj("definition").str()
    if (def != null) {
        val pos = meaning.obj("partOfSpeech").str()
        val ex = meaning.obj("definitions").at(0).obj("example").str()
        return Outcome.answer("${cap(word)}: $def", listOfNotNull(pos, ex?.let { "\"$it\"" }).joinToString(" · ").ifBlank { null })
    }
    return google("define $word")
}

/** Puts [q] to an AI app. While it is still being said ([send] off) the words only appear in the app's box. */
internal fun Executor.askAi(ai: String, q: String, send: Boolean = true): Outcome {
    val (pkg, web) = Intents.aiApps[ai] ?: ("" to "https://www.google.com/search?q=")
    val name = when (ai) { "chatgpt" -> "ChatGPT"; "meta" -> "Meta AI"; else -> cap(ai) }
    if (pkg.isNotEmpty() && phone.installed(pkg)) {
        val opens = here() != pkg
        if (opens && !phone.openApp(pkg)) return Outcome.fail("Couldn't open $name")
        needScreen()?.let { return it }
        val s = waitApp(pkg, 8000) { Find.input(it) != null } ?: return Outcome.done("Opened $name", "Ask: $q")
        val box = Find.input(s)!!
        val w = writing.getOrPut(step) { Writing(shown(box), opened = opens) }
        if (shown(box) != q && !fill(box, q)) return Outcome.fail("Couldn't type in $name")
        w.now = q
        if (!send) return Outcome.done("Typing in $name")
        return if (pressSend()) Outcome.done("Asked $name", q) else Outcome.done("Question typed in $name", "Tap send.")
    }
    if (!send) return Outcome.done("")
    return started(Intents.view(web + Intents.encPlus(q)), "Asking $name", q)
}

internal fun Executor.note(cmd: Command): Outcome {
    val item = cmd.text("item")
    val list = cmd.flag("list")
    val text = cmd.text("text")?.let { dictation(it) } ?: item
    val notesPkg = installedFirst(listOf(Intents.KEEP)) ?: world.defaultApp("notes")?.takeIf { phone.installed(it) }
    if (text == null) return if (notesPkg != null && phone.openApp(notesPkg)) Outcome.done("Notes open") else Outcome.fail("No notes app")
    val title = if (list) "Shopping list" else text.split(' ').take(5).joinToString(" ")
    val body = if (list) "• $text" else text
    val specs = listOfNotNull(
        IntentSpec(Intents.CREATE_NOTE, type = "*/*", pkg = notesPkg, extras = mapOf(Intents.EXTRA_TITLE to cap(title), Intents.EXTRA_TEXT to body)),
        notesPkg?.let { IntentSpec(Intents.SEND, type = "text/plain", pkg = it, extras = mapOf(Intents.EXTRA_TEXT to body, Intents.EXTRA_SUBJECT to cap(title))) },
    )
    val started = specs.firstOrNull { phone.canStart(it) && phone.start(it) } ?: return Outcome.fail("No notes app", "Install Google Keep to save notes by voice.")
    // Keep and most notes apps save when you leave the editor; some show a Save button.
    if (!phone.locked() && needScreen() == null) {
        if (!pressLabel(listOf("Save", "Done", "✓", "Add", "OK"), 900) { !it.editable }) {
            if (phone.screen()?.packageName == (started.pkg ?: notesPkg)) { phone.global(Global.BACK); still(300) }
        }
        backToStart()
    }
    return Outcome.done(if (list) "Added to your shopping list" else "Noted", text)
}

internal fun Executor.share(cmd: Command): Outcome {
    needScreen()?.let { return it }
    safeHere()?.let { return it }
    val app = cmd.key("msgapp")
    val c = if (cmd.value("contact") != null) person(cmd, Executor.Need.WHATSAPP) else null
    val shareLabels = listOf("Share", "Share link", "Share video", "Share post", "Share photo", "Share via", "Send to")
    fun button(sc: ScreenSnapshot) = Find.byLabels(sc, shareLabels) { !it.editable } ?: Find.byIdPart(sc, "share")
    var s = look { button(it) != null } ?: phone.screen()!!
    var btn = button(s)
    if (btn == null && s.packageName == Intents.CHROME) {
        Find.byLabels(s, listOf("More options", "Customize and control Google Chrome"))?.let { press(s, it); s = waitFor(1500) { Find.byLabels(it, listOf("Share")) != null } ?: s }
        btn = Find.byLabels(s, listOf("Share", "Share…"))
    }
    if (btn == null) return Outcome.fail("No share button here")
    if (c != null && !confirm("Sharing with ${c.name}", null)) return Outcome.done("Cancelled")
    press(s, btn)
    if (app == null && c == null) return Outcome.done("Pick where to share")
    val target = when (app) { null, "whatsapp" -> "WhatsApp"; "w4b" -> "WA Business"; "sms" -> "Messages"; "email" -> "Gmail"; else -> cap(app) }
    if (!pressLabel(listOf(target, "$target Chat", "Chats"), 3500) { !it.editable }) return Outcome.done("Pick $target in the share menu")
    if (c == null) return Outcome.done("Sharing to $target")
    // The app's contact picker: search the name, pick it, send.
    val pick = waitFor(5000) { Find.searchButton(it) != null || Find.searchBox(it) != null } ?: return Outcome.done("Pick ${c.name}")
    val box = Find.searchBox(pick) ?: run { press(pick, Find.searchButton(pick)!!); waitFor(2000) { Find.input(it) != null }?.let { Find.input(it) } } ?: return Outcome.done("Pick ${c.name}")
    phone.setText(box, c.name)
    var row: ai.nexus.core.screen.UiNode? = null
    val r = waitFor(3000) { sc -> resultRow(sc, c.name).also { row = it } != null } ?: return Outcome.done("Pick ${c.name}")
    press(r, row!!)
    if (!pressSend()) return Outcome.done("Tap send", "${c.name} is picked.")
    still(700, quiet = 150)
    pressSend(1200) // the preview screen has its own Send
    waitFor(1500) { sendable(it) == null }
    backToStart()
    return Outcome.done("Shared with ${c.name}")
}
