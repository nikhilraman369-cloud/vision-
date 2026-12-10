package ai.nexus.core.nlu

/**
 * Cleans up an utterance before parsing while keeping the user's original
 * casing for anything that will be typed (comments, messages, queries).
 *
 *  - Devanagari → Hinglish
 *  - wake word and filler/politeness removal ("hey nexus", "please", "can you … for me", "zara")
 *  - common speech-recognition mistakes ("you tube" → "YouTube", "rails" → "Reels")
 */
object TextNormalizer {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val wakeWord = rx("^\\s*(?:(?:hey|hi|hello|ok|okay|oye|arre|are|yo)\\s+)?(?:ne?xu?s|jarvis|jarvi|jarvice|javis|jervis)\\b[\\s,.!:]*")
    private val wakeWordAnywhere = rx("\\b(?:hey|ok|okay)\\s+(?:nexus|jarvis)\\b[\\s,.!:]*")

    /**
     * Interjections that open a sentence but mean nothing ("Alright, open YouTube", "Hey, can you…", "Actually, call Priya").
     * Removed from the start of the whole utterance only, and only when a real request is left.
     */
    private val interjection = rx("^(?:hey|hi|hello|hiya|yo|oh|ah+|um+|uh+|hmm+|erm|er|alright|all right|okay so|ok so|okay|ok|so|actually|basically|anyway|jarvis|buddy|bro|dude|excuse me|sorry|quick question|real quick|one more thing|also|and)\\b[\\s,.!:]+|^(?:right|well|look|listen|yeah|yes|sure|cool|great|perfect|nice|thanks|thank you|now|please)\\s*[,.!:]+\\s*")
    /** "Hey ChatGPT, …" is talking to that app: keep the greeting so it is understood as "ask ChatGPT". */
    private val aiName = rx("^(?:chat ?gpt|chat ?gbt|chatgtp|chad ?gpt|gpt|claude|claud|gemini|jemini|gemni|bard|copilot|perplexity|meta ai|grok|deepseek)\\b")
    /** "hello type karo", "ok likh do": the interjection is the text to type, not a side remark. */
    private val payloadOnly = rx("^(?:type|write|likh|likho|likhna|likh do|send|send it|bhej|bhejo|bhej do|post|comment|reply|say|bolo)(?: (?:karo|kar do|kardo|do|kr|kro|kar|de|dena|it|this|that))?[\\s.!?]*$")
    /** What can follow "hey"/"hi" in a greeting, which must stay a greeting ("hi there", "hello Jarvis"). */
    private val greetingTail = rx("^(?:there|buddy|jarvis|bro|dude|man|friend|everyone|guys|mate|sir|boss|again|back|you)[\\s.!?]*$")

    private val leadingFillers = listOf(
        "please", "plz", "pls", "kindly", "can you", "could you", "would you", "will you", "can u", "could u",
        "i want you to", "i want to", "i'd like to", "i would like to", "i need you to", "i need to", "let's", "lets",
        "just", "quickly", "now", "ok", "okay", "so", "and", "umm", "um", "uh", "hmm", "achha", "acha", "zara", "jara",
        "bhai", "yaar", "nexus", "go ahead and", "help me", "try to", "for me",
        // Polite wrappers (longest first, so "can you please" goes in one step).
        "can you please", "could you please", "would you please", "will you please", "can you just", "could you just",
        "would you kindly", "would you be able to", "are you able to", "can you go ahead and", "is it possible to",
        "is it possible for you to", "i'd like you to", "i would like you to", "do me a favor and", "do me a favour and",
        "can you do me a favor and", "can you do me a favour and", "could you do me a favour and", "could you do me a favor and",
        "be a dear and", "you can", "you should", "you need to", "you have to", "go and", "i wanna", "i'd love to",
        "i would love to", "can i", "could i", "real quick", "right now", "jarvis", "hey jarvis",
    )
    private val trailingFillers = listOf(
        "please", "plz", "pls", "for me", "now", "right now", "quickly", "na", "yaar", "bhai", "zara", "jaldi", "jaldi se",
        "thanks", "thank you", "if you can", "dena", "do na", "kar do na", "karo na",
        "jarvis", "buddy", "bro", "dude", "real quick", "asap", "if you don't mind", "if you dont mind", "if you could", "if possible",
        "will you", "would you", "can you", "could you", "please jarvis", "thanks jarvis", "thank you jarvis", "for me jarvis",
    )
    /** Tails that are only filler after a comma ("turn on the torch, okay?"): without one they may be the message ("tell Rahul ok"). */
    private val trailingAfterComma = rx(",\\s*(?:okay|ok|alright|all right|right|yeah|got it|thanks|thank you)$")

