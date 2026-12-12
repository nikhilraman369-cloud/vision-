package ai.nexus.core

import ai.nexus.core.command.Act
import ai.nexus.core.command.Brain
import ai.nexus.core.command.Cat
import ai.nexus.core.command.Command
import ai.nexus.core.command.Entry
import ai.nexus.core.command.Kind
import ai.nexus.core.command.Phrasebook
import ai.nexus.core.command.Template
import ai.nexus.core.command.Vocab
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Writes build/phrasebook.json, the input of tools/phrasebook (the printable phrasebook PDF).
 *
 * Every phrase in it is checked here: each command's own examples, plus extra phrasings built from its templates
 * that Jarvis reads as exactly that command. The parts you swap for your own (names, apps, messages, times) are
 * wrapped in ⟦ ⟧ so the PDF can highlight them.
 *
 * Runs only with PHRASEBOOK_EXPORT=1:
 *   PHRASEBOOK_EXPORT=1 ./gradlew :core:test --tests "ai.nexus.core.PhrasebookExport"
 */
class PhrasebookExport {
    private val brain = Brain(FakeWorld())

    /** How many extra phrasings each command gets on top of its examples. */
    private val extraPerCommand = 4

    /** Hindi words used in the templates and lists; phrases with them get the Hinglish mark in the PDF. */
    private val hinglish = setOf(
        "aage", "aaj", "aawaz", "aaya", "awaaz", "aur", "baad", "baar", "bacha", "bachi", "badha", "badhao", "baj", "baja", "bajao",
        "baje", "bana", "banao", "band", "bandh", "bas", "bata", "batao", "bhej", "bhejo", "bol", "bolo", "bulao", "chal", "chala",
        "chalao", "chalo", "chalu", "chhodo", "daalo", "daba", "dabao", "dalo", "de", "dena", "dheema", "dheere", "dhoondo", "dhundho",
        "dhundo", "dijiye", "dikha", "dikhao", "din", "dobara", "dur", "ek", "fir", "gaya", "ghar", "ghuma", "ghumao", "hai", "hain",
        "hatao", "ho", "hoon", "hota", "hu", "hua", "ja", "jaaun", "jaisa", "jana", "jao", "jaun", "jaye", "ka", "kaat", "kab", "kaha",
        "kahan", "kaho", "kaisa", "kaise", "kam", "kar", "kardo", "karo", "kaun", "kaunsa", "ke", "keh", "kehte", "khali", "khatam",
        "kheecho", "kheench", "khicho", "khojo", "khol", "kholna", "kholo", "ki", "kis", "kisne", "kitna", "kitne", "kitni", "kiya",
        "ko", "kon", "konsa", "kuch", "kya", "kyun", "laga", "lagao", "le", "lelo", "lga", "liye", "lo", "mangao", "mat", "matlab",
        "mausam", "mein", "meri", "mila", "milao", "mitao", "mosam", "nahi", "nazdeek", "ne", "neeche", "niche", "paas", "padho",
        "pahunchu", "par", "pe", "peeche", "pehle", "phir", "piche", "pichhla", "pichla", "poocho", "puchho", "puchiye", "pucho",
        "raasta", "raha", "rahega", "rakho", "rasta", "rehne", "rok", "roko", "ruk", "ruko", "sa", "saara", "saare", "saari", "sab",
        "sare", "se", "suna", "sunao", "tez", "thoda", "utha", "uthao", "vapas", "wala", "wali", "wapas", "ye", "yeh", "zyada", "upar",
        "jalao", "jala", "bujhao", "bujha", "agla", "milte", "kal", "likh", "likho", "padh", "chalu",
    )

    /** Spellings that exist only to catch a misheard word; a person never needs to say them. */
    private val avoid = setOf(
        "messege", "fon", "kol", "msg", "msgs", "ss", "mike", "lga", "awaz", "aawaz", "mosam", "niche", "dhundho", "dhundo", "piche",
        "pucho", "puchho", "kardo", "kheecho", "kheench", "vapas", "pichhla", "kon", "konsa", "hu", "ye", "sare", "gana", "of", "wa",
        "bandh", "jaun", "rasta", "dms", "prev", "texted", "pinged", "messaged", "responded", "replied", "dialled", "pics", "pic", "ka",
    )

