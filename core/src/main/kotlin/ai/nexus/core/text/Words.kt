package ai.nexus.core.text

/**
 * One word of what was heard, with where it sits in the original text. Commands are matched on the cleaned word
 * [w]; free text (a message, a search) is cut from the original by [start]/[end], so it keeps its exact wording.
 */
data class Tok(val w: String, val start: Int, val end: Int)

object Words {
    private val rawWord = Regex("""[\p{L}\p{N}₹$][\p{L}\p{N}'’.:%+#@&_₹$,*/×÷^-]*|[+*/×÷^=]|-(?=\s|$)""")
    private val mathToken = Regex("""^[\d.]+([+*/×÷^-][\d.]+)+$""")
    private val tlds = setOf("com", "in", "org", "net", "co", "io", "ai", "app", "dev", "me", "tv", "info", "edu", "gov", "uk", "us", "xyz", "store", "shop", "online", "site", "tech")
    private val amPm = Regex("""^([ap])\.?m\.?$""")

    /** Splits [raw] into cleaned, lower-case words that remember their place in [raw]. */
    fun tokenize(raw: String): List<Tok> {
        val out = ArrayList<Tok>()
        for (m in rawWord.findAll(raw)) {
            var s = m.value
            var end = m.range.last + 1
            // Trailing punctuation that belongs to the sentence, not the word.
            while (s.isNotEmpty() && s.last() in ".,:'’-&_") { s = s.dropLast(1); end-- }
            if (s.isEmpty()) continue
            for (w in clean(s)) out += Tok(w, m.range.first, end)
        }
        return out
    }

    /** One raw word → zero or more matching words. */
    private fun clean(raw: String): List<String> {
        var s = raw.lowercase().replace('’', '\'')
        if (mathToken.matches(s)) return Regex("""[+*/×÷^-]|[\d.]+""").findAll(s).map { it.value }.toList()
        if (s.length == 1 && s[0] in "+*/×÷^=-") return listOf(s)
        amPm.find(s)?.let { return listOf(it.groupValues[1] + "m") }
        // 20,000 → 20000 ; but "rahul,mom" → two words
        if (Regex("""^\d{1,3}(,\d{3})+(\.\d+)?$""").matches(s)) s = s.replace(",", "")
        if (s.contains(',')) return s.split(',').filter { it.isNotBlank() }.flatMap { clean(it) }
        // Domains keep their dots; times keep their colon; decimals keep their point.
        val looksDomain = s.contains('.') && s.substringAfterLast('.') in tlds && s.substringBeforeLast('.').any { it.isLetterOrDigit() }
        if (!looksDomain && s.contains('.') && !Regex("""^\d+\.\d+$""").matches(s)) {
            return s.split('.').filter { it.isNotBlank() }.flatMap { clean(it) }
        }
        // wi-fi → wifi, e-mail → email; keep hyphens out of words.
        if (s.contains('-') && s.length > 1) s = s.replace("-", "")
        return if (s.isBlank()) emptyList() else listOf(s)
    }

    /** The original text between two words (inclusive), exactly as heard. */
    fun span(raw: String, toks: List<Tok>, from: Int, toExclusive: Int): String {
        if (from >= toExclusive || from !in toks.indices) return ""
        val a = toks[from].start
        val b = toks[toExclusive - 1].end
        return raw.substring(a, b).trim()
    }

    // ------------------------------------------------------------------ normalisation

    /** Speech-recognition spellings and split words that mean one thing. Longest first. */
    private val merges: List<Pair<List<String>, String>> = listOf(
        "what's app" to "whatsapp", "whats app" to "whatsapp", "watts app" to "whatsapp", "what sapp" to "whatsapp", "whatsapp's" to "whatsapp",
        "whatsapp business" to "whatsappbusiness", "you tube" to "youtube", "u tube" to "youtube", "youtube's" to "youtube",
        "yt music" to "ytmusic", "youtube music" to "ytmusic", "insta gram" to "instagram", "face book" to "facebook",
        "wi fi" to "wifi", "why fi" to "wifi", "wifi's" to "wifi", "blue tooth" to "bluetooth", "hot spot" to "hotspot",
        "air plane" to "airplane", "aeroplane" to "airplane", "aero plane" to "airplane", "flight mode" to "airplane mode",
        "torch light" to "torch", "flash light" to "flashlight", "screen shot" to "screenshot", "screen shots" to "screenshots",
        "g mail" to "gmail", "gee mail" to "gmail", "play store" to "playstore", "google play store" to "playstore", "google play" to "playstore",
        "snap chat" to "snapchat", "linked in" to "linkedin", "jio saavn" to "jiosaavn", "jio cinema" to "jiocinema", "jio hotstar" to "hotstar",
        "spot ify" to "spotify", "spotify's" to "spotify", "net flix" to "netflix", "tele gram" to "telegram", "true caller" to "truecaller",
        "phone pe" to "phonepe", "g pay" to "gpay", "google pay" to "gpay", "pay tm" to "paytm", "dark theme" to "dark mode",
        "do not disturb" to "dnd", "don't disturb" to "dnd", "d n d" to "dnd", "n f c" to "nfc", "g p s" to "gps", "q r" to "qr",
        "auto rotate" to "autorotate", "auto rotation" to "autorotate", "screen rotation" to "autorotate", "auto-rotate" to "autorotate",
        "mobile data" to "mobiledata", "cellular data" to "mobiledata", "data connection" to "mobiledata",
        "battery saver" to "batterysaver", "power saver" to "batterysaver", "power saving" to "batterysaver", "battery saving" to "batterysaver",
        "lock screen" to "lockscreen", "home screen" to "homescreen", "dial pad" to "dialpad", "key pad" to "dialpad",
        "loud speaker" to "loudspeaker", "speaker phone" to "loudspeaker", "speakerphone" to "loudspeaker",
        "e mail" to "email", "text message" to "sms", "s m s" to "sms", "stop watch" to "stopwatch", "count down" to "countdown",
        "per cent" to "percent", "o'clock" to "oclock", "o clock" to "oclock",
        "dot com" to ".com", "dot in" to ".in", "dot org" to ".org", "dot net" to ".net", "dot co" to ".co", "dot io" to ".io",
    ).map { (k, v) -> k.split(' ') to v }.sortedByDescending { it.first.size }

