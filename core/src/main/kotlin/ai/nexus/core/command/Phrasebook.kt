package ai.nexus.core.command

/** One command in the phrasebook: what it does, the ways to say it, and real examples (every example is tested). */
class Entry(
    val act: Act,
    val title: String,
    sources: List<String>,
    val examples: List<String>,
    val tip: String?,
    val priority: Double,
    group: Cat? = null,
) {
    val templates: List<Template> = sources.map { Template(it, this) }
    /** Where the guide and the PDF list it: the act's own group unless the entry says otherwise. */
    val cat: Cat = group ?: act.cat
}

class EntryBuilder(private val act: Act, private val title: String) {
    private val sources = ArrayList<String>()
    private val examples = ArrayList<String>()
    private var tip: String? = null
    var priority = 0.0
    /** List this entry under another group than its act's (e.g. "Hold the call" is a tap, but belongs with calls). */
    var group: Cat? = null
    fun say(vararg t: String) { sources += t }
    fun ex(vararg e: String) { examples += e }
    fun tip(t: String) { tip = t }
    fun build() = Entry(act, title, sources, examples, tip, priority, group)
}

/**
 * Every command Jarvis understands. This list is the single source of truth: the matcher reads it, the in-app guide
 * shows it, the phrasebook PDF prints it, and the tests check that every example still means what it says.
 *
 * Words here are in the cleaned form [ai.nexus.core.text.Words] produces: "wifi", "whatsapp", "youtube",
 * "ytmusic", "airplane mode", "dnd", "batterysaver", "screenshot", "playstore", "what is" (not "what's").
 */
object Phrasebook {
    private val list = ArrayList<Entry>()
    private fun act(act: Act, title: String, block: EntryBuilder.() -> Unit) { list += EntryBuilder(act, title).apply(block).build() }

    val entries: List<Entry> by lazy { build(); list.toList() }

    private const val ITEMS = "photo|picture|pic|image|reel|reels|short|shorts|video|post|story|status|page|tab|chapter|item|slide|episode|result|chat|message|email|article|tweet"

