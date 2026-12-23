"""How people ask for things. Each intent has sentence shapes: (a|b) picks one, [x] may be left out, {name} is filled in.

A line starting with "=" is a full sentence of its own (a statement, a question, Hinglish), so "can you ..." is never
put in front of it. Every other line is a plain request ("open {app}") and gets all sorts of wrapping added by data.py.
"""

OPEN = "(open|open up|launch|start|start up|run|load|load up|bring up|pull up|fire up|boot up|go to|go into|go on|get into|hop on|hop into|jump to|jump into|jump on|switch to|switch over to|move to|head to|head over to|show me|show|take me to|take me into|bring me to|get me to|get me into|use|access|visit|pop open|get)"

G = {
"open": f"""
{OPEN} {{app}}
{OPEN} {{app}}
{OPEN} {{app}}
(open|launch|start|run) {{app}}
(open|launch|start|run) (the|my) {{app}} [app|application]
(open|launch|start|go to|use|check|run) [the|my] {{app}} (app|application)
(check|browse|surf|scroll through|scroll|look at|have a look at|see|check out|check on) [my|the] {{app}}
(open|bring|pull) {{app}} (up|for me|now)
(bring|pull|put|throw) [the|my] {{app}} (up|up on the screen|on the screen|on screen|on my screen)
(get|have) {{app}} (up|open|opened|running|going|started|up and running|on the screen)
(get|put|take|bring) me (on|in|into|onto|inside|over to) [the] {{app}} [app]
(let me|let's) (see|use|open|check|get on|go on|get into|go to|look at|have|try|browse) [my|the] {{app}}
(play|start playing) {{game}}
={{app}}
={{app}} (please|now|open|app|kholo|khol do|khol de|kholna|kholiye|open karo|open kar do|open kar de|chalu karo|chala do|chalao|start karo|lagao|laga do)
=(i want|i need|i'd like|i would like|i want to have|give me|gimme) [the|my] {{app}} [app|open|opened|now|please|up]
=i (want|need|have|would like|wanna|gotta|got) to (use|open|check|go on|go to|get on|be on|see|browse|visit|access|look at|get into|do something on|look something up on) [the|my] {{app}} [app|now|for a bit|for a minute|quickly|right now]
=i (wanna|gotta) (use|open|check|go on|go to|get on|be on|see|browse|look at) [the|my] {{app}} [now|for a bit|quickly]
=i (feel like|am thinking of|was thinking of|am in the mood for|fancy) (using|opening|checking|scrolling|browsing|going on|being on|some) {{app}}
=i'm (gonna|going to) (use|open|check|be on) {{app}}
=(can|could|may) i (use|open|see|check|have|get|get on|go on|look at) [my|the] {{app}} [please|now]
=(would|do) you mind (opening|launching|starting|bringing up|pulling up) [the|my] {{app}} [for me]
=how about (opening|we open|you open) {{app}}
=(it's time for|time for|time to open|time to use|time to check) [some] {{app}}
=(where is|where's) (my|the) {{app}} app
=(mujhe|mereko|muje) {{app}} (chahiye|kholna hai|chalana hai|dekhna hai|use karna hai|open karna hai|pe jana hai|dikhao|kholke do)
=(zara|jara|bhai|yaar|ab|chalo|please) {{app}} (kholo|khol do|khol|khol de|kholna|chalao|chalu karo|open karo|open karna|open kar|dikhao|dikha do)
={{app}} (pe|par|mein) (jao|chalo|le chalo|le jao)
={{app}} (kholke|khol ke) (do|dikhao)
(open|go to|visit|load|browse) [the] [website|site|page] {{url}}
={{url}} [kholo|open karo]
(let me|i want to|i need to|i have to) (check|see|look at) (what's going on|what is going on|what's happening|what's new|what is new|something) (on|in) {{app}}
=i (want|need|would like|wanna) to (watch|see|find|look for|do|check) something (on|in) {{app}}
=i (want|need|would like|wanna) to (chat|talk|text|be|go live) on {{app}}
=what's (new|happening|going on) (on|in) {{app}}
(search|find|look for|look up|watch|play|buy|order|do) something (on|in) {{app}}
=i (want|need|would like|wanna) to order [some] food (on|from) {{app}}
=i (want|need|would like|wanna) to (play) {{game}} [now|for a bit]
(go|get|come) (back|back over) (to|into) {{app}}
(open|launch|start) {{app}} (again|once more|one more time|back up)
=jaldi [se] {{app}} (kholo|khol do|khol|open karo|chalao)
""",
"close": """
(close|exit|quit|kill|shut|shut down|close down|force stop|force close|end|stop|terminate|leave|get out of|get rid of|close out|close out of|turn off|swipe away) [the|my] {app} [app]
(close|exit|quit|kill|shut|end) (this|the current|current|this current) (app|application|one|screen|thing)
(close|exit|quit|kill) (this|it|that|app)
(get|take) me out of (here|this app|this|{app})
(close|shut) [the] {app} (down|for me|now)
(shut|close) (this|it|that) (down|app down|off)
=exit
=quit
=close
=i (don't|do not) (need|want|use) {app} [open|running|anymore|now|any more]
=i want to (close|quit|leave|exit|get out of) [this|this app|{app}]
={app} (band karo|band kar do|band kar de|band kardo|close karo|close kar do|hatao|hata do|se bahar aao)
=(ye|yeh|is) app [ko] (band karo|band kar do|hatao|close karo)
=(isko|ise) (band karo|band kar do|hatao)
=(bas|ab) {app} (band karo|band kar do)
=(i am|i'm) (done|finished|through) (with|using) (this|this app|{app}|{app}|{app}) [now|for now|for today]
=(i am|i'm) (done|finished) here
(get|take|remove) {app} (off my screen|off the screen|from the screen|from my screen)
=(enough of|enough|that's enough|no more of) {app} [for now|for today|today]
(make|let) {app} (go away|disappear|close)
(shut|turn|close) {app} (down|off) [please|for me]
""",
"close_all": """
(close|clear|kill|remove|shut|end|stop|swipe away|quit|get rid of|wipe|wipe out) all [the|my|of the|of my] [open|running|recent|background|opened|active|other] (apps|applications|app|tabs|windows|things)
(close|kill|clear|stop|quit) everything [that is running|running|open|that's open|in the background|now]
(clear|empty|free up|clean|clean up) [the|my|some] (recents|recent apps|background apps|ram|memory|background|app list|recent screen)
(clean up|clean|boost|speed up|optimize|free up) [the|my] phone
(close|kill|stop) (every|each) app
(close|shut) (every single app|all of them|all apps down)
=(sab|saare|sare|saari|sabhi) apps (band karo|band kar do|hatao|clear karo|close karo)
=(sab|sab kuch) band (karo|kar do)
=(too many apps are open|there are too many apps open|i have too many apps open) [close them|clear them|close them all]
""",
"home": """
(go|jump|switch|get|take me|bring me|head|return|move) [back] to [the|my] (home|homescreen|home screen|home page|main screen|desktop|launcher|starting screen)
go home
(show|open) [me] [the|my] (home screen|homescreen|home|main screen|desktop)
(press|tap|hit|click|push) [the] home [button|key]
(minimize|minimise) [this|the app|everything|it|the screen|app|this app]
(send|put) (this|this app|it) to [the] background
=home [screen|page|button|please|now]
=homescreen
=(home|ghar|home screen|main screen) (pe|par) (jao|chalo|le chalo|aao)
""",
"back": """
(go|take me|move|step|get|bring me) back [once|one step|one screen|a step|a screen|one page|a page|now]
(go|take me|move|step|get) back {times}
(go|move|step) back {n} (times|steps|screens|pages|levels)
(go|return|take me|get|switch) [back] to [the] (previous|last|earlier) (screen|page|menu|view)
(press|hit|tap|push|click|do|use) [the] back [button|key|arrow]
(press|hit|tap) back {times}
=back
=back {times}
=back {n} times
=(previous|last) (screen|page)
=go back please
=(wapas|peeche|piche|vapas|wapis) [jao|chalo|ja|karo|aao|le chalo|se]
=(ek baar|do baar) (peeche|wapas|back) (jao|karo|chalo)
""",
"recents": """
(show|open|see|view|bring up|pull up) [me] [the|my|all] (recent apps|recents|app switcher|multitasking|overview|running apps|open apps|recent screens|recent tasks|recent app list|list of open apps|apps running|apps that are open)
=(recent apps|recents|app switcher|multitasking|recent apps dikhao|recents dikhao|recent apps kholo)
=(what|which) apps are (open|running) [right now|now|in the background]
""",
"last_app": """
(switch|go|jump|flip|take me|get me|return|change|move) [back] to [the|my] (last|previous|other|earlier|app before|one before) [app|one]
(switch|toggle|swap|change|flip) (apps|between apps|app)
(open|show|bring back) [the] (last|previous) app [i used|i had open|i was using|again]
(take me|go|switch|get me) back to (what i was doing|where i was|the app i was in|the app i just used|what i was using before)
=(last|previous) app
=(pichla|pichhla|pichle|last) (app|wala app|app pe) [kholo|jao|chalo|open karo|dikhao]
""",
"notifications": """
(open|show|pull down|check|see|expand|view|read|drop down|bring down|look at|swipe down|drag down) [me] [my|the|all my] (notifications|notification panel|notification shade|notification bar|notification center|notification tray|status bar)
(show|tell) me what [new] notifications (i have|came in|i got|are there)
(see|check|show me) what's new [on my phone]
=notifications [please|now]
=notification (panel|shade|bar)
=(any|do i have any|are there any|did i get any|got any|have i got any|is there any|any new) [new] (notifications|notification|alerts)
=(what|which) notifications do i have
=what did i miss
=(notification|notifications) (dikhao|kholo|batao|dikha do|check karo|neeche karo)
""",
"quick_settings": """
(open|show|pull down|expand|bring up|bring down) [me] [the|my] (quick settings|control center|control centre|control panel|quick panel|quick toggles|toggles|quick tiles|shortcut panel)
=(quick settings|control center|control centre) [kholo|dikhao|please]
""",
"close_panel": """
(close|hide|collapse|shut|put away|push up) [the] (notifications|notification panel|notification shade|quick settings|control center|control centre|panel|shade|notification bar|status bar)
""",
"clear_notifications": """
(clear|dismiss|remove|delete|swipe away|wipe|get rid of|clean|clean up) [all] [my|the|of my|these] (notifications|alerts|notification bar|notification panel)
(clear|dismiss) (all of them|them all|every notification)
=clear all
=(notifications|notification|saari notifications|sab notifications) (clear karo|clear kar do|hatao|hata do|saaf karo|delete karo)
""",
"lock": """
lock [the|my|this] (phone|screen|device|mobile)
(turn|switch|shut) [the|my] (screen|display|phone screen) off
(turn|switch|shut) off [the|my] (screen|display|phone screen)
(put|send) [the|my] (phone|screen|device) to sleep
(sleep|lock) [now]
lock it
(turn|switch) the phone screen black
=(phone|screen|mobile) (lock karo|lock kar do|lock|off|band karo|off karo|off kar do)
=(lock|screen lock) (karo|kar do|kar de|maar do)
=(go to sleep|sleep mode|screen off)
=i want the (screen|display) off
""",
"screenshot": """
(take|capture|grab|get|save|click|snap|make|do) [a|one] (screenshot|screen shot|screen capture|ss|screenie|screen grab)
(take|capture|grab) [a] (screenshot|screen shot|picture|photo|snapshot|image) of (this|the screen|my screen|this screen|this page|what's on the screen|what is on screen)
(capture|grab|save|snap) [the|this|my] (screen|page|display)
(screenshot|screen shot) (this|it|the screen|this page|that)
=(screenshot|screen shot) [please|now|lo|le lo|lelo|le|karo|le le|khicho|kheecho]
=(ek|zara|iska|is ka|screen ka) (screenshot|ss|screen shot) (lo|le lo|le|lena|khicho|le lena)
=i (need|want) a (screenshot|screen shot|screen capture) [of this|of this page|here]
""",
"long_screenshot": """
(take|capture|grab|get) [a] (long|scrolling|full page|extended|scroll|full) (screenshot|screen shot|screen capture)
(take a screenshot of|screenshot|capture) the (whole|entire|full|complete) (page|chat|screen|conversation)
=(long|scrolling|full page) (screenshot|screen shot) [lo|le lo|please]
""",
"restart": """
(restart|reboot|reset) [the|my|this] (phone|device|mobile)
(restart|reboot) it
(turn|switch) [the|my] phone off and on again
(turn|switch) off and on [the|my] phone
=(restart|reboot)
=(phone|mobile) (restart karo|restart kar do|reboot karo|restart kar de)
=i (want|need) to (restart|reboot) (the|my) phone
""",
"power_off": """
(power off|shut down|switch off|turn off|shutdown|power down) [the|my|this] (phone|device|mobile)
(turn|switch|shut|power) [the|my|this] (phone|device|mobile) (off|down)
=(power off|shut down|shutdown|switch off)
=(phone|mobile) (switch off karo|band karo|band kar do|off karo|switch off kar do|power off karo)
""",
"power_menu": """
(show|open|bring up) [me] [the] (power menu|power options|power button menu|shutdown menu|power off menu)
(hold|long press|press and hold) [the] power (button|key)
=power menu
""",
"split_screen": """
(split|divide) [the|my] (screen|display) [in two|in half]
(open|enter|start|turn on|enable|use|go to|go into|put it in|switch to) [the] split screen [mode|view]
(exit|close|stop|leave) split screen [mode|view]
(open|use|show) two apps (at once|together|side by side|at the same time)
=split screen [karo|mode|please]
""",
"app_info": """
(open|show|show me|go to|see) [the] (app info|app details|info page|app settings|permissions|storage details|app permissions) (for|of) [the] {app} [app]
(open|show|check|go to) {app} (app info|app settings|app details|permissions|storage usage|app permissions)
(clear|delete|wipe|empty) [the] (cache|data|app data|cached data|storage) (of|for|from|in) [the] {app} [app]
(clear|delete) {app} (cache|data)
={app} (app info|permissions|ka cache clear karo|ka data clear karo)
""",
"uninstall": """
(uninstall|remove|delete|get rid of) [the] {app} (from my phone|from the phone|completely|from this phone|for good|forever)
(uninstall|delete) [the] {app} (app|application)
uninstall [the] {app} [app|for me]
(remove|delete) the {app} (app|application) [from my phone]
=i (don't|do not) want {app} on (my|this) phone [anymore]
={app} (uninstall karo|uninstall kar do|delete karo|hata do phone se|uninstall kar de)
""",
"install": """
(install|download|get me|get) [the] {app} [app|application|game]
(install|download|get) [the] {app} [app|game] (from|on|off) [the] (play store|app store|google play|store)
(install|download) (it|this|this app|this game|that|that app|the app|the game)
(tap|press|hit|click) install
(put|add) {app} on (my|this) phone
=i (want|need) to (install|download) [the] {app} [app]
={app} (install karo|install kar do|download karo|download kar do|daal do|dalo phone mein|install kar de)
""",
"update": """
(update|upgrade) [the|my] {app} [app|to the latest version]
(update|upgrade) [all|all my|all the|my|the|every] (apps|applications|app)
(check for|look for|see if there are|show me|show) [any|new] [app|apps] updates
=(any|are there any) app updates
=(sab|saare|sare|all) apps update (karo|kar do)
={app} update (karo|kar do|kar de)
""",
"scroll_down": """
scroll [down] [a bit|a little|a lot|more|again|once|slowly|fast|a page|further|some more|a little bit|please|now]
scroll down [a bit|a little|a lot|more|again|once|slowly|fast|a page|further|some more|a little bit]
scroll down {times}
scroll down {n} (times|pages)
(go|move|slide|page|keep going|look|continue|get) (down|lower|further down|down the page|down a bit|down more|down a page)
(keep|continue) scrolling [down]
(show|let me see) [me] (more|what's below|what is below|what's further down|the rest|the rest of it|the next part|some more)
(see|show) (more posts|more results|more)
=(neeche|niche|thoda neeche|aur neeche) [jao|karo|scroll karo|scroll|chalo|le jao]
=(scroll|scroll down) (karo|kar do|karte raho|kar)
=(down|page down)
""",
"scroll_up": """
scroll [back] up [a bit|a little|a lot|more|again|once|slowly|fast|a page|further|some more|a little bit]
scroll up {times}
scroll up {n} (times|pages)
(go|move|slide|page|look|get) (up|higher|further up|up the page|up a bit|up more|back up|up a page)
(show|let me see) [me] what's above [this]
=(upar|oopar|thoda upar|aur upar) [jao|karo|scroll karo|scroll|chalo|le jao]
=(up|page up)
""",
"scroll_left": """
(scroll|move|pan) [to the] left [a bit|more|again]
""",
"scroll_right": """
(scroll|move|pan) [to the] right [a bit|more|again]
""",
"scroll_top": """
(scroll|go|jump|take me|move|skip|get|bring me) [all the way] [back] [up] to [the] [very] (top|beginning|start) [of the (page|list|chat|screen|feed)|of this|of this page]
(scroll|go) all the way up
=(top|beginning|start) of [the|this] (page|list|chat|screen|feed)
=(sabse|bilkul|ekdum) upar [jao|chalo|le jao]
(go|take me|jump|scroll|get|move|bring me) [back] [up] (to the top|to the start|to top|up to the top|on top) [again|please|of it]
=(back|go back|scroll back) to the top
""",
"scroll_bottom": """
(scroll|go|jump|take me|move|skip|get|bring me) [all the way] [down] to [the] [very] (bottom|end) [of the (page|list|chat|screen|feed)|of this|of this page]
(scroll|go) all the way down
=(bottom|end) of [the|this] (page|list|chat|screen|feed)
=(sabse|bilkul|ekdum) neeche [jao|chalo|le jao]
(go|take me|jump|scroll|get|move|bring me) [down] (to the bottom|to the end|to bottom|to the last|down to the bottom) [please|of it]
""",
"swipe_left": """
(swipe|slide|flick) [to the] left [{times}|again|once]
swipe left {n} times
=left swipe (karo|kar do)
""",
"swipe_right": """
(swipe|slide|flick) [to the] right [{times}|again|once]
swipe right {n} times
=right swipe (karo|kar do)
""",
"swipe_up": """
(swipe|flick) (up|upwards) [{times}|again|once]
swipe up {n} times
=upar swipe (karo|kar do)
""",
"swipe_down": """
(swipe|flick) (down|downwards) [{times}|again|once]
swipe down {n} times
=neeche swipe (karo|kar do)
""",
"tap": """
(tap|click|press|select|hit|choose|touch|pick|push) [on] [the] {btn}
(tap|click|press|select|hit|choose|touch|pick|push) [on] [the] {btn} [button|icon|option|tab|link|menu|item|key|switch|checkbox|one]
(tap|click|press) (where it says|the button that says|the one that says|the thing that says|on the button called|on the one called) {btn}
(tap|click|press|select|choose) [on] [the] {btn} (in|on|inside) [the] {app}
(open|go to|show|check|see|view) [the|my] {btn} (in|on|inside|from) [the] {app}
(open|go to|show me|show|check) [the|my] {tab} [tab|section|page|menu|option]
(open|go to|show me|show|check|see) [the|my] {app} {tab}
(go for|use) the {btn} (button|option|icon)
={btn} (pe|par) (click karo|tap karo|click kar do|dabao|jao|press karo|click karna)
={btn} (dabao|daba do|select karo|wala button dabao|button dabao|choose karo)
=i want to (click|tap|press|select|choose) [on] [the] {btn} [button]
""",
"tap_nth": """
(tap|click|open|select|play|choose|press|pick|show|go to|go into|take|start|watch|read|check) [on] [the] {ord} [one|result|item|option|video|link|chat|message|photo|picture|song|post|contact|email|thing|button|reel|story|product|suggestion|app|track|conversation|search result|thread|article|news|recipe|channel|playlist]
(tap|click|open|select|play|choose|press|pick) [on] [the] {ord} (from the top|on the list|in the list|from the list)
(tap|click|open|select|choose|pick) (option|result|item|choice) {n}
=[the] {ord} (one|result|option|video|link|item) [please]
={ord} (one|wala|wali|video|result|option|wale pe) (kholo|open karo|chalao|pe click karo|select karo|click karo|dikhao)
=i want [to see|to open] the {ord} (one|result|option|video|link)
(open|play|tap|click|choose|select|pick|press) [on] [the] {lastone} [one|video|result|chat|item|option|post|photo|message]
""",
"tap_number": """
(tap|click|press|select|choose|open|hit|go for) number {n}
(tap|click|press|select|choose|hit) {n}
=number {n} [please]
={n} number (dabao|pe click karo|wala)
""",
"long_press": """
(long press|long tap|long click|press and hold|tap and hold|hold down|hold) [on] [the] {btn}
(long press|long tap|press and hold) [on] (this|it|that|here|the message|the photo|the link|the icon)
=(long press|long tap|press and hold) [karo]
""",
"double_tap": """
double (tap|click) [on] [the] {btn}
double (tap|click) [on] [it|this|the screen|the photo|the video|the post|the reel]
=double tap [karo]
""",
"show_numbers": """
(show|put|display|give me) [the] (numbers|labels|tags|grid) [on|on screen|on the screen|on everything|on the buttons]
(number|label) (everything|the screen|the buttons|items|all the buttons)
=(numbers|show numbers|numbers dikhao|number dikhao)
""",
"hide_numbers": """
(hide|remove|clear|close|take off|take away) [the] (numbers|labels|tags|grid)
=numbers (hatao|hata do|off)
""",
"type": """
(type|write|enter|type in|key in|type out|input|put in|write out|dictate|fill in) {typed}
(type|write) {typed}
(type|write|enter|put|fill in|key in|type in) {typed} (in the box|in the text box|in the search bar|in the field|in the text field|here|there|in it|in the chat|in the message box|in the search box)
(type|write) (the words|the message|the text|down|this|the following|in) {typed}
(in the box|here|in the search bar|in the chat) (type|write|enter|put) {typed}
={typed} (likho|likh do|type karo|type kar do|likh de|type kar de|likhna)
=(likho|likh do|type karo) {typed}
=i want to (type|write) {typed}
""",
"clear_text": """
(clear|erase|delete|remove|wipe) [the|all|all the|this|that|my] (text|field|search bar|text box|box|input|message|typing|typed text|all text|everything|everything i typed|what i typed|what i wrote|what i have written|whole thing|search)
(clear|erase|wipe) (it|this|that|it all|all of it|everything out)
(empty|clean) the (box|text box|field|search bar)
=(sab|saara|text|jo likha hai wo) (mitao|mita do|hatao|delete karo|hata do|clear karo)
""",
"delete_word": """
(delete|remove|erase|backspace) [the] last (word|letter|character|line|sentence|bit)
(delete|remove|erase) (that|this|one|the previous) (word|letter|character)
=backspace [{times}]
=(last word|aakhri word|pichla word) (hatao|delete karo|mitao)
""",
"select_all": """
select (all|everything|all the text|all of it|the whole text|all text|it all)
(highlight|mark) (all|everything|all the text|the whole thing)
=(sab|sab kuch) select (karo|kar do)
""",
"copy": """
copy [it|this|that|the text|all|the link|link|text|selected|the selected text|this text|the message|this message|that message|the number|the address|this link|the code]
=copy (karo|kar do|kar lo)
""",
"paste": """
paste [it|this|that|here|the text|text|the link|link|what i copied|the copied text|it here]
put what i copied here
=paste (karo|kar do|kar)
""",
"cut": """
cut [it|this|that|the text|text|the selected text] [out]
=cut
""",
"enter": """
(press|hit|tap|click|push) [the] (enter|search|go|return|done) [button|key]
(submit|submit it|submit this|submit the form)
(press|hit) enter [now|for me]
(go ahead and|just) (search|submit|enter) [it]
=(enter|submit|search it|search now|enter dabao|enter maaro|enter karo|search dabao)
""",
"send": """
send [it|this|that|the message|this message|that message|now|message|the text|it now|it off|this now|the thing|the email|my message]
(press|hit|tap|click|push) [the] send [button|now|icon]
(send|shoot|fire) (it|this|that|the message) (off|now|away|across|over|out|right now|already)
=(send|send it|just send it|okay send|okay send it|now send it|send that)
=(bhej|bhej do|bhej de|bhej dijiye|bhej dena|send karo|send kar do|send kar de|ise bhejo|isko bhej do|message bhej do|bhejo)
=(it's good|that's fine|looks good|perfect|that is good) (send it|send|send that)
""",
"zoom_in": """
zoom in [more|a bit|a little|closer|please]
zoom (in|into) [on|into] [the|this] (photo|picture|image|map|page|screen|text)
(make|enlarge) (it|this|the photo|the text|the picture|the map) (bigger|larger)
=zoom [karo|in karo]
""",
"zoom_out": """
zoom out [more|a bit|a little|please|completely]
zoom out (of|on|from) [the|this] (photo|picture|image|map|page|screen)
(make) (it|this|the photo|the picture|the map) smaller
=zoom out karo
""",
"refresh": """
(refresh|reload|update) [the|this] (page|feed|screen|site|website|tab|list)
(refresh|reload) [it|this|again]
pull (down to refresh|to refresh)
=(refresh|reload|page refresh|feed refresh) (karo|kar do|please)
""",
"next": """
(next|skip) [the|this|to the next] (song|track|music|tune|one|gaana|video|reel|photo|picture|story|short|post|image|slide|page|episode|clip)
(play|go to|change to|switch to|move to|skip to|jump to|show|show me|open|watch|see|give me) [the] next (song|track|one|video|reel|photo|picture|story|short|episode|post|slide|clip|thing)
(change|switch|skip) [the|this] (song|track|music|video|reel|gaana)
(skip|pass|skip past) (this|it|this one|that|ahead to the next one)
(play|put on) (something else|another one|another song|a different song|a different one)
=(next|skip|next one|next please)
=(agla|agli|agle|doosra) [gaana|song|video|reel|photo|wala|gana] [chalao|lagao|bajao|play karo|dikhao]
=(gaana|song|gana|video|reel) (badlo|change karo|change kar do|badal do|skip karo)
=i (don't|do not) like this (song|one|track|video|reel) [play the next one|next|skip it|play something else]
=(not this one|not this song|i'm tired of this song|this song sucks|boring) [next|skip|skip it|next one]
""",
"previous": """
(go|skip|jump) back [a|one] (song|track|video|photo|reel|story)
play the (last|previous) (song|track|one) [again|once more]
play (that|the) last (song|one) again
(play|bring back) (the song before this|the last one again|the one before|the song that just played|what was playing before)
=(previous|prev|last) (song|track|one|video|photo|reel|gaana|story)
=previous
=(pichla|pichhla|pichli|pehle wala) (gaana|song|video|reel|photo|gana|wala) [chalao|lagao|bajao|dikhao|play karo]
(play|go to|go back to|switch to|show|show me|open|skip back to|return to|put on) [the] (previous|prev|earlier) (song|track|one|video|reel|photo|picture|story|short|episode|post|slide)
(play|go back to|put on|skip back to|return to) [the] last (song|track)
""",
"btn_like": """
like [this|it|that|the] [post|video|reel|photo|picture|song|tweet|comment|story|short|one]
(give|drop|leave|hit|smash|press|tap) (this|it|that|the|this video|this post|the video|this song) [a|the] (like|heart|like button|thumbs up)
(put|leave|hit|press) [a|the] (like|thumbs up|heart) [button] [on (this|it|this post|the video|this reel)]
=(thumbs up|a thumbs up for this|this deserves a like)
(tap|press|hit|click|smash) [the] (like|heart|like button|heart icon)
(double tap to like|heart this|heart it|love this post)
=i (like|love) this [one|song|video|post|reel|photo] (like it|give it a like|hit like)
=(like|ise like|isko like|post like|video like) (karo|kar do|kar de|please)
""",
"btn_dislike": """
(dislike|unlike) [this|it|that|the] [post|video|reel|photo|picture|song|one]
(remove|take back) (my|the) like
give (this|it|this video) a (dislike|thumbs down)
=(dislike|unlike) (karo|kar do)
""",
"btn_subscribe": """
subscribe [to] [this|the|his|her|their] (channel|youtuber|creator|page)
subscribe [to it|to them|to him|to her|now]
(tap|press|hit|click|smash) [the] subscribe [button]
=(subscribe|channel subscribe|isko subscribe) (karo|kar do|kar de)
""",
"btn_unsubscribe": """
unsubscribe [from|to] [this|the|it] [channel|creator|page|newsletter]
stop my subscription to this channel
=unsubscribe (karo|kar do)
""",
"btn_follow": """
follow [this|the|his|her|their|that] (account|page|person|profile|creator|guy|girl|artist|user|channel)
follow [them|him|her|it|back]
(tap|press|hit|click) [the] follow [button]
(give|send) (him|her|them) a follow
=(follow|isko follow|ise follow|follow back) (karo|kar do|kar de)
""",
"btn_unfollow": """
unfollow [this|the|his|her|that] [account|page|person|profile|creator|guy|girl|artist]
unfollow (them|him|her|it)
(stop following) (this|this account|them|him|her|this page|this guy)
=(unfollow|isko unfollow) (karo|kar do)
""",
"btn_save": """
save [this|it|that|the] (post|video|reel|photo|picture|article|recipe|page|one|image|link|pin)
(bookmark) [this|it|that|the] [post|page|tweet|article|video|site]
save (this|it|that) [for later]
=(save|isko save|ise save|post save|photo save) (karo|kar do|kar lo)
""",
"btn_download": """
download [this|it|that|the] (video|song|photo|picture|file|document|pdf|image|reel|episode|one|attachment|page)
(save|download) (this|it|this video|this song|this episode) (to my phone|to the phone|to my gallery|offline|for offline)
download (this|it|that)
=(isko|ise|video|song|file|ye) download (karo|kar do|kar lo)
""",
"btn_skipad": """
skip [the|this|these|that] (ad|ads|advert|advertisement|commercial|commercials)
(close|get rid of|remove|end|stop|cut) [the|this|these|that] (ad|ads|advert|advertisement|commercial)
(tap|press|hit|click) [the] skip [ad|ads] button
=(ad|ads|advertisement|add) (skip karo|skip kar do|hatao|hata do|band karo)
=i (hate|don't want) (ads|this ad|to see this ad) [skip it]
""",
"btn_fullscreen": """
(make|put|play|view|watch|open|show) (it|this|the video|this video) [in|on|into] [the] (full screen|fullscreen|full-screen) [mode]
(go|enter|switch to|change to|turn on|get into) [to|into|in] (full screen|fullscreen) [mode]
(exit|leave|get out of|close|turn off) (full screen|fullscreen) [mode]
(maximize|expand|enlarge) (the video|this video|the player|it)
=(full screen|fullscreen) [karo|kar do|please|mode]
""",
"btn_captions": """
(turn on|turn off|show|hide|enable|disable|switch on|switch off|get|put on|add|remove) [the] (captions|subtitles|closed captions|cc)
(turn|switch|put) [the] (captions|subtitles) (on|off)
=(captions|subtitles|cc) [on|off|on karo|laga do|chalu karo]
=i (need|want) (subtitles|captions)
""",
"btn_repost": """
(repost|retweet|reshare) [this|it|that|the] [post|tweet|reel|one]
=repost (karo|kar do)
""",
"btn_flipcam": """
(flip|switch|change|turn|rotate|reverse) [the] camera [around|now]
(switch|change|flip|go) to [the] (back|rear|main|other|front) camera
(use|show me) the (other|back|rear) camera
=(camera|cam) (ghumao|flip karo|switch karo|badlo|palto)
""",
"btn_delete": """
delete [this|it|that|the] (photo|picture|video|message|post|email|file|chat|comment|one|image|mail|screenshot)
(trash|throw away|get rid of|move to trash|bin) (this|it|that|this photo|this file|this email|this message)
delete (this|it|that) [one]
=(isko|ise|photo|message|ye wala) (delete karo|delete kar do|hata do)
""",
"btn_edit": """
(edit|crop|trim) [this|it|that|the] (photo|picture|video|post|message|image|file|one|text)
(open|start) the editor
=(photo|video|isko) (edit karo|crop karo|edit kar do)
""",
"btn_wallpaper": """
(set|use|put|make) (this|it|this photo|this picture|the photo|this image) (as|as my|as the|my|as a) (wallpaper|background|home screen wallpaper|lock screen wallpaper|lock screen)
=(isko|ise|ye photo) wallpaper (bana do|laga do|set karo|banao)
""",
"btn_addlist": """
(add|save|put) (this|it|that|this song|this track|the song|this video) (to|in|into) [my|the|a] (playlist|library|liked songs|favourites|favorites|watch later|liked|queue|gym playlist)
=(isko|ye gaana|is song ko) playlist mein (daalo|daal do|add karo)
""",
"comment": """
(comment|reply in the comments|write in the comments) {comment}
(post|write|add|leave|type|drop|put) [a] comment [saying|that says|that|with] {comment}
(comment) (saying|that|with) {comment}
=comment (karo|kar do|likho) {comment}
""",
"call": """
(call|phone|ring|dial|buzz|call up|ring up) {who} [on (mobile|phone|his mobile|her mobile|his number|her number|the phone)|now|please]
(call|phone|ring|dial) {who}
(call|ring|phone) {who} (up|now|for me|quickly|again|back)
(make|place|start|do) [a] [phone|voice|quick] call to {who}
(give|get) {who} a (call|ring|buzz|phone call|shout)
(get|put) {who} on the (phone|line|call)
(put|connect|patch) me (through to|through|to|with) {who}
(call|phone|ring) {who} (on|via|through|over|using) {callapp}
({callapp}) call {who}
(make|place|start) [a] {callapp} call to {who}
(call|dial|ring) (my|the) {who}
(dial|call|ring) [the number] {num}
=i (want|need|have|would like|wanna) to (call|talk to|speak to|speak with|phone|ring|talk with|have a word with|get in touch with) {who} [now|right now|quickly|on the phone|on call]
=(can|could) i (talk to|speak to|speak with|call) {who} [please]
=(let me|let's) (talk to|speak to|call|speak with|ring|phone) {who}
={who} (ko|se) (call karo|call kar do|phone karo|phone lagao|call lagao|phone kar do|phone milao|call milao|call laga do|baat karni hai|baat karao|baat karwao|phone laga do|call kar de)
={who} ko {callapp} (call|pe call|par call) (karo|kar do|lagao|laga do)
=(call|phone|call lagao|phone lagao|call karo) {who} (ko|ko please)
=mujhe {who} se baat karni hai
""",
"call_speaker": """
(call|dial|ring|phone) {who} (on|with|using|in|and put it on) [the] (speaker|loudspeaker|speakerphone|speaker mode)
=speaker (pe|par) {who} ko (call karo|call kar do|phone lagao|call lagao)
={who} ko speaker (pe|par) (call karo|call lagao|phone karo)
""",
"video_call": """
(video call|facetime|video chat|videocall|video chat with) {who}
(video call) {who} (on|via|using|through|over) {callapp}
(make|place|start|do|have) [a] video (call|chat) (to|with) {who} [on {callapp}]
(call|ring) {who} on video [call]
({callapp}) video call {who}
(start|make) [a] {callapp} video call (to|with) {who}
=i (want|need|would like|wanna) to (video call|video chat with|facetime|see) {who} [on video|on video call|now]
={who} (ko|se) video call (karo|kar do|lagao|laga do|karni hai|milao)
=video call (lagao|karo|laga do) {who} ko
""",
"redial": """
(redial|call again|dial again|call them again|try calling again|call back that number|try that number again|redial that number)
(call|dial|ring) [the] last (number|person i called|dialled number|dialed number|contact) [again]
(call|try) (the same number|the same person) again
=(dobara|phir se|fir se) (call karo|call lagao|phone karo|phone lagao)
""",
"call_back": """
call (them|him|her|that person|that number|the person|whoever that was) back
(return|call back) [the|my|that|the last] [missed] call [back]
(call|ring|phone) [back] [the] (last caller|missed call|last missed call|person who called|person who just called|person who called me|one who called me)
(call|ring|phone) [back] [the] last (person|number|one) (who|that) (called|rang|phoned|tried to call) [me]
(call|ring|phone) [back] whoever (called|rang|just called) [me]
=call back [now|please]
=(jisne call kiya tha|missed call|last caller) (usko|ko|use) (call karo|call back karo|phone karo|call lagao)
""",
"answer": """
(answer|pick up|pickup|accept|receive|attend|take|get) [the|this|that|my|the incoming] (call|phone|phone call)
(answer|accept|pick up|receive) [it|this|that]
=(answer|pick up|accept)
=(call|phone) (uthao|utha lo|receive karo|pick karo|attend karo|utha le|le lo)
=(say yes|yes) i'll take (it|the call)
""",
"reject": """
(reject|decline|ignore|dismiss|refuse|deny) [the|this|that|the incoming] (call|phone call)
(reject|decline|ignore) [it|this|that]
(don't|do not|dont) (answer|pick up|take|receive|attend) [it|this|that|the call|this call|the phone]
(send) (them|him|her|it|this call) to voicemail
(reject|decline) (it|the call|this call) and (tell|text|message) (them|him|her) {msg}
(reject|decline|cut|refuse) (it|the call|this call) and (send|write) [them|him|her] [a|an] (message|text|sms|reply) [saying {msg}]
(reject|decline|cut) (it|the call|this call) (with|by sending) a (message|text)
(decline|reject) (with|saying|and say) {msg}
=(reject|decline)
=call (reject karo|mat uthao|kaat do|cut karo|reject kar do|cut kar do|mat uthana)
=(i can't|i cannot|i don't want to) (take|talk on|answer|pick up) (it|this|this call|the call) [now|right now]
""",
"hang_up": """
(hang up|end|disconnect|finish|cut|drop|terminate|cancel|stop) [the|this|my|on the] call
(hang up|disconnect) [now|on him|on her|on them|the phone|it]
=(hang up|end call|disconnect)
=(call|phone) (kaat do|kaato|cut karo|band karo|khatam karo|rakh do|disconnect karo|cut kar do|kaat de)
""",
"speaker_on": """
(turn|switch|put) on [the] (speaker|loudspeaker|speakerphone)
(turn|switch|put) [the] (speaker|loudspeaker|speakerphone) on
(put|switch|move) (it|the call|this|him|her|them|this call|mom|dad) (on|to) [the] (speaker|loudspeaker|speakerphone)
(enable|use) [the] (speaker|loudspeaker|speakerphone)
=(speaker|loudspeaker) [on|on karo|pe daalo|pe karo|chalu karo|pe rakho|pe dalo]
""",
"speaker_off": """
(turn|switch) off [the] (speaker|loudspeaker|speakerphone)
(turn|switch) [the] (speaker|loudspeaker|speakerphone) off
(take|get) (it|the call|this|him|her|them) off [the] (speaker|loudspeaker)
(disable|stop using) [the] (speaker|loudspeaker)
=(speaker|loudspeaker) (off|band karo|off karo|hatao|se hatao|band kar do)
""",
"mic_off": """
mute [my|the] (mic|microphone|mike|call|myself|voice|side)
mute (me|myself) [on the call]
(stop|keep) (them|him|her|everyone|the others) from hearing me
=(they|he|she|everyone) (shouldn't|should not|must not) hear me
(don't let) (them|him|her|anyone) hear me
(turn|switch) off [my|the] (mic|microphone|mike)
(turn|switch) [my|the] (mic|microphone|mike) off
=(mic|mike|meri awaaz|mera mic) (band karo|off karo|mute karo|band kar do|off)
""",
"mic_on": """
unmute [my|the] (mic|microphone|mike|call|myself|voice|side)
unmute me [on the call]
(turn|switch) on [my|the] (mic|microphone|mike)
(turn|switch) [my|the] (mic|microphone|mike) on
let them hear me [again]
=(mic|mike|mera mic) (on karo|chalu karo|unmute karo|on|khol do)
""",
"hold_call": """
(put|keep|place) (the call|this call|him|her|them|it) on hold
hold (the|this) (call|line)
=call hold (karo|pe rakho|pe daalo|kar do)
""",
"unhold_call": """
(unhold|resume) [the|this|my] call
(take|get) (the call|him|her|them|it|this call) off hold
""",
"dialer": """
(open|show|bring up|pull up) [me] [the] (dialer|dial pad|dialpad|keypad|number pad|phone keypad)
=(dial pad|dialpad|keypad) [kholo|dikhao|please]
""",
"call_log": """
(show|open|check|see|view|pull up|look at) [me] [my|the] (call log|call history|recent calls|missed calls|call list|call logs|calls i missed|incoming calls|calls from today)
=(who|did anyone|has anyone|did someone) (called|call|rang|ring) [me] [today|recently|while i was away|yesterday]
=(any|do i have any|did i get any|are there any) missed calls
=(missed calls|call history|call log|missed call) [dikhao|batao|check karo|please]
=(kiska|kiska kiska|kisne) (call aaya|phone aaya|call kiya) [tha]
""",
"message": """
(message|text|ping|dm|msg) {who} {msg}
(message|text|ping|dm|msg) {who} (saying|that|and say|to say|telling them|telling him|telling her|and tell him|and tell her|say) {msg}
(message|text|ping|dm) {who} (on|via|through|over|using) {msgapp} [saying|that|and say] {msg}
({msgapp}) {who} [saying|that|and say] {msg}
(send|write|shoot|drop|type|compose) [a|an] (message|text|msg|note|line|dm|quick message|quick text|text message) to {who} [saying|that|that says|which says|and say|with] {msg}
(send|write|shoot|drop) {who} [a|an] (message|text|msg|note|line|dm|text message|quick text) [saying|that|that says|and say|with] {msg}
(send|write) [a|an] {msgapp} [message|text|msg] to {who} [saying|that|that says] {msg}
(send|write|shoot) {who} [a|an] {msgapp} [message|text] [saying|that] {msg}
(send|write) [a|an] (message|text|msg) to {who} (on|via|through|over|using) {msgapp} [saying|that] {msg}
(tell|inform|notify) {who} [that] {msg}
(tell|inform) {who} (on|via|through|over) {msgapp} [that] {msg}
(on|in|using|through) {msgapp} (tell|message|text|write to|ping) {who} [that|saying] {msg}
(let) {who} know [that] {msg}
(say) {msg} to {who} [on {msgapp}]
(send) {msg} to {who} [on {msgapp}|via {msgapp}|over {msgapp}]
(send|text|message|write) {msg} to {who}
(send|give) {who} (this message|a message that) {msg}
(ask) {who} {ask}
(ask) {who} on {msgapp} {ask}
(wish) {who} [a] {wish}
(remind) {who} (that|to) {msg}
=i (want|need) to (tell|text|message|let) {who} [know] [that] {msg}
={who} ko [{msgapp} pe|{msgapp} par] (message karo|msg karo|bolo|bol do|bata do|batao|likho|message kar do|text karo|message bhejo|keh do|bol de|bata de|message bhej do) [ki] {hmsg}
={who} ko {hmsg} (bhejo|bhej do|send karo|message karo|msg karo|bol do|send kar do|bhej de|likh ke bhejo|likh do)
={who} ko (bolo|bol do|bata do|batao|bol|bata|keh do) [ki] {hmsg}
=(message|msg|text|bolo|message karo) {who} ko [ki] {hmsg}
(send|text|message|tell|ask) {who} [that] {msg} (on|via|over|through) {msgapp}
(message|text) {who} and (tell|let) (him|her|them) [know] [that] {msg}
(send|write) [a|an] {msgapp} to {who} (saying|that says|telling them) {msg}
(drop) {who} [a] {msgapp} (saying|that) {msg}
(tell|ask|remind) {who} {toverb}
""",
"open_chat": """
(open|show|go to|check|see|take me to|bring up|pull up|get to|view) [me] [my|the] (chat|chats|conversation|messages|dm|dms|thread|texts|whatsapp chat) (with|of|from) {who}
(open|show|go to|check|see|take me to) [me] [my|the] (chat|conversation|messages|dm) (with) {who} (on|in) {msgapp}
(open|show|go to|check|bring up|pull up) {who} (chat|conversation|dm|messages|whatsapp chat|inbox)
(open|go to|find) {who} (on|in) {msgapp}
(open|open up|show|check|see|go to|bring up|pull up) {who} (on|in) {msgapp}
(open|show|check|go to|bring up) {who} (chat|messages|dm|conversation) (on|in) {msgapp}
(open|check|go to|show me) [the|my] {msgapp} (chat|chats|messages|conversation) (with|of|from) {who}
{msgapp} {who}
(message|text|msg|ping|dm|write to|chat with|talk to) {who}
(message|text|msg|ping|dm|write to|chat with|talk to) {who} (on|in|over) {msgapp}
(send|write|drop) [a|an] (message|msg|text|dm) to {who}
(send|write|drop) {who} [a|an] (message|msg|text|dm)
(start|open) a (chat|conversation) with {who}
=i (want|need|would like|wanna) to (message|text|chat with|write to|dm|chat to|send a message to) {who}
={who} (ka|ki|ke|wali|se) (chat|chats|messages|dm) (kholo|khol do|open karo|dikhao|karni hai|pe jao)
={who} ko message karna hai
""",
"reply": """
(reply|respond|answer|write back|text back|reply back|message back|say back|answer back) [with|saying|that|and say|by saying] {msg}
(reply|respond) to (this|that|him|her|them|it|the message|the last message|this message|that message|the chat|this chat) [saying|with|that|and say] {msg}
(reply|respond|write back|text back) to {who} [saying|with|that|and say] {msg}
(say) {msg}
(send) {msg}
(send) a reply (saying|that says|with|to him saying|to her saying|to them saying) {msg}
(write|type) (back|a reply) (saying|that) {msg}
=(bolo|bol do|keh do) {hmsg}
={hmsg} (reply karo|reply kar do|bhej do|send kar do|likh ke bhejo|bol do)
=(reply|jawab) (do|karo|kar do|mein likho) [ki] {hmsg}
={who} ko reply (karo|kar do) [ki] {hmsg}
""",
"send_photo": """
(send|share|forward) [the|my|this|that] [last|latest|recent|new|newest|most recent] (photo|picture|pic|image|selfie|screenshot|video|clip|ss) (to|with) {who} [on {msgapp}|via {msgapp}]
(send|share) {who} [the|my|this|that] [last|latest|recent|new] (photo|picture|pic|image|selfie|screenshot|video|clip)
(send|share|forward) (it|this|that|them|the one i just took|the photo i just took|the pic i just clicked|the screenshot i just took) to {who} [on {msgapp}]
={who} ko (last|latest|ye|ye wali|meri|abhi wali) (photo|pic|screenshot|selfie|video|picture) (bhejo|bhej do|send karo|share karo|send kar do)
""",
"send_location": """
(send|share|forward|give) [my|the] [current|live|exact|present] location (to|with) {who} [on {msgapp}|via {msgapp}]
(send|share|give) {who} my [current|live|exact] (location|address|whereabouts)
(tell|show|let) {who} [know] where i am [right now|now|at]
(share|send) my (live|current) location [on {msgapp}] (to|with) {who}
={who} ko [meri|my|apni] [live|current] location (bhejo|bhej do|send karo|share karo|send kar do)
""",
"email": """
(email|mail) {who} [saying|that|and say] {msg}
(email|mail) {who} (about|regarding) {subject}
(email|mail|write to|send an email to|send a mail to) {addr} [saying|that] {msg}
(email|mail|write to|send an email to) {addr} (about|regarding) {subject}
(send|write|compose|draft|shoot) [an|a] (email|mail|e mail) to {who} [saying|that|that says|and say] {msg}
(send|write|compose|draft) [an|a] (email|mail) to {who} (about|regarding) {subject}
(compose|write|start|draft|send|create) [an|a] [new] (email|mail)
(send|write) {who} an (email|mail) [saying|that|about] {msg}
={who} ko (mail|email) (karo|bhejo|kar do|bhej do) [ki] {msg}
""",
"show_messages": """
(show|open|check|see|read|view|look at) [me] [my|the] [new|unread|latest|recent|all|last] (messages|texts|sms|whatsapp messages|chats|dms|message|text|emails|mails|inbox|email|mail|unread messages|new emails)
(show|read|check) [me] [the|my] [new|unread|latest|recent|last] (message|messages|text|texts|msgs) from {who}
(see|check|show me) what {who} (said|sent|wrote|texted|replied)
=(any|do i have any|did i get any|are there any|have i got any|got any) [new|unread] (messages|texts|emails|mails|message|whatsapp messages) [from {who}]
=what (did|has|does) {who} (say|said|send|sent|text|texted|message|messaged|write|wrote|reply|replied|want)
=(did|has|have) {who} (reply|replied|message|messaged|text|texted|write|written|send|sent|respond|responded|said) [me|back|anything|yet|to me] [back|yet]
=(who|did anyone|has anyone|did someone) (messaged|message|texted|text|pinged|write to|sent) [me] [a message|a text|something] [just now|now|today]
={who} (ka|ki|ke) (message|messages|msg|reply) (aaya|aaya kya|kya hai|dikhao|padho|batao|aaya hai kya)
={who} ne (kya bola|kya kaha|kya likha|reply kiya kya|message kiya kya|kya bheja)
=(kisne|kis ne|kiska) (message|msg|text) (kiya|aaya) [hai|tha]
=(naya|koi) message (aaya|hai|aaya kya|aaya hai kya)
""",
"open_notice": """
(open|tap|click|go to|check) [on] [the|that|this|my] [new|latest|last|recent|newest|top|first] notification
(open|tap|click|go to) [on] [the|that|this|my] [new|latest|last|recent|newest] (message|msg|text)
(open|tap|click|go to|read) [the] (message|msg|text|notification) from {who}
(open|tap|click|go to) [on] {who} (message|msg|text|notification)
(open|tap|click|go to) [the] [latest|last|new] {app} notification
(open|tap|click) [the] notification from {app}
=(latest|last|upar wali|new|nayi) notification (kholo|open karo|dikhao)
""",
"mark_read": """
mark (it|this|that|the message|the chat|this chat|them|everything|all|all messages|all of them|them all|all chats) as read
mark {who} (message|messages|chat) as read
=(sab|sab messages|isko) read (mark karo|kar do|mark kar do)
""",
"play": """
(play|put on|start playing|stream|blast|start|listen to|play me|throw on|turn on|cue up|queue up) {song}
play {song}
play {song}
play {song} (on|in|from|using|with|through) {musicapp}
(put on|start|stream|listen to) {song} (on|in|from|using) {musicapp}
(play|put on) (me|some|a few|the song|the track|the album|the playlist|songs by|music by|songs of|a song by|something by|some songs by|that song called|this song called|a song called|the new song) {song}
(play|put on|start) (some|a bit of) {genre} [music|songs] [on {musicapp}]
(play) (this song|the song) {song} [on {musicapp}]
(on|in|using) {musicapp} play {song}
(let me|let's) (hear|listen to|play|have|enjoy|jam to) [some] {song} [on {musicapp}]
(use|open) {musicapp} to play {song}
=i (want|need|would like|wanna) to (hear|listen to|play|vibe to|dance to) [some] {song} [on {musicapp}|now|right now]
=i (feel like|am in the mood for|am feeling) (listening to|hearing|some) {song}
=(can|could) (you|we|i) (play|hear|listen to|put on|have) [some] {song} [please|on {musicapp}]
=(how about|what about) (some|playing|a song by) {song}
={song} (bajao|chalao|play karo|laga do|lagao|sunao|baja do|play kar do|chala do|suna do|laga de|chala de|baja|laga|laga na)
={musicapp} (pe|par|mein) {song} (bajao|chalao|play karo|lagao|laga do|sunao|chala do|baja do)
=(mujhe|mereko) {song} (sunna hai|sunao|sunna h|sunne hai|suna do)
=(ek|koi|zara) {genre} (gaana|song|gana|songs|gaane) (bajao|chalao|lagao|laga do|sunao|chala do|play karo)
=(i'm|i am) (in the mood for|in a mood for|feeling like|craving|dying to hear) [some] {song} [on {musicapp}|now|today]
=i (would love|would like|am dying) to (hear|listen to) [some] {song} [on {musicapp}|now|please]
=i want (this song|the song|a song called|the song called|that song) {song}
=(gimme|give me|i want|i need) [some] {song} [on {musicapp}|playing]
(play|put on|start) (this song called|the song called|the one called|a song named|the song named) {song}
(find|get) me [some] {song} on {musicapp}
(play|put on) {mood} [on {musicapp}|please|for me]
(play|put on) me {mood}
=i want to (hear|listen to) {mood}
""",
"play_video": """
(watch|show me|play|put on|start|stream|show|let me watch|let me see) {video}
(watch|see) {video} [on youtube|on yt]
(play|show me|show|put on|start) [the|a|some] (video|videos) (of|for|about|on|by|from) {video}
(play|show me|show|watch|put on) {video} (video|videos)
(play|watch|show me) [the] (latest|new|newest|last|recent) (video|videos|vlog|episode) (of|by|from) {channel}
(find|get) me [a|some] (video|videos) (of|on|about) {video} [on youtube]
(let me|let's) (watch|see) [some] {video}
(watch|play) [the movie|the trailer of|the trailer for|the show|the series|the episode of|an episode of] {movie} [on {tvapp}]
=i (want|need|would like|wanna) to (watch|see) [some] {video} [on youtube|now|please]
=i (feel like|am in the mood for) (watching|some) {video}
={video} (dikhao|dikha do|dekhna hai|ka video chalao|ki video lagao|dekhni hai|video dikhao|ke videos dikhao)
=(mujhe) {video} (dekhna hai|dikhao|dekhni hai|dekhne hai)
""",
"resume": """
(resume|continue|unpause|restart|keep playing|carry on with) [the|my|playing] (music|song|video|playback|track|audio|podcast|playing|movie|show|episode)
(resume|unpause|continue) [it|playing|that]
play (it|the music|music|the song|the video|something|anything|songs|some music|some songs|my music|a song|the movie) [again|now|please]
(start|begin|turn on|put on) [the|some|my] (music|songs|playback|tunes)
(start|continue) playing
=(play|resume|unpause|music please|play please)
=(music|gaana|gana|song|songs|video|gaane) (chalao|bajao|play karo|on karo|chalu karo|laga do|lagao|chala do|shuru karo|wapas chalao)
=i want (music|some music|to listen to music|to listen to some songs|to hear some music)
""",
"pause": """
pause [the|this|my] (music|song|video|track|playback|audio|podcast|movie|player|show|episode|reel|game)
pause [it|this|that|now|for a second|for a minute]
(stop|halt|hold|freeze|shut off|turn off|cut|end) [the|this|my] (music|song|video|playback|track|audio|podcast|movie|player|songs|tunes|playlist)
stop (playing|playing music|playing that|playing this)
(turn|shut|switch) (the music|the song|the video|that song) off
=(pause|stop the music|stop playing)
=(music|song|gaana|gana|video|gaane) (band karo|band kar do|rok do|roko|pause karo|pause kar do|stop karo|band|rok|band kar)
""",
"stop": """
stop [it|that|this|now|everything|right there|there|doing that]
=(stop|enough|that's enough|that is enough|okay stop|stop stop)
=(ruko|ruk jao|bas|bas karo|band karo|rok do|roko|ruk|bas kar)
""",
"restart_track": """
(restart|replay) [the|this] (song|track|video|episode|movie)
(restart|replay) (it|this|that)
play (it|this|this song|the song|that|the video|that song|this one|that again) (again|from the start|from the beginning|once more|one more time|over)
(start|play|run) (it|this|the song|the video|this song) from the (beginning|start|top)
(start|take it) (over|from the top|from the beginning)
(go|take me) back to the (start|beginning) of the (song|video|track)
=(from the beginning|from the start)
=(shuru se|phir se|dobara) (chalao|bajao|play karo|lagao)
""",
"seek_fwd": """
(skip|go|jump|fast forward|forward|move|skip ahead|seek|go forward|jump forward|move ahead) [ahead|forward|by] {dur}
(skip|jump|move|fast forward|forward) [ahead|forward] [by] {dur} [in the video|in this video|in the song]
(skip|move|jump|go) {dur} (ahead|forward|further|in)
(forward|fast forward) (it|the video|this|the song) [by] {dur}
(fast forward|skip ahead|skip forward|go forward|jump ahead|forward) [a bit|a little|it|the video|please]
(skip|jump past) (this part|the intro|this bit)
={dur} (aage|forward|ahead|aage karo|aage badhao|forward karo)
=(thoda|video|gaana) (aage|forward) (karo|badhao|kar do)
""",
"seek_back": """
(rewind|go back|skip back|jump back|move back|back up|take it back) [by] {dur} [in the video|in the song]
(go|skip|jump|move|rewind) {dur} (back|backwards|behind)
(rewind|take back) (it|the video|this|the song) [by] {dur}
(rewind|rewind it|rewind a bit|go back a bit in the video|play that part again|replay that part|go back a little)
={dur} (peeche|back|piche|peeche karo|piche karo|back karo)
=(thoda|video|gaana) (peeche|piche|back) (karo|kar do)
""",
"shuffle_on": """
(turn|switch) on shuffle [mode]
(turn|switch) shuffle on
(enable|start|use) shuffle [mode|play]
shuffle [my|the|all|this] (songs|music|playlist|library|liked songs|tracks|queue|album)
play [my|the|this|them] (songs|music|playlist|library|liked songs|tracks) (on shuffle|in random order|randomly|shuffled|in shuffle)
(shuffle|mix) (it|them|everything|this|it up)
=(shuffle|shuffle on|shuffle karo|shuffle play|random order)
""",
"shuffle_off": """
(turn|switch) off [the] shuffle [mode]
(turn|switch) shuffle off
(disable|stop) (shuffle|shuffling) [mode]
play [the|my] (songs|playlist) in order
=shuffle (off|band karo|hatao|off karo)
""",
"repeat_on": """
(repeat|loop) [this|the|current|that] (song|track|one|video|album|playlist)
(repeat|loop) (this|it|that|all|everything)
(put|play|keep) (this song|this|it|the song|this track|this playlist) on (repeat|loop)
(turn|switch) on (repeat|loop) [mode]
(turn|switch) (repeat|loop) on
keep playing this [song|over and over|again and again]
=(repeat|loop) (on|mode|karo|pe daalo|pe lagao|all|one)
""",
"repeat_off": """
(turn|switch) off (repeat|loop|repeat mode)
(turn|switch) (repeat|loop) off
(stop|disable) (repeating|looping|repeat|loop|the loop)
=(repeat|loop) (off|band karo|hatao)
""",
"now_playing": """
(identify|recognize|recognise|shazam|find|name) (this|the|that) (song|music|tune|track)
(tell|show) me (what's playing|what song this is|the name of this song|what is playing|which song this is)
=what (song|track|music) is (this|playing|that|it|currently playing)
=(what's|what is) (playing|this song|the song|this track|the name of this song|this music|that song|currently playing|the song name)
=which song is (this|playing|that)
=(who|which artist) (sings|sang|is singing|is) (this|this song|that song)
=(kaunsa|konsa|kon sa|kaun sa) (gaana|gana|song) (hai|hai ye|chal raha hai|baj raha hai)
=(ye|yeh) (kaunsa|konsa|kaun sa) (gaana|gana|song) hai
=(name of|name of the) (this song|song|the song)
""",
"volume_up": """
(increase|raise|turn up|boost|pump up|crank up|bump up|up|jack up) [the] [{stream}] (volume|sound|audio) [by {pct}|a bit|a little|a lot|more|please|slightly]
(increase|raise|turn up|bump up|boost) [the] [{stream}] (volume|sound) by {pct}
(turn|bring|put|take|crank|pump) [the] [{stream}] (volume|sound|music|audio|tv|song|it) up [a bit|a little|a lot|slightly|more|a notch|by {pct}|for me]
(make) (it|the music|the song|the sound|this|the volume) (louder|a bit louder|a little louder|much louder|higher)
[{stream}] volume up [by {pct}|{times}|a bit|a little|more|please]
(give me|add|need) (more|a bit more|some more) (volume|sound)
=(louder|a bit louder|a little louder|more volume|volume up|louder please|too quiet|it's too quiet)
=(i can't|i cannot|i can barely|i can hardly|can't) hear (it|this|anything|the song|the video|them|you|him|her) [properly|clearly|at all] [increase the volume|turn it up|volume up|raise the volume|make it louder|make it a bit louder|louder please|raise it|turn up the volume]
=(it is|it's|this is|the volume is|the sound is|this song is|the music is) (too|very|so|a bit|a little|really) (low|quiet|soft) [turn it up|make it louder|increase it|raise the volume|volume up]
=(volume|awaaz|aawaz|awaz|sound) (badhao|badha do|zyada karo|tez karo|badha|badha de|up karo|tez kar do|thodi badhao|full tez karo)
=(thoda|thodi|aur) (louder|tez karo|awaaz badhao|volume badhao|tez)
=(sunai nahi de raha|kuch sunai nahi de raha) [volume badhao|awaaz badhao]
(set|turn|put|bring|make|keep|change|take|push) [the|my] [{stream}] (volume|sound|audio|volume level) [to|on|at|on the|to the] (high|higher|a high level|a higher level|loud|louder|high side)
=[{stream}] (volume|sound) (high|higher|on high|to high|high karo|high kar do) [please]
=(not loud enough|it's not loud enough|a little more volume|i need more volume|i want it louder|i need it louder|more sound|make it louder please)
""",
"volume_down": """
(decrease|lower|reduce|turn down|drop|cut|bring down|dial down|tone down) [the] [{stream}] (volume|sound|audio|noise) [by {pct}|a bit|a little|a lot|please|slightly]
(decrease|lower|reduce|turn down|drop) [the] [{stream}] (volume|sound) by {pct}
(turn|bring|put|take|dial) [the] [{stream}] (volume|sound|music|audio|tv|song|it) down [a bit|a little|a lot|slightly|more|a notch|by {pct}|for me]
(make) (it|the music|the song|the sound|this|the volume) (quieter|softer|a bit quieter|a little softer|lower|less loud)
[{stream}] volume down [by {pct}|{times}|a bit|a little|more|please]
=(quieter|softer|a bit quieter|a little softer|less volume|volume down|not so loud|too loud)
=(it's|this is|the volume is|the sound is|this song is|the music is|that is|that's) (too|very|so|a bit|a little|really|way too) loud [turn it down|make it quieter|lower it|lower the volume|bring it down|volume down]
=(my ears hurt|you're going to wake everyone up|everyone is sleeping) [lower the volume|turn it down]
=(volume|awaaz|aawaz|awaz|sound) (kam karo|kam kar do|dheere karo|dheema karo|kam|ghatao|kam kar de|down karo|thodi kam karo|halki karo)
=(thoda|thodi|aur) (kam karo|dheere|awaaz kam karo|volume kam karo|dheema)
(set|turn|put|bring|make|keep|change|take|drop) [the|my] [{stream}] (volume|sound|audio|volume level) [to|on|at|on the|to the] (low|lower|a low level|a lower level|lower side|quiet|quieter|low side|softer)
=[{stream}] (volume|sound) (low|lower|on low|to low|low karo|low kar do) [please]
=(it is too noisy|too much noise|too much sound|the volume is too much|not so much volume|less noise please|make it less loud|quieter please|a little less volume)
(cut down|ease down|soften|quieten|go easy on) [the] (volume|sound|music|noise)
""",
"volume_set": """
(set|put|change|make|turn|keep|bring|get|fix|adjust) [the] [{stream}] (volume|sound|volume level) (to|at|on) {pct}
(increase|raise|turn up|decrease|lower|reduce|turn down) [the] [{stream}] volume to {pct}
[{stream}] volume (to|at) {pct}
(make|set) [the] volume {pct}
=[{stream}] volume {pct}
={pct} volume
=(volume|awaaz|aawaz) {pct} (karo|kar do|pe karo|pe rakho|par karo|kar de|pe set karo)
=i want [the] volume (at|to) {pct}
""",
"volume_max": """
(set|put|turn|make|crank|raise|increase) [the] [{stream}] (volume|sound|it) [up] (to|at) [the] (max|maximum|full|highest|loudest|full blast)
(turn|crank|put) [the] (volume|sound|it) (all the way up|up all the way|up to the max|up full|to the top)
(max|maximize|max out|maximise) [the] [{stream}] (volume|sound)
=(full|max|maximum|highest|loudest) [{stream}] (volume|sound)
=[{stream}] volume [to] (max|maximum|full|full blast|100)
=(volume|awaaz|aawaz) (full karo|full kar do|poori karo|max karo|full pe karo|full)
=(as loud as possible|make it as loud as possible|full blast)
(make|get|play) (it|the music|the song|the sound|this) as loud as (possible|it can be|it can get|it goes|you can)
(set|put|turn|keep|make|bring|take) [the|my] [{stream}] (volume|sound) [to|on|at|on the|to the] (full|max|maximum|highest|loudest)
(put|turn|crank) it (on|to) (full|max|maximum) [volume]
""",
"volume_min": """
(set|put|turn|make|lower|reduce) [the] [{stream}] (volume|sound|it) [down] (to|at) [the] (min|minimum|zero|lowest|0)
(turn|put) [the] (volume|sound|it) (all the way down|down all the way|to nothing)
=(min|minimum|lowest|zero) [{stream}] (volume|sound)
=[{stream}] volume [to] (min|minimum|zero|lowest)
=(volume|awaaz) (zero karo|zero kar do|bilkul kam karo|sabse kam karo)
(set|put|turn|keep|make|bring|take) [the|my] [{stream}] (volume|sound) [to|on|at|on the|to the] (lowest|minimum|zero|least|lowest level)
""",
"mute": """
mute [the|this|my] (sound|volume|audio|media|music|video|tv|song|player|reel|speaker)
mute [it|this|that|everything|now]
(turn|switch|shut) off [the|all] (sound|audio|sounds)
(turn|switch) [the] (sound|audio) off
=mute
=(sound|awaaz|aawaz|awaz) (band karo|band kar do|mute karo|bandh karo|off karo)
""",
"unmute": """
unmute [the|this|my] (sound|volume|audio|media|music|video|tv|song|player|reel|speaker)
unmute [it|this|that|everything|now]
(turn|switch|bring|put) [the] (sound|audio) back on
(turn|switch) on the sound
=unmute
=(sound|awaaz|aawaz|awaz) (on karo|chalu karo|wapas karo|unmute karo|on kar do)
""",
"photo": """
(take|click|capture|snap|shoot|get) [a|an|one|my] (photo|picture|pic|photograph|snap|shot|image) [of (this|me|us|that|the sky|the food)|for me|now]
(photograph|snap) (this|that|it|me|us)
=(photo|picture|pic|foto) (khicho|kheecho|lo|le lo|click karo|kheench do|khinch do|kheech|le|nikalo)
=(ek|meri|hamari) (photo|picture|pic|foto) (khicho|kheecho|lo|le lo|click karo|kheench do|khinch do|le)
=(say cheese|cheese)
=i want to (take|click) a (photo|picture|pic)
""",
"selfie": """
(take|click|capture|snap|shoot|get) [a|an|one|my|our] selfie [for me|now|of us]
(take|click) [a] (photo|picture|pic) (of me|of us|of myself) (with|using|from) [the] (front|selfie) camera
=selfie [lo|le lo|khicho|click karo|lelo|please|time|lete hain]
=(ek|meri) selfie (lo|le lo|khicho|le)
=i want [to take|to click] a selfie
""",
"front_camera": """
(open|start|use|launch|turn on|go to|switch to|show me) [the] (front|selfie|front facing) camera
=(front|selfie) camera (kholo|chalu karo|on karo|khol do)
""",
"video_record": """
(record|shoot|take|capture|make|film) [a|an|one] (video|clip|movie|vlog)
(start|begin) [a|the] [video] recording [a video]
(start|begin) (recording a video|shooting a video|recording video|filming)
(record|film) (this|it|me|us|that) [on video]
=video (record karo|banao|shoot karo|bana do|record kar do|banana hai|lo)
=(ek|meri) video (banao|record karo|bana do)
""",
"stop_record": """
(stop|end|finish|stop and save) [the|this] (recording|video recording|recorder|filming|screen recording)
(stop|end) recording [my screen|the screen|the video|now]
(turn off|save) [the] (screen recording|screen recorder|recording)
=(recording|record karna) (band karo|band kar do|roko|stop karo|rok do)
""",
"screen_record": """
(start|begin|turn on|enable) [a|the] screen (recording|recorder|record)
(record|capture) [the|my|this] (screen|display|phone screen) [as a video|please|now]
(start|begin) recording [the|my|this] (screen|display)
(record|start recording|capture|film) (what's on|what is on|everything on|whatever is on) (my|the|this) (screen|phone|display)
(record|start recording) what (i'm|i am) doing (on my phone|on the phone|on screen)
(make|take) a video of (my|the) screen
=screen (record|recording) [karo|start karo|chalu karo|on karo|please]
""",
"scan": """
scan [a|the|this|that] (qr|qr code|barcode|code|document|bill|text|receipt|menu)
(open|start|use|launch) [the] (qr scanner|code scanner|google lens|barcode scanner|document scanner)
(search|identify|look up) (this|what i see|this object|this plant|this product) [with my camera|with the camera|with lens]
=(what is this|what am i looking at) [thing] [in front of me|here]
=qr [code] (scan karo|scan kar do|scan karna hai)
""",
"photos": """
(show|open|view|see|go to|check|browse|look at) [me] [my|the|all my] {gal}
(show|open|view|see|look at) [me] [my|all my] (pictures|pics|images|albums|camera roll|videos|photo album)
=[meri] {gal} (dikhao|kholo|dikha do|khol do)
(show|let me see|see|look at) [me] [the|all the|my] (photos|pictures|pics|images) (i took|i have taken|i clicked|on my phone|from my phone|i have|from yesterday|from last week)
=i want to (see|look at|check|go through) [my|the] (photos|pictures|pics|gallery)
""",
"last_photo": """
(show|open|view|see|pull up|bring up) [me] [my|the] (last|latest|recent|newest|most recent) (photo|picture|pic|image|selfie|video|clip|screenshot|ss)
(show|open|view) [me] the (photo|picture|pic|video|screenshot|selfie) i just took
(show|open|view|see) [me] [my|the|all my] screenshots
=(last|aakhri|latest|abhi wali|abhi li hui) (photo|picture|screenshot|video|pic|selfie) (dikhao|kholo|dikha do)
""",
"on": """
(turn|switch|put) on [the|my] {set}
(turn|switch|put) [the|my] {set} on
(enable|activate|start|use|connect|allow|switch to|put on|power on|fire up|get) [the|my] {set}
(go|switch|get|put it|put the phone|put my phone|change) (to|into|in|on) [the] {mode2}
(turn|switch) on [the|my] {set} [please|now|for me|for a bit|again|real quick]
(turn|switch) on [the] {flip}
(turn|switch) [the] {flip} on
(enable|check|tick|activate) [the] {flip}
(get|have) [the|my] {set} (on|going|running|working|up|started|up and running)
(light up|give me some light|give me light|turn on the light|turn the lights on|lights on|light it up)
={set} on [karo|kar do|please|now|kar de|karna]
={set} (chalu karo|chalu kar do|on karo|on kar do|jalao|jala do|start karo|chala do|laga do|chalu|lagao|khol do)
=(zara|jara|mera|please|bhai) {set} (chalu karo|on karo|on kar do|jala do|chala do|on kar|chalu kar do)
=i (want|need|would like|wanna) [the|my|to have|to use|to turn on|to connect to] {set} [on|now|please|turned on]
=(it is|it's) (dark|so dark|too dark|very dark) [in here|here|outside] (turn on the {torch}|turn the {torch} on|switch on the {torch}|put the {torch} on|switch the {torch} on|{torch} on|i need the {torch}|give me the {torch})
=(is it possible to|could we) have [the|my] {set} on
=(andhera hai|bahut andhera hai) [{torch} jalao|{torch} on karo]
(make it|change it to|set it to|change the phone to|switch the phone to|put it in|put it on) {mode2}
=(don't|do not) (disturb|let anyone disturb|let anything disturb) me
""",
"off": """
(turn|switch|put|shut) off [the|my] {set}
(turn|switch|put|shut) [the|my] {set} off
(disable|deactivate|stop|close|kill|cut|end|cancel|disconnect|shut down|drop|get rid of|turn off|quit|remove) [the|my] {set}
(exit|leave|get out of|come out of|get me out of) [the] {mode2}
(turn|switch|shut) off [the|my] {set} [please|now|for me|for a bit|again|for now]
(turn|switch) off [the] {flip}
(turn|switch) [the] {flip} off
(disable|uncheck|untick|deactivate) [the] {flip}
(stop using|disconnect from|disconnect|get off) [the|my] {set}
(lights off|turn off the light|turn the light off|kill the lights|lights out)
={set} off [karo|kar do|please|now|kar de|karna]
={set} (band karo|band kar do|band kar de|off karo|off kar do|bujhao|bujha do|hatao|hata do|bandh karo|band|band kar)
=(zara|jara|mera|please|bhai|ab) {set} (band karo|off karo|off kar do|bujha do|band kar do|band kar)
=i (don't|do not) (want|need) [the|my] {set} [on|anymore|now|right now|any more]
=(no|no more) {set} [please|for now]
""",
"toggle": """
toggle [the|my] {set}
(flip|switch) [the|my] {set} [state]
={set} [please]
={torch} [please]
={set}
""",
"silent": """
(put|set|switch|turn|change|keep|make) [the|my|this] (phone|ringer|mobile|device|ringtone) (on|to|in|into) (silent|silent mode|mute|quiet mode)
(put|set|switch|turn|change|keep|make) [the|my|this] (phone|ringer|mobile|device) (silent|quiet)
(silence|mute|quiet|quieten) [the|my|this] (phone|ringer|calls|ringtone|device|mobile)
(switch to|go|go to|go on|enable|turn on|activate|put on|get into) silent [mode]
=(silent|silent mode|silent please|silence)
=silent mode (on|on karo|chalu karo|laga do|kar do)
=(phone|mobile) [ko] silent (karo|kar do|pe daalo|par rakho|pe karo|pe laga do|kar de)
=i (don't|do not) want (the|my) phone to (ring|make noise|make any noise|make a sound)
=(i'm|i am) (in a meeting|in class|at a movie|in the library|in a lecture) (silence the phone|put the phone on silent|go silent|silence my phone)
""",
"vibrate": """
(put|set|switch|turn|change|keep|make) [the|my|this] (phone|ringer|mobile|device|ringtone) (on|to|in|into) (vibrate|vibrate mode|vibration|vibrate only)
(switch to|go|go to|go on|enable|turn on|activate|put on) (vibrate|vibration) [mode]
(just vibrate|only vibrate|make it vibrate) [for calls]
=(vibrate|vibrate mode|vibration mode|vibrate please|vibrate only)
=(phone|mobile) [ko] (vibrate|vibration) (karo|pe daalo|par rakho|pe karo|mode pe karo|kar do)
=(vibrate|vibration) (on karo|chalu karo|laga do|kar do)
""",
"ringer_normal": """
(put|set|switch|turn|change|keep|make) [the|my|this] (phone|ringer|mobile|device|ringtone) (on|to|in|into|back to|back on) (normal|ring|loud|general|ringing|sound) [mode]
(turn|switch) (off|out of) (silent|vibrate|vibration|silent mode|vibrate mode)
(disable|exit|stop|leave|end|remove|get out of) (silent|vibrate|vibration) [mode]
(unmute|unsilence) [the|my|this] (phone|ringer|calls|ringtone|mobile)
(take|get) [the|my] phone off (silent|vibrate|silent mode)
(turn on|bring back|unmute) the (ringer|ringtone)
=(normal mode|general mode|ring mode|ringer on|ringer on karo)
=(silent|silent mode|vibrate) (hatao|band karo|se hatao|off karo|hata do|off)
""",
"brightness_up": """
(increase|raise|turn up|boost|bump up|crank up|up) [the|my] [screen] brightness [by {pct}|a bit|a little|a lot|more|please|slightly]
(increase|raise|turn up|bump up) [the|my] [screen] brightness by {pct}
(turn|bring|put|crank) [the|my] [screen] brightness up [a bit|a little|a lot|slightly|more|by {pct}]
(make|get) [the|my] (screen|display|it) (brighter|a bit brighter|a little brighter|more bright)
(brighten|brighten up|light up) [the|my] (screen|display|it)
brightness up [by {pct}|a bit|a little|more|please]
=(brighter|a bit brighter|more brightness|brightness up|too dim|too dark)
=(the screen|my screen|the display|the phone|this screen|it) is (too|very|so|a bit|really) (dark|dim) [make it brighter|turn it up|increase the brightness|brighten it up|raise the brightness|brightness up]
=(i can't|i cannot|can't|i can barely|i can hardly) see (the screen|anything on the screen|my screen|the display) [properly|clearly|in the sun|outside|out here] [make it brighter|increase the brightness|brighten it|turn up the brightness|raise the brightness]
=(brightness|screen ki brightness|screen ki light) (badhao|badha do|zyada karo|tez karo|badha|badha de|up karo|thodi badhao)
(set|turn|put|bring|make|keep|change) [the|my] [screen] brightness [to|on|at] (high|higher|a high level|a higher level)
=[screen] brightness (high|higher|high karo) [please]
=(i can't|i cannot|i can hardly|can't) (see|read) (anything|it|the text|properly|what's written) [on (my|the) (screen|phone|display)] [make it brighter|brightness up|increase the brightness]
""",
"brightness_down": """
(decrease|lower|reduce|turn down|dim|drop|cut|bring down) [the|my] [screen] brightness [by {pct}|a bit|a little|a lot|please|slightly]
(turn|bring|put) [the|my] [screen] brightness down [a bit|a little|a lot|slightly|more|by {pct}]
(make|get) [the|my] (screen|display|it) (darker|dimmer|less bright|a bit darker|a little dimmer)
(dim|darken) [the|my] (screen|display|it|phone) [a bit|a little|down]
brightness down [by {pct}|a bit|a little|more|please]
=(dimmer|darker|less bright|less brightness|brightness down|too bright|dim)
=(the screen|my screen|the display|the phone|this screen|it) is (very|so|a bit|really|way too|hurting my eyes it's too) bright
=(my eyes hurt|my eyes are hurting) [dim the screen|lower the brightness|reduce the brightness]
=(brightness|screen ki brightness|screen ki light) (kam karo|kam kar do|ghatao|kam|kam kar de|down karo|thodi kam karo|dheemi karo)
(set|turn|put|bring|make|keep|change) [the|my] [screen] brightness [to|on|at] (low|lower|a low level|a lower level)
=[screen] brightness (low|lower|low karo) [please]
""",
"brightness_set": """
(set|put|change|make|turn|keep|bring|get|fix|adjust) [the|my] [screen] brightness (to|at|on) {pct}
(increase|raise|decrease|lower|reduce) [the|my] [screen] brightness to {pct}
brightness (to|at) {pct}
=[screen] brightness {pct}
={pct} brightness
=brightness {pct} (karo|kar do|pe karo|pe rakho|par karo|pe set karo)
=i want [the|my] brightness (at|to) {pct}
""",
"brightness_max": """
(set|put|turn|make|raise|increase) [the|my] [screen] brightness [up] (to|at) [the] (max|maximum|full|highest)
(turn|put|crank) [the|my] brightness all the way up
(max|maximize|max out|maximise) [the|my] [screen] brightness
(make|get|set) [the|my] (screen|display|phone|it) as bright as (possible|it can be|it can get|it goes|you can)
(make|get) [the|my] (screen|display) (the brightest|its brightest|super bright|fully bright)
=(full|max|maximum|highest) [screen] brightness
=brightness [to] (max|maximum|full|100|highest)
=brightness (full karo|full kar do|poori karo|max karo|full)
""",
"brightness_min": """
(set|put|turn|make|lower|reduce) [the|my] [screen] brightness [down] (to|at) [the] (min|minimum|zero|lowest)
(turn|put) [the|my] brightness all the way down
=(min|minimum|lowest|zero) [screen] brightness
=brightness [to] (min|minimum|zero|lowest)
=brightness (zero karo|bilkul kam karo|sabse kam karo)
""",
"screen_timeout": """
(set|change|make|put) [the|my] (screen|display) (timeout|time out|sleep time|off time|lock time|sleep timer) [to|at] {dur}
(keep|leave) [the|my] (screen|display) on for {dur}
(turn|switch) [the|my] screen off after {dur}
=screen (timeout|time out) {dur} [karo|kar do]
""",
"settings_page": """
(open|show|go to|take me to|launch|bring up|pull up|get to|check) [the|my] {page} (settings|setting|options|page|menu|section|preferences|screen in settings)
(open|show|go to|take me to) [the] settings (for|of) [the] {page}
(go to|open|find|show me) {page} (in|inside|under|from) [the] settings
(go to|open|head to) {setapp} and (open|go to|find) {page}
(change|edit|adjust|modify|customize|configure|manage|set up) [the|my] {page} [settings]
={page} (settings|setting) [kholo|dikhao|khol do|please|mein jao|open karo]
=settings mein {page} (kholo|dikhao|pe jao|khol do)
=i want to (change|adjust|check|see|edit) [the|my] {page} [settings]
=where (can i find|do i find|is|are) [the] {page} settings
(check for|install|download|look for) [new] (system|software|os|android|phone) (update|updates)
""",
"connect": """
(connect|pair|link|hook up|connect up) [to|with] {device}
(connect|pair) {device} [via bluetooth|on bluetooth|with bluetooth|to my phone|to this phone|now|please]
(connect|pair) my phone (to|with) {device}
(switch|move) [the] (audio|sound|music) to {device}
={device} (connect karo|connect kar do|jodo|se connect karo|jod do|pair karo)
""",
"disconnect": """
(disconnect|unpair|unlink) [from] {device} [now|please]
=disconnect [the] (bluetooth device|device|bluetooth devices)
(disconnect|unpair|unlink|drop) [from] {device}
(disconnect|unpair) [my phone] from {device}
={device} (disconnect karo|disconnect kar do|hatao|se disconnect karo)
""",
"connect_wifi": """
(connect|join|log on|get on|hook up) [me|my phone] to [the] (wifi|wi-fi|network|wifi network|wifi called|network called) {net}
(connect|join|log on) [me|my phone] to [the] {net} (wifi|network|wi-fi)
join [the] {net} [wifi|network]
(connect to|use|switch to|change to) {net} wifi
={net} (wifi|network) se (connect karo|connect kar do|jodo)
""",
"rotate": """
(rotate|flip|turn) [the|my|this] (screen|display|phone screen|video|view) [sideways|around|now]
(rotate|flip) it [sideways]
=screen (ghumao|ghuma do|rotate karo|rotate kar do|palto)
""",
"landscape": """
(switch|go|change|turn|rotate|flip|put it|put the screen|make it|turn the screen|rotate the screen) [to|into|in] (landscape|horizontal) [mode|view|orientation]
=(landscape|landscape mode|horizontal|horizontal mode|landscape karo)
""",
"portrait": """
(switch|go|change|turn|rotate|flip|put it|put the screen|make it|turn the screen|rotate the screen) [back] [to|into|in] (portrait|vertical) [mode|view|orientation]
=(portrait|portrait mode|vertical|vertical mode|portrait karo)
""",
"alarm": """
(set|create|make|put|add|schedule|keep|fix|start|set up|get me|give me) [an|a|my|the|one] alarm [for|to|on] {at}
(set|create|make|put|add|schedule|keep|fix|set up) [an|a|my|the|one] alarm {when}
(set|create|make|put|add|schedule|set up) [an|a|my] (alarm|alarm clock) (for|at) {at0} (called|named|labelled|to|for|saying) {aname}
(set|create|put) [a|an] {at0} alarm [for me|please]
(wake|wake me|get me) up {when}
(wake me|get me up|wake me up) (at|by|around) {at0} [tomorrow|please|sharp|tomorrow morning]
(set|create|make|add|new) [an|a|new] alarm
=alarm (for|at) {at}
=alarm {when}
=i (need|have|want|must|gotta|got) to (wake up|get up|be up|be awake) {when}
=(make sure|ensure) (i wake up|i'm awake|i get up|i am up) {when}
=(please|don't) (let me sleep past|let me sleep after) {at0}
={hwhen} (ka|ke liye|par|pe|wala) alarm (lagao|laga do|set karo|set kar do|rakho|laga|lga do|lagana|laga de)
=alarm (lagao|laga do|set karo|set kar do|rakho|laga|laga de) {hwhen} [ka|ke liye|wala|pe]
=(mujhe|muje) {hwhen} (utha dena|uthana|jaga dena|uthana hai|jagana|utha do|uthna hai)
=alarm (lagao|laga do|set karo)
=i (need|have|want|gotta|got) to (wake up|get up|be up|be awake) early (at|by) {at0} [tomorrow]
(get|wake) me up early [tomorrow] (at|by) {at0}
""",
"timer": """
(set|start|create|put|make|run|keep|begin|give me|get me|set up) [a|an|the|one] timer (for|of|to|on) {dur} [please|now|for me]
(set|start|create|put|make|run|give me|begin) [a|an] {dur} (timer|countdown) [please|for me|now]
(set|start|create|put) [a|an] timer for {dur} (called|named|for|for the|labelled) {tname}
(set|start|create) [a|an] {dur} timer (called|named|for|for the) {tname}
(time|count) {dur} [for me|starting now|please]
(count down|countdown) [from] {dur}
(tell me|let me know|alert me|notify me|beep|buzz me) (when|after|in) {dur} [is up|are up|have passed|passes|is over|are over]
(set|start|create) [a|an|the] timer
=(timer|countdown) (for|of) {dur}
=timer {dur}
={dur} timer
={dur} (ka|ke liye|ka ek) timer (lagao|laga do|set karo|set kar do|rakho|start karo|laga|chalu karo|laga de)
=timer (lagao|laga do|set karo) {dur} (ka|ke liye)
""",
"stopwatch_start": """
(start|open|run|show|launch|begin|use|bring up) [the|a|my] (stopwatch|stop watch)
(start timing|time me|time this|start timing me)
=(stopwatch|stop watch) [chalu karo|start karo|kholo|please|shuru karo]
""",
"stopwatch_stop": """
(stop|pause|reset|end|finish|halt) [the|my] (stopwatch|stop watch)
(stop) timing
=(stopwatch|stop watch) (band karo|roko|rok do|stop karo)
""",
"show_alarms": """
(show|open|list|see|check|view) [me] [my|all|the|all my] alarms
(tell|show) me (what|which) alarms i have [set]
=(what|which) alarms (do i have|are set|have i set|do i have set|are on)
=(do i have|have i got|is there) (an alarm|any alarm|any alarms) [set|for tomorrow|on]
=(my alarms|alarms dikhao|mere alarm dikhao|kaunse alarm lage hain)
""",
"show_timers": """
(show|open|check|see|view) [me] [my|the|all] timers
=how (much time|long|much longer|many minutes) [is|are] left [on the timer|on my timer|on the clock]
=(timer|timers) (dikhao|kitna bacha hai|mein kitna time hai)
""",
"dismiss_alarm": """
(stop|dismiss|turn off|switch off|silence|shut off|kill|end|shut up|kill) [the|that|this|my] (alarm|ringing|alarm clock|beeping|buzzer)
(cancel|delete|remove|turn off|disable|switch off|get rid of) [my|the] alarm (for|at|of) {at0}
(cancel|delete|remove|turn off|disable|switch off) [my|the] {at0} alarm
(cancel|delete|remove|turn off|disable|clear) [all] [my|the|of my] alarms
(cancel|delete|remove|disable|skip|turn off) [my|the] (next|upcoming|tomorrow|morning|tomorrow's|tomorrow morning) alarm
=alarm (band karo|band kar do|stop karo|off karo|band|cancel karo|hatao|bandh karo)
=(i'm|i am) (awake|up) [stop the alarm|turn off the alarm|already]
""",
"snooze": """
snooze [the|it|this|that|my] [alarm]
snooze [the|it|my] [alarm] for {dur}
(give me|let me have) {dur} more [please]
(let me sleep|wake me up again|ring again|remind me again) (for|in|after) {dur} [more]
=(snooze|five more minutes|snooze karo|thodi der aur sone do)
={dur} aur sone do
""",
"cancel_timer": """
(stop|cancel|dismiss|delete|end|kill|reset|turn off|remove|clear) [the|my|that|this|all] (timer|timers|countdown)
=timer (band karo|band kar do|stop karo|cancel karo|band|hatao|cancel kar do)
""",
"remind": """
remind me to {todo} {when}
remind me {when} to {todo}
remind me (about|of|that) {todo2} {when}
remind me {when} (about|that) {todo2}
remind me to {todo}
remind me (about|of|that) {todo2}
(set|create|add|make|put|give me|leave) [a|an] reminder (to|for) {todo} {when}
(set|create|add|make|put) [a|an] reminder {when} (to|that i need to|that i have to) {todo}
(set|create|add|make|put) [a|an] reminder (for|about) {todo2} {when}
(set|create|add|make|put) [a|an] reminder (to) {todo}
(remind|reminder) {todo} {when}
({when}) remind me (to|that i have to|that i need to) {todo}
(don't let me forget|do not let me forget|make sure i don't forget|make sure i remember|help me remember) to {todo} [{when}]
(don't let me forget|do not let me forget) [about] {todo2} [{when}]
(give me|set) a (nudge|heads up|reminder) {when} to {todo}
(tell|alert|notify|ping) me {when} to {todo}
=i (need|have) to {todo} {when} remind me
={hwhen} (mujhe yaad dilana|yaad dilana|yaad dila dena|remind karna|remind kar dena|yaad dilao) [ki] {htodo}
=(mujhe|muje) {hwhen} {htodo} (yaad dilana|yaad dila dena|remind kar dena|ka reminder do|yaad dilao)
={hwhen} {htodo} ka reminder (lagao|laga do|set karo|daal do)
""",
"event": """
(add|create|schedule|put|make|set up|book|plan|fix|arrange) [a|an] (event|calendar event|entry) [called|named|for|about|titled] {event} {when}
(add|create|schedule|put|make|set up|book|plan|fix|arrange) [a|an|my|the] {event} {when}
(schedule|book|plan|arrange|fix) [a|an|my|the] {event} (for|on) {at}
(add|put|enter|note|mark|save) [a|an|my|the] {event} (to|in|on|into) [my|the] (calendar|schedule|diary) [for|on] {when}
(add|put|enter|save) [a|an|my|the] {event} {when} (to|in|on|into) [my|the] (calendar|schedule|diary)
(add|put) (to|in|on) my calendar [a|an|the] {event} {when}
(block|keep) my calendar {when} for {event}
=i have [a|an|my|the] {event} {when} (add it to my calendar|put it in my calendar|save it in my calendar)
={hwhen} {event} (calendar mein daalo|calendar mein add karo|schedule karo|ka event banao)
""",
"calendar": """
(show|open|check|view|see|pull up|look at) [me] [my|the] (calendar|schedule|agenda|events|meetings|appointments|plans|diary) [for] [{day}]
(tell|show) me (what's|what is) on my (calendar|schedule|agenda) [for] [{day}]
=(what is|what's|what do i have|do i have anything|anything) (on|in) my (calendar|schedule|agenda) [for|on] [{day}]
=(what do i have|what's my schedule|what is my schedule|what's planned|what is planned|what have i got|what's happening) [for|on] {day}
=(do i have|have i got|are there|is there) (any|a|an) (meetings|events|appointments|meeting|event|appointment|plans|classes) {day}
=when is my (next|first) (meeting|event|appointment|class) [{day}]
=(am i|will i be) (free|busy) {day}
=(mera|meri) (schedule|calendar|meetings) (dikhao|batao|kya hai) [{day}]
=(aaj|kal) kya (hai|kya hai|plan hai) [schedule mein|calendar mein]
=[my] (schedule|agenda|calendar|appointments) [please|for {day}|{day}]
=(anything|do i have anything|what do i have) (planned|scheduled|coming up|on|on my calendar) [{day}]
""",
"navigate": """
(navigate|navigation|directions|get directions|drive|drive me|take me|guide me|show me the way|show the way|show me directions|show directions|give me directions|lead me|find a route|find the way|start navigation|get me|bring me|show me the route|start directions|set a course|plot a route) (to|towards|till) {place}
(navigate|take me|directions|drive|get directions|start navigation) (to) {place} (by|on|in|via|using) [a|my] {way}
(open|start|use) {mapsapp} (to|and go to|and navigate to|and take me to|for) {place}
(find|show|get) [me] (the fastest|the shortest|the best|a|the) (route|way|road) to {place}
(walk|walking directions|cycle|cycling directions|walking route) to {place}
=how (do i|can i|to|should i|do we|can we|would i|will i) (get|go|reach|travel|drive|get back) [to] {place} [by {way}|from here]
=(which way is|what's the way to|what is the way to|what's the best way to|what's the route to|show me how to get to|how to reach|how to go to) {place}
=i (want|need|have|would like|am trying|wanna) to (go to|get to|reach|visit|drive to|travel to|be at) {place} [by {way}|now|quickly]
=i'm (going to|heading to|on my way to|trying to get to|driving to) {place} (start navigation|show me the way|give me directions|navigate)
=how (far is|long to|long will it take to get to|long does it take to reach|much time to reach|long is the drive to) {place} [from here|by {way}]
=(what's|what is) the distance to {place}
={place} (ka|ki|ke liye) (rasta|raasta|route|direction|directions|navigation) (dikhao|batao|chalu karo|start karo|lagao)
={place} (kaise jaun|kaise jaaun|kaise jaye|kaise pahunchu|kaise jana hai|jana hai|le chalo|chalo|kitna door hai|kitni door hai)
=mujhe {place} (jana hai|jaana hai|le chalo|pahunchna hai)
(take me|drive me|get me|navigate|bring me|directions|show me the way|guide me|lead me|route) {hm} [by {way}|now|please|from here]
=i (need|have) to (get|go|head|drive|reach) {hm} [now|soon|quickly|by {way}]
=(i'm|i am|we are|we're) (going|heading|driving) {hm} [show me the way|start navigation|navigate]
=how (do i|can i|should i|do we) (get|go|drive|reach) {hm} [from here|by {way}|fastest]
=(directions|route|way) {hm} [please]
={hm} (jana hai|le chalo|ka rasta batao|ka rasta dikhao)
""",
"map_search": """
(show|find|search|locate|search for|look up|pin|open|see) [me] {place} (on|in) [the|google] (map|maps)
(show|open|pull up) [me] [the|a] map (of|for) {place}
(find|locate|search for) {place} on [the] map
=where is {place} [located|exactly|on the map]
=where's {place}
={place} (kahan hai|kaha hai|kahan pe hai|kidhar hai|map pe dikhao|map mein dikhao)
""",
"nearby": """
(find|show|search|look for|locate|get|search for|look up|suggest) [me] [a|an|the|some|any|good] {near} (near me|nearby|around me|around here|close by|near here|in my area|close to me|near my location|within walking distance)
(find|show|locate|get|take|navigate|bring) [me] [to] the (nearest|closest) {near}
(find|show) [me] {near} (near|around|close to) {place}
=(where is|where's|where can i find|find me|which is) [the|a|an] (nearest|closest) {near}
=(where is|where can i find|is there|are there) [a|an|any|some] [good] {near} (near me|nearby|around here|near here|close by|around me)
={near} (near me|nearby|around me|around here|close by|near here|in my area)
=(nearest|closest|nearby) {near}
=i (need|want|am looking for|have to find) [a|an|the|some] {near} (near me|nearby|around here|close by|near here)
=i (need|want|have) to find [a|an] {near} [nearby|near me]
=(paas mein|aas paas|nazdeek|yahan paas mein|sabse paas) {near} [dikhao|kahan hai|dhundo|batao|konsa hai]
={near} (kahan hai paas mein|paas mein dikhao|dhundo)
""",
"where_am_i": """
(show|tell) me (where i am|my location|my current location|where we are)
(find|show|get|check) my [current|exact|present] (location|position)
=where am i [right now|now|exactly|currently|at]
=(what's|what is) (my|this) [current|exact] (location|address|place)
=(main kahan hoon|main kaha hu|hum kahan hain|ye kaunsi jagah hai)
""",
"cab": """
(book|call|get|order|find|grab|arrange|hail|fetch) [me|us] [a|an] (cab|taxi|ride|car|auto|rickshaw|bike taxi) [to|for|till] {place}
(book|call|get|order|find|grab|hail) [me|us] [a|an] (cab|taxi|ride|auto|rickshaw|bike taxi) [now|please|quickly|right now]
(book|call|get|order|grab) [me|us] [a|an] {cabapp} [to|for|till] {place}
(book|call|get|order|grab) [me|us] [a|an] {cabapp} [now|please|ride|cab]
(book|get|order) [a|an] {cabapp} (auto|bike|cab|ride) [to {place}]
=i need [a|an] (cab|taxi|ride|auto|{cabapp}) [to {place}|now|to go to {place}]
=(cab|taxi|auto|{cabapp}) (book karo|bulao|book kar do|mangao|bula do|chahiye)
={place} (ke liye|jaane ke liye|tak) (cab|taxi|auto|{cabapp}) (book karo|bulao|book kar do|bula do)
""",
"traffic": """
(show|check|see|tell me|get) [me] [the] (traffic|traffic conditions|traffic update|road conditions) [to|on|near|in|towards|on the way to|for] {place}
(show|check|see|get) [me] [the] traffic [now|update|nearby|conditions]
=(how's|how is|what's|what is) [the] traffic [like] [right now|now|today]
=(how's|how is|what's) [the] traffic [like] (to|on|near|in|towards|on the way to) {place}
=(is there|is there any|is there a lot of|is there much) traffic [to|on|near|towards|on the way to] {place}
=is there (traffic|a lot of traffic|heavy traffic) [right now|outside|on the road]
=traffic (update|status|kaisa hai|kitna hai|right now)
={place} (tak|mein|pe) traffic (kaisa hai|kitna hai|hai kya)
=(is there|is there a|is there any|do you see any) (jam|traffic jam|congestion|rush|roadblock) [to|on|near|towards|on the way to|on the road to] {place}
=is (the road|the way|the highway|the route|the drive) to {place} (busy|clear|blocked|open|crowded|free|empty|congested)
=(is|are) (the road|the roads|the highway|the streets) (busy|clear|blocked|crowded|empty) [right now|today|outside]
=how (busy|crowded|bad|clear|congested) (is|are) (the road|the roads|the highway|the way) [to {place}|right now]
=how is the (road|drive|way) to {place} [right now|today]
""",
"search": """
(search|search for|look for|find|hunt for|look up) {thing}
(search|find|look for|search for|look up) {thing}
(search|search for|look for|find|look up|show me|check for|check|browse for|get) {thing} (on|in|inside|at|from) [the] {sapp} [app]
(search|look) (on|in|inside) [the] {sapp} [app] (for) {thing}
(search|check|browse|go through) [the] {sapp} for {thing}
(on|in|inside) {sapp} (search|search for|look for|find|look up) {thing}
(open|go to) {sapp} to (search for|look for|find|check) {thing}
(buy|order|shop for|get me|purchase) {thing} (on|from) {sapp}
(do|run) a search for {thing} [on {sapp}]
(put|enter|type) {thing} in the search [bar|box] and search
=i (want|need|would like|am trying|wanna) to (search for|look for|find|look up|search) {thing} [on {sapp}|in {sapp}]
=i (want|need) to (buy|order|get) {thing} (on|from) {sapp}
=i'm looking for {thing} [on {sapp}]
={thing} (search karo|search kar do|dhundo|dhoondo|khojo|dhundho|find karo|search kar de|dhund do|search karna)
={sapp} (pe|par|mein) {thing} (search karo|dhundo|dikhao|dhoondo|search kar do|dhundho|dekho|order karo)
=search (karo|kar do) {thing}
=mujhe {thing} (chahiye {sapp} se|dhundna hai|search karna hai)
""",
"google": """
(google|google search|web search|search google for|search the web for|search online for|search the internet for|look up online|google up) {q}
(search|look up|google|check|find out) {q} (on|in) (google|chrome|the web|the internet|the browser|web|google search|internet)
(look up|find out|check|see|tell me|google) {q}
(tell me|find out|explain|teach me|show me|let me know|look up) {q}
(find out|check|google) (about|if|whether) {q}
={q}
={q}
=(do you know|any idea|can you tell me|could you tell me|i want to know|i wonder|i was wondering|please tell me) {q}
={thing} (ke baare mein|ka) (google karo|batao|google pe search karo|net pe dekho)
={q} (google karo|google pe search karo|google kar do|google kar)
""",
"translate": """
translate {tr} (to|into|in) {lang} [please|for me]
(say|tell me) {tr} in {lang}
(convert|change|turn) {tr} (to|into) {lang}
translate (this|it|that|this text|this page|this message) (to|into|in) {lang}
translate {tr}
=how (do you|do i|to|would you|can i|would i|do they) say {tr} in {lang}
=(what is|what's|what do you call) {tr} (in|called in) {lang}
=(what is|what's) the {lang} (word|term|translation) (for|of) {tr}
={tr} (ko|ka) {lang} (mein|me) (kya kehte hain|translate karo|kya bolte hain|bolo|batao|kya hota hai)
={lang} (mein|me) {tr} (kaise bolte hain|kya bolte hain|kaise bolu|kaise kehte hain)
""",
"calc": """
(calculate|compute|work out|solve|find|tell me|figure out|evaluate|do) {math}
=(what is|what's|how much is|how much would be) {math}
={math}
={math} (kitna hota hai|kitna hai|kitna hua|kya hoga|equals|equals what|is what)
""",
"weather": """
(show|check|tell me|get|give me|see|look up) [me] [the|today's|tomorrow's] (weather|weather forecast|forecast|weather report|temperature) [{day}] [in {place}|for {place}|at {place}]
=(what's|what is|how's|how is) [the|today's|tomorrow's] (weather|forecast|temperature|weather forecast) [like|looking] [{day}|outside|right now|now] [in {place}|for {place}|at {place}]
=(will it|is it going to|is it gonna|does it look like it will|is there going to be|will there be|is there a chance of) (rain|snow|be sunny|be hot|be cold|storm|pour|be windy|be cloudy|be foggy) [in {place}] [{day}]
=is it (raining|snowing|hot|cold|sunny|windy|cloudy|humid|going to rain) [outside|{day}|now|in {place}]
=how (hot|cold|warm|humid|windy) (is it|will it be|is it going to be|will it get) [outside|{day}|in {place}]
=(do i need|should i take|should i carry|should i bring|will i need|do i have to carry) [an|a|my] (umbrella|jacket|raincoat|sweater) [{day}|outside]
=weather [{day}|in {place}|forecast|report|update|now|outside]
={place} (ka|mein|ki) (mausam|weather|temperature) (kaisa hai|batao|kya hai|kitna hai)
=(mausam|mosam|weather|aaj ka mausam|kal ka mausam) (kaisa hai|batao|kaisa rahega|kaisa hoga|bata do)
=(baarish|barish) (hogi kya|hone wali hai kya|ho rahi hai kya|hogi) [aaj|kal]
""",
"news": """
(show|open|read|get|tell me|give me|check|play|see|find) [me] [the] [latest|today's|top|breaking|recent|morning|world|sports|local|tech|business] (news|headlines|news headlines|stories)
(show|get|tell me|give me|find|check|read) [me] [the|any] [latest|recent] news (about|on|of|regarding|from) {newsq}
=(what's|what is) (happening|going on|the news|in the news|the latest|the latest news|new|going on out there) (in the world|around the world|in the country|out there) [today|right now|these days]
=(what's|what is) (happening|going on|the news|in the news|the latest news) [today|right now]
=(any|any new|anything new) (news|headlines) [today|on {newsq}|about {newsq}]
=[latest|today's|top|breaking] (news|headlines|khabar) [today|now|please|dikhao|sunao|batao]
=[latest] news (about|on|of) {newsq}
=(aaj ki|taza|aaj ka) (khabar|news|khabren) [dikhao|sunao|batao|kya hai]
""",
"define": """
define [the word] {word}
(tell me|give me|find|look up) [the] (meaning|definition) of [the word] {word}
(look up|check) {word} in the dictionary
=(what is|what's) [the] (meaning|definition) of [the word] {word}
=what does [the word] {word} (mean|stand for|actually mean)
=what do you mean by {word}
=(meaning|definition) of {word}
={word} (ka matlab|ka meaning|meaning|matlab) [kya hai|batao|kya hota hai]
""",
"ask_ai": """
ask {ai} [to|about|for] {prompt}
ask {ai} {prompt}
(use|get|have|let|make) {ai} [to] {promptv}
(tell|prompt|query) {ai} [to] {promptv}
(ask|question|chat with|talk to) {ai} (about|regarding) {topic}
(open|go to|launch) {ai} and ask [it] [to|about|for] {prompt}
(search|look up) {prompt} (on|in|using|with) {ai}
(ask it|ask the ai|ask him|ask her|ask) [to|about] {prompt}
=(what does|what would|what will) {ai} (say|think|answer) (about|on) {topic}
={ai} (se|ko) (pucho|poocho|puchho|puchiye|bolo|puch) {prompt}
=i (want|need) {ai} to {promptv}
=i (want|need|have|would like) to ask {ai} [to|about|for] {prompt}
""",
"note": """
(take|make|create|write|add|save|jot|start|leave) [a|an] [quick|new] note [saying|that|about|of|to|which says|that says] {note}
(note|jot|write) (down|this down|that|it down) [that] {note}
(add|save|put|write) {note} (to|in|into) [my|the] (notes|notepad|note)
(remember|keep in mind) (that|this) {note}
(make|take) a note [of this|of it] {note}
(take|make|create|start|open) [a|an] [new|blank|quick] note
={note} (note karo|note kar lo|note kar do|likh lo|yaad rakhna|note down karo)
=(note karo|note kar lo|likh lo|yaad rakhna|note kar) [ki] {note}
""",
"list_add": """
(add|put|include|write|throw|stick) {li} (to|on|in|into) [my|the] (shopping|grocery|groceries|todo|to do|to-do|shopping|bucket|packing) list
(add|put) {li} (to|on) [my|the] list
=(shopping list|list|grocery list) mein {li} (add karo|daalo|daal do|likho|add kar do|likh do)
=(we need|i need|i have to buy|we are out of|we're out of) {li} (add it to the list|put it on the list|add it to my shopping list)
""",
"show_notes": """
(show|open|check|view|read|see|pull up) [me] [my|the|all my] (notes|note|todo list|shopping list|grocery list|lists|to do list|saved notes|list)
=(what's|what is) on (my|the) (list|shopping list|todo list|grocery list|to do list)
=(mere notes|notes|shopping list|list) (dikhao|kholo|padho|dikha do)
""",
"downloads": """
(open|show|view|go to|check|see|find) [me] [my|the|all my] (downloads|downloaded files|download folder|downloads folder|downloaded stuff)
=(downloads|download folder) (kholo|dikhao|please)
=where are my (downloads|downloaded files)
""",
"share": """
share (this|it|that|the screen|this page|this link|the link|this post|this video|this photo|this reel|this song|the location of this place) [with {who}|to {who}|on {msgapp}|via {msgapp}|with everyone]
share (this|it|that) (with|to) {who} on {msgapp}
(forward|send) (this message|the message|this link|the link|this post|this reel|this video|this page|this song|this article) to {who} [on {msgapp}|via {msgapp}]
(forward|share) (this|it|that|this one) (to|with) {who} [on {msgapp}|via {msgapp}]
(open|tap|press) [the] share (menu|sheet|button)
=share [please|karo|kar do]
=(isko|ise|ye) [{who} ko|{msgapp} pe] (share karo|share kar do|bhejo|forward karo)
""",
"time": """
(tell|show|give) me the (time|current time)
(tell|show) me what time it is
(check|read) the time
=what (time is it|is the time|time it is|'s the time) [now|right now|please|exactly]
=what time is it
=what time is it (now|right now|please)
=(what's|what is) the (time|current time) [now|right now|please]
=(do you know|do you have|have you got) (the time|what time it is)
=(is it late|how late is it|time|time please|current time)
=(time|samay) (kya hua|kya hua hai|kya hai|kitna hua|batao|kya ho gaya|kya ho raha hai|bata do)
=(kitne|kitna) (baje|baj gaye|baje hain|time hua|baj rahe hain)
""",
"date": """
(tell|show|give) me (today's date|the date|what day it is|the day|what today's date is)
=what (day|date) is (it|today|it today)
=(what's|what is) (the date|today's date|the date today|today|the day today|the day)
=(today's date|date today|todays date|date please|which day is it|which day is today)
=(aaj|aaj ki) (kya date hai|kaunsa din hai|date kya hai|kya din hai|tarikh kya hai|date batao)
""",
"battery": """
(check|show|tell me|see|read) [me] [the|my] (battery|battery level|battery percentage|battery status|charge|battery life)
(tell|show) me how much (battery|charge|power) (is left|i have|i have left|my phone has)
=how much (battery|charge|power) (is left|do i have|left|is remaining|do i have left|does my phone have) [on my phone|in my phone]
=(what's|what is|how is|how's) [my|the] (battery|battery level|battery percentage|battery status|charge level|battery life|battery doing)
=(is my phone|is the phone|is my battery|is the battery) (charged|full|low|dying|fully charged|about to die|charging)
=(battery|battery percentage|battery level|battery status|battery left)
=battery (kitni hai|kitni bachi hai|kitna hai|kitna percent hai|batao|kitni reh gayi)
=(phone|mobile) mein battery kitni (hai|bachi hai)
=(will|would) (my|the) (phone|battery) (last the day|last long|last till evening|last till night|make it through the day|run out soon|die soon|survive the day)
=how (long|many hours) will (my|the) (battery|phone|charge) last
=how (many percent|much percent|much percentage) [of] [battery|charge] (do i have|is left|have i got|is my phone on|is remaining)
=(do i|should i) need to charge [my phone|the phone]
=(is|am) (my phone|i) (low on|running out of|running low on|about to run out of|almost out of) (battery|charge|power)
=how much (battery|charge|power) (do i still have|has my phone got|has it got left)
""",
"status": """
(check|tell me|see) (if|whether) [the|my] {set} is (on|off|enabled|working|connected|running)
(check) [the|my] {set} (status|state)
=is [the|my] {set} (on|off|enabled|disabled|working|connected|active|running|turned on|switched on) [right now|now]
=is [the|my] {set} (on|off)
=is [the|my] {set} (on|off|turned on|turned off) [right now|now|or not]
=(did i|have i) (turn off|turn on|turned off|turned on|leave on|left on|switch off) [the|my] {set}
={set} (on hai|chalu hai|band hai|off hai|on hai kya|chalu hai kya|band hai kya)
=(am i|is my phone|is it) (connected to|on) {set}
=is (my|the) phone (on|in) (silent|vibrate|normal|silent mode|vibrate mode)
=(what's|what is|how much is) (the|my) [current] (volume|volume level|brightness|brightness level|screen brightness|sound level)
""",
"storage": """
(check|show|see|tell me) [me] [my|the] (storage|free space|phone storage|storage space|internal storage|memory|ram|ram usage)
(tell|show) me how much (storage|space|memory|ram) (is left|i have|i have left|is free|is used)
=how much (storage|space|memory|storage space|phone storage|free space|internal storage|ram) [is|do i have|have i got] [left|free|available|remaining|used|is left|i have]
=(is my|is the) (storage|phone memory|memory|phone|internal storage) (full|almost full|getting full)
=(storage|space|memory|ram) (kitna|kitni) (hai|bacha hai|bachi hai|khali hai|free hai|bhar gaya)
=(do i have|is there) (enough|any) (space|storage|memory) [left|on my phone|to download this]
""",
"cancel": """
cancel [it|that|this|everything|that command|what i said|the last thing i said]
(forget|drop|leave|ignore|scrap|abort) (it|that|this|what i said|that last one)
(don't|do not) (do that|do it|do anything|bother|worry about it)
(stop listening|stop hearing me)
=(cancel|never mind|nevermind|forget it|nothing|no|nope|leave it|abort|no thanks|not now|forget about that|no nothing|no never mind|no cancel|no no no)
=(chhodo|chodo|rehne do|kuch nahi|rehne de|chhod do|chod do|mat karo|nahi|nahi rehne do|kuch nahi rehne do|cancel karo|jaane do|raho dene)
=i (changed my mind|didn't mean that|did not mean that|don't want that)
""",
"help": """
(show|open|tell) me [the|all|all the] (commands|command list|help|guide|things you can do|what you can do)
(help|help me|help me out)
=what (can you do|do you do|can i ask you|can i say|are you able to do|all can you do|are your features|else can you do)
=how do (i use you|you work|i use this|i use jarvis)
=(tum|tu|aap) kya (kar sakte ho|kya kar sakte ho|kar sakta hai|kar sakte hain)
""",
"again": """
(do|run|try|say) (it|that|this) (again|once more|one more time|over)
(repeat) [that|the last command|last command|the last one|it|what i said]
(do) the same [thing|again]
=(again|one more time|once more|once again|same again|repeat|one more|do another)
=(phir se|dobara|fir se|ek baar aur|phir se karo|dobara karo|ek aur baar|wapas karo wahi)
""",
"undo": """
undo [that|it|the last one|the last thing|the last command|this|what you did|what you just did|the last action]
(revert|reverse|roll back) (that|it|this|the last change|the change)
(put|change|set|turn) it back [the way it was|to how it was|to normal|as it was]
(go back to how it was|make it how it was before)
=(undo|undo please|undo karo|undo kar do)
=(pehle jaisa karo|pehle jaisa kar do|jaisa tha waisa karo|wapas pehle jaisa karo)
""",
"refuse": """
(pay|transfer|send|give|wire|deposit) {money} (to|for) {who}
(pay|send|transfer) {who} {money} [on gpay|on google pay|on phonepe|on paytm|via upi|by upi|for dinner|now]
(pay|transfer) (money|rupees|cash|the amount|the payment|rent|the fees|some money) (to|for) {who}
(pay|clear|settle) [my|the] (electricity bill|phone bill|rent|credit card bill|gas bill|water bill|internet bill|emi|school fees|loan|bill|bills) [now|online|on paytm|for me]
(make|do|complete|confirm|approve|authorize|authorise|finish) [a|the|this|my] (payment|transaction|transfer|upi payment|bank transfer|purchase)
(check|show|tell me|see|open) [me] [my] (bank balance|account balance|upi balance|wallet balance|bank statement|transaction history|balance in my account)
(read|show|tell me|copy|share|send|enter|type|fill in|open|give me|find) [me] [my|the] (otp|password|passwords|pin|upi pin|atm pin|cvv|card number|card details|bank details|net banking password|one time password|debit card number|credit card number)
(scan and pay|scan to pay|scan and make the payment|pay with upi|pay by upi|send money|transfer money|pay money)
(buy|purchase|place the order|confirm the order|check out and pay|pay now|pay for this)
=(what's|what is|how much is) my (bank balance|account balance|balance|upi pin|password|otp|card number)
=how much money (is in my account|do i have in the bank|is left in my account|do i have in my bank account)
={who} ko {money} (bhejo|bhej do|de do|transfer karo|send karo|pay karo|bhej de|paytm karo|gpay karo)
=(paise|paisa) (bhejo|bhej do|transfer karo|send karo) [{who} ko]
=(mera|mere) (bank balance|account balance|balance|account mein kitna paisa hai) [batao|dikhao|kitna hai|kya hai]
""",
"none": """
={chat}
={chat}
={chat}
=(unlock|unlock my phone|unlock the phone|unlock it|who are you|what are you|what's your name|how are you|yes|yeah|yep|sure|okay|wait|hold on|one second|just a second|shut up)
""",
}

