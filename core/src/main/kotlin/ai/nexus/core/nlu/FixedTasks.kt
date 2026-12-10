package ai.nexus.core.nlu

import ai.nexus.core.device.SystemSetting

/**
 * Category A: the fixed tasks NEXUS must always get right. These run before
 * every other rule, so a known task is never misread by a general rule.
 *
 *  - WhatsApp messages, chats and calls (voice / video, people and groups)
 *  - Ask ChatGPT / Claude / Gemini
 *  - Google search in the browser
 *  - Timers, alarms and reminders in English and Hindi
 *  - Camera
 *
 * Everything here is pinned by core/src/test/resources/category_a_corpus.txt.
 */
internal class FixedTasks(
    private val isKnownApp: (String) -> Boolean,
    private val knownContact: (String) -> Boolean,
) {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    // ------------------------------------------------------------ AI apps

    private val AI = "(chat ?gpt|chat ?gbt|chatgtp|chad ?gpt|gpt|claude|claud|gemini|jemini|gemni|bard)"
    private fun aiApp(w: String): String = when {
        w.lowercase().replace(" ", "").let { it.contains("gpt") || it.contains("gbt") || it.contains("gtp") } -> "chatgpt"
        w.lowercase().startsWith("cla") -> "claude"
        else -> "gemini"
    }
    private val HI_PREP = "(?:se|ko|pe|par|pr|mein|me|main|mai|in|on)"
    private val HI_ASK = "(?:pucho|poocho|puchho|poochho|puch|pooch|puchiye|bolo|bol|likho|likh|type karo|type kar|search karo|search kar)"

    /** Whole-utterance: "ask ChatGPT …" keeps its whole prompt, even with "and" or times inside it. */
    fun askAi(t: String): Command.AskAi? {
        rx("^(?:start |open |begin )?(?:a )?(?:new|fresh) $AI (?:chat|conversation)$").matchEntire(t)?.let { m -> return Command.AskAi(aiApp(m.groupValues[1]), null) }
        rx("^(?:start |open )?(?:a )?(?:new|naya|nayi) chat(?: kholo| karo)?(?: in| on| mein| me| pe| par)? $AI$|^$AI (?:mein|me|pe|par|in|on) (?:a )?(?:new|naya|nayi) chat(?: kholo| karo| open karo| start karo| shuru karo)?$").matchEntire(t)?.let { m ->
            return Command.AskAi(aiApp(m.groupValues[1].ifBlank { m.groupValues[2] }), null)
        }
        val patterns = listOf(
            // open chatgpt and ask how to make tea
            rx("^(?:open|launch|go to|kholo) $AI(?: app)?(?: and|,| then| aur)? (?:ask|tell|type|write|search|pucho|poocho|puchho|likho)(?: it| him| her| them)?(?: to| that| about| for| ki)?[,:]? (.+)$"),
            // ask chatgpt what is …, tell claude to …
            rx("^(?:ask|tell|query|message) $AI(?: app)?(?: to| that| about| for| ki)?[,:]? (.+)$"),
            // chatgpt se pucho …, gemini ko bolo …, chatgpt pe likho …
            rx("^$AI $HI_PREP $HI_ASK(?: ki| ke)?[,:]? (.+)$"),
            // on chatgpt, ask …
            rx("^(?:on|in|using) $AI,? (?:ask|type|write|search)(?: for)? (.+)$"),
            // hey chatgpt, what is …
            rx("^(?:hey|hi|hello|ok|okay|yo) $AI[,:]? (.+)$"),
            // use chatgpt to translate …, get claude to write …, have gemini plan …
            rx("^(?:use|get|have|make|let) $AI(?: app)? (?:to |and )?(.+)$"),
        )
        for (p in patterns) p.matchEntire(t)?.let { m -> clean(m.groupValues[2])?.let { return Command.AskAi(aiApp(m.groupValues[1]), it) } }
        // chatgpt se … pucho
        rx("^$AI $HI_PREP (.+?) $HI_ASK$").matchEntire(t)?.let { m -> clean(m.groupValues[2])?.let { return Command.AskAi(aiApp(m.groupValues[1]), it) } }
        // search how to cook pasta on chatgpt
        rx("^(?:ask|search|type|write|search for) (.+?) (?:on|in|to|with|using) $AI$").matchEntire(t)?.let { m -> clean(m.groupValues[1])?.let { return Command.AskAi(aiApp(m.groupValues[2]), it) } }
        return null
    }

    // ------------------------------------------------------------ clause rules

    fun clause(c: String): List<Command>? = helpers(c) ?: english(c) ?: fixedClause(c)

    // ------------------------------------------------------------ everyday helpers (2.14)

    private val PHONE = "(\\+?\\d[\\d -]{8,15}\\d)"
    private val THIS_NUMBER = "(?:this|that|the) (?:phone )?number(?: on (?:the |my )?screen)?"
    private fun digits(s: String) = s.filter { it.isDigit() || it == '+' }.takeIf { d -> d.count(Char::isDigit) in 10..13 }

    private val WHEN_WORD = "(today|yesterday|earlier|earlier today|this morning|last night|tonight|recently|this week)"
    private fun dayOf(w: String): Int? = when (w.lowercase()) { "yesterday", "last night" -> -1; "today", "earlier today", "this morning", "tonight" -> 0; else -> null }

    /** NEXUS 3: Rewind, day recap, feel who it is. */
    /** Jarvis protocols: one phrase, a whole scene. */
    private fun protocol(c: String): List<Command>? {
        val m = rx("^(?:activate |engage |start |initiate |run |enable )?(?:the )?(focus|study|party|night|sleep|stealth|silent|morning|wake up|chill|gym|workout|clean slate|movie) (?:protocol|mode protocol)$").matchEntire(c) ?: return null
        return when (m.groupValues[1].lowercase()) {
            "focus", "study" -> listOf(Command.StartMode("Study"))
            "night", "sleep" -> listOf(Command.StartMode("Sleep"))
            "gym", "workout" -> listOf(Command.StartMode("Gym"))
            "party" -> listOf(Command.SetLevel(Level.VOLUME, 100, null), Command.PlayMedia("party hits bollywood", "youtube music"))
            "stealth", "silent" -> listOf(Command.Ringer("silent"), Command.SetLevel(Level.VOLUME, 0, null))
            "morning", "wake up" -> listOf(Command.Brief("morning"), Command.PlayMedia("morning motivation songs", "youtube music"))
            "chill" -> listOf(Command.SetLevel(Level.VOLUME, 40, null), Command.PlayMedia("lofi chill", "youtube music"))
            "movie" -> listOf(Command.SetToggle(SystemSetting.DO_NOT_DISTURB, true), Command.SetLevel(Level.BRIGHTNESS, 30, null))
            "clean slate" -> listOf(Command.ClearNotifications)
            else -> null
        }
    }

    private fun superpowers(c: String): List<Command>? {
        protocol(c)?.let { return it }
        val seen = "(?:saw|seen|was looking at|looked at|read|was reading|was watching|watched|came across|noticed)"
        fun rewind(q: String, w: String, app: String?) = listOf(Command.Rewind(clean(q.replace(rx("^(?:name of (?:the |that )?)"), "")), null, dayOf(w), clean(app)))
        rx("^what(?:'s| is| was) (?:that|the|this) (.+?) (?:i|that i|which i) $seen(?: (?:on|in) (.+?))?(?: $WHEN_WORD)?(?: (?:on|in) (.+?))?\\??$").matchEntire(c)?.let { m ->
            return rewind(m.groupValues[1], m.groupValues[3], m.groupValues[2].ifBlank { m.groupValues[4] }.ifBlank { null })
        }
        rx("^where did i (?:see|read|notice|come across) (.+?)(?: $WHEN_WORD)?\\??$").matchEntire(c)?.let { m -> return rewind(m.groupValues[1], m.groupValues[2], null) }
        rx("^(?:rewind|search (?:my )?(?:screen )?(?:history|memory)|find (?:it )?in my (?:screen )?(?:history|memory)|search what i saw|did i see)(?: for| about)? (.+?)(?: $WHEN_WORD)?\\??$").matchEntire(c)?.let { m -> return rewind(m.groupValues[1], m.groupValues[2], null) }
        rx("^what was i (?:looking at|doing|reading|watching|on) (\\d+|an?|one|two|three|half an) (minutes?|hours?) ago\\??$").matchEntire(c)?.let { m ->
            val n = when (m.groupValues[1].lowercase()) { "a", "an", "one" -> 1.0; "two" -> 2.0; "three" -> 3.0; "half an" -> 0.5; else -> m.groupValues[1].toDouble() }
            return listOf(Command.Rewind(null, (n * if (m.groupValues[2].startsWith("hour")) 60 else 1).toInt()))
        }
        if (rx("^(?:forget|clear|delete|erase|wipe) (?:my |the )?(?:screen history|rewind|screen memory|rewind history|everything you saw)$").matches(c)) return listOf(Command.ClearRewind)
        if (rx("^(?:how was my day|how(?:'s| is) my day (?:going|been)|what did i do today|recap(?: my day)?|(?:give me )?(?:a |my )?(?:day|daily) recap|summari[sz]e my day|my day so far|how did today go)\\??$").matches(c)) return listOf(Command.DayRecap)
        rx("^(?:what|how) does (.+?) (?:feel|vibrate|buzz) like\\??$|^(?:play|show|let me feel|teach me) (.+?)(?:'s|s) (?:vibration|buzz|pattern|signature)$").matchEntire(c)?.let { m ->
            return listOf(Command.FeelWho(m.groupValues[1].ifBlank { m.groupValues[2] }.trim()))
        }
        return null
    }

    private fun helpers(c: String): List<Command>? {
        superpowers(c)?.let { return it }
        // WhatsApp a number that isn't saved / the number on screen
        rx("^(?:whats ?app|message|msg|text|ping) $PHONE(?:,? (?:saying|that says|that|:)? ?(.+))?$").matchEntire(c)?.let { m ->
            val n = digits(m.groupValues[1]) ?: return@let
            return listOf(Command.SendMessage(n, clean(m.groupValues[2]), "whatsapp"))
        }
        rx("^(?:send (?:a )?(?:whats ?app|message|msg|text) to|whats ?app|message|msg|text) $THIS_NUMBER(?:,? (?:saying|that says|that|:)? ?(.+))?$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(IntentParser.SCREEN_NUMBER, clean(m.groupValues[1]), "whatsapp"))
        }
        rx("^(?:whats ?app |video |voice )?(?:call|dial|ring) $THIS_NUMBER(?: on whats ?app)?$").matchEntire(c)?.let {
            val wa = rx("whats ?app|video|voice").containsMatchIn(c)
            return listOf(Command.Call(null, IntentParser.SCREEN_NUMBER, app = if (wa) "whatsapp" else null, video = rx("\\bvideo\\b").containsMatchIn(c)))
        }
        // Save a contact
        rx("^(?:save|add|store) (?:the |this |that )?(?:number |contact )?($PHONE|this number|that number|the number)(?: (?:to|in) (?:my )?contacts)?(?: (?:as|under|for|with the name|named|called) (.+))?$").matchEntire(c)?.let { m ->
            val n = if (rx("number$").containsMatchIn(m.groupValues[1])) IntentParser.SCREEN_NUMBER else digits(m.groupValues[1]) ?: return@let
            return listOf(Command.SaveContact(clean(m.groupValues[3]), n))
        }
        rx("^(?:save|add) (?:a )?(?:new )?(?:contact )?(.+?)(?:'s number)?,? $PHONE(?: (?:to|in) (?:my )?contacts)?$").matchEntire(c)?.let { m ->
            val n = digits(m.groupValues[2]) ?: return@let
            return listOf(Command.SaveContact(clean(m.groupValues[1].replace(rx("^(?:as|named|called)\\s+"), "")), n))
        }
        // Missed calls, call back
        if (rx("^(?:who (?:called|rang|was calling)(?: me)?(?: today| recently| just now)?|did (?:anyone|anybody|somebody|someone) call(?: me)?(?: today)?|(?:any |my |show (?:me )?(?:my )?|read (?:me )?(?:my )?|check (?:my )?)?missed calls?(?: today)?|(?:have i|did i) (?:miss|missed) (?:any )?calls?(?: today)?|kisne call kiya(?: tha)?)\\??$").matches(c)) return listOf(Command.MissedCalls)
        if (rx("^(?:call (?:them|him|her|that person|whoever (?:it was|called)) back|call back|return (?:the|that|their|his|her|my last missed) call|call back (?:the )?last (?:missed )?(?:call|caller|number)|call the last (?:missed )?(?:caller|number))$").matches(c)) return listOf(Command.CallBack())
        rx("^call (.+?) back$").matchEntire(c)?.let { m -> if (!rx("^(?:them|him|her)$").matches(m.groupValues[1])) return listOf(Command.CallBack(m.groupValues[1].trim())) }
        // Answer / decline the ringing call
        if (rx("^(?:answer|pick up|pick it up|answer it|answer the (?:call|phone)|accept the call|take the call|attend the call|receive the call|call uthao|uthao|utha lo)$").matches(c)) return listOf(Command.AnswerCall(true))
        if (rx("^(?:decline|reject|decline it|reject it|decline the call|reject the call|ignore the call|don'?t answer|mat uthao)$").matches(c)) return listOf(Command.AnswerCall(false))
        // Calendar
        if (rx("^(?:what(?:'s| is) (?:my )?next (?:meeting|event|class|appointment|lecture|thing on my calendar)|what(?:'s| is) next on my (?:calendar|schedule|agenda)|when(?:'s| is) my next (?:meeting|class|event|lecture|appointment)|next (?:meeting|class|event))\\??$").matches(c)) return listOf(Command.Agenda("next"))
        rx("^(?:what(?:'s| is) (?:on )?(?:my )?(?:calendar|schedule|agenda)(?: for| like)? ?(today|tomorrow)?|what(?:'s| is) on (?:my calendar )?(today|tomorrow)|what do i have (?:on )?(today|tomorrow)|what(?:'s| is) my (?:day|plan) (?:like )?(today|tomorrow)?|(?:read|show|tell)(?: me)? my (?:calendar|agenda|schedule)(?: for)? ?(today|tomorrow)?|(?:any|do i have any) (?:meetings|events|classes|lectures) (today|tomorrow)|(?:my )?(?:calendar|agenda) (today|tomorrow))\\??$").matchEntire(c)?.let { m ->
            val day = (1..7).map { m.groupValues[it] }.firstOrNull { it.isNotBlank() }?.lowercase() ?: "today"
            return listOf(Command.Agenda(day))
        }
        rx("^(?:am i|will i be|are we) (?:free|available)(?: (today|tomorrow))? (?:at|around|by) (.+?)(?: (today|tomorrow))?\\??$").matchEntire(c)?.let { m ->
            val k = clockOf(m.groupValues[2]) ?: return@let
            val tomorrow = (m.groupValues[1] + m.groupValues[3]).lowercase().contains("tomorrow")
            return listOf(Command.FreeAt(tomorrow, k.hour, k.minute, k.exact))
        }
        rx("^(?:am i|will i be) (?:free|busy)(?: (today|tomorrow))?\\??$").matchEntire(c)?.let { m -> return listOf(Command.Agenda(m.groupValues[1].ifBlank { "today" }.lowercase())) }
        if (rx("^(?:join|open|start|get me into)(?: my| the| this)?(?: next| current| upcoming)? (?:meeting|google meet|meet|zoom(?: call| meeting)?|teams(?: call| meeting)?|online class|class|lecture|video meeting)(?: link)?(?: now)?$|^open (?:my |the )?meeting link$").matches(c)) return listOf(Command.JoinMeeting)
        // Screen time
        rx("^how (?:long|much time|much) (?:was i|have i been|did i spend|did i use|i spent|have i spent|did i waste|have i wasted)(?: on| using| in| scrolling)? (.+?)(?: (today|this week|so far(?: today)?|yesterday))?\\??$").matchEntire(c)?.let { m ->
            val app = m.groupValues[1].trim().replace(rx("^(?:the |my )"), "")
            val week = m.groupValues[2].lowercase() == "this week"
            return listOf(Command.ScreenTime(if (rx("^(?:phone|my phone|the phone|mobile|screen)$").matches(app)) null else app, if (week) 7 else 1))
        }
        rx("^(?:what(?:'s| is) |show(?: me)? |tell me |check )?(?:my )?screen ?time(?: (today|this week))?\\??$|^(?:which|what) apps? (?:did i use|have i used|do i use) (?:the )?most(?: (today|this week))?\\??$|^how much (?:time )?(?:have i|did i) (?:use|used|spend|spent)(?: on)? (?:my |the )?phone(?: (today|this week))?\\??$").matchEntire(c)?.let { m ->
            val week = (1..3).any { m.groupValues[it].lowercase() == "this week" }
            return listOf(Command.ScreenTime(null, if (week) 7 else 1))
        }
        // Send my location
        rx("^(?:send|share|whats ?app|text) (?:my )?(?:current |live |exact )?location (?:to|with) (.+)$").matchEntire(c)?.let { m -> return listOf(Command.SendLocation(stripArticles(m.groupValues[1]))) }
        rx("^(?:send|share|tell|show) (.+?) (?:my (?:current |live )?location|where i am)$").matchEntire(c)?.let { m -> return listOf(Command.SendLocation(stripArticles(m.groupValues[1]))) }
        // Summarize the screen / catch up on a chat
        if (rx("^(?:catch me up|fill me in|bring me up to speed)(?: on)?(?: (?:this|the|what'?s (?:happening|going on) in this))?(?: chat| group| conversation| thread)?$|^what (?:did|have) (?:they|people|everyone|the group) (?:say|said|been saying|been talking about)(?: here| in (?:this|the) (?:group|chat))?\\??$|^what(?:'s| is| are) (?:they|people|everyone) (?:talking|saying) about(?: here| in (?:this|the) (?:group|chat))?\\??$").matches(c)) return listOf(Command.Summarize(chat = true))
        rx("^(?:summari[sz]e|sum up|give me (?:a |the )?(?:summary|gist|tldr) of|tl ?;? ?dr)(?: (?:this|it|that|the|this whole))?(?: (page|chat|article|screen|email|mail|message|messages|group|conversation|post|thread|document|doc|pdf|news|story|website|site|notification))?(?: for me)?$|^(?:tl ?;? ?dr|give me (?:a|the) (?:summary|gist|short version)|what(?:'s| is) (?:this|the) (page|article|chat|email|post|story|document|thread) about)\\??$").matchEntire(c)?.let { m ->
            val what = (m.groupValues[1] + m.groupValues[2]).lowercase()
            return listOf(Command.Summarize(chat = what in setOf("chat", "group", "conversation", "messages", "thread")))
        }
        // Read the page aloud
        if (rx("^(?:read|read out|narrate) (?:this|it|the|this whole|the whole)? ?(?:page|article|post|story|chapter|email|mail|text|document|doc|thing|blog|news)?(?: out)? ?(?:to me|for me|out loud|aloud)(?: please)?$|^read (?:this|the|me the|me this) (?:page|article|post|story|chapter|document|email|mail|blog|news)(?: out)?(?: to me| for me| out loud| aloud)?$|^read (?:it |this )?(?:out loud|aloud)(?: to me)?$|^read to me$").matches(c)) return listOf(Command.ReadAloud)
        return null
    }

    /** Run on each clause before any rule, so every rule sees the plain form. */
    fun rewrite(c: String): String = englishRewrite(Paraphrase.rewrite(c, knownContact))

    /** Whole utterance, before it is split at "and": "WhatsApp Priya and tell her …", "message Rahul and ask him if …". */
    fun relay(t: String): Command.SendMessage? {
        val m = rx("^(?:message|msg|text|$WA|ping) (.+?) and (tell|ask) (?:him|her|them)(?: that)?,? (.+)$").matchEntire(englishRewrite(t)) ?: return null
        val text = if (m.groupValues[2].equals("ask", true)) asQuestion(m.groupValues[3]) else toSecondPerson(m.groupValues[3])
        return Command.SendMessage(contactRef(stripArticles(m.groupValues[1])), text, if (rx("^$WA ").containsMatchIn(t)) "whatsapp" else null)
    }

    private fun fixedClause(c: String): List<Command>? =
        waCall(c) ?: waSection(c) ?: draftTo(c) ?: groupMessage(c) ?: messageWithText(c) ?: webSearch(c) ?: camera(c) ?: reminder(c) ?: timer(c) ?: alarm(c) ?: flashlight(c) ?: volume(c) ?: music(c)

    private val WA = "(?:whats ?app|watsapp|whatsap|wa)"

    // ------------------------------------------------------------ everyday English

    /** Everyday slang → the plain words the rules know ("hit up Rahul" = "message Rahul"). */
    private val SLANG: List<Pair<Regex, String>> = listOf(
        rx("^(?:hit up|hmu|drop a line to|ping up|shoot a (?:text|message|msg) to|holler at|buzz) ") to "message ",
        rx("^(?:give (.+?) a (?:ring|buzz|shout))$") to "call $1",
        rx("^(?:ring up|phone up|dial up|get on the phone with) (.+?)$") to "call $1",
        rx("^(?:fire up|boot up|pull up|bring up|start up|load up|jump into|hop on) ") to "open ",
        rx("^(?:bump|queue up|chuck on|stick on|spin up) ") to "play ",
        rx("^(?:crank (?:it|the volume|the music) up|pump (?:it|the volume) up|turn it up|louder please|max it out)$") to "volume up",
        rx("^(?:turn it down|keep it down|tone it down|lower it|quieter please)$") to "volume down",
        rx("^(?:kill the (?:music|song|audio|sound)|shut the music off|hold the music|cut the music)$") to "pause the music",
        rx("^(?:skip it|skip that|nah next|next one please|change the song|change song|another song|different song)$") to "next song",
        rx("^(?:kill the (?:light|lights|torch|flashlight)|lights off|lights out)$") to "torch off",
        rx("^(?:lights on|light it up|i need light|it s dark|its dark)$") to "torch on",
        rx("^(?:wake me (?:up )?at) ") to "wake me up at ",
        rx("^(?:search up|google up|find me info on|dig up info on) ") to "google ",
        rx("^(?:snap a (?:pic|photo|picture)|click a (?:pic|photo|picture)|take a pic)$") to "take a photo",
    )

    /** Rephrasings that mean the same as a form the rules already know. */
    private fun englishRewrite(c0: String): String = SLANG.fold(c0) { acc, (r, rep) -> if (r.containsMatchIn(acc)) acc.replace(r, rep).trim() else acc }
        .replace(rx("^send (?:a |an )?$WA (message|msg|text)\\b"), "send a $1")
        .replace(rx("^send (?:a |an )?$WA to\\b"), "send a message to")
        .replace(rx("^(make|start|place|give) (?:a |an )?group (video |voice |audio )?call\\b"), "$1 a $2call")
        .replace(rx("^(start|make|place) (?:a )?(video |voice |audio )?call with\\b"), "$1 a $2call to")
        .replace(rx("\\s+"), " ").trim()

    private val PRON = listOf(
        "he's" to "you're", "she's" to "you're", "they're" to "you're", "he is" to "you are", "she is" to "you are", "they are" to "you are",
        "he was" to "you were", "she was" to "you were", "he has" to "you have", "she has" to "you have", "he'll" to "you'll", "she'll" to "you'll",
        "himself" to "yourself", "herself" to "yourself", "his" to "your", "him" to "you", "he" to "you", "she" to "you", "they" to "you", "them" to "you", "their" to "your",
    )
    private fun toSecondPerson(s: String): String {
        var t = " $s "
        for ((a, b) in PRON) t = t.replace(rx("(?<=\\s)${Regex.escape(a)}(?=[\\s,.?!])"), b)
        // "her" is "you" as an object ("tell her I'm late") but "your" before a noun ("her bag"): keep it simple, "you".
        t = t.replace(rx("(?<=\\s)her(?=[\\s,.?!])"), "you")
        return t.trim().replace(rx("\\byou wants\\b"), "you want").replace(rx("\\byou needs\\b"), "you need").replace(rx("\\byou has\\b"), "you have").replace(rx("\\byou does\\b"), "you do")
    }
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** "if he's free tonight" → "Are you free tonight?" */
    private fun asQuestion(raw: String): String {
        var q = raw.trim().trimEnd('?', '.')
        val yesNo = rx("^(?:if|whether) ").containsMatchIn(q)
        q = q.replace(rx("^(?:if|whether) "), "")
        q = toSecondPerson(q)
        if (yesNo) {
            rx("^you (?:are|'re) (.+)$").matchEntire(q.replace("you're", "you are"))?.let { return "Are you ${it.groupValues[1]}?" }
            rx("^you (can|will|could|would|should|have|had|were|did|may|might) (.+)$").matchEntire(q)?.let { return "${cap(it.groupValues[1])} you ${it.groupValues[2]}?" }
            rx("^you'll (.+)$").matchEntire(q)?.let { return "Will you ${it.groupValues[1]}?" }
            rx("^you (\\w+?)(?:s|es)? (.+)$").matchEntire(q)?.let { return "Do you ${it.groupValues[1]} ${it.groupValues[2]}?" }
            return cap(q) + "?"
        }
        // "when he's coming" → "When are you coming?"
        rx("^(when|where|what|why|how|who|which)(.*?) you (?:are|'re) (.+)$").matchEntire(q.replace("you're", "you are"))?.let { return "${cap(it.groupValues[1])}${it.groupValues[2]} are you ${it.groupValues[3]}?" }
        return cap(q) + "?"
    }

    /** Messages and media in plain English. */
    private fun english(c: String): List<Command>? {
        val who = "(.+?)"
        relay(c)?.let { return listOf(it) }
        // Tell Rahul (that) he should bring his laptop: the message is to them, so "he/his" becomes "you/your".
        rx("^tell (?!me\\b|chat ?gpt|claude|gemini)$who (?:that )(.+)$").matchEntire(c)?.let { m -> return listOf(Command.SendMessage(contactRef(stripArticles(m.groupValues[1])), toSecondPerson(m.groupValues[2]), null)) }
        rx("^tell (.+)$").matchEntire(c)?.let { m ->
            val words = m.groupValues[1].split(' ')
            for (n in minOf(3, words.size - 1) downTo 1) {
                val name = words.take(n).joinToString(" ")
                if (knownContact(name)) return listOf(Command.SendMessage(name, toSecondPerson(words.drop(n).joinToString(" ")), null))
            }
        }
        // Write a message to Rahul saying hi but don't send
        rx("^(?:write|type|draft|prepare) (?:a |an )?(?:message|msg|text|whatsapp) (?:to|for) $who (?:saying|that says|that|:) (.+?),? (?:but )?(?:don'?t|do not) send(?: it)?$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(contactRef(stripArticles(m.groupValues[1])), clean(m.groupValues[2]), null, send = false))
        }
        // Let Rahul know (that) I'll call him later
        rx("^let $who know(?: that)?,? (.+)$").matchEntire(c)?.let { m -> return listOf(Command.SendMessage(contactRef(stripArticles(m.groupValues[1])), toSecondPerson(m.groupValues[2]), null)) }
        // Ask Rahul if he's coming tomorrow (only for real contacts: "ask google…" is something else)
        rx("^ask $who ((?:if|whether|when|where|what|why|how|who|which)(?:'s|'re|'ll|'d)?\\b.+)$").matchEntire(c)?.let { m ->
            val name = stripArticles(m.groupValues[1])
            if (Paraphrase.isPerson(name, knownContact) || rx("\\bgroup$").containsMatchIn(name)) return listOf(Command.SendMessage(contactRef(name), asQuestion(m.groupValues[2]), null))
        }
        // Tell the family group I'll be late / send a message in the family group saying …
        rx("^tell (?:the |my |our )?(.+? group)(?: that)?,? (.+)$").matchEntire(c)?.let { m -> return listOf(Command.SendMessage(m.groupValues[1], toSecondPerson(m.groupValues[2]), null)) }
        rx("^send (?:a |an )?(?:message|msg|text) (?:in|to|on) (?:the |my |our )?(.+? group) (?:saying|that says|that|:) (.+)$").matchEntire(c)?.let { m -> return listOf(Command.SendMessage(m.groupValues[1], clean(m.groupValues[2]), null)) }
        // Open Rahul's WhatsApp
        rx("^(?:open|show|go to) (.+?)'?s $WA(?: chat)?$").matchEntire(c)?.let { m -> if (!isKnownApp(m.groupValues[1])) return listOf(Command.OpenChat(m.groupValues[1].trim(), "whatsapp")) }
        if (rx("^(?:do i have|are there|any|i have|got)(?: any)? (?:new |unread )?(?:messages|texts|whatsapp messages|whatsapps)\\??$|^(?:check|read) (?:my )?(?:new |unread )?(?:messages|whatsapp messages|whatsapps)$").matches(c)) return listOf(Command.ReadMessages(null))
        // Calls: give mom a (video) call
        rx("^give $who an? (video |voice |audio |whatsapp )?call(?: on $WA)?$").matchEntire(c)?.let { m ->
            val kind = m.groupValues[2].trim().lowercase(); val wa = kind.isNotEmpty() || rx("on $WA$").containsMatchIn(c)
            return listOf(Command.Call(contactRef(stripArticles(m.groupValues[1])), app = if (wa) "whatsapp" else null, video = kind == "video"))
        }
        // Media
        val yt = "(youtube music|yt music|youtube|yt)"
        fun appOf(w: String) = if (w.lowercase().contains("music")) "youtube music" else "youtube"
        rx("^search $yt for (.+)$").matchEntire(c)?.let { return listOf(Command.Search(videoQuery(it.groupValues[2]), appOf(it.groupValues[1]))) }
        rx("^(?:show me|find me|find|get me|look for|look up) (.+?) on $yt$").matchEntire(c)?.let { return listOf(Command.Search(videoQuery(it.groupValues[1]), appOf(it.groupValues[2]))) }
        rx("^watch (.+?)(?: on $yt)?$").matchEntire(c)?.let { m ->
            var q = m.groupValues[1].trim()
            rx("^(?:the )?(latest|newest|new|last|most recent) (?:video|upload) (?:from|by|of) (.+)$").matchEntire(q)?.let { q = "${it.groupValues[2]} latest video" }
            if (!rx("^(?:it|this|that|the video|this video|reels?|shorts|me|me do it|me once|what i do|how i do it)\\b").containsMatchIn(q) && !isPosition(q)) return listOf(Command.PlayMedia(videoQuery(q), "youtube"))
        }
        rx("^(?:put on|play me|throw on|blast)(?: some| a| the)? (.+?)(?: on $yt)?$").matchEntire(c)?.let { m -> return listOf(Command.PlayMedia(songQuery(m.groupValues[1]), m.groupValues[2].takeIf { it.isNotBlank() }?.let(::appOf))) }
        rx("^play (?:the song|the track|the video|song|track) (.+?)(?: on $yt)?$").matchEntire(c)?.let { m -> return listOf(Command.PlayMedia(m.groupValues[1].trim(), m.groupValues[2].takeIf { it.isNotBlank() }?.let(::appOf))) }
        if (rx("^(?:go back to |play |go to )?(?:the )?(?:previous|last|prior) (?:song|track)$|^(?:previous|last) one$").matches(c)) return listOf(Command.Media(ai.nexus.core.device.MediaKey.PREVIOUS))
        if (rx("^(?:play |go to |skip to )?(?:the )?next (?:song|track)$|^skip(?: this)?(?: song| track)?$").matches(c)) return listOf(Command.Media(ai.nexus.core.device.MediaKey.NEXT))
        if (rx("^(?:like|heart|love) (?:this|the|that) (?:song|track|music)$").matches(c)) return listOf(Command.React(Reaction.LIKE))
        // Search on the web
        rx("^(?:look up|lookup|search the web for|search online for|search the internet for)(?: for)? (.+?)$").matchEntire(c)?.let { m ->
            val q = m.groupValues[1]
            if (!rx(" (?:on|in|using) (?:$yt|$WEB)$").containsMatchIn(q) && !isKnownApp(q)) return listOf(Command.Search(clean(q)!!, "web"))
        }
        rx("^what'?s on google (?:for|about) (.+)$").matchEntire(c)?.let { return listOf(Command.Search(it.groupValues[1].trim(), "web")) }
        // Timers and alarms
        rx("^(?:set|start|put on|run)(?: a| an| the)? $N[- ]$UNIT (?:timer|countdown)$").matchEntire(c)?.let { return seconds(it.groupValues[1], it.groupValues[2])?.let { s -> listOf(Command.SetTimer(s)) } }
        rx("^(?:set |start )?(?:a |an )?(?:timer|countdown) (?:for )?(?:an? |one )?(hour|minute) and a half$").matchEntire(c)?.let { return listOf(Command.SetTimer(if (it.groupValues[1] == "hour") 5400 else 90)) }
        rx("^(?:set |start )?(?:a |an )?(?:timer|countdown) (?:for )?half an hour$").matchEntire(c)?.let { return listOf(Command.SetTimer(1800)) }
        rx("^(?:set |put )?(?:an? )?alarm (?:in|for) $N $UNIT(?: from now)?$").matchEntire(c)?.let { return seconds(it.groupValues[1], it.groupValues[2])?.let { s -> listOf(Command.SetTimer(s, "Alarm")) } }
        rx("^(?:set|create|add)(?: a| an| the)? reminder (?:for |at )(.+?) to (.+)$").matchEntire(c)?.let { m -> clockOf(m.groupValues[1])?.let { k -> return listOf(Command.SetAlarm(k.hour, k.minute, clean(m.groupValues[2]), k.exact)) } }
        rx("^(?:set|create|add)(?: a| an| the)? reminder (?:to |for )(.+?) (?:at|for) (.+)$").matchEntire(c)?.let { m -> clockOf(m.groupValues[2])?.let { k -> return listOf(Command.SetAlarm(k.hour, k.minute, clean(m.groupValues[1]), k.exact)) } }
        rx("^remind me (?:tomorrow |today |tonight )?(?:at|by) (.+?) (?:to|about) (.+)$").matchEntire(c)?.let { m -> clockOf(m.groupValues[1])?.let { k -> return listOf(Command.SetAlarm(k.hour, k.minute, clean(m.groupValues[2]), k.exact)) } }
        rx("^(?:set |put |create )?(?:an? |the )?alarm (?:for |at )(.+?)$").matchEntire(c)?.let { m -> clockOf(m.groupValues[1])?.let { k -> return listOf(Command.SetAlarm(k.hour, k.minute, null, k.exact)) } }
        // Volume
        rx("^turn (?:the )?(?:volume|sound|music) (up|down)$|^turn (up|down) (?:the )?(?:volume|sound|music)$").matchEntire(c)?.let { val up = (it.groupValues[1] + it.groupValues[2]).lowercase() == "up"; return listOf(Command.SetLevel(Level.VOLUME, null, if (up) 15 else -15)) }
        if (rx("^(?:make it |a bit |a little )?(?:louder|a bit louder|a little louder)(?: please)?$|^(?:i can'?t hear(?: it)?|raise the volume|volume higher)$").matches(c)) return listOf(Command.SetLevel(Level.VOLUME, null, 15))
        if (rx("^(?:make it |a bit |a little )?(?:quieter|softer|a bit quieter|a little quieter|less loud)$|^(?:too loud|it'?s too loud|volume lower)$").matches(c)) return listOf(Command.SetLevel(Level.VOLUME, null, -15))
        // Torch
        if (rx("^(?:the )?(?:flashlight|torch|flash light)$").matches(c)) return listOf(Command.SetToggle(SystemSetting.FLASHLIGHT, null))
        // Camera
        if (rx("^(?:start|begin) (?:recording|filming|shooting)(?: a)?(?: video)?$|^(?:record|film|shoot) (?:a |me a )?video$").matches(c)) return listOf(Command.TakePhoto(video = true))
        return null
    }

    private fun songQuery(q: String) = q.trim().replace(rx("^(?:some|a few|the song|a song)\\s+"), "").trim()
    private fun videoQuery(q: String) = q.trim().replace(rx("^(?:an? |the |some )?(?:videos?|clips?) (?:about|of|on|for)\\s+"), "").trim()

    /** "whatsapp call rahul", "video call mom", "rahul ko whatsapp pe call karo", "call college group on whatsapp". */
    private fun waCall(c0: String): List<Command>? {
        if (rx("^(?:end|cut|hang up|disconnect|drop|stop)\\b").containsMatchIn(c0) || rx("\\b(?:kaato|kaat do|band karo|cut karo|calls|call log|call history)\\b").containsMatchIn(c0)) return null
        if (!rx("\\bcall\\b").containsMatchIn(c0)) return null
        val hasWa = rx("\\b$WA\\b").containsMatchIn(c0)
        val video = rx("\\bvideo\\s+call\\b").containsMatchIn(c0)
        val voice = rx("\\b(?:voice|audio)\\s+call\\b").containsMatchIn(c0)
        if (!hasWa && !video && !voice) return null
        var t = c0
            .replace(rx("\\s+(?:on|via|through|using|in|from|over) $WA\\b"), " ")
            .replace(rx("\\b$WA (?:pe|par|pr|se|mein|me|ke through)\\s+"), " ")
            .replace(rx("\\b$WA\\s+"), " ")
            .replace(rx("\\b(?:video|voice|audio)\\s+call\\b"), "call")
            .replace(Regex("\\s+"), " ").trim()
        t = t.replace(rx("\\s+(?:now|please|abhi|jaldi|right now)$"), "")
        val who = rx("^(?:make|start|place|do|give|put)? ?(?:a |an )?call (?:to |with )?(.+)$").matchEntire(t)?.groupValues?.get(1)
            ?: rx("^(.+?) ko call(?: (?:karo|kar do|kar|kro|krdo|lagao|laga do|lgao|milao|mila do|karna|kijiye|karein))?$").matchEntire(t)?.groupValues?.get(1)
            ?: return null
        val name = stripArticles(who).trim().takeIf { it.isNotBlank() && !isKnownApp(it) } ?: return null
        val number = name.replace(" ", "").takeIf { rx("^\\+?\\d{6,15}$").matches(it) }
        return listOf(Command.Call(if (number == null) contactRef(name) else null, number, app = "whatsapp", video = video))
    }

    private fun waSection(c: String): List<Command>? {
        rx("^$WA (?:ka |ke |ki |pe |par |mein |me )?(status|updates|calls|chats|communities) (?:dikhao|kholo|open karo|dekho|khol do|batao)$|^(?:open|show|go to)(?: my)? $WA (status|updates|calls|chats|communities)$").matchEntire(c)?.let { m ->
            val sec = when (m.groupValues[1].ifBlank { m.groupValues[2] }.lowercase()) { "calls" -> Section.CALLS; "chats" -> Section.CHATS; else -> Section.STATUS }
            return listOf(Command.GoTo(sec, "whatsapp"))
        }
        return null
    }

    /** "type hello to rahul but don't send" */
    private fun draftTo(c: String): List<Command>? {
        rx("^(?:type|write|draft) (.+) (?:to|for) (\\S+(?: \\S+){0,2}?),? (?:but )?(?:don'?t|do not|mat) (?:send|bhejna)(?: it)?$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(contactRef(m.groupValues[2]), clean(m.groupValues[1]), null, send = false))
        }
        rx("^(.+?) ko (?:message|msg|text|whatsapp) (?:karo|kar do|kar|kro|bhejo|bhej do)$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(contactRef(m.groupValues[1]), null, null))
        }
        return null
    }

    /** Positions ("top group", "pehla gaana") are picks from the screen, not names. */
    private fun isPosition(s: String) = s.split(' ').any { w -> Numbers.ordinal(w) != null || w.lowercase() in setOf("top", "upar", "upper", "sabse", "wala", "wali", "wale", "neeche", "bottom", "next", "agla", "agli", "pichla", "pichli", "previous") }

    /** Group names are never phone contacts: "college group mein bhejo …", "message family group good morning". */
    private fun groupMessage(c: String): List<Command>? {
        if (isPosition(c.substringBefore(" group"))) return null
        val g = "(.+? group)"
        rx("^$g (?:mein|me|main|mai|ko|pe|par) (?:bhejo|bhej do|send karo|send kar do|message karo|likho|bolo|bol do)(?: ki| ke| that)? (.+)$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(stripArticles(m.groupValues[1]), clean(m.groupValues[2]), null))
        }
        rx("^$g (?:mein|me|main|mai|ko|pe|par) (.+?) (?:bhejo|bhej do|send karo|send kar do|likh do|likho|bolo|bol do)$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(stripArticles(m.groupValues[1]), clean(m.groupValues[2]), null))
        }
        rx("^(?:message|msg|text|whatsapp) (?:the |my |our )?(.+? group) (?!saying\\b|that\\b)(.+)$").matchEntire(c)?.let { m ->
            return listOf(Command.SendMessage(m.groupValues[1].trim(), clean(m.groupValues[2]), null))
        }
        rx("^(?:open|show|go to)(?: the| my| our)? (.+? group)(?: chat)?$|^(.+? group)(?: ki| ka)? (?:chat )?(?:kholo|open karo|dikhao)$").matchEntire(c)?.let { m ->
            return listOf(Command.OpenChat(m.groupValues[1].ifBlank { m.groupValues[2] }.trim()))
        }
        return null
    }

    /** "message rahul hi kaise ho", "tell rahul i'll be late": split the known contact from the text. */
    private fun messageWithText(c: String): List<Command>? {
        val m = rx("^(?:message|msg|text|whatsapp|ping|tell) (.+)$").matchEntire(c) ?: return null
        val rest = m.groupValues[1].trim()
        if (rx("^(?:me|him|her|them|it|that|this)\\b").containsMatchIn(rest)) return null
        if (rx("\\b(?:saying|that says|that|ki|which says|to say)\\b|:").containsMatchIn(rest)) return null  // the general rules handle these
        val words = rest.split(' ')
        for (n in minOf(3, words.size - 1) downTo 1) {
            val name = words.take(n).joinToString(" ")
            if (knownContact(name)) return listOf(Command.SendMessage(name, words.drop(n).joinToString(" "), null))
        }
        return null
    }

    private val WEB = "(?:google|chrome|browser|the web|web|internet|net)"

    /** Google search, opened in the browser. */
    private fun webSearch(c: String): List<Command>? {
        fun web(q: String?): List<Command>? = clean(q)?.takeIf { !rx("^(?:kholo|open|open karo|khol do|app)$").matches(it) }?.let { listOf(Command.Search(it, "web")) }
        rx("^(?:search|look up|lookup|find|google|search for)(?: for)? (.+?) (?:on|in|using|with|from) $WEB$").matchEntire(c)?.let { return web(it.groupValues[1]) }
        rx("^(?:search|look up|find|look)(?: on| in| the| up on)? $WEB(?: for| about)? (.+)$").matchEntire(c)?.let { return web(it.groupValues[1]) }
        rx("^$WEB (?:pe|par|pr|mein|me) (?:search karo|search kar do|search kar|search|dhundho|dhoondo|dekho|check karo)(?: ki)? (.+)$").matchEntire(c)?.let { return web(it.groupValues[1]) }
        rx("^$WEB (?:pe|par|pr|mein|me) (.+?) (?:search karo|search kar do|search kar|search|dhundho|dhoondo|dekho|check karo)$").matchEntire(c)?.let { return web(it.groupValues[1]) }
        rx("^(.+?) (?:google karo|google kar|google kar do|google kr|google pe search karo|google pe dekho|google par dekho|google pe search kar|search karo google pe)$").matchEntire(c)?.let { return web(it.groupValues[1]) }
        rx("^google(?: (?:kar|karo|kar do|kr|krdo|search|it))? (.+)$").matchEntire(c)?.let { m ->
            val q = m.groupValues[1]
            if (isKnownApp("google $q") || isKnownApp(q) || rx("^(?:pe|par|mein|me|app|kholo|open|khol)\\b").containsMatchIn(q)) return null
            return web(q)
        }
        return null
    }

    private fun camera(c: String): List<Command>? {
        rx("^(?:open|launch|start|chalu karo|kholo)(?: the| my)? (front |selfie |back |rear |main )?camera(?: app)?$|^(front |selfie |back |rear )?camera (?:kholo|khol do|open karo|open kar do|open kar|chalu karo|on karo|start karo|kholna)$").matchEntire(c)?.let { m ->
            val w = (m.groupValues[1] + m.groupValues[2]).trim().lowercase()
            return listOf(Command.TakePhoto(front = w == "front" || w == "selfie"))
        }
        if (rx("^(?:ek )?selfie (?:lo|le lo|khicho|kheencho|lena|click karo|le)$|^(?:click|take) (?:a |my )?selfie$").matches(c)) return listOf(Command.TakePhoto(front = true))
        if (rx("^(?:ek )?(?:photo|pic|picture|tasveer) (?:lo|le lo|khicho|kheencho|click karo)$").matches(c)) return listOf(Command.TakePhoto())
        if (rx("^(?:video record karo|video record kar do|video banao|video shoot karo|start (?:a )?video recording|record video|shoot a video)$").matches(c)) return listOf(Command.TakePhoto(video = true))
        return null
    }

    // ------------------------------------------------------------ time

    private val PERIOD = "subah|savere|sawere|morning|dopahar|dopehar|afternoon|shaam|sham|evening|raat|night|tonight"
    private val MOD = "saade|sade|saadhe|sava|sawa|paune|pone"
    private val TIME_RX = rx("^(?:(?:kal|aaj|tomorrow|today)\\s+)?(?:($PERIOD)\\s+)?(?:ko\\s+)?(?:($MOD)\\s+)?(\\d{1,2}|[a-z]+)(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?(?:\\s*(?:baje|bje|bajkar|o'?clock|bajke))?(?:\\s+(?:tomorrow|today|kal|in the|at))?(?:\\s+($PERIOD|ko|ka|ki|ke|pe|par))?(?:\\s+(?:kal|tomorrow|today))?$")

    data class Clock(val hour: Int, val minute: Int, val exact: Boolean)

    /** "subah 6 baje", "7:30 pm", "saade 6", "raat 10 baje", "5" → a clock time. */
    fun clockOf(s: String): Clock? {
        val m = TIME_RX.matchEntire(s.trim()) ?: return null
        var h = Numbers.parse(m.groupValues[3]) ?: return null
        var min = m.groupValues[4].toIntOrNull() ?: 0
        when (m.groupValues[2].lowercase()) {
            "saade", "sade", "saadhe" -> min = 30
            "sava", "sawa" -> min = 15
            "paune", "pone" -> { h -= 1; min = 45; if (h == 0) h = 12 }
        }
        val ampm = m.groupValues[5].lowercase().replace(".", "")
        val period = (m.groupValues[1].ifBlank { m.groupValues[6] }).lowercase().takeIf { it.isNotBlank() && it !in setOf("ko", "ka", "ki", "ke", "pe", "par") }
        var exact = false
        if (ampm.isNotEmpty()) {
            exact = true
            if (ampm == "pm" && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
        } else if (period != null) {
            exact = true
            when (period) {
                "subah", "savere", "sawere", "morning" -> if (h == 12) h = 0
                "dopahar", "dopehar", "afternoon" -> if (h in 1..11) h += 12
                "shaam", "sham", "evening" -> if (h < 12) h += 12
                "raat", "night", "tonight" -> if (h == 12) h = 0 else if (h in 5..11) h += 12
            }
        }
        if (h > 12 || h == 0) exact = true
        return if (h in 0..23 && min in 0..59) Clock(h, min, exact) else null
    }

    private val UNIT = "(seconds?|secs?|sec|second|minutes?|mins?|min|minat|hours?|hrs?|hr|ghante|ghanta|ghante)"
    private val N = "(\\d+(?:\\.\\d+)?|an?|one|two|three|four|five|ten|fifteen|twenty|thirty|ek|do|teen|char|chaar|paanch|panch|das|aadha|adha)"
    private fun seconds(n: String, unit: String): Int? {
        val v = when (n.lowercase()) { "a", "an" -> 1.0; "aadha", "adha" -> 0.5; "fifteen" -> 15.0; "twenty" -> 20.0; "thirty" -> 30.0; else -> n.toDoubleOrNull() ?: Numbers.parse(n)?.toDouble() } ?: return null
        val u = unit.lowercase()
        val mult = when { u.startsWith("h") || u.startsWith("ghant") -> 3600; u.startsWith("s") -> 1; else -> 60 }
        return (v * mult).toInt().takeIf { it > 0 }
    }

    private val TIMER_VERB = "(?:lagao|laga do|laga|lga do|lgao|set karo|set kar do|set kar|start karo|start kar do|chalu karo|rakho|rakh do|kar do|karo)"

    private fun timer(c: String): List<Command>? {
        rx("^$N $UNIT (?:ka|ki|ke) timer(?: $TIMER_VERB)?$").matchEntire(c)?.let { return seconds(it.groupValues[1], it.groupValues[2])?.let { s -> listOf(Command.SetTimer(s)) } }
        rx("^timer $TIMER_VERB $N $UNIT(?: ka| ki| ke)?(?: (?:for|called) (.+))?$").matchEntire(c)?.let { return seconds(it.groupValues[1], it.groupValues[2])?.let { s -> listOf(Command.SetTimer(s, clean(it.groupValues[3]))) } }
        rx("^(?:set|start|put)(?: an?| the)? timer(?: for| of)? $N $UNIT$").matchEntire(c)?.let { return seconds(it.groupValues[1], it.groupValues[2])?.let { s -> listOf(Command.SetTimer(s)) } }
        return null
    }

    private val ALARM_VERB = "(?:laga do|lagao|laga|lga do|lgao|set karo|set kar do|set kar|rakh do|rakho|lagana|laga dena|kar do)"

    private fun alarm(c: String): List<Command>? {
        fun at(time: String, label: String? = null): List<Command>? = clockOf(time)?.let { listOf(Command.SetAlarm(it.hour, it.minute, label, it.exact)) }
        rx("^alarm $ALARM_VERB (.+)$").matchEntire(c)?.let { m -> at(m.groupValues[1].replace(rx("\\s+(?:ka|ki|ke|pe|par)$"), ""))?.let { return it } }
        rx("^(.+?) (?:ka |ki |ke |pe |par |ko )?alarm(?: $ALARM_VERB)?$").matchEntire(c)?.let { m -> at(m.groupValues[1])?.let { return it } }
        rx("^(?:set |put |create )?(?:an? |the )?alarm (?:for |at )(.+)$").matchEntire(c)?.let { m -> at(m.groupValues[1])?.let { return it } }
        rx("^(?:mujhe )?(.+?) (?:baje )?(?:utha dena|uthana|utha do|jaga dena|jagana)$").matchEntire(c)?.let { m -> at(m.groupValues[1], "Wake up")?.let { return it } }
        return null
    }

    private val YAAD = "(?:yaad (?:dilana|dila dena|dilao|dila do|karwana|karana|dilaana))"

    /** Hindi reminders: "10 minute mein yaad dilana pani peena", "shaam 6 baje yaad dilana gym jana hai". */
    private fun reminder(c: String): List<Command>? {
        val t = c.replace(rx("^mujhe\\s+"), "").replace(rx("\\s+mujhe\\s+"), " ")
        rx("^$N $UNIT (?:mein|me|main|baad|bad|ke baad) $YAAD(?: ki| ke)? (.+)$").matchEntire(t)?.let { m ->
            return seconds(m.groupValues[1], m.groupValues[2])?.let { listOf(Command.SetTimer(it, clean(m.groupValues[3]))) }
        }
        rx("^$YAAD $N $UNIT (?:mein|me|main|baad|bad|ke baad)(?: ki| ke)? (.+)$").matchEntire(t)?.let { m ->
            return seconds(m.groupValues[1], m.groupValues[2])?.let { listOf(Command.SetTimer(it, clean(m.groupValues[3]))) }
        }
        rx("^(.+?) $YAAD(?: ki| ke)? (.+)$").matchEntire(t)?.let { m ->
            clockOf(m.groupValues[1].replace(rx("\\s+(?:pe|par|ko)$"), ""))?.let { k -> return listOf(Command.SetAlarm(k.hour, k.minute, clean(m.groupValues[2]), k.exact)) }
        }
        rx("^$YAAD (.+)$").matchEntire(t)?.let { m ->
            val words = m.groupValues[1].split(' ')
            for (n in minOf(4, words.size - 1) downTo 1) {
                val time = words.take(n).joinToString(" ").replace(rx("\\s+(?:pe|par|ko)$"), "")
                val k = clockOf(time) ?: continue
                val label = words.drop(n).joinToString(" ").replace(rx("^(?:pe|par|ko|ki|ke)\\s+"), "")
                return listOf(Command.SetAlarm(k.hour, k.minute, clean(label), k.exact))
            }
        }
        return null
    }

    // ------------------------------------------------------------ torch, volume, music

    private fun flashlight(c: String): List<Command>? {
        val torch = "(?:torch|flashlight|flash light|flash)"
        rx("^$torch (?:jalao|jala do|chalu karo|chalu kar do|on karo|on kar do|on kar|start karo|kholo)$|^(?:jalao|chalu karo) $torch$").matchEntire(c)?.let { return listOf(Command.SetToggle(SystemSetting.FLASHLIGHT, true)) }
        rx("^$torch (?:bujhao|bujha do|band karo|band kar do|band kar|off karo|off kar do|off kar|hatao|band)$").matchEntire(c)?.let { return listOf(Command.SetToggle(SystemSetting.FLASHLIGHT, false)) }
        return null
    }

    private fun volume(c: String): List<Command>? {
        val v = "(?:volume|awaaz|awaz|aawaz|sound)"
        rx("^$v (\\d{1,3})(?: percent| %)? (?:pe|par|par kar do|pe karo|pe kar do|kar do|karo|rakho|pe rakho)$").matchEntire(c)?.let { return listOf(Command.SetLevel(Level.VOLUME, it.groupValues[1].toInt().coerceIn(0, 100), null)) }
        if (rx("^$v (?:full|poora|puri|max|maximum|sabse tez)(?: (?:karo|kar do|kar))?$|^(?:max|maximum|full) $v$").matches(c)) return listOf(Command.SetLevel(Level.VOLUME, 100, null))
        if (rx("^$v (?:kam|kum|dheere|dheemi|neeche|low)(?: (?:karo|kar do|kar|kro))?$").matches(c)) return listOf(Command.SetLevel(Level.VOLUME, null, -15))
        if (rx("^$v (?:badhao|badha do|tez karo|tez kar do|zyada karo|upar karo|badhaao|bdhao)$").matches(c)) return listOf(Command.SetLevel(Level.VOLUME, null, 15))
        if (rx("^$v (?:band karo|band kar do|band|zero karo|mute karo|mute kar do)$").matches(c)) return listOf(Command.SetLevel(Level.VOLUME, 0, null))
        return null
    }

    private fun music(c: String): List<Command>? {
        val play = "(?:chalao|chala do|chalado|lagao|laga do|bajao|baja do|play karo|play kar do|play kar|sunao|suna do)"
        val yt = "(youtube music|yt music|youtube|yt)"
        rx("^$yt (?:pe|par|pr|mein|me) (.+?) $play$").matchEntire(c)?.let { return listOf(Command.PlayMedia(stripSong(it.groupValues[2]), appName(it.groupValues[1]))) }
        rx("^(.+?) $yt (?:pe|par|pr|mein|me) $play$").matchEntire(c)?.let { return listOf(Command.PlayMedia(stripSong(it.groupValues[1]), appName(it.groupValues[2]))) }
        rx("^$yt (?:pe|par|pr|mein|me) (.+?) (?:search karo|search kar do|search kar|dhundho|dhoondo)$|^$yt (?:pe|par|pr|mein|me) (?:search karo|search kar) (.+)$").matchEntire(c)?.let {
            val q = it.groupValues[2].ifBlank { it.groupValues[4] }; val app = it.groupValues[1].ifBlank { it.groupValues[3] }
            return listOf(Command.Search(q.trim(), appName(app)))
        }
        rx("^play (?:some|a few|kuch|any) (.+?)(?: on $yt)?$").matchEntire(c)?.let { return listOf(Command.PlayMedia(it.groupValues[1].trim(), it.groupValues[2].takeIf { a -> a.isNotBlank() }?.let(::appName))) }
        // "kesariya gaana chalao", "arijit singh ke gaane bajao", "kesariya bajao"
        rx("^(.+?) $play$").matchEntire(c)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isBlank() || isKnownApp(q) || isPosition(q) || rx("\\b(?:video|videos|reel|reels|phone|call|ko)\\b").containsMatchIn(q) || rx("\\s(?:pe|par|pr|mein|me|on|in)\\s").containsMatchIn(" $q ") || rx("^(?:video|gaana|gana|song|music|it|isko|ise|ye|yeh|next|agla|pichla|previous|reel)$").matches(q) || rx("\\b(?:timer|alarm|torch|flash|volume|awaaz|video ko)\\b").containsMatchIn(q)) return null
            return listOf(Command.PlayMedia(stripSong(q), null))
        }
        return null
    }

    private fun appName(w: String) = when (w.lowercase()) { "yt", "youtube" -> "youtube"; else -> "youtube music" }
    private fun stripSong(q: String) = q.replace(rx("\\s+(?:gaana|gana|song|wala gaana|wala song)$"), "").trim()

    // ------------------------------------------------------------ helpers

    private fun clean(s: String?): String? = s?.trim()?.trim('"', '\'', ',', ' ')?.takeIf { it.isNotBlank() }
    private fun stripArticles(s: String): String = s.replace(rx("^(?:the|a|an|my|this|that|our)\\s+"), "").trim()
    private fun contactRef(s: String): String = when (s.lowercase().trim()) {
        "him", "her", "them", "usko", "use", "unko", "this person", "that person" -> IntentParser.SAME_CONTACT
        else -> s.trim()
    }
}