    private fun build() {
        // ============================================================== APPS & NAVIGATION
        act(Act.OPEN_APP, "Open an app") {
            say("(open|launch|start|run|load|fire up|bring up) [the|my] {app} [app|application]", "show [me] [the|my] {app} [app] => prio=-0.3")
            say("(go to|take me to|switch to|jump to|go into|get me to|go back to|switch back to) [the|my] {app} [app|application]")
            say("{app} (kholo|khol do|kholna|open karo|open kar do|open|chalu karo|chalao|start karo|launch karo|pe jao|par jao)")
            say("{app} => prio=-0.3")
            ex("open YouTube", "launch WhatsApp", "start Spotify", "go to Instagram", "open the camera", "open Google Maps",
                "switch to Chrome", "open settings", "Instagram kholo", "YouTube open karo", "Gmail", "open the calculator",
                "go back to WhatsApp", "open Play Store", "open Zomato", "bring up Telegram")
            tip("Just the app's name works too: say \"Spotify\".")
        }
        act(Act.CLOSE_APP, "Close an app") {
            say("(close|exit|quit|kill|shut|shut down|force stop|force close|end) [the|my] {app} [app|application]")
            say("{app} (band karo|band kar do|band|bandh karo|close karo|close kar do)")
            ex("close YouTube", "kill Instagram", "force stop Chrome", "quit Spotify", "WhatsApp band karo", "exit Snapchat")
        }
        act(Act.CLOSE_CURRENT, "Close the app you're in") {
            say("(close|exit|quit|kill|shut) (this|the current|current|the|this current) app")
            say("(close|exit|quit) (this|it)", "(exit|quit) [app]", "close app", "(ye|yeh|is) app [ko] band (karo|kar do)")
            ex("close this app", "exit this app", "close it", "quit")
        }
        act(Act.CLOSE_ALL, "Close all apps") {
            say("(close|clear|kill|remove|shut|end|stop|swipe away) all [the|my|open|running|recent|background|opened] [apps|applications|tabs|windows|programs]")
            say("clear (recents|recent apps|background apps|ram|memory|background|all apps|my recent apps)")
            say("(clean|clean up|boost|speed up) [the|my] phone", "(sab|saare|sare|saari) apps band (karo|kar do)", "(close|clear|kill) everything")
            ex("close all apps", "clear recent apps", "kill all background apps", "clear RAM", "close everything", "sab apps band karo")
        }
        act(Act.HOME, "Go to the home screen") {
            say("(go|jump|switch|back|return|take me|get me) [back] to [the] (home|homescreen) [screen|page]")
            say("go home", "(home|homescreen) [screen|page|button]", "(minimize|minimise) [this|the app|everything|all|it|the screen|app]", "(press|tap|hit|click) [the] home (button|key)")
            say("(show|open) [the] (home|homescreen) [screen]", "(home|ghar) (pe|par) (jao|chalo)", "press home")
            ex("go home", "home screen", "go to the home screen", "minimize this", "press home")
        }
        act(Act.BACK, "Go back") {
            say("[go] back", "(go|take me|move|step) back {n} (times|steps|screens|pages|levels)", "back {n} times")
            say("(previous|last) (screen|page)", "(press|hit|tap) [the] back [button|key]", "(wapas|peeche|piche|vapas) [jao|chalo|ja|karo]")
            say("go back (once|one step|a step|one screen)", "[go] back twice => n=2", "[go] back (thrice|three times) => n=3")
            ex("go back", "back", "go back 3 times", "previous screen", "press back", "wapas jao")
        }
        act(Act.RECENTS, "Show recent apps") {
            say("(show|open|see|view) [the|my|all] (recent apps|recents|recent|app switcher|multitasking|overview|running apps|open apps|recent screens|recent tasks)")
            say("(recent apps|recents|app switcher|multitasking|overview)")
            ex("show recent apps", "recents", "open the app switcher")
        }
        act(Act.LAST_APP, "Switch to the last app") {
            say("(switch|go|jump|flip) [back] to [the] (last|previous|other|earlier) app", "(switch|toggle|swap|change) (apps|app)")
            say("(last|previous) app", "(open|show) [the] (last|previous) app", "pichla app")
            ex("switch to the last app", "previous app", "switch apps", "go back to the previous app")
        }
        act(Act.NOTIFICATIONS, "Show notifications") {
            say("(open|show|pull down|check|see|expand|view|read) [me] [my|the|all] notifications [panel|shade|bar|tray]")
            say("notifications", "notification (panel|shade|bar)", "(any|new) notifications")
            say("(open|show|pull down|expand|swipe down|drag down|bring down) [the] (notification|notifications|status) (bar|panel|shade|tray|center|centre)", "(pull|swipe|drag) down [the] (status bar|notification bar|notifications|shade)")
            say("(notification|notifications) (dikhao|kholo|batao|dikha do|check karo)")
            ex("show notifications", "pull down notifications", "check my notifications", "notifications", "pull down the notification bar")
        }
        act(Act.QUICK_SETTINGS, "Open quick settings") {
            say("(open|show|pull down|expand) [the] (quick settings|control center|control centre|quick panel|quick toggles|toggles|shortcuts panel|quick tiles)")
            say("(quick settings|control center|control centre)")
            ex("open quick settings", "control center", "show quick toggles")
        }
        act(Act.CLOSE_PANEL, "Close the notification panel") {
            say("(close|hide|collapse|shut) [the] (notifications|notification panel|notification shade|quick settings|control center|control centre|panel|shade|notification bar|status bar)")
            ex("close notifications", "hide quick settings", "close the panel")
        }
        act(Act.CLEAR_NOTIFICATIONS, "Clear notifications") {
            say("(clear|dismiss|remove|delete|swipe away) [all] [my|the] notifications", "clear all => prio=0.2", "notifications clear (karo|kar do)")
            ex("clear all notifications", "dismiss notifications", "clear all")
        }
        act(Act.LOCK, "Lock the phone") {
            say("lock [the|my] (phone|screen|device|mobile)", "(turn|switch) off [the] (screen|display)", "(screen|display) off")
            say("lock [it]", "(phone|screen) lock (karo|kar do)", "(sleep|go to sleep) [now]", "lockscreen", "(lock|band) (karo|kar do) [phone|screen]")
            ex("lock the phone", "turn off the screen", "screen off", "lock")
        }
        act(Act.SCREENSHOT, "Take a screenshot") {
            say("(take|capture|grab|get|save|click) [a] (screenshot|screen capture|ss)", "screenshot [this|it|the screen|now|please]")
            say("(capture|grab|save) [the|this] screen", "(screenshot|ss) (lo|le lo|lelo|le|karo)")
            say("(take|capture|grab) [a] (long|scrolling|full page|full|scroll|extended) (screenshot|ss) => long=1", "(long|scrolling|full page) (screenshot|ss) => long=1")
            ex("take a screenshot", "screenshot", "capture the screen", "screenshot lo")
        }
        act(Act.POWER_MENU, "Power menu (restart / switch off)") {
            say("[show|open] [the] (power menu|power options|power button menu|shutdown menu|power off menu)", "(hold|long press|press and hold) [the] power (button|key)")
            say("(restart|reboot) [the|my] (phone|device|mobile) => power=restart", "reboot => power=restart")
            say("(power off|shut down|switch off|turn off|shutdown) [the|my] (phone|device|mobile) => power=off", "(power off|shut down|shutdown) => power=off", "phone (band karo|band kar do|switch off karo) => power=off")
            ex("power menu", "restart the phone", "switch off the phone")
            tip("Jarvis opens the power menu and taps Restart or Power off. Your phone may still ask you to confirm.")
        }
        act(Act.SPLIT_SCREEN, "Split screen") {
            say("split screen [mode]", "(open|enter|start|turn on|enable|use|go to|exit|close|stop|turn off|leave) split screen [mode]")
            ex("split screen", "enter split screen mode")
        }
        act(Act.APP_INFO, "App info page") {
            say("[open|show] [the] (app info|app details|app settings|info|details|settings) (for|of) [the] {app} [app]")
            say("{app} (app info|app details|app settings|info|settings|storage|permissions)")
            say("(open|show) {app} (app info|app settings|app details|info|details|settings|permissions|storage)")
            say("(clear|delete) [the] (cache|data|storage) (of|for) [the] {app} [app]")
            ex("app info for WhatsApp", "Instagram app settings", "open Chrome permissions", "clear the cache of Instagram")
            tip("\"WhatsApp settings\" opens the system page for the app (storage, permissions, force stop).")
        }
        act(Act.UNINSTALL, "Uninstall an app") {
            say("(uninstall|delete|remove) [the] {app} [app|application]")
            ex("uninstall Snapchat", "delete the Facebook app")
            tip("You confirm on screen.")
        }
        act(Act.STORE, "Install or update apps") {
            say("(install|download) [the|me] {query} [app|application] [(from|on) [the] playstore] => op=install", "get {query} (from|on) [the] playstore => op=install")
            say("{query} (install karo|install kar do|download karo|download kar do) => op=install")
            say("(update|upgrade) [all|all my|all the|my|the] (apps|applications) => op=update", "(check for|check|any|show|show me) [app|apps] updates => op=update")
            say("(update|upgrade) {app} [app] => op=update", "(sab|saare|sare|all) apps update (karo|kar do) => op=update")
            ex("install Telegram", "download Spotify", "get Zomato from the Play Store", "update all apps", "check for app updates", "update WhatsApp", "Telegram install karo")
            tip("Free apps only: Jarvis presses Install, never a price.")
        }

        // ============================================================== TOUCH & TYPING
        act(Act.SCROLL, "Scroll") {
            say("scroll [{dir}] [a bit|a little|a lot|more|again|once|slowly|fast|a page|further]", "scroll {dir} {n} (times|pages)")
            say("page {dir}", "(keep scrolling|scroll more|scroll further) => dir=down", "{dir} scroll (karo|kar do)")
            say("(neeche|niche) (jao|karo|scroll) => dir=down", "upar (jao|karo|scroll) => dir=up")
            ex("scroll down", "scroll up", "scroll down 3 times", "page down", "scroll right", "scroll", "keep scrolling")
            tip("\"Scroll down\" shows what's further down, like your thumb pushing the page up.")
        }
        act(Act.SCROLL_EDGE, "Jump to the top or bottom") {
            say("(scroll|go|jump|take me|move|skip) [all the way] [back] to [the] (top|beginning|start) [of the (page|list|chat|screen|feed)] => edge=top")
            say("(scroll|go|jump|take me|move|skip) [all the way] [down] to [the] (bottom|end) [of the (page|list|chat|screen|feed)] => edge=bottom")
            say("(top|beginning) of [the] (page|list|chat|screen|feed) => edge=top", "(bottom|end) of [the] (page|list|chat|screen|feed) => edge=bottom")
            ex("scroll to the top", "go to the bottom", "jump to the top of the chat")
        }
        act(Act.SWIPE, "Swipe") {
            say("swipe {dir} [{n} times]", "swipe [to the] {dir}", "(slide|flick) {dir}")
            ex("swipe left", "swipe up", "swipe right 2 times", "swipe to the left")
            tip("Swipe is the direction your finger moves. On reels, \"swipe up\" goes to the next one.")
        }
        act(Act.TAP, "Tap anything on screen") {
            say("(tap|click|press|select|hit|choose|touch|pick) [on] [the] {label} [button|icon|option|tab|link|menu|item|key|switch|checkbox|text]")
            say("{label} (pe|par) (click|tap|touch|press) (karo|kar do)", "{label} (dabao|daba do)")
            say("(open|go to|show) [the|my] {label} => soft=1")
            say("(open|go to|check|see|view|tap|click) [the|my] {label} (on|in|inside) [the|my] {app} [app] => prio=0.2", "(open|go to|show|check|see|view) [the|my] {app} {label}")
            ex("open Reels on Instagram", "check WhatsApp status", "open a new tab in Chrome")
            ex("tap Settings", "click on the send button", "press OK", "select Downloads", "tap on Allow", "Subscribe pe click karo",
                "tap Next", "click Login", "open my profile")
            tip("Say the words you see on the button. Jarvis finds it, even if it has to scroll.")
        }
        act(Act.TAP_NTH, "Tap the first / second / last one") {
            say("(tap|click|open|select|play|choose|press|pick|show) [on] [the] {ord} [one|result|item|option|video|link|chat|message|photo|picture|image|song|post|contact|email|mail|thing|entry|button|reel|story|notification|product|suggestion|file|folder|app|track|conversation|search result]")
            say("{ord} (one|wala|wali|video|result|option|item|link|chat|photo|song) [kholo|open karo|chalao|pe click karo]")
            ex("tap the first one", "open the second video", "play the third song", "select the last option", "click the 2nd link", "open the first result")
        }
        act(Act.TAP_NUMBER, "Tap a number (after \"show numbers\")") {
            say("(tap|click|press|select|choose|open|hit) number {n}", "number {n}", "(tap|click|press|select|choose|hit) {n}", "{n}")
            ex("tap 5", "number 12", "click 3")
            tip("First say \"show numbers\" - every button gets a number. Then say the number.")
        }
        act(Act.LONG_PRESS, "Long-press something") {
            say("(long press|long tap|long click|press and hold|tap and hold|hold) [on] [the] {label}", "(long press|long tap|press and hold)")
            ex("long press the message", "press and hold Rahul", "long press")
        }
        act(Act.DOUBLE_TAP, "Double-tap") {
            say("double (tap|click) [on] [the] [{label}]", "double (tap|click) (to like|on the screen|the screen|the video|the reel|the post|the photo|it|this)")
            ex("double tap", "double tap the photo")
        }
        act(Act.SHOW_NUMBERS, "Number every button") {
            say("show (numbers|number|labels|tags|grid|the numbers|numbers on screen|all numbers)", "(number|label) (everything|the screen|the buttons|items)", "numbers")
            ex("show numbers", "numbers")
        }
        act(Act.HIDE_NUMBERS, "Hide the numbers") {
            say("(hide|remove|clear|close) [the] (numbers|labels|tags|grid)")
            ex("hide numbers")
        }
        act(Act.TYPE, "Type text") {
            say("(type|write|enter|input|fill in|key in|type in|dictate) {text}", "{text} (likho|likh do|type karo|type kar do)")
            ex("type hello how are you", "write I'll call you later", "type good morning", "enter rahul.sharma@gmail.com")
            tip("Types into the box that's open on screen. Use \"send\" afterwards, or say \"reply …\" to type and send in one go.")
        }
        act(Act.CLEAR_TEXT, "Clear the text box") {
            say("(clear|erase|delete|remove|wipe) [the|all|all the] (text|field|search|search bar|box|input|everything|message|typing|typed text|what i typed|it|all text)")
            say("clear (it|this|that)", "(sab|saara) (mitao|hatao|delete karo)")
            ex("clear the text", "erase everything", "clear it")
        }
        act(Act.DELETE_WORD, "Delete the last word") {
            say("(delete|remove|erase|backspace) [the] last word => unit=word", "(delete|remove|erase) (that|the|this) word => unit=word")
            say("(delete|remove|erase) [the] last (letter|character|char) => unit=char", "backspace [{n} times] => unit=char")
            ex("delete the last word", "backspace", "delete the last letter")
        }
        act(Act.SELECT_ALL, "Select all") {
            say("select (all|everything) [text|the text]", "(highlight|mark) (all|everything)")
            ex("select all")
        }
        act(Act.COPY, "Copy") {
            say("copy [it|this|that|the text|all|everything|the link|link|text|selected|the selected text|this text|the message]", "copy (karo|kar do)")
            ex("copy", "copy this", "copy the link")
        }
        act(Act.PASTE, "Paste") {
            say("paste [it|this|that|here|the text|text|the link|link|the copied text]", "paste (karo|kar do)")
            ex("paste", "paste it")
        }
        act(Act.CUT, "Cut") {
            say("cut [it|this|that|the text|text|the selected text]")
            ex("cut", "cut the text")
        }
        act(Act.ENTER, "Press enter / submit") {
            say("(press|hit|tap|click) [the] (enter|search|go|done|return|submit) [button|key]", "enter", "submit [it|this|the form]", "search it")
            ex("press enter", "submit", "hit search")
        }
        act(Act.SEND_NOW, "Press send") {
            say("send [it|this|that|the message|now|message|the text|karo|kar do]", "(hit|press|tap|click) send", "bhej (do|de|dijiye|dena)", "send kar do")
            ex("send it", "send", "hit send", "bhej do")
        }
        act(Act.ZOOM, "Zoom in or out") {
            say("zoom in [more|a bit] => dir=in", "zoom out [more|a bit] => dir=out", "(make it|make the photo|enlarge) bigger => dir=in")
            say("zoom (in|into) (on|into) [the|this] (photo|picture|image|map|page|screen|pic) => dir=in", "zoom out (of|on|from) [the|this] (photo|picture|image|map|page|screen|pic) => dir=out")
            ex("zoom in", "zoom out")
        }
        act(Act.REFRESH, "Refresh the page") {
            say("(refresh|reload) [the|this] [page|feed|screen|site|website|app|tab|it]", "pull (down|to refresh)", "(page|feed) (refresh|reload) (karo|kar do)")
            ex("refresh", "reload this page", "refresh the feed", "pull to refresh")
        }
        act(Act.TOGGLE_LABEL, "Flip a switch you can see") {
            say("(turn|switch) {onoff} [the] {label}", "(turn|switch) [the] {label} {onoff}")
            say("(enable|check|tick|activate) [the] {label} => onoff=on", "(disable|uncheck|untick|deactivate) [the] {label} => onoff=off")
            ex("turn off autoplay", "enable HD", "untick remember me", "turn on notifications")
            priority = -0.3
        }
        act(Act.NEXT_ITEM, "Next photo / reel / story") {
            say("[go to|show|open|play|watch] [the] next ($ITEMS)")
            ex("next reel", "next photo", "next story", "next video", "show the next picture")
        }
        act(Act.PREV_ITEM, "Previous photo / reel / story") {
            say("[go to|go back to|show|open|play] [the] (previous|prev|earlier) ($ITEMS)")
            ex("previous photo", "previous reel", "go back to the previous story")
        }
        act(Act.BUTTON, "Like, subscribe, follow, save, skip ad…") {
            say("{btn} [to] [this|it|that|the] [post|video|reel|photo|picture|song|track|channel|account|page|profile|tweet|link|file|comment|story|creator|guy|person|one|ad]")
            say("(tap|press|hit|click) [the] {btn} [button|icon]", "{btn} (karo|kar do)", "(turn|switch) {onoff} [the] {btn}", "(go|enter|make it|switch to|exit|leave) {btn}")
            say("(add|save) (this|it|the|that) [song|track|video|one|reel|post] to [my|the|a] (playlist|library|liked songs|favourites|favorites|watch later|saved) => btn=addlist")
            say("(switch|change|flip) to [the] (back|rear|main) camera => btn=flipcam", "(set|use) (this|it|the photo|this photo|this picture|the picture) as [my|the] wallpaper => btn=wallpaper")
            ex("like this video", "subscribe", "follow this account", "save this post", "skip ad", "full screen", "download this video",
                "turn on captions", "like", "subscribe to this channel")
        }
        act(Act.COMMENT, "Post a comment") {
            say("comment {text}", "(post|write|add|leave|type|drop) [a] comment [saying|that|:] {text}", "comment (karo|kar do) {text}")
            ex("comment great video", "write a comment saying awesome work")
        }

        // ============================================================== CALLS
        act(Act.CALL, "Call someone") {
            say("(call|dial|ring|phone|buzz) {contact} [on (mobile|phone|cell|sim|number)|now]")
            say("(make|place|start) [a] [phone] call to {contact}", "give {contact} a (call|ring)", "(call|phone) {contact} up")
            say("{contact} ko (call|phone|fon|kol) (karo|kar do|lagao|laga do|milao|mila do)")
            ex("call Mom", "call Rahul Sharma", "dial 9876543210", "phone Priya", "give Amit a call", "Papa ko call karo", "ring Neha", "call Dr Mehta")
            tip("Say a saved name or the number. Jarvis waits 3 seconds before dialling (change it in Settings) - tap the bubble to cancel.")
        }
        act(Act.CALL_SPEAKER, "Call on speaker") {
            say("(call|dial|ring|phone) {contact} (on|with|using|in) (speaker|loudspeaker) [mode]", "speaker (pe|par) {contact} ko call (karo|kar do)")
            ex("call Mom on speaker", "dial Rahul Sharma on loudspeaker")
        }
        act(Act.WA_CALL, "WhatsApp call") {
            say("(whatsapp|wa) (call|voice call|audio call) {contact}", "(call|voice call|ring|audio call) {contact} (on|via|through|over|using) (whatsapp|wa)")
            say("(make|place|start) [a] (whatsapp|wa) (call|voice call) to {contact}", "{contact} ko (whatsapp|wa) (call|pe call|par call) (karo|kar do|lagao)")
            ex("WhatsApp call Rahul", "call Priya on WhatsApp", "make a WhatsApp call to Mom")
        }
        act(Act.VIDEO_CALL, "Video call") {
            say("(video call|video chat|facetime) {contact} [(on|via|using|through|over) (whatsapp|wa|meet|google meet|duo)]")
            say("(make|place|start) [a] video call (to|with) {contact} [(on|via|using) (whatsapp|wa|meet|google meet|duo)]", "{contact} ko video call (karo|kar do|lagao)")
            say("(whatsapp|wa) video (call|chat) {contact}", "(make|place|start) [a] (whatsapp|wa) video call (to|with) {contact}")
            ex("video call Mom", "make a video call to Rahul", "video call Priya on WhatsApp", "Papa ko video call karo")
        }
        act(Act.REDIAL, "Redial") {
            say("redial", "(call|dial) (again|the last number|the last number again|that number again|the last dialled number|last number)", "dobara call (karo|lagao)")
            ex("redial", "call again", "call the last number")
        }
        act(Act.CALL_BACK, "Call back") {
            say("call [them|him|her|it] back", "return [the|my] [last|missed|latest] call", "(call|dial) [back] [the] (last caller|last missed call|missed call|person who called|caller)")
            say("(ring|phone) [them|him|her] back", "(missed call|last caller) ko call (karo|kar do)")
            say("(call|dial|ring) [the] [last] (person|one|guy|girl|number) (who|that) [just|last] called [me] [last|recently|now|just now]")
            ex("call back", "return the missed call", "call the last caller", "call him back")
        }
        act(Act.ANSWER, "Answer a call") {
            say("(answer|pick up|pickup|accept|receive|attend|take) [the|this|that|my|incoming] [call|phone]", "(call|phone) (uthao|utha lo|receive karo|pick karo|attend karo)", "answer it")
            ex("answer the call", "pick up", "accept call", "answer", "call uthao")
        }
        act(Act.REJECT, "Decline a call") {
            say("(reject|decline|ignore|dismiss) [the|this|that|incoming] [call]", "(do not|dont) (answer|pick up) [it|the call]", "call (reject karo|mat uthao|kaat do|cut karo)")
            say("(reject|decline|cut) [the|this] [call] (and|then) (send|text) [them|him|her] [a] (message|text|sms|quick reply) => sms=1")
            say("(reject|decline|cut) [the|this] [call] (and|then) (text|message|tell) [them|him|her] [saying|that] {text} => sms=1", "(reject|decline) (with|and send) [a] (message|text|sms) [saying] [{text}] => sms=1")
            ex("reject the call", "decline", "don't answer", "decline and text I'm driving", "reject the call and send a message")
        }
        act(Act.HANG_UP, "Hang up") {
            say("(hang up|end|disconnect|stop|finish|cut|drop|terminate) [the|this|my] call", "hang up", "call (band karo|band kar do|khatam karo|kaat do)", "end it")
            ex("hang up", "end the call", "disconnect the call", "cut the call")
        }
        act(Act.TAP, "Hold the call") {
            group = Cat.CALLS
            say("(put|keep) [the|this] call on hold => label=hold", "hold [the|this] call => label=hold", "(unhold|resume|take off hold) [the|this] call => label=resume")
            ex("put the call on hold")
        }
        act(Act.SPEAKER, "Speaker on / off") {
            say("(turn|switch|put) {onoff} [the] (speaker|loudspeaker)", "(speaker|loudspeaker) {onoff}", "(put|switch|move) (it|the call|this|call|this call) (on|to) (speaker|loudspeaker) => onoff=on")
            say("(enable|use) [the] (speaker|loudspeaker) => onoff=on", "(disable|stop using) [the] (speaker|loudspeaker) => onoff=off", "(speaker|loudspeaker) (pe|par) (dalo|daalo|karo|kar do) => onoff=on")
            ex("turn on speaker", "speaker off", "put it on speaker", "put the call on loudspeaker")
        }
        act(Act.MIC, "Mute / unmute your mic") {
            say("(mute|turn off|switch off|disable|silence) [my|the] (mic|microphone|mike|myself|voice) => onoff=off", "(unmute|turn on|switch on|enable) [my|the] (mic|microphone|mike|myself|voice) => onoff=on")
            say("mute [the|this] call => onoff=off", "unmute [the|this] call => onoff=on")
            ex("mute my mic", "unmute microphone", "mute myself")
        }
        act(Act.DIALER, "Open the dial pad") {
            say("(open|show) [the] (dialer|dialpad|keypad|phone keypad|number pad)", "dialpad")
            ex("open the dial pad", "show keypad")
        }
        act(Act.CALL_LOG, "Call history") {
            say("(show|open|check|see|view) [my|the] (call log|call history|recent calls|missed calls|calls|call list|call logs|dialled calls|received calls)")
            say("who called [me] [last|today|recently]", "(any|show) missed calls", "missed calls")
            ex("show call history", "missed calls", "who called me", "open recent calls")
        }

        // ============================================================== MESSAGES
        act(Act.MESSAGE, "Send a message") {
            say("(message|text|msg|ping|dm|messege) {contact} [(on|via|through|in|over|using) {msgapp}] [saying|that|ki|and say|to say|telling|with|:] {text}")
            say("(whatsapp|wa) {contact} [saying|that|ki|:] {text} => msgapp=whatsapp", "(sms) {contact} [saying|that|ki|:] {text} => msgapp=sms", "telegram {contact} [saying|that|:] {text} => msgapp=telegram")
            say("(send|write|drop) [a|an] (sms|text message|sms message) to {contact} [saying|that|ki|with|:] {text} => msgapp=sms",
                "(send|write|drop) [a|an] (whatsapp|whatsapp message|whatsapp msg) to {contact} [saying|that|ki|with|:] {text} => msgapp=whatsapp")
            say("(send|write|drop) [a|an] (message|msg|text|dm|note|line|reply) to {contact} [(on|via|through|over|using) {msgapp}] [saying|that|ki|with|:] {text}")
            say("(send|write|drop) {contact} [a|an] (sms|text message) [saying|that|:] {text} => msgapp=sms", "(send|write|drop) {contact} [a|an] (whatsapp|whatsapp message) [saying|that|:] {text} => msgapp=whatsapp")
            say("(send|write|drop) {contact} [a|an] (message|msg|text|dm) [(on|via|through) {msgapp}] [saying|that|:] {text}")
            say("send {text} to {contact} [(on|via|through|over|using) {msgapp}]", "say {text} to {contact} [(on|via) {msgapp}]")
            say("(tell|inform) {contact} [(on|via|through|over) {msgapp}] [that|ki|to] {text}", "let {contact} know [that] {text}")
            say("{contact} ko (sms) (karo|kar do|bhejo|bhej do|send karo|send kar do) [ki] {text} => msgapp=sms", "{contact} ko (whatsapp) (karo|kar do|bhejo|bhej do|send karo|send kar do) [ki] {text} => msgapp=whatsapp")
            say("{contact} ko (message|msg|text|messege) (karo|kar do|bhejo|bhej do|send karo|send kar do) [ki] {text}")
            say("{contact} ko [ye|yeh] (bolo|bol do|batao|bata do|keh do|kaho) [ki] {text}", "{contact} ko {text} (bhejo|bhej do|send karo|send kar do|message karo|msg karo|bol do|bolo)")
            ex("message Rahul I'm on my way", "text Mom saying I'll be late", "send hi to Priya", "tell Amit that the meeting is at 5",
                "WhatsApp Neha good morning", "send a message to Dad on WhatsApp saying call me", "SMS Rohan running late",
                "Rahul ko message karo ki main aa raha hoon", "ping Sneha are you free", "message Mom on Telegram hello",
                "let Vikram know I reached home", "send a text to 9876543210 saying hello", "Papa ko bolo ki khana kha liya",
                "send an SMS to Papa saying call me when free", "send a WhatsApp to Rohan saying I'll be late")
            tip("Start with the name, then the message: \"message Rahul …\". Use \"saying\" if the message could be mistaken for part of the name.")
        }
        act(Act.OPEN_CHAT, "Open someone's chat") {
            say("(open|show|go to|check|see) [my|the] (chat|chats|conversation|messages|whatsapp chat|whatsapp|texts|dm|dms|whatsapp messages) (with|of|from|for) {contact} [(on|in) {msgapp}]")
            say("(open|show|go to) {contact} (chat|conversation|messages|whatsapp chat|dm|dms) [(on|in) {msgapp}]", "(open|go to) {contact} (on|in) {msgapp}")
            say("(message|text|msg|ping|dm) {contact} [(on|via|in) {msgapp}]", "(whatsapp|wa) {contact} => msgapp=whatsapp", "{contact} (ka|ki|ke) (chat|chats|messages) (kholo|khol do|open karo|dikhao)")
            say("(send|write|drop) [a|an] (message|msg|text|dm|text message) to {contact} [(on|via|through) {msgapp}]", "(send|write|drop) {contact} [a|an] (message|msg|text|dm|text message) [(on|via|through) {msgapp}]")
            say("(send|write|drop) [a|an] (whatsapp|whatsapp message) to {contact} => msgapp=whatsapp", "(send|write|drop) {contact} [a|an] (whatsapp|whatsapp message) => msgapp=whatsapp")
            say("(send|record) [a|an] (voice note|voice message|audio message|voice msg|audio|voice) (to|for) {contact} => msgapp=whatsapp", "(send|write|compose) [a|an|new] (message|text|sms|whatsapp|text message)")
            ex("open chat with Rahul", "open Priya's chat", "message Mom", "WhatsApp Amit", "open Neha on Telegram", "send Rahul a text", "send a message to Papa")
        }
        act(Act.REPLY, "Reply to the message you're looking at") {
            say("reply [back] [saying|with|that|:] {text}", "(respond|answer|write back|reply back|text back|message back) [saying|with|that|:] {text}")
            say("reply to (this|that|him|her|them|it|the message|the last message|this message|that message|the latest message|the chat|this chat) [saying|with|that|:] {text}")
            say("(say|bolo|send|likh do|write and send) {text}", "{text} (reply karo|reply kar do|bhej do|send kar do|send karo|likh ke bhejo)")
            ex("reply I'm busy", "reply with OK", "respond saying sounds good", "say on my way", "send see you soon", "reply to this saying thank you")
            tip("If a chat is open, Jarvis types it there and sends. Otherwise it replies to the newest message notification.")
        }
        act(Act.REPLY_TO, "Reply to someone") {
            say("(reply|respond|answer|write back|text back) to {contact} [(on|via) {msgapp}] [saying|with|that|:] {text}", "{contact} ko reply (karo|kar do) [ki] {text}")
            ex("reply to Rahul saying I'll call you back", "respond to Priya with yes")
        }
        act(Act.SEND_PHOTO, "Send your last photo or screenshot") {
            say("(send|share|forward) [the|my|this|that] [last|latest|recent|new|newest|most recent] (photo|picture|pic|image|selfie|photograph) (to|with) {contact} [(on|via|over|through) {msgapp}] => media=photo")
            say("(send|share|forward) [the|my|this|that] [last|latest|recent|new|newest|most recent] (screenshot|ss) (to|with) {contact} [(on|via|over|through) {msgapp}] => media=screenshot")
            say("(send|share|forward) [the|my|this|that] [last|latest|recent|new|newest|most recent] (video|clip) (to|with) {contact} [(on|via|over|through) {msgapp}] => media=video")
            say("(send|share) {contact} [the|my] [last|latest|recent] (photo|picture|pic|image|selfie) => media=photo", "(send|share) {contact} [the|my] [last|latest|recent] (screenshot|ss) => media=screenshot")
            ex("send the last photo to Mom", "send my latest screenshot to Rahul", "share the last picture with Priya", "send this screenshot to Amit", "send the last video to Dad on WhatsApp")
        }
        act(Act.SEND_LOCATION, "Send your location") {
            say("(send|share|forward) [my] [current|live|exact] location (to|with) {contact} [(on|via|over) {msgapp}]", "(send|share) {contact} my [current|live|exact] location")
            say("{contact} ko [meri|my] location (bhejo|bhej do|send karo|send kar do)")
            ex("send my location to Dad", "share my location with Priya", "send Rahul my current location")
        }
        act(Act.EMAIL, "Write an email") {
            say("(email|mail) {contact} [saying|that|:] {text}", "(email|mail) {contact} (about|regarding|re) {text} => field=subject")
            say("(send|write|compose|draft) [an|a] (email|mail) to {contact} [saying|that|:] [{text}]", "(send|write|compose|draft) [an|a] (email|mail) to {contact} (about|regarding) {text} => field=subject")
            say("(compose|write|new|draft|send) [an|a] [new] (email|mail)")
            ex("email Rahul about the project update", "send an email to Priya saying see you tomorrow", "compose an email", "email rahul.sharma@gmail.com hello")
        }
        act(Act.SHOW_MESSAGES, "Show your messages") {
            say("(show|open|check|read|see|view) [me] [my|the] [new|unread|latest|recent|all|last] (messages|texts|sms|whatsapp messages|chats|dms) [(on|in) {msgapp}]")
            say("(show|open|check|read|see|view) [me] [my|the] [new|unread|latest|recent|all|last] (emails|mails|inbox|email|mail) => kind=email")
            say("[any] [new|unread] (messages|texts|chats) => prio=-0.1", "[any] [new|unread] (emails|mails) => kind=email,prio=-0.1")
            say("(show|check|read|see|view) [me] [my|the|that|this] [new|unread|latest|recent|last|newest] (message|text|sms|msg|whatsapp message) => prio=-0.05")
            say("(show|check|read|see|view|any) [me] [the|my] [new|unread|latest|recent|last] (message|messages|texts|text|msgs|chats) from {contact} => prio=0.1")
            say("what (did|has|does) {contact} (say|said|send|sent|text|texted|message|messaged|write|wrote|reply|replied|want)", "(did|has) {contact} (reply|replied|message|messaged|text|texted|write|wrote|send|sent|respond|responded) [me|back|anything|yet] [back|yet]")
            say("{contact} (ka|ki|ke) (message|messages|msg) [aaya|aaya kya|kya hai|dikhao|padho|batao]")
            say("who (messaged|texted|pinged|wrote to|sent) [me] [a message|a text|something] [just now|now|today]", "(kisne|kis ne) (message|msg|text) kiya")
            ex("show my messages", "check WhatsApp messages", "open my inbox", "any new messages", "check my emails", "read the last message",
                "show messages from Dad", "what did Priya say", "did Rahul reply", "who messaged me")
            tip("Shows new messages right on the card. With a name, shows theirs, or opens their chat if there's nothing new.")
        }
        act(Act.OPEN_NOTICE, "Open a notification") {
            say("(open|tap|click|tap on|click on|go to) [the|that|this|my] [new|latest|last|recent|newest] (message|msg|text|chat) => msg=1")
            say("(open|tap|click|tap on|click on|go to) [the|that|this|my] [new|latest|last|recent|newest|top|first] notification")
            say("(open|tap|click|go to) {contact} (message|msg|text) => msg=1", "(open|tap|click) [the] (message|msg|text) from {contact} => msg=1")
            say("(open|tap|click|go to) [the] [latest|last|new] {app} notification", "(open|tap|click) [the] notification from {app}")
            say("mark [it|this|that|the message|the chat|this chat] as read => action=read", "mark (all|them|everything|all messages|all the messages|all chats) as read => action=read,all=1", "mark {contact} (message|messages|chat) as read => action=read")
            ex("open the message", "open the latest notification", "open Rahul's message", "open the WhatsApp notification", "open the message from Priya", "mark as read", "mark all as read")
            tip("Like tapping the notification: opens the chat, the email or the order.")
        }

        // ============================================================== MUSIC & VIDEO
        act(Act.PLAY, "Play a song, artist or video") {
            say("play [me|some|a few|the song|the track|the album|the playlist|songs by|music by|songs of|the|a] {song} [(on|in|from|using) {musicapp}]")
            say("(listen to|put on|start playing|i want to hear|i want to listen to|let me hear|let me listen to|stream|blast) {song} [(on|in|from) {musicapp}]")
            say("(watch|stream|show me|play the video|play the videos|play video) [of|for|about] {song} [(on|in) {musicapp}] => musicapp=youtube")
            say("youtube (pe|par|mein|me) {song} (chalao|lagao|play karo|dikhao|bajao|chala do|laga do) => musicapp=youtube")
            say("{musicapp} (pe|par|mein|me) {song} (bajao|chalao|play karo|lagao|laga do|sunao|chala do)")
            say("{song} (bajao|chalao|play karo|laga do|lagao|sunao|baja do|play kar do|chala do|suna do)")
            ex("play Kesariya", "play Arijit Singh songs", "play lofi on Spotify", "play Believer on YouTube Music", "listen to Taylor Swift",
                "watch MrBeast on YouTube", "play the video of Despacito", "Kesariya bajao", "play some relaxing music", "play songs by AP Dhillon",
                "play Shape of You by Ed Sheeran", "watch cricket highlights", "Spotify pe Lofi chalao", "play the album Starboy on Spotify")
            tip("Plays in your default music app (set it in Settings). Add \"on YouTube\" / \"on Spotify\" to choose.")
        }
        act(Act.RESUME, "Resume / play") {
            say("play", "(resume|continue|unpause) [the|my] [music|song|video|playback|track|audio|podcast|it|playing|movie|show]")
            say("play (it|the music|music|the song|the video|something|anything|songs|some music|some songs|my music|my songs|a song|music please)")
            say("(music|gaana|gana|song|songs) (chalao|bajao|play karo|on karo|chalu karo|laga do|lagao|chala do)", "continue playing")
            ex("resume the music", "play", "unpause", "play some music", "music chalao", "continue playing")
        }
        act(Act.PAUSE, "Pause") {
            say("pause [the|this|my] [music|song|video|track|playback|audio|podcast|it|movie|player|show]", "stop [the|this|my] (music|song|video|playback|track|audio|podcast|playing|movie|player)")
            say("(music|song|gaana|gana|video) (band karo|band kar do|rok do|roko|pause karo|pause kar do|stop karo|band)", "hold [the] music")
            ex("pause", "pause the music", "stop the song", "gaana band karo", "pause the video")
        }
        act(Act.STOP, "Stop (whatever is going on)") {
            say("stop [it|that|this|everything|now]", "(ruko|ruk jao|bas|band karo|rok do)")
            ex("stop", "stop it")
            tip("Stops a ringing alarm or timer, or pauses what's playing.")
        }
        act(Act.NEXT, "Next") {
            say("next", "skip", "next one", "agla", "skip it")
            ex("next", "skip")
            tip("Next song while music plays; otherwise the next photo, reel or page.")
        }
        act(Act.PREVIOUS, "Previous") {
            say("(previous|prev) [one]", "pichla", "go to previous")
            ex("previous", "previous one")
        }
        act(Act.NEXT_TRACK, "Next song") {
            say("(next|skip) [the|this] (song|track|music|tune|number|gaana|gana)", "skip [this|the] (song|track)", "(play|go to|change to|switch to) [the] next (song|track|one|number)")
            say("skip to [the] next [song|track|one]", "change [the|this] (song|track|music)", "(agla|next) (gaana|gana|song) [chalao|lagao|bajao|play karo]")
            ex("next song", "skip this track", "play the next song", "change the song", "agla gaana")
        }
        act(Act.PREV_TRACK, "Previous song") {
            priority = 0.2
            say("(previous|prev|last|pichla|pichhla) (song|track|tune|gaana|gana) [chalao|lagao|bajao|play karo]", "(play|go to|go back to) [the] (previous|last|prev) (song|track|one)", "go back [a|one] (song|track)")
            ex("previous song", "play the last song", "pichla gaana", "go back a song")
        }
        act(Act.RESTART_TRACK, "Play from the start") {
            say("(restart|replay) [the|this|it] [song|track|video]", "play (it|this|this song|the song|that|the video) again")
            say("(start|play) (it|this|the song|the video) from the (beginning|start|top)", "start over", "from the (beginning|start|top)", "play from the (beginning|start)")
            ex("replay this song", "play it again", "play from the beginning", "restart")
        }
        act(Act.SEEK_FWD, "Skip ahead") {
            say("(skip|go|jump|fast forward|forward|seek|move|skip ahead) [ahead|forward] [by] {dur}", "{dur} (forward|ahead|aage)", "(forward|aage) [karo] {dur}")
            say("fast forward => dur=30")
            ex("skip 30 seconds", "fast forward 1 minute", "go forward 2 minutes", "fast forward")
        }
        act(Act.SEEK_BACK, "Rewind") {
            say("(rewind|go back|skip back|jump back|back|move back|reverse) [by] {dur}", "{dur} (back|backward|backwards|peeche)", "rewind => dur=10")
            ex("rewind 10 seconds", "go back 15 seconds", "rewind")
        }
        act(Act.SHUFFLE, "Shuffle") {
            say("shuffle [on|my songs|the songs|the playlist|everything|it|play|mode|all] => onoff=on", "(turn|switch) {onoff} shuffle [mode]", "shuffle {onoff}")
            say("(enable|start) shuffle => onoff=on", "(disable|stop) (shuffle|shuffling) => onoff=off")
            say("shuffle [my|the] (music|songs|playlist|library|liked songs|tracks) => onoff=on", "play [my|the] (music|songs|playlist) on shuffle => onoff=on", "shuffle play => onoff=on")
            ex("shuffle", "turn on shuffle", "shuffle off")
        }
        act(Act.REPEAT, "Repeat / loop") {
            say("(repeat|loop) [this|the|current] (song|track|one|video) => mode=one", "(repeat|loop) (this|it) => mode=one", "(repeat|loop) (all|the playlist|everything|the album) => mode=all")
            say("(turn|switch) {onoff} (repeat|loop) [mode]", "(repeat|loop) {onoff}", "(stop|no) (repeat|repeating|looping) => onoff=off")
            ex("repeat this song", "loop this", "repeat all", "repeat off")
        }
        act(Act.NOW_PLAYING, "What's playing?") {
            say("what is (playing|this song|the song|this track|the name of this song|the song name|this music|that song)", "(what|which) song is (this|playing|that)")
            say("(name of|what is the name of) (this|the|that) song", "(now playing|current song|song name)", "(kaunsa|konsa|kon sa|kaun sa) (gaana|gana|song) (hai|chal raha hai|baj raha hai)")
            say("(identify|recognize|recognise|shazam|find) (this|the|that) (song|music|tune)")
            ex("what's playing", "what song is this", "identify this song")
            tip("Shows the song. If nothing is playing on the phone, opens Google's song search to listen for it.")
        }
        act(Act.VOLUME, "Volume") {
            say("(increase|raise|turn up|boost|pump up|crank up|bump up) [the] [{stream}] (volume|sound|audio) [by {pct}] => op=up")
            say("(increase|raise|turn up|boost|put|set|change|make|keep|bring) [the] [{stream}] (volume|sound) (to|at|on) {pct} => op=set")
            say("[{stream}] (volume|sound|awaaz|aawaz|awaz) (up|louder|higher|badhao|badha do|tez karo|zyada karo) [by {pct}] => op=up")
            say("(louder|make it louder|turn it up|a little louder|bit louder|more volume|thoda louder) => op=up")
            say("(decrease|lower|reduce|turn down|drop|cut) [the] [{stream}] (volume|sound|audio) [by {pct}] => op=down")
            say("[{stream}] (volume|sound|awaaz|aawaz|awaz) (down|lower|kam karo|kam kar do|dheere karo|dheema karo|less) [by {pct}] => op=down")
            say("(quieter|softer|make it quieter|turn it down|a little quieter|bit lower|less volume|thoda kam) => op=down")
            say("[{stream}] volume {pct} => op=set", "[{stream}] volume [to] (max|maximum|full|highest|loudest) => op=max", "[set|put|turn] [the] [{stream}] volume (to|at) (max|maximum|full|highest) => op=max")
            say("(max|maximum|full|highest|loudest) [{stream}] (volume|sound) => op=max", "(min|minimum|lowest|zero) [{stream}] (volume|sound) => op=min")
            say("[{stream}] volume [to] (min|minimum|lowest|zero) => op=min", "[set|put|turn] [the] [{stream}] volume (to|at) (min|minimum|lowest|zero) => op=min", "(half|medium) volume => op=set,pct=50")
            say("(turn|bring|put|take) [the] [{stream}] (volume|sound) down [a bit|a little|a little bit|slightly|some|thoda|a notch] => op=down", "(turn|bring|put|take) [the] [{stream}] (volume|sound) up [a bit|a little|a little bit|slightly|some|thoda|a notch] => op=up")
            say("[{stream}] (volume|sound) (up|louder) {n} (times|steps|notches) => op=up", "[{stream}] (volume|sound) (down|lower) {n} (times|steps|notches) => op=down")
            say("[{stream}] (volume|sound) down (a bit|a little|a little bit|slightly|thoda|a notch) => op=down", "[{stream}] (volume|sound) up (a bit|a little|a little bit|slightly|thoda|a notch) => op=up", "[{stream}] volume (to|at) {pct} => op=set")
            ex("volume up", "turn up the volume", "increase volume by 20 percent", "set volume to 50", "volume 70 percent", "lower the volume", "max volume",
                "ring volume 80 percent", "alarm volume to max", "louder", "awaaz badhao", "volume down", "set the media volume to 30", "quieter")
        }
        act(Act.MUTE, "Mute") {
            say("mute [the] [sound|volume|audio|media|music|video|it|this|everything|tv|song|player]", "(sound|awaaz|aawaz) band (karo|kar do)")
            ex("mute", "mute the video")
            tip("During a call it mutes your mic; otherwise it mutes media.")
        }
        act(Act.UNMUTE, "Unmute") {
            say("unmute [the] [sound|volume|audio|media|music|video|it|this|everything|song]", "(sound|awaaz|aawaz) (on karo|chalu karo|wapas karo)")
            ex("unmute", "unmute the video")
        }

        // ============================================================== CAMERA & PHOTOS
        act(Act.PHOTO, "Take a photo") {
            say("(take|click|capture|snap|shoot|make) [a|an|one] (photo|picture|pic|photograph|snap|shot|image)", "(photo|picture|pic) (khicho|kheecho|lo|le lo|click karo|kheench do)")
            ex("take a photo", "click a picture", "photo khicho", "snap a pic")
        }
        act(Act.SELFIE, "Take a selfie") {
            say("(take|click|capture|snap|shoot) [a|an|one] selfie", "selfie [lo|le lo|khicho|click karo|lelo]", "(open|start|use) [the] (front|selfie) camera => shoot=0")
            say("(switch|change|flip|go) to [the] (front|selfie) camera => shoot=0")
            ex("take a selfie", "selfie lo", "open the front camera", "selfie")
        }
        act(Act.VIDEO, "Record a video") {
            say("(record|shoot|take|capture|make) [a] video", "(start|begin) [a] [video] recording", "video (record karo|banao|shoot karo|bana do)")
            ex("record a video", "start video recording")
        }
        act(Act.SCREEN_RECORD, "Record the screen") {
            say("(start|begin|turn on) [a|the] screen (recording|recorder|record) => onoff=on", "record [the|my|this] screen => onoff=on", "screen (record|recording) [start karo|karo] => onoff=on")
            say("(stop|end|turn off|finish|save) [the] screen (recording|recorder|record) => onoff=off", "(stop|end|finish) [the] recording => onoff=off")
            ex("start screen recording", "record my screen", "stop screen recording")
        }
        act(Act.SCAN, "Scan a QR code / Google Lens") {
            say("scan [a|the|this] (qr|qr code|barcode|code|document|bill|text)", "(open|start|use) (google lens|lens|scanner|qr scanner|the scanner|code scanner)")
            say("(search|identify) (this|what i see|with lens|with google lens)", "(what is this|what am i looking at)")
            ex("scan a QR code", "use Google Lens", "scan this barcode")
        }
        act(Act.PHOTOS, "Open your photos") {
            say("(show|open|view|see) [me] [my|the] (photos|gallery|pictures|pics|images|albums|camera roll|videos)")
            ex("show my photos", "open the gallery", "show my pictures")
        }
        act(Act.LAST_PHOTO, "Show your last photo or screenshot") {
            priority = 0.2
            say("(show|open|view|see) [me] [my|the] (last|latest|recent|newest|most recent) (photo|picture|pic|image|selfie|video|clip) => media=photo")
            say("(show|open|view|see) [me] [my|the] (last|latest|recent|newest|most recent) (screenshot|ss) => media=screenshot", "(show|open|view|see) [me] [my|the] screenshots => media=screenshot")
            ex("show my last photo", "open my latest screenshot", "show screenshots", "show the last picture")
        }

        // ============================================================== SETTINGS & TOGGLES
        act(Act.TOGGLE, "Turn things on / off") {
            say("(turn|switch|put|set|keep) {onoff} [the|my] {setting}", "(turn|switch|put|set|keep) [the|my] {setting} {onoff}")
            say("(enable|activate|start|use|open) [the|my] {setting} => onoff=on", "(disable|deactivate|stop|close|kill) [the|my] {setting} => onoff=off")
            say("{setting} {onoff} [karo|kar do|kardo|please]", "toggle [the] {setting} => onoff=toggle")
            say("(go|switch|get) (to|into|in) {setting} => onoff=on", "(exit|leave|get out of|come out of) {setting} => onoff=off")
            say("(lock|fix) [the] [screen] (rotation|orientation) => setting=rotate,onoff=off", "unlock [the] [screen] (rotation|orientation) => setting=rotate,onoff=on", "disconnect [the|my] bluetooth => setting=bluetooth,onoff=off")
            say("light (mode|theme) [on|please|karo|kar do] => setting=dark,onoff=off", "(turn on|switch on|switch to|go to|enable|use|activate|change to) [the] light (mode|theme) => setting=dark,onoff=off")
            ex("turn on Wi-Fi", "turn off Bluetooth", "switch on mobile data", "enable airplane mode", "disable location", "turn on the flashlight",
                "torch on", "hotspot off", "turn on do not disturb", "enable dark mode", "battery saver on", "turn off auto rotate", "Wi-Fi band karo",
                "toggle NFC", "turn on Wi-Fi and Bluetooth", "open Bluetooth", "turn on eye comfort", "switch off data", "exit flight mode", "GPS on")
            tip("Works for Wi-Fi, Bluetooth, mobile data, airplane mode, hotspot, location, NFC, torch, do not disturb, auto-rotate, dark mode, battery saver, eye comfort, auto brightness, always-on display and sync.")
            priority = 0.2
        }
        act(Act.RINGER, "Silent / vibrate / normal") {
            say("(put|set|switch|turn|change|keep|make) [the|my] (phone|ringer|mobile|device|ringtone|sound) (on|to|in|into) {ringer} [mode]")
            say("(put|set|switch|turn|change|keep|make) [the|my] (phone|ringer|mobile|device) {ringer}", "{ringer} mode [on|karo|kar do]", "(switch to|go|go to|enable|turn on|activate|put on) {ringer} [mode]")
            say("(silence|mute) [the|my] (phone|ringer|calls|ringtone|device|mobile) => ringer=silent", "(phone|mobile) {ringer} (karo|kar do|par rakho|pe daalo|pe rakho|mode pe daalo|pe karo)")
            say("(turn off|disable|exit|stop) (silent|vibrate|vibration) [mode] => ringer=normal", "(unmute|unsilence) [the|my] (phone|ringer|calls) => ringer=normal")
            say("silent [karo|kar do|kardo|please|now] => ringer=silent", "(vibrate|vibration) [karo|kar do|on] => ringer=vibrate", "(phone|mobile) (ko) silent (karo|kar do|pe daalo|par rakho) => ringer=silent")
            ex("silent mode", "put the phone on vibrate", "switch to normal mode", "vibrate mode", "phone silent karo", "turn on silent mode", "mute the phone", "turn off silent mode")
        }
        act(Act.BRIGHTNESS, "Brightness") {
            say("(increase|raise|turn up|boost|bump up) [the] [screen] brightness [by {pct}] => op=up", "(increase|raise|turn up|set|put|change|make|keep|bring) [the] [screen] brightness (to|at|on) {pct} => op=set")
            say("brightness (up|higher|badhao|badha do|zyada karo|tez karo|more) [by {pct}] => op=up", "(brighter|make it brighter|make the screen brighter|screen brighter|more brightness|more bright) => op=up")
            say("(decrease|lower|reduce|turn down|dim|drop|cut) [the] [screen] brightness [by {pct}] => op=down", "brightness (down|lower|kam karo|kam kar do|less) [by {pct}] => op=down")
            say("(darker|make it darker|make the screen darker|dim the screen|dim the display|dim it|less brightness|dim screen|dim) => op=down", "brightness {pct} => op=set")
            say("(max|maximum|full|highest) brightness => op=max", "brightness [to] (max|maximum|full|highest) => op=max", "(min|minimum|lowest|low) brightness => op=min", "brightness [to] (min|minimum|lowest|low) => op=min")
            say("(set|put|turn|make|keep) [the] [screen] brightness (to|at|on) (max|maximum|full|highest) => op=max", "(set|put|turn|make|keep) [the] [screen] brightness (to|at|on) (min|minimum|lowest|low) => op=min")
            say("brightness (to|at) {pct} => op=set", "(turn|bring|put) [the] brightness up [a bit|a little|slightly|thoda] => op=up", "(turn|bring|put) [the] brightness down [a bit|a little|slightly|thoda] => op=down")
            ex("brightness up", "increase brightness", "set brightness to 40 percent", "brightness 80", "dim the screen", "max brightness", "lower the brightness", "brightness kam karo")
        }
        act(Act.SCREEN_TIMEOUT, "Screen timeout") {
            say("(set|change|make|put) [the] (screen|display) (timeout|time out|sleep|off time|off timer|lock time|sleep time) [to] {dur}", "(screen|display) (timeout|sleep) [to] {dur}", "keep [the] screen on for {dur}")
            ex("set screen timeout to 2 minutes", "screen timeout 30 seconds")
        }
        act(Act.SETTINGS_PAGE, "Open a settings page") {
            say("(open|show|go to|take me to|launch) [the|my] {page} (settings|setting|options|page|menu|section|preferences)", "(open|show|go to) settings (for|of) [the] {page}")
            say("{page} (settings|setting|options)", "settings {page}", "(open|show|go to) [the|my] {page} => prio=-0.3", "{page} => prio=-0.4")
            say("(increase|decrease|change|adjust|reduce|set|make|bigger|smaller) [the] (font|text|font size|text size|display size|screen zoom|letters) [size|bigger|smaller|larger] => page=display")
            say("(change|set|switch|edit|customize|customise) [the|my] {page} => prio=-0.2", "(check for|check|look for|any|install|download) [new] (system|software|os|android|phone) (update|updates) => page=update")
            ex("open Wi-Fi settings", "display settings", "open battery settings", "show storage settings", "open developer options", "about phone",
                "open accessibility settings", "sound settings", "open notification settings", "open privacy settings", "open storage")
            priority = -0.1
        }
        act(Act.CONNECT_BT, "Connect a Bluetooth device") {
            say("(connect|pair) [to|with] [my|the] {label} [buds|earbuds|earphones|headphones|headset|speaker|watch] [(via|on|over|using|with) bluetooth]")
            say("(disconnect|unpair) [from] [my|the] {label} [buds|earbuds|earphones|headphones|headset|speaker|watch] => onoff=off")
            ex("connect my earbuds", "connect to Boat Airdopes", "pair my headphones", "disconnect my speaker")
        }
        act(Act.CONNECT_WIFI, "Join a Wi-Fi network") {
            say("connect [to] [the] (wifi|network|wifi network) {label}", "connect to {label} (wifi|network)", "join [the] (wifi|network|wifi network) {label}")
            ex("connect to wifi Home Network", "join the network Airtel Xstream")
        }
        act(Act.ROTATE, "Rotate the screen") {
            say("rotate [the|my] [screen|display|phone|video] => mode=flip", "(turn|flip) [the] screen (sideways|around) => mode=flip", "screen (ghumao|ghuma do|rotate karo|rotate kar do) => mode=flip")
            say("[switch|go|change|turn|make it|put it|rotate it] [to|into|in] (landscape|horizontal) [mode|view|orientation] => mode=landscape", "rotate [the] (screen|display) to (landscape|horizontal) => mode=landscape")
            say("[switch|go|change|turn|make it|put it|rotate it] [to|into|in] (portrait|vertical) [mode|view|orientation] => mode=portrait", "rotate [the] (screen|display) to (portrait|vertical) => mode=portrait")
            ex("rotate the screen", "landscape mode", "switch to portrait", "rotate the screen to landscape")
            tip("Locks the screen that way. \"Auto rotate on\" makes it follow the phone again.")
        }

        // ============================================================== ALARMS, TIMERS & REMINDERS
        act(Act.ALARM, "Set an alarm") {
            say("(set|create|make|put|add|schedule|keep|fix|lagao) [an|a|my|the] alarm [for|at|by|to|on] {when} [(called|named|labelled|label|titled|saying|for|to) {text}]")
            say("alarm (for|at|on) {when}", "{when} [ka|ke liye|par|pe] alarm (lagao|laga do|set karo|set kar do|rakho|laga|lga do)", "wake me [up] (at|by|around|for|in|after) {when} => wake=1", "wake me [up] {when} => wake=1")
            say("(set|create|make|add|new) [an|a] alarm", "alarm (lagao|laga do|set karo|set kar do|rakho|laga|lga do) [for|at] {when} [ka|ke liye|wala]")
            say("(set|create|make|put|keep) [an|a] alarm (for|in|after) {dur}", "alarm (in|after) {dur}", "{dur} (ka|ke baad|baad) alarm (lagao|laga do|set karo|set kar do)")
            ex("set an alarm for 30 minutes", "alarm in 2 hours", "set an alarm for 7 am", "wake me up at 6:30", "alarm at 5:45", "set an alarm for 6 tomorrow morning", "set an alarm in 30 minutes",
                "set an alarm for 7 called gym", "7 baje ka alarm lagao", "wake me up in 20 minutes", "set alarm for 10:15 pm", "set an alarm")
        }
        act(Act.TIMER, "Set a timer") {
            say("(set|start|create|put|make|run|keep) [a|an|the] timer [for|of|on] {dur} [(called|named|for|labelled) {text}]", "(set|start|create|put|make|run) [a|an] {dur} timer [(called|named|for) {text}]")
            say("timer (for|of) {dur}", "timer {dur}", "{dur} timer", "{dur} (ka|ke liye) timer (lagao|laga do|set karo|set kar do|rakho|start karo)")
            say("count down [from] {dur}", "(start|set) [a|the] countdown (for|of) {dur}", "(set|start|create) [a|an] timer")
            ex("set a timer for 10 minutes", "start a 5 minute timer", "timer 30 seconds", "set a timer for 1 hour 30 minutes", "10 minute ka timer lagao",
                "set a timer for 15 minutes called pasta", "timer for half an hour")
        }
        act(Act.STOPWATCH, "Stopwatch") {
            say("(start|open|run|show|launch) [the|a] stopwatch", "(stop|pause|reset|end) [the] stopwatch => op=stop")
            ex("start the stopwatch", "stop the stopwatch")
        }
        act(Act.SHOW_ALARMS, "Show your alarms") {
            say("(show|open|list|see|check|view) [me] [my|all|the] alarms", "what alarms (do i have|are set|have i set)", "my alarms")
            ex("show my alarms", "what alarms do I have")
        }
        act(Act.SHOW_TIMERS, "Show your timers") {
            say("(show|open|list|see|check|view) [me] [my|all|the] timers", "(how much|how long) [time] [is] left on [the|my] timer")
            ex("show timers", "how much time is left on the timer")
        }
        act(Act.DISMISS_ALARM, "Stop or cancel an alarm") {
            say("(stop|dismiss|turn off|switch off|silence|shut off|kill|end) [the|that|this] alarm", "alarm (band karo|band kar do|stop karo|off karo|band)")
            say("(cancel|delete|remove|turn off|disable|switch off) [my|the] alarm (for|at|of) {time}", "(cancel|delete|remove|turn off|disable|switch off) [my|the] {time} alarm")
            say("(cancel|delete|remove|turn off|disable|clear) [all] [my|the] alarms => all=1", "(cancel|delete|remove|disable|skip) [my|the] (next|upcoming|tomorrow|morning) alarm")
            ex("stop the alarm", "cancel my alarm for 7 am", "turn off the alarm", "delete all alarms", "alarm band karo")
        }
        act(Act.SNOOZE, "Snooze") {
            say("snooze [the|it|this|that] [alarm] [for {dur}]")
            ex("snooze", "snooze for 10 minutes")
        }
        act(Act.CANCEL_TIMER, "Stop or cancel a timer") {
            say("(stop|cancel|dismiss|delete|end|kill|reset|turn off|remove) [the|my|that|this] timer", "timer (band karo|band kar do|stop karo|cancel karo|band)")
            ex("stop the timer", "cancel the timer")
        }
        act(Act.REMINDER, "Set a reminder") {
            say("remind me (to|about|that|of) {text} {when}", "remind me {when} (to|about|that|of) {text}")
            say("(set|create|add|make|put) [a|an] reminder (to|for|about|that) {text} {when}", "(set|create|add|make|put) [a|an] reminder {when} (to|for|about|that) {text}")
            say("(set|create|add|make|put) [a|an] reminder (for|at|on) {when}", "{when} remind me (to|about|that) {text}", "remind me (to|about|that|of) {text}")
            ex("remind me to call Mom at 6 pm", "remind me to drink water in 30 minutes", "remind me tomorrow at 9 am to submit the assignment",
                "set a reminder to buy milk at 7", "remind me about the meeting on Friday at 3 pm", "remind me to take my medicine tonight")
            tip("Say when: \"at 6 pm\", \"in 20 minutes\", \"tomorrow morning\", \"on Friday at 3\". Without a time, Jarvis picks this evening.")
        }
        act(Act.EVENT, "Add a calendar event") {
            say("(add|create|schedule|put|make|set up|book|plan) [a|an] (event|meeting|appointment|calendar event|session) [called|named|for|about|titled] {text} {when}")
            say("(add|create|schedule|put|make|set up|book|plan) [a|an] meeting with {text} {when} => prefix=Meeting with", "(add|create|schedule|put|make|set up|book|plan) [a|an] (call|session) with {text} {when} => prefix=Call with")
            say("(add|create|schedule|put|make|set up|book|plan) [a|an] appointment with {text} {when} => prefix=Appointment with")
            say("(add|put) {text} (to|in|on|into) [my|the] calendar {when}", "(add|put) {text} {when} (to|in|on|into) [my|the] calendar", "schedule {text} {when}")
            say("(add|create|schedule) [a|an] (event|meeting|appointment) {when} [(called|named|for|about|titled|with) {text}]")
            say("(add|create|schedule|set up|book|plan|put) [a|an] meeting {when} => kind=Meeting,prio=0.1", "(add|create|schedule|set up|book|plan|put) [a|an] appointment {when} => kind=Appointment,prio=0.1")
            ex("add an event team meeting tomorrow at 11 am", "schedule dentist appointment on Monday at 5 pm", "add Neha's birthday party to my calendar on 25th December",
                "create a meeting with Amit on Friday at 4 pm")
        }
        act(Act.CALENDAR, "Show your calendar") {
            say("(show|open|check|view) [me] [my|the] (calendar|schedule|agenda|events|meetings|appointments|plans) [for] [today|this week|the week]")
            say("(show|open|check|view) [me] [my|the] (calendar|schedule|agenda|events|meetings|appointments|plans) [for] tomorrow => day=1")
            say("what is on my (calendar|schedule|agenda) [for] [today|this week]", "what is on my (calendar|schedule|agenda) [for] tomorrow => day=1")
            say("what (do i have|is my schedule|is planned) [for] [today]", "what (do i have|is my schedule|is planned) [for] tomorrow => day=1", "(do i have|any) (meetings|events|appointments) [today]")
            ex("open my calendar", "what's on my calendar tomorrow", "show my schedule", "what do I have today")
        }

        // ============================================================== MAPS & TRAVEL
        act(Act.NAVIGATE, "Navigate somewhere") {
            say("(navigate|navigation|directions|get directions|drive|route|take me|guide me|show me the way|show the way|show me directions|show directions|give me directions|lead me|find a route|start navigation|get me) (to|till|towards|for) {place} [(by|on|in|via|using) [a|my] {travel}]")
            say("how (do i|can i|to|should i|do we|can we|would i) (get|go|reach|travel|drive) [to] {place} [(by|on) {travel}]", "(walk|walking directions|walking route|walk me) to {place} => travel=w")
            say("(navigate|directions|route|take me|drive|get me|go) home => place=home", "{place} (ka|ki|ke liye) (rasta|raasta|route|direction|directions|navigation) (dikhao|batao|chalu karo|start karo)")
            say("{place} (kaise jaun|kaise jaaun|kaise jaye|kaise pahunchu|kaise jana hai)")
            say("how far is {place} [from (here|me|my location)] => preview=1", "(distance|how far) (to|from here to) {place} => preview=1", "how (long|much time) (will it take|does it take|would it take) to (get|go|reach|drive) [to] {place} => preview=1")
            say("{place} (kitna door hai|kitni door hai|kitna dur hai|kitni dur hai) => preview=1")
            ex("navigate to Connaught Place", "directions to the airport", "take me home", "how do I get to India Gate", "navigate to Phoenix Mall by bike",
                "walk to the nearest metro station", "take me to the railway station", "how do I reach Noida Sector 18")
        }
        act(Act.MAP_SEARCH, "Find a place on the map") {
            say("(show|find|search|locate|search for|look up|pin|open) [me] {place} (on|in) [the|google] (map|maps)", "where is {place}", "(show|open) [the] map (of|for) {place}", "{place} (kahan hai|kaha hai)")
            ex("show Taj Mahal on the map", "where is Lodhi Garden", "find Starbucks on maps", "show the map of Goa")
            priority = 0.1
        }
        act(Act.NEARBY, "Find places nearby") {
            say("{place} (near me|nearby|around me|around here|close by|close to me|near here|in my area|near my location|paas mein|nazdeek|near by)", "(nearby|nearest|closest) {place}")
            say("(find|show|search|look for|locate|get) [me] [a|an|the|some|any] {place} (near me|nearby|around me|around here|close by|near here|in my area)")
            say("(find|show|search) [me] [the] (nearest|closest) {place}", "where is the (nearest|closest) {place}", "(is there|are there) [a|an|any] {place} (near me|nearby|around here)")
            ex("petrol pump near me", "nearest ATM", "find a coffee shop nearby", "restaurants near me", "where is the nearest hospital", "is there a pharmacy nearby")
        }
        act(Act.WHERE_AM_I, "Where am I?") {
            say("where am i [right now|now]", "(show|what is|tell me) my [current|exact] location", "my [current] location", "main kahan (hoon|hu)")
            ex("where am I", "show my location", "what is my current location")
        }
        act(Act.CAB, "Book a cab (opens the app)") {
            say("(book|call|get|order|find) [me] [a|an] (cab|taxi|ride|car) [(to|for|till) {place}]", "(book|call|get|order) [me] [an|a] uber [(to|for|till) {place}] => cab=uber")
            say("(book|call|get|order) [me] [an|a] ola [(to|for|till) {place}] => cab=ola", "(book|call|get|order) [me] [an|a] (auto|rapido|bike taxi|bike) [(to|for|till) {place}] => cab=auto")
            say("(cab|taxi) (book karo|bulao|book kar do|mangao)", "(auto) (book karo|bulao|book kar do|mangao) => cab=auto")
            ex("book a cab to the airport", "get me an Uber", "book an auto", "call an Ola to Cyber Hub")
            tip("Opens the cab app with your destination; you confirm and pay in the app.")
        }
        act(Act.TRAFFIC, "Traffic") {
            say("(how is|show|check|what is) [the] traffic [like] [(to|on|near|in|towards) {place}]", "traffic (update|status|kaisa hai|right now)", "is there [any] traffic [(to|on) {place}]")
            ex("how is the traffic", "show traffic to the office", "is there traffic on the expressway")
        }

        // ============================================================== SEARCH & ANSWERS
        act(Act.SEARCH, "Search (in the app you're in)") {
            say("(search|search for|look for|find|hunt for) {query}", "{query} (search karo|search kar do|dhundo|dhoondo|khojo|dhundho|find karo)", "search (karo|kar do) {query}")
            say("(search|look) (in|on|inside) [the] {app} [app] for {query} => prio=-0.2", "(search for|search|find|look for) {query} (in|on|inside) [the] {app} [app] => prio=-0.2")
            ex("search for best phones under 20000", "search lofi music", "find Rahul", "look for pizza", "laptop bags search karo", "search in Settings for battery")
            tip("Inside an app (YouTube, Amazon, WhatsApp…) it uses that app's search. On the home screen it searches Google.")
        }
        act(Act.GOOGLE, "Google it / ask a question") {
            say("google {query}", "(search|look up|check) (google|the web|online|the internet|on google|in google|in chrome|on chrome|on the internet|on the web|web) (for|about) {query}")
            say("(search|look up|google) {query} (on|in) (google|chrome|the web|the internet|browser|web)", "look up {query}", "(web|internet|google) search [for] {query}")
            say("(what|who|why|when|which|how|whose|whom|is|are|does|did|was|were|kya|kaun|kab|kyun|kaise|kitna|kitne|should|could|will) {query} => whole=1,prio=-0.2")
            say("(tell me|explain|teach me) (about|how|why|what) {query} => whole=1,prio=-0.2")
            say("{query} (score|live score|score card|scorecard) [today|now|live] => whole=1", "(live|latest|current) score [of] {query} => whole=1")
            say("convert {query} => whole=1", "(what is|how much is) {query} (in|to) (rupees|dollars|euros|pounds|inr|usd|yen|dirhams|kg|kilograms|pounds|km|miles|celsius|fahrenheit) => whole=1")
            ex("Google how to make pasta", "search the web for Diwali gift ideas", "what is the capital of Australia", "who is the prime minister of Japan",
                "how to make cold coffee", "when is Diwali this year", "how tall is Mount Everest", "look up Virat Kohli", "why is the sky blue", "tell me about black holes")
            tip("Any question goes to Google, which shows the answer on screen.")
        }
        act(Act.SITE_SEARCH, "Search on a site or app") {
            say("(search|search for|find|look for|look up|show me|show|check) {query} (on|in|at) {site}", "(search|look) (on|in) {site} for {query}", "search {site} for {query}")
            say("{site} (pe|par|mein|me) {query} (search karo|search|dhundo|dikhao|dhoondo|search kar do)", "(buy|shop for|order|shop) {query} (on|from) {site}", "{site} search {query}")
            say("(search|open search|search something) (on|in) {site}", "{site} (pe|par|mein|me) search (karo|kar do)")
            ex("search for headphones on Amazon", "search YouTube for cooking videos", "find kurtas on Myntra", "search Wikipedia for black holes",
                "search for shoes on Flipkart", "Amazon pe iPhone cover search karo", "buy a phone stand on Amazon", "search for pizza on Zomato")
        }
        act(Act.OPEN_URL, "Open a website") {
            say("(open|go to|visit|load|browse|launch|navigate to|take me to|show) [the] [website|site|page|url|link|web page] {url}", "{url}")
            ex("open youtube.com", "go to wikipedia.org", "visit flipkart.com")
            priority = 0.3
        }
        act(Act.TRANSLATE, "Translate") {
            say("translate {text} (to|into|in) {lang}", "how (do you|do i|to|would you|can i|would i) say {text} in {lang}", "what is {text} in {lang}")
            say("{text} (in|into|ko) {lang} (translate karo|me kya hai|mein kya hai|kya kehte hain|mein bolo|me bolo)", "translate {text}")
            ex("translate good morning to Hindi", "how do you say thank you in Spanish", "what is water in French", "translate where is the station into Japanese")
        }
        act(Act.CALC, "Calculate") {
            say("(calculate|compute|what is|how much is|solve|evaluate|tell me|find) {math}", "{math}", "{math} (kitna hota hai|kitna hai|kya hai|hota hai)")
            ex("what is 25 times 4", "calculate 15 percent of 2400", "how much is 1200 divided by 7", "square root of 144", "250 plus 375", "18 into 12")
            tip("The answer shows on screen instantly, no internet needed.")
            priority = 0.3
        }
        act(Act.WEATHER, "Weather") {
            say("(what is|how is|show|check|tell me|get) [the|today's|tomorrow's] weather [like] [today|tomorrow|now|outside|this week|tonight] [(in|at|for) {place}]")
            say("weather [today|tomorrow|now|outside|this week|tonight|update|report|forecast] [(in|at|for) {place}]")
            say("(is it|will it|is it going to|will there be|going to) (rain|raining|snow|snowing|be sunny|be hot|be cold) [today|tomorrow|tonight|later|this week] [(in|at) {place}]")
            say("(temperature|how hot is it|how cold is it|forecast) [outside|today|tomorrow|now] [(in|at) {place}]", "what is the temperature [outside|today|now] [(in|at) {place}]")
            say("(do i need|should i take|should i carry) [an|a] umbrella [today|tomorrow]", "(mausam|mosam) (kaisa hai|batao|kaisa rahega)")
            ex("what's the weather", "weather tomorrow", "will it rain today", "weather in Mumbai", "temperature outside", "do I need an umbrella", "how's the weather in Delhi")
            priority = 0.2
        }
        act(Act.NEWS, "News") {
            say("(show|open|read|get|tell me|give me|check) [me] [the] [latest|today's|top|breaking|recent] (news|headlines) [(about|on|of|regarding|for) {query}]")
            say("[latest|today's|top|breaking|recent] (news|headlines) [today|now] [(about|on|of|regarding|for) {query}]", "what is (happening|going on) [in the world|today]")
            ex("show the news", "latest news about cricket", "headlines", "what's happening in the world")
            priority = 0.2
        }
        act(Act.DEFINE, "Meaning of a word") {
            say("define {query}", "(meaning|definition) of {query}", "what (is|does) [the] (meaning|definition) of {query}", "what does {query} mean")
            say("{query} (ka matlab|ka meaning|meaning|matlab) [kya hai|batao]")
            ex("define serendipity", "meaning of ubiquitous", "what does procrastinate mean")
            priority = 0.2
        }
        act(Act.ASK_AI, "Ask ChatGPT / Gemini / Claude") {
            say("ask {ai} [to|about|that|if|whether|for] {query}", "{ai} (se|ko) (pucho|poocho|puchho|puchiye) {query}")
            ex("ask ChatGPT to write a poem about rain", "ask Gemini what to cook tonight", "ask Claude for a workout plan")
        }

        // ============================================================== NOTES & SHARING
        act(Act.NOTE, "Take a note") {
            say("(take|make|create|write|add|save|jot|start) [a|an] [quick|new] note [saying|that|about|of|to|:|which says] {text}", "(note|jot|write) (down|this|that) [that] {text}")
            say("(add|save|put) {text} (to|in|into) [my] notes", "add {item} to [my|the] (shopping|grocery|groceries|todo|to do) list => list=1", "remember (that|this) {text}")
            say("(take|make|create|start|open) [a|an] [new] note")
            ex("take a note buy milk and eggs", "note down the parking is on level 3", "make a note call the plumber tomorrow", "add bread to my shopping list",
                "remember that the keys are in the drawer", "take a note")
        }
        act(Act.SHOW_NOTES, "Show your notes") {
            say("(show|open|check|view|read) [me] [my] (notes|note|todo list|shopping list|grocery list|lists|to do list)")
            ex("show my notes", "open my shopping list")
        }
        act(Act.DOWNLOADS, "Open downloads") {
            say("(open|show|view|go to) [my|the] (downloads|downloaded files|download folder|downloads folder|download)")
            ex("open my downloads", "show downloads")
        }
        act(Act.SHARE, "Share what's on screen") {
            say("share (this|it|that|the screen|this page|this link|the link|this post|this video|this photo|this reel) [(with|to) {contact}] [(on|via|to|through|using|over) {msgapp}]")
            say("share", "share (with|to) {contact} [(on|via) {msgapp}]", "share (on|via|to|through) {msgapp}")
            say("(forward|send) (this|it|that|the message|this message|the photo|this photo|this video|this link|the link|this post) (to|with) {contact} [(on|via|over) {msgapp}]")
            ex("share this", "share this with Rahul", "share this on WhatsApp", "share")
        }

        // ============================================================== QUICK INFO
        act(Act.TIME, "What time is it?") {
            say("what (time is it|is the time|time it is)", "(tell me|show) the time", "[current] time [now|please]", "time (kya hai|kya hua|kya hua hai|batao|kitna hua|kitna hua hai|kya ho gaya)", "kitne baje (hain|hai)")
            ex("what time is it", "what's the time", "time")
        }
        act(Act.DATE, "What's the date?") {
            say("what is [the|today's] date [today]", "(what|which) day is (it|today) [today]", "(today's|todays) date", "(date|day) (kya hai|batao)", "aaj (kya date hai|kaunsa din hai)", "what is today")
            ex("what's the date", "what day is it", "today's date")
        }
        act(Act.BATTERY, "Battery level") {
            say("(how much|what is my|what is the|check|show) battery [percentage|level|left|status|life|is left|remaining|charge]", "battery [percentage|level|status|kitni hai|left]")
            say("how much (battery|charge) (is left|do i have|left|remaining)", "(is my phone|is the phone) charged")
            ex("how much battery is left", "battery percentage", "battery")
            priority = 0.4
        }
        act(Act.STATUS, "Is it on? (Wi-Fi, Bluetooth, silent…)") {
            say("is [the|my] {setting} (on|off|enabled|disabled|working|connected|active|running) [right now|now]", "(check|what is) [the|my] {setting} (status|state)", "{setting} (on hai|chalu hai|band hai) [kya]")
            say("is [my|the] (phone|ringer|mobile) (on|in) {ringer} [mode] => what=ringer", "(what|which) (sound|ringer|ring) mode [is it|am i|is the phone] [on|in] => what=ringer")
            say("(what is|how much is|check|show) [the|my] [current] (volume|volume level|sound level) => what=volume", "(what is|check|show) [the|my] [current] [screen] brightness [level] => what=brightness")
            ex("is Wi-Fi on", "is Bluetooth on", "is my phone on silent", "is do not disturb on", "is hotspot on", "what's the volume", "is location on")
            priority = 0.2
        }
        act(Act.STORAGE, "Storage left") {
            say("how much (storage|space|memory|storage space|phone storage|free space|internal storage) [is] [left|free|available|remaining|do i have|is left|is free|have i used|is used|i have]")
            say("(check|show|what is) [my|the] (storage|free space|phone storage|storage space|internal storage) [left|free|status|usage]", "(storage|space) (kitna|kitni) (hai|bacha hai|bachi hai|khali hai)", "is my (storage|phone memory|memory|phone) full")
            say("how much (ram|memory ram) [is] [free|left|available|used|do i have] => what=ram", "(check|show|what is) [my|the] (ram|ram usage|memory usage) => what=ram", "ram (kitni|kitna) (hai|free hai|khali hai) => what=ram")
            ex("how much storage do I have", "check storage", "how much space is left", "is my storage full")
            priority = 0.2
        }

        // ============================================================== JARVIS ITSELF
        act(Act.CANCEL, "Cancel") {
            say("cancel [it|that]", "never mind", "nevermind", "forget it", "nothing", "no", "stop listening", "leave it", "chhodo", "rehne do", "kuch nahi", "ignore that", "abort")
            ex("cancel", "never mind", "forget it")
        }
        act(Act.HELP, "What can you do?") {
            say("help", "what can you do", "(show|open) [the|all|me] (commands|command list|phrases|help|guide|phrasebook)", "how do i use you", "commands")
            ex("help", "show commands", "what can you do")
        }
        act(Act.AGAIN, "Do it again") {
            say("again", "(do|say) (it|that) again", "repeat [that|the last command|last command|the last one]", "one more time", "once more", "(phir se|dobara|fir se|ek baar aur)", "do the same")
            ex("again", "do it again", "one more time")
            tip("Repeats the last command - great after \"volume up\" or \"scroll down\".")
        }
        act(Act.UNDO, "Undo") {
            say("undo [that|it|the last one|the last thing|the last command|this]", "revert [that|it]", "put it back", "(wapas karo|pehle jaisa karo)")
            ex("undo", "undo that")
            tip("Undoes toggles, volume, brightness and sound mode.")
        }
        act(Act.REFUSE, "Money, banking & passwords (never)") {
            say("(pay|transfer|send|give|wire|deposit) {money} (to|for) [the] {query}", "(pay|transfer|send|give) [the|my] (money|rupees|cash|amount|payment|rent|fees|funds) (to|for) {query}")
            say("(pay|transfer money to|send money to|pay money to) {query}", "(make|do|complete|confirm|approve|authorize|authorise|send) [a|the] (payment|transaction|transfer|upi payment)")
            say("(check|show|tell me|what is) [my] (bank|account|upi|wallet) balance", "(open|show|read|tell me|what is|copy|share|send|enter|type|fill|fill in) [my|the] (otp|password|passwords|pin|upi pin|atm pin|cvv|card number|card details|bank details|netbanking|net banking)")
            say("(scan and pay|scan to pay|scan & pay)")
            ex("pay 500 rupees to Rahul", "transfer money to Priya", "send ₹200 to Amit", "check my bank balance", "read my OTP", "make a payment")
            tip("Jarvis never touches payments, banking, passwords or OTPs - by design.")
            priority = 1.0
        }
    }

    /** Distinct phrasings across every template (slots counted once each). */
    fun phrasingCount(): Int = entries.sumOf { e -> e.templates.sumOf { t -> t.expansions().count() } }
}