    /** Contractions, with and without the apostrophe, so phrases only need one spelling. */
    private val contractions: Map<String, List<String>> = mapOf(
        "what's" to "what is", "whats" to "what is", "where's" to "where is", "wheres" to "where is", "who's" to "who is",
        "whos" to "who is", "how's" to "how is", "hows" to "how is", "when's" to "when is", "it's" to "it is",
        "that's" to "that is", "thats" to "that is", "there's" to "there is", "theres" to "there is", "here's" to "here is",
        "let's" to "let us", "lets" to "let us", "i'm" to "i am", "im" to "i am", "i'll" to "i will", "i'd" to "i would",
        "i've" to "i have", "you're" to "you are", "don't" to "do not", "dont" to "do not", "doesn't" to "does not",
        "doesnt" to "does not", "can't" to "can not", "cant" to "can not", "cannot" to "can not", "won't" to "will not",
        "isn't" to "is not", "didn't" to "did not", "what're" to "what are", "today's" to "today's", "wanna" to "want to",
        "gonna" to "going to", "gimme" to "give me", "lemme" to "let me",
    ).mapValues { it.value.split(' ') }

    /** Politeness and wake words in front of a command. Longest first. */
    private val leadFillers: List<List<String>> = listOf(
        "hey jarvis", "hi jarvis", "hello jarvis", "ok jarvis", "okay jarvis", "yo jarvis", "jarvis",
        "can you please", "could you please", "would you please", "will you please", "can you", "could you", "would you", "will you",
        "i want you to", "i need you to", "i would like you to", "i want to", "i need to", "i would like to", "let us", "let me", "help me",
        "go ahead and", "please", "kindly", "just", "quickly", "now", "hey", "ok", "okay", "so", "um", "uh", "hmm", "and",
        "zara", "jaldi", "yaar", "bhai", "plz", "pls",
    ).map { it.split(' ') }.sortedByDescending { it.size }

    /** The words of [raw] with split names joined ("you tube"), and nothing else changed or dropped. */
    fun merged(raw: String): List<Tok> = mergePhrases(tokenize(raw))

    /** Cleans what was heard into the words commands are matched on. */
    fun normalize(raw: String): List<Tok> {
        var toks = tokenize(raw)
        toks = mergePhrases(toks)
        toks = toks.flatMap { t -> contractions[t.w]?.map { Tok(it, t.start, t.end) } ?: listOf(t) }
        toks = stripLead(toks)
        return toks
    }

    private val tailWords = setOf("please", "now", "jarvis", "thanks", "quickly", "plz", "pls", "yaar", "na", "asap", "immediately", "bro", "bhai", "dude", "ji", "okay", "ok", "sir", "boss", "fast")

    /** tail[i] is true when every word from i to the end is a trailing politeness word ("… please", "… right now"). */
    fun fillerTail(words: List<String>): BooleanArray {
        val n = words.size
        val tail = BooleanArray(n + 1)
        tail[n] = true
        var i = n - 1
        while (i >= 0) {
            val w = words[i]
            val pairStart = i > 0 && ((words[i - 1] == "thank" && w == "you") || (words[i - 1] == "for" && w == "me") || (words[i - 1] == "right" && (w == "now" || w == "away")))
            if (pairStart && tail[i + 1]) { tail[i] = true; tail[i - 1] = true; i -= 2; continue }
            if (w in tailWords && tail[i + 1]) { tail[i] = true; i--; continue }
            break
        }
        return tail
    }

    private fun mergePhrases(toks: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>(toks.size)
        var i = 0
        outer@ while (i < toks.size) {
            for ((words, to) in merges) {
                if (i + words.size > toks.size) continue
                var ok = true
                for (k in words.indices) if (toks[i + k].w != words[k]) { ok = false; break }
                if (!ok) continue
                val first = toks[i]; val last = toks[i + words.size - 1]
                if (to.startsWith(".") && out.isNotEmpty()) {
                    // "youtube dot com" → "youtube.com"
                    val prev = out.removeAt(out.size - 1)
                    out += Tok(prev.w + to, prev.start, last.end)
                } else {
                    to.split(' ').forEach { out += Tok(it, first.start, last.end) }
                }
                i += words.size
                continue@outer
            }
            out += toks[i]; i++
        }
        return out
    }

    private fun stripLead(toks: List<Tok>): List<Tok> {
        var t = toks
        var changed = true
        while (changed && t.isNotEmpty()) {
            changed = false
            for (f in leadFillers) {
                if (f.size <= t.size && f.indices.all { t[it].w == f[it] } && t.size > f.size) {
                    t = t.drop(f.size); changed = true; break
                }
            }
        }
        return t
    }
}
