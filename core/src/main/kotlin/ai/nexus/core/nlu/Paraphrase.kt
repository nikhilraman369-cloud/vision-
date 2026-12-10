package ai.nexus.core.nlu

/**
 * Everyday English → the plain forms the rules already know, so one meaning works however it is said:
 * "put my phone on silent" = "silent mode on", "make the screen brighter" = "brightness up",
 * "it's too loud" = "volume down", "get Rahul on the phone" = "call Rahul", "wake me up tomorrow at 6:30" = "wake me up at 6:30".
 *
 * Runs on one clause (polite words already removed), before every rule. Plain patterns: microseconds, offline.
 */
object Paraphrase {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private const val ART = "(?:the |my |a |an |some |this |that |our )?"
    private const val TORCH = "(?:torch|flashlight|flash|light|lights)"
    private const val PHONE = "(?:phone|mobile|device|cell|cellphone|handset|ringer|it)"

    /** Family words are people even when the contact is saved under a real name. */
    private val RELATION = rx("^(?:my )?(?:mom|mum|mummy|mumma|mama|mother|maa|dad|daddy|papa|pappa|father|bro|brother|sis|sister|didi|bhaiya|bhaiyya|wife|wifey|husband|hubby|grandma|grandpa|granny|nani|nana|dadi|dada|uncle|aunty|auntie|aunt|son|daughter|boss|girlfriend|boyfriend|gf|bf)$")
    fun isPerson(name: String, knownContact: (String) -> Boolean): Boolean {
        val n = name.trim().replace(rx("^(?:the|my) "), "")
        return n.isNotEmpty() && (knownContact(n) || RELATION.matches(name.trim()))
    }

    // ------------------------------------------------------------------ before the main rules

    /** "turn the volume down a bit" → "turn the volume down": how much is a detail the level rules already handle. */
    private val DEGREE = rx("^((?:turn|put|bring|set|make|pump|crank|knock|lower|raise|increase|decrease|reduce|boost|dim|brighten|lighten|volume|brightness|sound)\\b.*?)\\s+(?:a (?:little )?bit(?: more)?|a little(?: more| bit)?|a tad|a notch|a touch|slightly|some more|just a bit|a lot|way more|a little lower|a little higher)$")

    /** Alarm sentences: day words are handled by the clock app; "morning"/"tonight" decide AM/PM. */
    private val ALARM = rx("^(?:wake me(?: up)?|get me up|set (?:an? |the |my )?alarm|alarm|put (?:an? )?alarm|set (?:an? |the |my )?wake ?up alarm)\\b")
    private val ALARM_MORNING = rx("\\s*\\b(?:tomorrow morning|in the morning|this morning|early (?:in the )?morning|tomorrow early morning)\\b")
    private val ALARM_EVENING = rx("\\s*\\b(?:tonight|this evening|in the evening|at night|tomorrow evening|tomorrow night|this afternoon|in the afternoon|tomorrow afternoon)\\b")
    private val ALARM_DAY = rx("\\s*\\b(?:tomorrow|today|kal)\\b")
    private val HAS_AMPM = rx("\\b\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)\\b")
    private val TIME_AT_END = rx("(\\d{1,2}(?::\\d{2})?)\\s*$")

    private fun alarm(c: String): String? {
        if (!ALARM.containsMatchIn(c) && !rx("^(?:tomorrow|tonight|today) (?:wake me|set|alarm)").containsMatchIn(c)) return null
        var s = c
        var half: String? = null
        if (ALARM_MORNING.containsMatchIn(s)) { s = s.replace(ALARM_MORNING, ""); half = "am" }
        if (ALARM_EVENING.containsMatchIn(s)) { s = s.replace(ALARM_EVENING, ""); half = "pm" }
        s = s.replace(ALARM_DAY, "").replace(rx("\\s+"), " ").trim()
        if (half != null && !HAS_AMPM.containsMatchIn(s)) s = s.replace(TIME_AT_END, "$1 $half")
        return s.takeIf { it != c }
    }

    // ------------------------------------------------------------------ whole-clause rewrites (first match wins)