    /** Template words in their cleaned form, as a person would read them. */
    private val display = mapOf(
        "wifi" to "Wi-Fi", "ytmusic" to "YouTube Music", "youtube" to "YouTube", "whatsapp" to "WhatsApp", "whatsappbusiness" to "WhatsApp Business",
        "batterysaver" to "battery saver", "playstore" to "Play Store", "mobiledata" to "mobile data", "autorotate" to "auto rotate",
        "autorotation" to "auto rotation", "homescreen" to "home screen", "lockscreen" to "lock screen", "bluetooth" to "Bluetooth",
        "gps" to "GPS", "nfc" to "NFC", "dnd" to "DND", "sms" to "SMS", "otp" to "OTP", "upi" to "UPI", "qr" to "QR", "tv" to "TV",
        "url" to "URL", "os" to "OS", "ram" to "RAM", "inr" to "INR", "usd" to "USD", "atm" to "ATM", "cvv" to "CVV", "google" to "Google",
        "chrome" to "Chrome", "android" to "Android", "telegram" to "Telegram", "uber" to "Uber", "ola" to "Ola", "rapido" to "Rapido",
        "shazam" to "Shazam", "facetime" to "FaceTime", "duo" to "Duo", "dm" to "DM", "i" to "I", "wlan" to "WLAN", "bt" to "BT",
        "4g" to "4G", "5g" to "5G", "aod" to "AOD", "cc" to "CC", "yt" to "YT", "fb" to "FB", "imdb" to "IMDb", "github" to "GitHub",
        "linkedin" to "LinkedIn", "jiosaavn" to "JioSaavn", "chatgpt" to "ChatGPT", "vpn" to "VPN", "sim" to "SIM", "km" to "km",
        "spotify" to "Spotify", "instagram" to "Instagram", "insta" to "Insta", "amazon" to "Amazon", "flipkart" to "Flipkart",
        "myntra" to "Myntra", "meesho" to "Meesho", "ajio" to "AJIO", "maps" to "Maps", "wikipedia" to "Wikipedia", "wiki" to "Wiki",
        "twitter" to "Twitter", "x" to "X", "reddit" to "Reddit", "pinterest" to "Pinterest", "zomato" to "Zomato", "swiggy" to "Swiggy",
        "blinkit" to "Blinkit", "zepto" to "Zepto", "bigbasket" to "BigBasket", "quora" to "Quora", "netflix" to "Netflix",
        "hotstar" to "Hotstar", "prime" to "Prime", "saavn" to "Saavn", "facebook" to "Facebook", "snapchat" to "Snapchat",
        "messenger" to "Messenger", "signal" to "Signal", "gmail" to "Gmail", "wynk" to "Wynk", "soundcloud" to "SoundCloud",
        "gemini" to "Gemini", "bard" to "Bard", "claude" to "Claude", "perplexity" to "Perplexity", "copilot" to "Copilot", "openai" to "OpenAI",
        "gpt" to "GPT", "meta" to "Meta", "apple" to "Apple", "hindi" to "Hindi", "english" to "English", "marathi" to "Marathi",
        "tamil" to "Tamil", "telugu" to "Telugu", "kannada" to "Kannada", "malayalam" to "Malayalam", "bengali" to "Bengali",
        "bangla" to "Bangla", "gujarati" to "Gujarati", "punjabi" to "Punjabi", "urdu" to "Urdu", "spanish" to "Spanish", "french" to "French",
        "german" to "German", "japanese" to "Japanese", "chinese" to "Chinese", "mandarin" to "Mandarin", "korean" to "Korean",
        "arabic" to "Arabic", "russian" to "Russian", "italian" to "Italian", "portuguese" to "Portuguese", "nepali" to "Nepali",
        "sanskrit" to "Sanskrit", "odia" to "Odia", "oriya" to "Oriya", "celsius" to "Celsius", "fahrenheit" to "Fahrenheit",
        "lens" to "Lens", "jarvis" to "Jarvis", "today's" to "today's", "tomorrow's" to "tomorrow's",
    )