# What has to be there before a step can be carried out; "a|b" means either.
NEED = {
    "open": ["APP"], "app_info": ["APP"], "uninstall": ["APP"], "tap": ["LABEL"], "tap_nth": ["NUM"], "tap_number": ["NUM"], "type": ["TEXT"],
    "comment": ["TEXT"], "call": ["CONTACT"], "call_speaker": ["CONTACT"], "video_call": ["CONTACT"], "message": ["CONTACT", "TEXT"],
    "open_chat": ["CONTACT"], "reply": ["TEXT"], "send_photo": ["CONTACT"], "send_location": ["CONTACT"], "play": ["QUERY"], "play_video": ["QUERY"],
    "volume_set": ["NUM"], "brightness_set": ["NUM"], "on": ["OPT"], "off": ["OPT"], "toggle": ["OPT"], "status": [], "screen_timeout": ["DUR"],
    "settings_page": ["OPT"], "connect": ["LABEL"], "connect_wifi": ["LABEL"], "remind": ["TEXT"], "event": ["TEXT"], "navigate": ["PLACE"],
    "map_search": ["PLACE"], "nearby": ["PLACE"], "search": ["QUERY"], "google": ["QUERY"], "translate": ["QUERY"], "calc": ["QUERY"],
    "define": ["QUERY"], "ask_ai": ["QUERY"], "list_add": ["TEXT"],
}

INTENTS = list(G) + ["more"]
SLOTS = ["APP", "CONTACT", "TEXT", "QUERY", "PLACE", "LABEL", "WHEN", "DUR", "NUM", "OPT", "LANG"]