    private val RULES: List<Pair<Regex, String>> = listOf(
        // ---- torch
        rx("^(?:i (?:need|want)|get me|give me|i'?d like|can i (?:get|have)|bring|need) $ART(?:torch|flashlight|flash)(?: on| please)?$") to "torch on",
        rx("^(?:put|get|switch|turn|flip|light) $ART(?:torch|flashlight|flash) (on|off)$") to "torch $1",
        rx("^(?:put|get|flip) (on|off) $ART(?:torch|flashlight|flash)$") to "torch $1",
        rx("^(?:shut|switch|turn|put) (?:off|down|out) $ART$TORCH$|^shut $ART$TORCH (?:off|down)$") to "torch off",
        rx("^(?:it'?s|it is|its|this place is|the room is)(?: (?:too|so|very|really|pretty|quite|a bit|kinda))? dark(?: (?:in )?here| outside| around here| in this room)?$|^i can'?t see(?: anything| a thing| at all)?(?: (?:in )?here)?$|^(?:i need (?:some )?light|need (?:some )?light)$") to "torch on",
        // ---- Wi-Fi, Bluetooth, data, hotspot, airplane, location, DND, rotation
        rx("^(?:turn|switch|put|flip) $ART(.+?) back (on|off)$") to "turn $2 $1",
        rx("^(?:connect|reconnect|get me connected|hook me up)(?: me)?(?: to| with)? $ART(?:wifi|wireless|wifi network|wireless network|internet|net)$") to "turn on wifi",
        rx("^disconnect(?: me)?(?: from)? $ART(?:wifi|wireless|internet)$") to "turn off wifi",
        rx("^(?:connect|pair|reconnect)(?: to| with)? $ART(?:earbuds|earphones|headphones|headset|buds|airpods|neckband|speaker|bluetooth (?:speaker|device|headphones|earbuds))$") to "turn on bluetooth",
        rx("^share $ART(?:internet|data|wifi|connection|network|net)(?: with .+)?$") to "turn on hotspot",
        rx("^stop sharing $ART(?:internet|data|wifi|connection|network|net)$") to "turn off hotspot",
        rx("^(?:get out of|exit|leave|come out of|turn off|switch off|disable) $ART(?:airplane|flight) mode$") to "turn off airplane mode",
        rx("^(?:go (?:in)?to|enter|put (?:the |my )?$PHONE (?:on|in|into)|put it (?:on|in|into)|switch to) $ART(?:airplane|flight) mode$") to "turn on airplane mode",
        rx("^(?:don'?t|do not) disturb(?: me)?$|^i (?:don'?t|do not) want (?:to be disturbed|any (?:calls|disturbance|disturbances|notifications|interruptions))$|^no (?:disturbances?|interruptions)(?: please)?$") to "turn on dnd",
        rx("^(?:lock|fix|stop|disable|freeze) $ART(?:screen )?(?:rotation|orientation|auto ?rotate)$|^(?:turn on|enable) $ART(?:rotation|portrait|orientation) lock$") to "turn off auto rotate",
        rx("^(?:unlock|enable|allow) $ART(?:screen )?(?:rotation|orientation)$") to "turn on auto rotate",
        rx("^(?:turn on|enable|switch on|start|activate|use|put on) $ART(?:battery saver|battery saving|power saving|power saver|low power|battery saving)(?: mode)?$|^(?:battery saver|power saving|battery saving)(?: mode)? on$|^save $ART(?:battery|power)$") to "open battery settings",
        // ---- ringer
        rx("^(?:put|set|switch|turn|change|make|keep|go) $ART$PHONE? ?(?:on|in|into|to) (silent|vibrate|vibration|silence)(?: mode)?$") to "$1 mode on",
        rx("^(?:make|set|keep|turn) $ART$PHONE (silent|quiet)$|^(?:silence|quiet|hush) $ART(?:phone|mobile|ringer|ringtone|device|calls|notifications)$") to "silent mode on",
        rx("^(?:take|get|switch|turn) $ART$PHONE off (?:silent|vibrate|vibration|mute)(?: mode)?$|^(?:turn|switch|put) off $ART(?:silent|vibrate|vibration)(?: mode)?$|^(?:turn|switch|put) $ART(?:ringer|ringtone|ring) (?:back )?on$|^(?:unsilence|unmute) $ART(?:phone|ringer|mobile|calls)$|^(?:make|put|set|switch) $ART$PHONE (?:loud|on ring|to ring|on normal|to normal|on general|to general)$") to "ring mode",
        // ---- volume & brightness
        rx("^(?:bring|pump|crank|turn|knock|push|put) $ART(?:volume|sound|music|audio)(?: all the way)? (up|down)$") to "volume $1",
        rx("^(?:bring|pump|crank|turn|knock|push) (up|down) $ART(?:volume|sound|music|audio)$") to "volume $1",
        rx("^(?:bring|turn|knock|push|put) $ART(?:screen )?brightness(?: all the way)? (up|down)$|^(?:bring|turn|knock|push) (up|down) $ART(?:screen )?brightness$") to "brightness $1$2",
        rx("^make $ART(?:screen|display|phone)? ?(?:brighter|lighter)$|^(?:brighten|lighten)(?: up)? $ART(?:screen|display)(?: up)?$|^more brightness$|^(?:the |my )?(?:screen|display) (?:is )?(?:too |so |very |really |a bit )?(?:dark|dim)$|^i can'?t see $ART(?:screen|display|phone)$|^(?:screen|display) (?:is )?too (?:dark|dim)$") to "brightness up",
        rx("^make $ART(?:screen|display|phone) (?:darker|dimmer|less bright)$|^(?:dim|darken) $ART(?:screen|display|brightness)(?: down)?$|^less brightness$|^(?:the |my )?(?:screen|display|phone) is (?:too |so |very |really |a bit |way too )?(?:bright|glaring)$|^(?:it'?s|this is|that'?s) (?:too |so |very |really |way too )bright$|^too bright$|^my eyes (?:hurt|are hurting)$") to "brightness down",
        rx("^(?:it'?s|this is|that'?s|the (?:music|song|video|sound|volume) is) (?:too |so |very |really |way too )loud$|^my ears (?:hurt|are hurting)$|^too loud$|^make $ART(?:music|sound|song|video|volume|it) (?:a (?:little |bit )?)?(?:quieter|softer|lower)$") to "volume down",
        rx("^i can'?t hear(?: it| this| that| anything| a thing| you| him| her| them| the (?:music|song|video|sound|audio|call))?(?: properly| at all| well| clearly)?$|^(?:it'?s|this is|that'?s|the (?:music|song|video|sound|volume) is) (?:too |so |very |really )(?:quiet|soft|low)$|^too (?:quiet|soft)$|^make $ART(?:music|sound|song|video|volume|it) (?:a (?:little |bit )?)?(?:louder|higher)$") to "volume up",
        // ---- screen & navigation
        rx("^(?:grab|take|get|snap|capture|make|click|save)(?: me)? $ART(?:screenshot|screen ?grab|screen ?cap(?:ture)?|snapshot of $ART(?:screen|display))$|^(?:capture|grab|snap|screenshot) $ART(?:screen|display|page)$|^screenshot (?:please|this|it|that|now)$") to "take a screenshot",
        rx("^(?:show|open|bring up|pull up)(?: me)? $ART(?:recent apps|recents|recent|running apps|open apps|app switcher|multitasking|background apps|all apps)$") to "show recent apps",
        rx("^(?:pull down|swipe down|bring down|drag down|expand|open) $ART(?:notifications?|status bar)(?: (?:shade|panel|bar|drawer|center|centre|tray))?$") to "open the notification panel",
        rx("^(?:close|exit|quit|leave|get out of|kill|shut) $ART(?:app|application|current app)$|^get out of here$") to "go home",
        rx("^(?:close|exit|quit) (?:it|this|that)$") to "close this popup",
        rx("^(?:go|return|head|jump) (?:back )?(?:to )?$ART(?:home|home ?screen|home page|main screen)$|^home$") to "go home",
        rx("^(?:go|scroll|jump|take me|move|head|get) (?:back )?(?:up )?to $ART(?:very )?top(?: of $ART(?:page|screen|list|feed|chat))?$|^(?:back )?to $ART(?:top)$|^top of $ART(?:page|list|feed)$") to "scroll to the top",
        rx("^(?:go|scroll|jump|move|take me|get) (?:down )?to $ART(?:very )?(?:bottom|end)(?: of $ART(?:page|screen|list|feed|chat))?$") to "scroll to the bottom",
        rx("^(?:go|move) down$") to "scroll down",
        rx("^(?:go|move) up$") to "scroll up",
        rx("^lock (?:it|this|the device|this phone)$|^lock up$") to "lock the phone",
        // ---- places
        rx("^(?:take me|drive me|get me|guide me|navigate me|bring me) (?:back )?home$|^how (?:do|can) i (?:get|go) (?:back )?home$|^(?:directions|route|way) (?:back )?home$") to "navigate to home",
        rx("^(?:where'?s|where is|find|show me|locate|search for|look for|take me to|navigate to|directions to|get me to)(?: the| a| an)? (nearest|closest) (.+?)(?: near me| around me| nearby| around here| near here)?$") to "navigate to $1 $2",
        rx("^(?:show me|tell me) the (?:way|route|road) to (.+)$") to "navigate to $1",
        rx("^how far is (.+?) from (?:here|me|my (?:location|place|home|house))$|^how (?:long|much time) (?:will it|does it|would it) take (?:me )?to (?:get|reach|go|drive) (?:to )?(.+)$") to "navigate to $1$2",
        rx("^(?:book|get|call|order)(?: me)? (?:an? )?(uber|ola|rapido)(?: (?:ride|cab|auto|bike))?(?: to .+)?$") to "open $1",
        rx("^(?:book|get|call|order)(?: me)? (?:an? )?(?:cab|taxi|ride|auto)(?: to .+)?$") to "open uber",
        // ---- calls
        rx("^(?:make|place|put through|start|do|give) (?:a |an )?(?:quick )?(video|whatsapp|whatsapp video) call (?:to|with|for) (.+)$") to "$1 call $2",
        rx("^(?:make|place|put through|start|do|give) (?:a |an )?(?:quick )?(?:phone )?call (?:to|with|for) (.+)$") to "call $1",
        rx("^(?:make|place|put through|start|do|give) (?:a |an )?(?:quick )?(?:voice|audio) call (?:to|with|for) (.+)$") to "voice call $1",
        rx("^(?:facetime|face time|video chat(?: with)?) (.+)$") to "video call $1",
        rx("^(call|ring|dial|phone) (.+?) (?:on|with|using|via|through) $ART(?:speaker|speakerphone|loudspeaker|speaker phone)$") to "$1 $2",
        // ---- messages & notifications
        rx("^(?:read|show|play|check|tell me|what'?s|what is|what was|what were)(?: me)? (.+?)'s (?:last |latest |new |recent |newest |previous )?(?:message|messages|text|texts|msg|msgs|reply|whatsapp|whatsapps)$") to "what did $1 say",
        rx("^(?:any|are there any|do i have any|got any|did i get any|have i got any|is there any|is there a|any new) (?:new |unread )?(?:messages?|texts?|msgs?|whatsapps?|replies|reply|whatsapp messages?) from (.+)$") to "what did $1 say",
        rx("^(?:read|show|tell me|what'?s|what is)(?: me)? $ART(?:last|latest|new|newest|recent) (?:message|messages|text|texts|msg) from (.+)$") to "what did $1 say",
        rx("^what did (.+?) (?:text|message|write|send|whatsapp|reply)(?: me| to me| back)?$") to "what did $1 say",
        rx("^(?:did|has) (?!i |we |you )(.+?) (?:text(?:ed)?|message[ds]?|msg(?:ed)?|repl(?:y|ied)|written|write|sent|send|whatsapp(?:ed)?|ping(?:ed)?)(?: me| back| to me)?(?: anything| something| yet| back| today)?$") to "what did $1 say",
        rx("^(?:did|has) (?!i |we |you )(.+?) (?:call(?:ed)?|ring|rang|phone[d]?)(?: me)?(?: today| yet)?$") to "who called me",
        rx("^(?:do i have|have i got|is there|got|any) (?:anything|something|any plans?|any events?|any appointments?|any meetings?|plans) (?:on |for )?(today|tomorrow)$") to "what do i have $1",
        rx("^(?:do i have|have i got|is there) (?:anything|something|any plans?) (?:on |for )?(?:tonight|this evening|later)$") to "what do i have today",
        rx("^(?:read|tell me|say|speak)(?: out)? (?:what'?s|what is|everything|whatever is|all) on (?:the |my |this )?screen(?: to me| out loud| aloud)?$|^read (?:the |my )?screen (?:to me|out loud|aloud)$") to "read the screen",
        rx("^check (?:my )?(?:whatsapp|wa)(?: messages| chats)?$") to "check my whatsapp messages",
        rx("^check (?:my )?(?:e-?mails?|mails?|gmail|inbox)$") to "open gmail",
        rx("^check (?:my )?(?:insta(?:gram)?|dms)$") to "open instagram",
        rx("^(?:what|which|any) notifications(?: do i have| did i get| have i got| are there| came)?$|^(?:did i get|do i have|have i got|got) any (?:new )?notifications$") to "read my notifications",
        // ---- music & video
        // Only when YouTube isn't named: "search YouTube for X" and "X on YouTube" are understood already.
        rx("^(?!.*\\b(?:youtube|yt)\\b)(?:show|find|get|search)(?: me)? (?:some |a few |a |an )?(?!(?:my|the|this|that|these|those|your|all|for)\\b)(.+?) (videos?|clips?|vids?)$") to "search $1 $2 on youtube",
        rx("^(?!.*\\b(?:youtube|yt)\\b)(?:show|find|get)(?: me)? (?:some |a few )?(?:videos?|clips?) (?:of|about|on|for) (.+)$") to "search $1 videos on youtube",
        rx("^(?:hear|listening to|i feel like (?:listening to|hearing)) (?:some |a )?(.+)$") to "play $1",
        rx("^shuffle $ART(?:music|songs|playlist|library|liked songs|favou?rites?|favou?rite songs)$") to "play some music",
        rx("^(?:play|start) (?:it|this|that|the song|this song|the track|this track|the video) (?:again|over|from the (?:start|beginning|top))$|^(?:restart|replay) $ART(?:song|track|video)$|^replay(?: it| this| that)?$|^start (?:it|this|that) (?:over|again)$") to "previous song",
        rx("^(?:continue|keep|go on|carry on) playing$|^(?:resume|unpause|continue) $ART(?:music|song|video|playback|track|audio)$|^unpause$") to "resume the song",
        rx("^stop $ART(?:song|track|music|audio|playback|player)$") to "pause the music",
        // ---- alarms, reminders, notes, calendar, lists
        rx("^wake me(?: up)? in (.+)$") to "set an alarm in $1",
        rx("^(?:cancel|delete|remove|turn off|switch off|disable|clear|show|open|check|see|list|view|what are|what're) (?:my |the |all |all my |all the |every )?(?:upcoming |next |morning )?alarms?(?: for .+| at .+)?$|^(?:my )?alarms$") to "open clock",
        rx("^(?:don'?t let me forget|make sure i (?:don'?t forget|remember)|remember|don'?t forget) to (.+)$") to "remind me to $1",
        rx("^(?:write|jot|put|take|get) (?:this|that|it) down[,:]? (.+)$|^(?:jot|note|write) down[,:]? (.+)$") to "take a note $1$2",
        rx("^(?:note|make a note|keep in mind) that (.+)$") to "remember that $1",
        rx("^(?:add|put|stick) (.+?) (?:to|on|in) (?:my |the )?(?:to-?do|todo|to do|task|tasks|shopping|grocery|groceries)(?: list)?$") to "add task $1",
        rx("^(?:add|create|make) (?:a |new )?(?:task|to-?do|reminder) to (.+)$") to "add task $1",
        rx("^(?:schedule|book|set up|add|create|make|put) (?:an? |my |the )?(?!(?:new )?(?:calendar )?event\\b)((?:[a-z']+ ){0,3}?(?:appointment|meeting|event|session|interview|lunch|dinner|party|class))\\b(.*)$") to "create an event $1$2",
        rx("^(?:schedule|book|set up) (?:an? |my |the )?((?:[a-z']+ ){0,3}?call)\\b(.*)$") to "create an event $1$2",
        // ---- web: "how do I…" and live scores are best answered by a search
        rx("^how (?:do|can|should|would) (?:i|we|one) (?!(?:get|go|reach|drive|walk|travel) )(.+)$|^how to (?!(?:get|go|reach) to )(.+)$") to "google how to $1$2",
        rx("^((?:who won|who is winning|who'?s winning|what'?s the score|what is the score|live score of|score of)\\b.*)$") to "google $1",
        // ---- web
        rx("^search (amazon|flipkart|youtube|yt|spotify|google|instagram|insta|play store|maps|google maps|myntra|zomato|swiggy|wikipedia|netflix|twitter|reddit|linkedin|pinterest) for (.+)$") to "search $2 on $1",
    )

    // ------------------------------------------------------------------ rewrites that need to know who your contacts are

    private val TALK_TO = rx("^(?:i (?:want|need|wanna|would like|'d like) to |let me )?(?:talk|speak) (?:to|with) (.+?)(?: (?:now|right now|on the phone))?$|^(?:connect me (?:to|with)|put me through to|patch me through to|get me) (.+)$|^get (.+?) on the (?:phone|line)$")

    fun rewrite(c: String, knownContact: (String) -> Boolean): String {
        var s = c.trim()
        alarm(s)?.let { s = it }
        DEGREE.matchEntire(s)?.let { s = it.groupValues[1] }
        for ((r, rep) in RULES) if (r.matches(s)) return r.replace(s, rep).replace(rx("\\s+"), " ").trim()
        TALK_TO.matchEntire(s)?.let { m ->
            val who = (1..3).map { m.groupValues[it] }.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (isPerson(who, knownContact)) return "call $who"
        }
        return s
    }
}