    /** Names in the closed lists (where "gaana" is the app, not the word for song). */
    private val listDisplay = display + ("gaana" to "Gaana")

    /** Words that carry no meaning of their own; extra phrasings are picked for new meaningful words. */
    private val filler = setOf(
        "the", "a", "an", "my", "me", "this", "that", "it", "all", "to", "for", "on", "in", "of", "with", "please", "now", "just",
        "some", "any", "one", "up", "kar", "do", "karo", "de", "ko", "ka", "ki", "ke", "se", "pe", "par", "mein", "hai", "ho", "is",
        "are", "am", "i", "you", "your", "at", "by", "from", "and", "so", "then", "here", "there", "what", "which",
    )

    /** Ways of saying things that are correct but read badly in a printed list. */
    private val odd = listOf(
        " the the ", " a the ", " my the ", " the my ", " the a ", " this the ", " the this ", " it the ", " to to ", " on on ",
        " switch to set as wallpaper ", " captions to this ", " close the dark mode ", " go to location $", " on (?!the )\\w+ app $",
        " go repost ", " start the bluetooth ", " (like|dislike|follow|save|download|repost) to ", " (like|dislike|follow|unfollow|save|download|repost|subscribe|unsubscribe) (this|the) (it) ",
        " switch to (torch|flashlight|wi-fi|bluetooth|hotspot|location|nfc|gps|mobile data) ", "^ go (switch|flip|change|rotate|set|make|use) ",
        " please please ", " now now ", " the it ", " it this ", " this it ", " my my ", " the my ", " me me ",
        // a / an before the wrong sound
        " a [aeiou]\\w* ", " an [^aeiou ]\\w* ",
        // "see me", "install me": only some verbs take "me"
        " (see|view|open|look up|look for|install|check|play|resume|pause|record|watch|read|search) me ",
        " (my|the|a|an|this|that) (it|this|that) ", " it (one|alarm|call|song|video|photo|timer|chat|message|post|note) ",
        " the (for|to|in|on|at|by|with|of|from|and) ", " (pick up|pickup) (it|this|that) ", " pickup ",
        " (on|at|for|by|in|till|of) (on|at|for|by|in|till) ", " everything the ", " all what ", " into on ", " like in ",
        " (buds|watch|headset|earphones|headphones|earbuds|speaker) (buds|watch|headset|earphones|headphones|earbuds|speaker) ",
        " take off hold (this|the) ", " my it ", " has \\w+ send ", " send back yet ", " who wrote to ", " one who ", " guy that ",
        " take my phone ", " on sim ", " using duo ", " over duo ", " via duo ", " till ", " mein bolo ", " whether ", " ask \\w+ that ",
        " (play|watch|show|see) (next|prev|previous|earlier) (page|item|tab) ", " show on ", " (go to|hit|pick) \\S+ (link|item|inside) ",
        " remove search bar ", " zoom into ", " select everything ", " view all multitasking ", " see my overview ", " flip to earlier ",
        " expand status ", " keep ringer into ", " set my sound in ", " run the timer on ", " put call with ", " score ?card ",
        " in kg ", " scorecard ", " look up \\S+ at ", " which says ", " to do list ", " current sound level ", " me command list ",
        " for in ", " named \\S+ on ", " shut status ", " drag down shade ", " expand quick tiles ", " find car ",
        " check traffic like ", " drive \\S+ \\S+ $", " in my (bike|car|walk) ", " application on play store ",
        " all open $", " away all $", " enlarge bigger ", " in into ", " on (number|cell) ", " facetime \\S+ (via|through|using|over) ",
        " (over|via|using|through) (google )?meet ", " (guy|girl) who ", " take phone ", " take off hold ", " (enable|disable) voice ",
        " drop ", " re ", " has \\S+ text $", " stream about ", " a few ", " next number ", "^ min ", " make shot ", " get into ",
        " set mobile ", " more bright ", "^ (make|change|set) (the )?(text|letters|font) $", " events the ", " at tonight ",
        " make session ", " like towards ", " score live ", " to usd ", " explain how ", " into \\S+ (kya|me|mein) ",
        " weather like at ", " ask \\S+ if ", " view download $", " wipe box ", "^ see \\S+ in ", " : ", " telling ", " has \\S+ sent $", " show me about ",
        " skip number ", "^ full ", " shoot shot ", " make image ", " how much is [a-z]", " explain (why|how) ", " me bolo ",
        " weather like ", " go to download $", " ideas live score ", "^ zero ", " make photograph ", " number who ", " book session ", " (person|number) who called", " silence voice ", " (watch|play|show) (next|previous|earlier) (?!video|song|reel|episode|short|track|photo|story|picture)\\w+ ",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** Example values for slots a command's own examples never fill. */
    private fun defaultFill(kind: Kind): String = when (kind) {
        Kind.APP -> "YouTube"; Kind.CONTACT -> "Rahul"; Kind.TEXT -> "I'm on my way"; Kind.QUERY -> "best phones under 20000"
        Kind.SONG -> "Arijit Singh"; Kind.PLACE -> "India Gate"; Kind.LABEL -> "Downloads"; Kind.ITEM -> "milk"; Kind.NUMBER -> "5"
        Kind.PERCENT -> "50 percent"; Kind.TIME -> "7 am"; Kind.DURATION -> "10 minutes"; Kind.WHEN -> "tomorrow at 9 am"
        Kind.ORDINAL -> "second"; Kind.URL -> "wikipedia.org"; Kind.MATH -> "25 times 4"; Kind.MONEY -> "500 rupees"
        else -> Vocab.of(kind).values.first().first().let { w -> w.split(' ').joinToString(" ") { display[it] ?: it } }
    }

    /** Slots whose words are the phrase itself rather than something you swap in. */
    private val notMarked = setOf(Kind.ONOFF, Kind.DIR)

    private sealed class Piece
    private class W(val w: String) : Piece()
    private class S(val name: String, val kind: Kind) : Piece()

    /** Concrete word/slot sequences of a template (at most [limit]). */
    private fun expand(t: Template, limit: Int = 3000): List<List<Piece>> {
        val out = ArrayList<List<Piece>>()
        fun go(list: List<Template.El>, idx: Int, rest: List<Pair<List<Template.El>, Int>>, acc: List<Piece>) {
            if (out.size >= limit) return
            if (idx >= list.size) {
                if (rest.isEmpty()) { out += acc; return }
                val (l, k) = rest.last()
                go(l, k, rest.dropLast(1), acc); return
            }
            when (val e = list[idx]) {
                is Template.Word -> go(list, idx + 1, rest, acc + W(e.w))
                is Template.Slot -> go(list, idx + 1, rest, acc + S(e.name, e.kind))
                is Template.Group -> {
                    if (e.optional) go(list, idx + 1, rest, acc)
                    for (alt in e.alts) go(alt, 0, rest + (list to idx + 1), acc)
                }
            }
        }
        go(t.els, 0, emptyList(), emptyList())
        return out
    }

    private fun only(e: Entry, phrase: String): Command? {
        val p = brain.understand(phrase)
        val c = p.commands.singleOrNull() ?: return null
        return c.takeIf { it.act == e.act && !it.fallback }
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()

    /** A phrasing a person would actually say and read comfortably. */
    private fun natural(words: List<Piece>, fills: Map<String, String>): Boolean {
        val plain = words.filterIsInstance<W>().map { it.w }
        if (plain.any { it in avoid }) return false
        for (i in words.indices) {
            val p = words[i]
            // "like to this video": a button followed by "to" only works for "subscribe to".
            if (p is S && p.kind == Kind.BUTTON && (words.getOrNull(i + 1) as? W)?.w == "to" && fills[p.name]?.endsWith("subscribe") != true) return false
            val next = (words.getOrNull(i + 1) as? W)?.w
            // "pair Boat Airdopes buds": the name already says what it is.
            if (p is S && next in setOf("buds", "watch", "headset", "earphones", "headphones", "earbuds", "speaker")) return false
            // "hit OK menu", "pick Allow item": say the label alone.
            if (p is S && p.kind == Kind.LABEL && next in setOf("menu", "key", "icon", "item", "link", "option", "options", "tab", "inside", "switch", "text", "checkbox", "toggle", "field", "box", "entry", "card", "row")) return false
            // "via WhatsApp hello": the message needs "saying" (or "that", "ki") before it.
            if (p is S && p.kind == Kind.TEXT && words.getOrNull(i - 1) is S) return false
            if (p is S && p.kind == Kind.TEXT && (words.getOrNull(i - 1) as? W)?.w == "to") return false
        }
        return true
    }

    /** Wraps the parts of [phrase] you swap for your own in ⟦ ⟧. */
    private fun mark(phrase: String, cmd: Command): String {
        val spans = cmd.slots.values.filter { it.kind !in notMarked && it.raw.isNotBlank() }.map { it.raw.trim() }.distinct().sortedByDescending { it.length }
        val taken = BooleanArray(phrase.length)
        val marks = ArrayList<IntRange>()
        for (s in spans) {
            val re = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(s) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
            val m = re.findAll(phrase).firstOrNull { r -> r.range.none { taken[it] } } ?: continue
            m.range.forEach { taken[it] = true }
            marks += m.range
        }
        val sb = StringBuilder(phrase)
        for (r in marks.sortedByDescending { it.first }) { sb.insert(r.last + 1, '⟧'); sb.insert(r.first, '⟦') }
        return sb.toString()
    }

    private fun isHinglish(phrase: String) = norm(phrase).split(' ').any { it in hinglish }

    /** Extra, checked phrasings for [e] that its examples don't already show. */
    private fun extras(e: Entry, taken: MutableSet<String>): List<Pair<String, Command>> {
        // What the examples put in each slot, so built phrases use the same kind of values.
        // Each example's values together, so a built phrase keeps pairs that belong together ("headphones" with "Amazon").
        val sets = e.examples.mapNotNull { ex -> only(e, ex)?.let { c -> (c.template ?: "") to c.slots.mapValues { it.value.raw } } }

        val seenWords = e.examples.flatMap { norm(it).split(' ') }.filter { it !in filler }.toMutableSet()
        val candidates = ArrayList<Triple<String, Command, Set<String>>>()
        var turn = 0
        for (t in e.templates) {
            for (seq in expand(t)) {
                val need = seq.filterIsInstance<S>().map { it.name }.toSet()
                // Prefer this template's own examples, then any example that has every value needed.
                val pool = sets.filter { it.first == t.source && it.second.keys.containsAll(need) }.ifEmpty { sets.filter { it.second.keys.containsAll(need) } }
                val chosen = if (pool.isNotEmpty()) pool[turn++ % pool.size].second else emptyMap()
                val slotFill = HashMap<String, String>()
                for (p in seq) if (p is S && p.name !in slotFill) {
                    slotFill[p.name] = chosen[p.name] ?: sets.firstNotNullOfOrNull { it.second[p.name] } ?: defaultFill(p.kind)
                }
                if (!natural(seq, slotFill)) continue
                val phrase = seq.joinToString(" ") { p -> if (p is W) display[p.w] ?: p.w else slotFill[(p as S).name]!! }
                    .replace(Regex(" +"), " ").trim()
                if (phrase.split(' ').size > 10) continue
                val padded = " " + phrase.lowercase() + " "
                if (odd.any { it.containsMatchIn(padded) }) continue
                val key = norm(phrase)
                if (key in taken) continue
                val cmd = only(e, phrase) ?: continue
                // Same meaning as the template promises (on/off, which button, which page...).
                if (t.fixed.any { (k, v) -> cmd.fixed[k] != v }) continue
                if (t.slotNames.any { it !in cmd.slots && it !in cmd.fixed }) continue
                taken += key
                candidates += Triple(phrase, cmd, key.split(' ').filter { it !in filler }.toSet())
            }
        }
        // Pick the most different ones: each new pick should teach new words.
        val picked = ArrayList<Pair<String, Command>>()
        val pool = candidates.toMutableList()
        while (picked.size < extraPerCommand && pool.isNotEmpty()) {
            // New meaningful words first, then the plainest (fewest little words), then the shortest.
            val best = pool.maxWith(compareBy<Triple<String, Command, Set<String>>> { c -> minOf(2, c.third.count { it !in seenWords }) }
                .thenBy { c -> -(norm(c.first).split(' ').count { it in filler }) }
                .thenBy { -it.first.length })
            if (best.third.none { it !in seenWords }) break
            pool.remove(best)
            picked += best.first to best.second
            seenWords += best.third
        }
        return picked
    }

    @Test
    fun export() {
        if (System.getenv("PHRASEBOOK_EXPORT") != "1") return
        val taken = HashSet<String>()
        Phrasebook.entries.forEach { e -> e.examples.forEach { taken += norm(it) } }
        var nExamples = 0
        var nMore = 0
        val bad = ArrayList<String>()

        val cats = buildJsonArray {
            for (cat in Cat.entries) {
                val entries = Phrasebook.entries.filter { it.cat == cat && it.act != Act.ANYTHING }
                if (entries.isEmpty()) continue
                add(buildJsonObject {
                    put("key", cat.name); put("title", cat.title); put("blurb", cat.blurb)
                    putJsonArray("entries") {
                        for (e in entries) add(buildJsonObject {
                            put("act", e.act.name); put("title", e.title)
                            e.tip?.let { put("tip", it) }
                            putJsonArray("patterns") { e.templates.forEach { add(JsonPrimitive(it.pretty())) } }
                            putJsonArray("examples") {
                                for (ex in e.examples) {
                                    val cmd = only(e, ex)
                                    if (cmd == null) { bad += "$ex (${e.act})"; continue }
                                    nExamples++
                                    add(buildJsonObject { put("text", mark(ex, cmd)); put("hinglish", isHinglish(ex)) })
                                }
                            }
                            putJsonArray("more") {
                                for ((p, cmd) in extras(e, taken)) {
                                    nMore++
                                    add(buildJsonObject { put("text", mark(p, cmd)); put("hinglish", isHinglish(p)) })
                                }
                            }
                        })
                    }
                })
            }
        }

        val words = buildJsonObject {
            for (k in listOf(Kind.SETTING, Kind.PAGE, Kind.BUTTON, Kind.MSGAPP, Kind.MUSICAPP, Kind.SITE, Kind.AI, Kind.LANG, Kind.RINGER, Kind.TRAVEL, Kind.STREAM)) {
                putJsonObject(k.name) {
                    put("label", Template.slotLabel(Template.Slot(k.name.lowercase(), k)))
                    putJsonArray("items") {
                        for ((key, ways) in Vocab.of(k)) {
                            val shown = ways.filter { w -> w.split(' ').none { it in hinglish || it in avoid } }
                                .map { w -> w.split(' ').joinToString(" ") { listDisplay[it] ?: it } }.distinct()
                            if (shown.isEmpty()) continue
                            add(buildJsonObject { put("key", key); putJsonArray("ways") { shown.forEach { add(JsonPrimitive(it)) } } })
                        }
                    }
                }
            }
        }

        val root = buildJsonObject {
            put("commands", Phrasebook.entries.count { it.act != Act.ANYTHING })
            put("examples", nExamples); put("more", nMore); put("phrases", nExamples + nMore)
            put("categories", cats)
            put("words", words)
            put("hinglish", JsonArray(hinglish.sorted().map { JsonPrimitive(it) }))
            // For tidying the patterns in the book: misheard spellings to leave out, and how words are written.
            put("avoid", JsonArray(avoid.sorted().map { JsonPrimitive(it) }))
            put("display", buildJsonObject { display.toSortedMap().forEach { (k, v) -> put(k, v) } })
        }
        val out = File("build/phrasebook.json")
        out.writeText(Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), root))
        println("phrasebook.json: ${root["commands"]} commands, $nExamples examples + $nMore more = ${nExamples + nMore}")
        assertTrue(bad.isEmpty(), "examples not read as their command: $bad")
    }
}