    private val asrFixes: List<Pair<Regex, String>> = listOf(
        rx("\\binsta\\s*gram\\b") to "Instagram",
        rx("\\b(?:you|u)\\s*tube\\b") to "YouTube",
        rx("\\bwhat'?s\\s*app\\b") to "WhatsApp",
        rx("\\bwhat\\s*sap\\b") to "WhatsApp",
        rx("\\bwhatsapps?\\b") to "WhatsApp",
        rx("\\b(?:rails|reals|riels|reel's|realz)\\b") to "Reels",
        rx("\\breal\\b(?=\\s+(?:video|feed|section|tab))") to "reel",
        rx("\\bnext real\\b") to "next reel",
        rx("\\bshot(?:s)?\\b(?=\\s+(?:video|tab|feed|section))") to "Shorts",
        rx("\\bg\\s*mail\\b") to "Gmail",
        rx("\\bspot\\s*if(?:y|ai)\\b") to "Spotify",
        rx("\\bblue\\s*tooth\\b") to "Bluetooth",
        rx("\\bwi\\s*-?\\s*fi\\b|\\bwhy\\s*fi\\b") to "WiFi",
        rx("\\bflash\\s*light\\b") to "flashlight",
        rx("\\btorch\\s*light\\b") to "torch",
        rx("\\bhot\\s+spot\\b") to "hotspot",
        rx("\\bscreen\\s+shot(s?)\\b") to "screenshot$1",
        rx("\\baero\\s*plane\\b|\\bair\\s+plane\\b") to "airplane",
        rx("\\b([ap])\\.\\s?m\\.?(?=[\\s,?!]|$)") to "$1m",
        rx("\\bcomment section\\b") to "comments",
        rx("\\bcommence\\b") to "comments",
        rx("\\bsubscribe button\\b") to "subscribe",
        rx("\\bface\\s*book\\b") to "Facebook",
        rx("\\btele\\s*gram\\b") to "Telegram",
        rx("\\bplay\\s*store\\b") to "Play Store",
        rx("\\bgo\\s+bak\\b") to "go back",
        rx("\\bpeeche\\b|\\bpichhe\\b|\\bpiche\\b|\\bpichey\\b|\\bpeechhe\\b") to "pichhe",
        rx("\\bwapas\\b|\\bvapas\\b|\\bwaapas\\b") to "wapas",
    )

    /**
     * English words spoken in Hindi come back from speech recognition in Devanagari ("कॉल", "टाइमर", "चैट जीपीटी").
     * Letter-by-letter they become "kol", "taimar", "chait jipiti": turn them back into the English word.
     * Only applied to text that was Devanagari, so real English is never touched.
     */
    private val devWords: Map<String, String> = mapOf(
        "kol" to "call", "kaul" to "call", "myujik" to "music", "myuzik" to "music", "myujhik" to "music", "myusik" to "music",
        "chait" to "chat", "chaitajipiti" to "chatgpt", "chaitjipiti" to "chatgpt", "chetajipiti" to "chatgpt", "jipiti" to "gpt", "jeepiti" to "gpt", "jipiti." to "gpt",
        "klod" to "claude", "klaud" to "claude", "klaude" to "claude", "kload" to "claude", "jemini" to "gemini", "jaimini" to "gemini", "jemni" to "gemini",
        "bnd" to "band", "taimar" to "timer", "taimer" to "timer", "minat" to "minute", "minut" to "minute", "minaton" to "minute", "sekand" to "second", "sekend" to "second", "sekind" to "second",
        "men" to "mein", "yad" to "yaad", "aavaz" to "awaaz", "avaz" to "awaaz", "aavaj" to "awaaz", "avaj" to "awaaz", "aavaaz" to "awaaz",
        "kaimara" to "camera", "kaimra" to "camera", "kemra" to "camera", "kaimre" to "camera", "selphi" to "selfie", "selfi" to "selfie", "sailphi" to "selfie",
        "kolej" to "college", "kalej" to "college", "grup" to "group", "grupa" to "group", "klas" to "class", "kainsal" to "cancel", "kensal" to "cancel",
        "phon" to "phone", "fon" to "phone", "sat" to "saat", "mesej" to "message", "maisej" to "message", "mesaj" to "message", "tekst" to "text",
        "sarch" to "search", "sarcha" to "search", "ple" to "play", "pley" to "play", "vois" to "voice", "voyas" to "voice", "krom" to "chrome", "brauzar" to "browser",
        "nyu" to "new", "agala" to "agla", "agali" to "agli", "pichala" to "pichla", "pichali" to "pichli", "gana" to "gaana", "mammi" to "mummy", "alarma" to "alarm", "alaram" to "alarm", "elarm" to "alarm", "torcha" to "torch", "volyum" to "volume", "voliyum" to "volume", "valyum" to "volume",
        "phlaish" to "flash", "flaish" to "flash", "lait" to "light", "on" to "on", "of" to "off", "aph" to "off", "oph" to "off", "ainda" to "and",
        "vidiyo" to "video", "vidio" to "video", "vediyo" to "video", "risent" to "recent", "lest" to "latest", "letest" to "latest", "send" to "send", "sainda" to "send",
        "guga" to "google", "gugal" to "google", "yutyub" to "YouTube", "watsaep" to "WhatsApp", "vhatsaep" to "WhatsApp", "vatsaep" to "WhatsApp", "vatsap" to "WhatsApp",
    )

    fun normalize(raw: String): String {
        val fromDevanagari = Devanagari.containsDevanagari(raw)
        var s = Devanagari.toLatin(raw).trim()
        if (fromDevanagari) s = s.split(' ').joinToString(" ") { w ->
            val core = w.trimEnd('.', ',', '?', '!'); val tail = w.substring(core.length)
            (devWords[core.lowercase()] ?: core) + tail
        }.replace(rx("\\bchat ?gpt\\b|\\bchat gpt\\b"), "chatgpt").replace(rx("\\bflash ?light\\b"), "flashlight")
        s = s.replace('’', '\'').replace('“', '"').replace('”', '"')
        s.replace(wakeWord, "").replace(wakeWordAnywhere, " ").trim().let { if (it.isNotEmpty()) s = it }
        for ((r, rep) in asrFixes) s = s.replace(r, rep)
        s = s.replace(Regex("\\s+"), " ").trim()
        return stripInterjections(s)
    }

    /** "Alright, so, open YouTube" → "open YouTube". A bare "hi" or "hello there" stays as it is. */
    fun stripInterjections(text: String): String {
        var s = text
        repeat(4) {
            val m = interjection.find(s) ?: return s
            val rest = s.substring(m.range.last + 1).trim()
            if (rest.isEmpty() || greetingTail.matches(rest) || payloadOnly.matches(rest) || aiName.containsMatchIn(rest)) return s
            s = rest
        }
        return s
    }

    private val MIND = rx("^(?:would you mind|do you mind|mind|try)\\s+(\\w+ing)\\b|^start (playing|recording|typing|calling)\\b")
    /** "-ing" forms of the verbs people use with "would you mind …", back to the plain verb. */
    private val GERUNDS: Map<String, String> = listOf(
        "turning" to "turn", "switching" to "switch", "opening" to "open", "calling" to "call", "playing" to "play", "setting" to "set",
        "sending" to "send", "texting" to "text", "messaging" to "message", "taking" to "take", "making" to "make", "putting" to "put",
        "closing" to "close", "starting" to "start", "reading" to "read", "checking" to "check", "searching" to "search", "showing" to "show",
        "giving" to "give", "lowering" to "lower", "raising" to "raise", "increasing" to "increase", "decreasing" to "decrease", "reducing" to "reduce",
        "dimming" to "dim", "muting" to "mute", "unmuting" to "unmute", "pausing" to "pause", "resuming" to "resume", "skipping" to "skip",
        "stopping" to "stop", "getting" to "get", "telling" to "tell", "letting" to "let", "navigating" to "navigate", "booking" to "book",
        "ordering" to "order", "writing" to "write", "typing" to "type", "sharing" to "share", "saving" to "save", "deleting" to "delete",
        "clearing" to "clear", "enabling" to "enable", "disabling" to "disable", "connecting" to "connect", "waking" to "wake", "reminding" to "remind",
        "scrolling" to "scroll", "launching" to "launch", "dialing" to "dial", "dialling" to "dial", "ringing" to "ring", "finding" to "find",
        "looking" to "look", "locking" to "lock", "replying" to "reply", "adding" to "add", "creating" to "create", "booting" to "boot",
        "pulling" to "pull", "bringing" to "bring", "silencing" to "silence", "noting" to "note", "listening" to "listen", "watching" to "watch",
    ).toMap()

    /** Removes politeness and filler words from the edges of one clause. */
    fun stripFillers(clause: String, trailing: Boolean = true): String {
        var s = clause.trim().trimEnd('.', '!', '?', ',').trim()
        if (trailing) s = s.replace(trailingAfterComma, "").trim()
        // "Would you mind turning off the Wi-Fi?" → "turn off the Wi-Fi".
        MIND.find(s)?.let { m -> GERUNDS[(m.groupValues[1].ifEmpty { m.groupValues[2] }).lowercase()]?.let { base -> s = base + s.substring(m.range.last + 1) } }
        var changed = true
        while (changed && s.isNotEmpty()) {
            changed = false
            for (f in leadingFillers) {
                val r = Regex("^${Regex.escape(f)}\\b[\\s,]*", RegexOption.IGNORE_CASE)
                if (r.containsMatchIn(s)) { s = s.replace(r, "").trim(); changed = true }
            }
            if (trailing) for (f in trailingFillers) {
                val r = Regex("[\\s,]*\\b${Regex.escape(f)}$", RegexOption.IGNORE_CASE)
                if (r.containsMatchIn(s) && s.length > f.length) { s = s.replace(r, "").trim(); changed = true }
            }
            val t = s.trimEnd('.', '!', '?', ',').trim()
            if (t != s) { s = t; changed = true }
        }
        return s
    }
}
