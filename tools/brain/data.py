"""Turns the sentence shapes in grammar.py into training sentences: every word gets a step mark, a slot and an intent.

    word    open   youtube  and  play  kesariya
    seg     B      I        O    B     I            B starts a step, I goes on with it, O is glue ("and", "please")
    slot    O      B-APP    O    O     B-QUERY
    intent  open ...             play ...
"""
import json, random, re
import names as N
import texts as T
from grammar import G, NEED, INTENTS, SLOTS

TAGS = ["O"] + [p + s for s in SLOTS for p in ("B-", "I-")]
IID = {n: i for i, n in enumerate(INTENTS)}
TID = {t: i for i, t in enumerate(TAGS)}

# ------------------------------------------------------------------ words, the same way the app splits them

EDGE_L = "\"'([{<*“”‘’.,;:!?-–—…"
EDGE_R = "\"')]}>*“”‘’.,;:!?-–—…"


def norm(raw):
    w = raw.lower().replace("’", "'").lstrip(EDGE_L).rstrip(EDGE_R)
    if w in ("a.m", "p.m"): w = w[0] + "m"
    return w


# ------------------------------------------------------------------ sentence shapes

TOK = re.compile(r"\{\w+\}|[()\[\]|]|[^\s()\[\]|{}]+")


def parse(s):
    toks = TOK.findall(s)
    pos = 0

    def seq(stops):
        nonlocal pos
        out = []
        while pos < len(toks) and toks[pos] not in stops:
            t = toks[pos]
            if t in "([":
                pos += 1
                alts = [seq("|" + ")]")]
                while toks[pos] == "|":
                    pos += 1
                    alts.append(seq("|" + ")]"))
                close = toks[pos]; pos += 1
                out.append(("alt" if close == ")" else "opt", alts))
            elif t[0] == "{": out.append(("slot", t[1:-1])); pos += 1
            else: out.append(("word", t)); pos += 1
        return out
    r = seq("")
    assert pos == len(toks), s
    return r


class Shape:
    def __init__(self, intent, line):
        self.intent = intent
        self.full = line.startswith("=")
        self.ast = parse(line.lstrip("="))


SHAPES = {k: [Shape(k, l.strip()) for l in v.strip().split("\n") if l.strip()] for k, v in G.items()}

# ------------------------------------------------------------------ fillers

R = random
W = lambda *a: R.choice(a)


def pick(l): return l[int(R.random() * len(l))]


SYL = ["ba", "bo", "ka", "ko", "ki", "zo", "za", "vi", "vo", "ra", "ri", "ro", "ta", "ti", "to", "na", "ni", "no", "ma", "mi", "mo", "la", "li", "lo", "sa", "si", "so", "pa", "pi",
       "fi", "fa", "ga", "go", "gi", "de", "do", "di", "ja", "ju", "wi", "ya", "yo", "cha", "shi", "tra", "bri", "clo", "gro", "ple", "sta", "ver", "zen", "lum", "nex", "fin", "med"]
END = ["", "", "", "n", "r", "x", "ly", "fy", "t", "s", "k", "m", "ro", "za"]
TAIL = ["pro", "plus", "go", "music", "chat", "fit", "book", "store", "kids", "tv", "live", "mail", "note", "lite", "play", "health", "learn", "maps", "cam", "news", "india", "2", "3d"]


def fake():
    return "".join(pick(SYL) for _ in range(W(2, 2, 3))) + pick(END)


TOPAPPS = ["whatsapp", "youtube", "instagram", "youtube music", "play store", "chrome", "spotify", "claude", "chatgpt", "gmail", "google maps", "maps", "camera", "gallery", "settings",
           "snapchat", "telegram", "facebook", "twitter", "netflix", "amazon", "flipkart", "calculator", "gemini", "google", "photos", "clock", "phone", "contacts", "messages", "files", "calendar"]


def app():
    r = R.random()
    if r < .42: a = pick(TOPAPPS)
    elif r < .86: a = pick(N.APPS)
    elif r < .95: a = fake() + (" " + pick(TAIL) if R.random() < .35 else "")
    else: a = pick(list(N.APP_SLIPS))
    if a in N.APP_SLIPS and R.random() < .22: a = pick(N.APP_SLIPS[a])
    return a


NICK = ["ji", "sir", "bhai", "bhaiya", "didi", "uncle", "aunty", "madam", "ma'am", "mam", "da", "anna"]
LABELS = ["office", "work", "college", "school", "home", "plumber", "gym", "driver", "tuition", "jio", "airtel", "new", "2", "bank", "electrician", "hostel", "delhi", "mumbai", "cousin", "roommate", "sir"]


def number():
    d = "".join(str(R.randint(0, 9)) for _ in range(9))
    s = str(R.randint(6, 9)) + d
    return W(s, s, s[:5] + " " + s[5:], "+91 " + s, s[:3] + " " + s[3:6] + " " + s[6:], W("100", "112", "108", "1800 " + s[:3] + " " + s[3:7]))


def who():
    r = R.random()
    if r < .46: return pick(N.FIRST)
    if r < .66: return pick(N.KIN)
    if r < .82: return pick(N.FIRST) + " " + pick(N.LAST)
    if r < .86: return pick(N.GROUPS)
    if r < .90: return W(W("dr ", "doctor ", "mr ", "mrs ", "professor ") + pick(N.LAST), pick(N.LAST) + " " + pick(NICK), pick(N.FIRST) + " " + pick(NICK), pick(N.FIRST) + " " + pick(NICK))
    if r < .94: return pick(N.FIRST) + " " + pick(LABELS)
    if r < .97: return number()
    return fake()


_h = T.MESSAGES.index("main aa raha hoon")
MSG_E, MSG_H = T.MESSAGES[:_h], T.MESSAGES[_h:]
HUMAN = []  # sentences real people said (MASSIVE), used as free text; filled in by load_massive()
SAFE_JOIN = [m for m in MSG_E if m.split()[0] in ("i", "i'm", "i'll", "we", "you", "she", "he", "they", "it", "it's", "my", "the", "there", "there's", "this", "that", "that's", "dinner", "mom", "dad", "the", "did", "are", "when", "what", "how", "where", "why", "who", "can", "could", "don't", "let", "please", "sorry", "yes", "no")]


def msg():
    r = R.random()
    if R.random() < .04: return W("the same", "the same thing", "this", "yes", "no", "okay", "i will", "not today", "maybe later", "what happened", "where are you", "i'm here", "done", "all good", "nothing much", "call me back")
    if r < .60: m = pick(MSG_E)
    elif r < .76: m = pick(MSG_H)
    elif r < .88: m = pick(SAFE_JOIN) + " " + W("and", "and", "but", "so", "because", "and then") + " " + pick(SAFE_JOIN)
    elif r < .93: m = pick(HUMAN) if HUMAN else pick(MSG_E)
    elif r < .96: m = W("the {e} is at {t}", "the {e} starts at {t}", "i'll be there {w}", "let's meet {w}", "can we meet {w}", "see you {w}", "come {w}").format(e=W("meeting", "party", "match", "movie", "class", "train", "flight", "exam"), t=clock(), w=when())
    else: m = W("i'm at {p}", "i reached {p}", "meet me at {p}", "going to {p}", "i'm at {p} with {n}", "{n} is here", "did {n} call you", "{n} and i are coming", "ask {n} to call me").format(p=pick(N.PLACES), n=pick(N.FIRST))
    return m


SHORT_H = N.lines("hi, hello, hey, ok, okay, haan, nahi, thanks, good morning, good night, gn, gm, yes, no, bye, kya hua, kahan ho, kaise ho, aa jao, call me, thank you, happy birthday, sorry, on my way, ruko, theek hai")
HOWTO = [p for p in T.PROMPTS if p.startswith("how")]
MANNER = N.lines("fast, quickly, in one week, in a month, at home, for beginners, for free, in hindi, in english, step by step, easily, without money, in 5 minutes, in short, in simple words, today, right now, for my exam, without an oven, on a budget")


def prompt():
    r = R.random()
    if r < .13: return pick(HOWTO) + " " + pick(MANNER)
    return pick(T.PROMPTS) if r < .87 else pick(T.QUESTIONS)


def typed():
    r = R.random()
    if R.random() < .07: return junk(6)
    if r < .42: return prompt()
    if r < .62: return msg()
    if r < .72: return pick(HUMAN) if HUMAN else pick(T.QUESTIONS)
    if r < .82: return pick(T.QUESTIONS)
    if r < .92: return pick(N.THINGS + N.TOPICS)
    if r < .96: return W("my name is ", "hello my name is ", "i am ", "this is ") + pick(N.FIRST)
    return W(pick(N.FIRST) + "." + pick(N.LAST) + "@gmail.com", pick(N.FIRST) + str(R.randint(1, 999)) + "@gmail.com", "hello world", "test", "testing 123", str(R.randint(1000, 999999)), pick(N.FIRST) + " " + pick(N.LAST))


ONES = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split()
TENS = {20: "twenty", 30: "thirty", 40: "forty", 50: "fifty", 60: "sixty", 70: "seventy", 80: "eighty", 90: "ninety"}


def words(n):
    if n < 20: return ONES[n]
    if n < 100: return TENS[n // 10 * 10] + ("" if n % 10 == 0 else " " + ONES[n % 10])
    if n < 1000: return ONES[n // 100] + " hundred" + ("" if n % 100 == 0 else " " + W("", "and ") + words(n % 100))
    return words(n // 1000) + " thousand" + ("" if n % 1000 == 0 else " " + words(n % 1000))


def num(n, p=.35): return words(n) if R.random() < p else str(n)


def n(): return num(W(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, R.randint(1, 60)))


def pct():
    v = W(10, 20, 25, 30, 40, 50, 50, 60, 70, 75, 80, 90, 100, 5, 15, 35, 45, 65, R.randint(1, 100))
    return num(v) + W("", "", " percent", " percent", "%", " per cent", " percent") if R.random() < .95 else W("half", "half way", "fifty fifty", "a third")


def times(): return W("twice", "twice", "thrice", "once", "two times", "three times", "2 times", "3 times", "4 times", "5 times", num(R.randint(2, 10)) + " times", "a few times", "a couple of times")


def ordn():
    return W("first", "first", "second", "second", "third", "fourth", "fifth", "sixth", "last", "last", "1st", "2nd", "3rd", "4th", "5th", "second last", "top", "bottom", "topmost", "tenth", "very first", "seventh")


MIN = ["00", "15", "30", "45", "30", "15", "05", "10", "20", "40", "50", "55"]


def clock(ampm=.55):
    h = R.randint(1, 12)
    r = R.random()
    if r < .30: c = str(h)
    elif r < .42: c = words(h)
    elif r < .66: c = f"{h}:{pick(MIN[1:])}"
    elif r < .72: c = f"{h} {pick(MIN[1:])}"
    elif r < .78: c = words(h) + " " + W("thirty", "fifteen", "forty five", "twenty", "ten", "fifty", "oh five")
    elif r < .88: return W("half past ", "quarter past ", "quarter to ", "ten past ", "five to ", "twenty to ", "a quarter to ", "a quarter past ") + W(str(h), words(h))
    elif r < .92: return W("noon", "midnight", "12 noon", "12 midnight")
    elif r < .95: return f"{R.randint(0, 23)}:{pick(MIN)}"
    else: c = str(h) + " o'clock"
    if R.random() < ampm: c += W(" am", " pm", " am", " pm", " a.m.", " p.m.", "am", "pm") if c[-1].isdigit() or c.split()[-1] in ONES or R.random() < .5 else ""
    if R.random() < .12: c += W(" in the morning", " in the evening", " at night", " in the afternoon", " tonight", " sharp", " tomorrow", " tomorrow morning", " tonight")
    return c


WDAY = "monday tuesday wednesday thursday friday saturday sunday".split()
MON = "january february march april may june july august september october november december".split()


def date():
    r = R.random()
    if r < .40: return W("tomorrow", "tomorrow", "tomorrow", "today", "tonight", "day after tomorrow", "the day after tomorrow")
    if r < .62: return pick(WDAY)
    if r < .70: return W("next ", "this ", "coming ", "next ") + pick(WDAY)
    if r < .84: return W("tomorrow morning", "tomorrow evening", "tomorrow night", "tomorrow afternoon", "this evening", "this afternoon", "tonight", "sunday morning", "friday night", "saturday evening", "monday morning")
    if r < .97:
        d = R.randint(1, 31)
        o = str(d) + ("th" if 10 <= d % 100 <= 20 else {1: "st", 2: "nd", 3: "rd"}.get(d % 10, "th"))
        return W(f"{o} {pick(MON)}", f"{pick(MON)} {d}", f"the {o}", f"{pick(MON)} {o}", f"the {o} of {pick(MON)}", f"{d} {pick(MON)}")
    return W("next week", "next month", "the weekend", "this weekend", "new year's eve", "christmas")


UNITS = [("minute", 60), ("minute", 60), ("minute", 60), ("hour", 24), ("second", 59)]


def dur():
    r = R.random()
    if r < .72:
        u, m = pick(UNITS)
        v = W(1, 2, 5, 10, 15, 20, 30, 45, R.randint(1, 60)) if u != "hour" else R.randint(1, 8)
        s = num(v, .3) + " " + u + ("s" if v != 1 else "")
        if R.random() < .12: s = s.replace("minute", "min").replace("second", "sec").replace("mins", W("mins", "min"))
        return s
    if r < .86: return W("half an hour", "an hour", "a minute", "half hour", "one hour", "an hour and a half", "a couple of minutes", "a few minutes", "quarter of an hour", "one and a half hours", "2 and a half minutes", "a few seconds", "a few more minutes")
    h = R.randint(1, 5)
    return num(h, .3) + (" hours " if h > 1 else " hour ") + W("", "and ") + num(W(10, 15, 20, 30, 40, 45), .3) + " minutes"


def when():
    r = R.random()
    if r < .30: return W("at", "at", "at", "by", "around", "at about") + " " + clock()
    if r < .48: return W("in", "in", "in", "after") + " " + dur()
    if r < .62: return date() + " " + W("at", "at", "at", "by", "around") + " " + clock()
    if r < .72: return W("at", "by", "at") + " " + clock() + " " + W("", "on ") + date() if R.random() < .5 else W("at", "at") + " " + clock() + " " + W("tomorrow", "today", "tomorrow morning", "on " + pick(WDAY), "every day", "daily")
    if r < .86: return date()
    if r < .95: return "on " + W(pick(WDAY), pick(WDAY) + " at " + clock(), W("the ", "") + str(R.randint(4, 20)) + "th", pick(WDAY) + " " + W("morning", "evening", "night"), "the weekend")
    return W("in the morning", "in the evening", "at night", "in the afternoon", "before " + clock(), "after lunch", "before bed", "every day at " + clock(), "every morning at " + clock(), "later today", "later", dur() + " from now", "before I leave".lower())


def at():
    r = R.random()
    if r < .60: return clock()
    if r < .85: return date() + " " + W("at ", "at ", "") + clock()
    if r < .95: return clock() + " " + W("tomorrow", "tomorrow morning", "on " + pick(WDAY), "today", "tonight", "every day", "on weekdays")
    return date()


def at0(): return clock()


def day(): return W("today", "today", "tomorrow", "tomorrow", "tomorrow", "this week", "tonight", "this weekend", "tomorrow morning", "this evening", "day after tomorrow", "next week", "on " + pick(WDAY), pick(WDAY), "now", "right now", "later today", "this month", "tomorrow evening", "the weekend")


HNUM = ["ek", "do", "teen", "char", "paanch", "chhe", "saat", "aath", "nau", "das", "gyarah", "barah"]


def hwhen():
    c = W(str(R.randint(1, 12)), pick(HNUM), str(R.randint(1, 12)), f"{R.randint(1, 12)}:{pick(MIN[1:])}", "sade " + pick(HNUM[2:]), "sava " + pick(HNUM), "paune " + pick(HNUM))
    b = W(c + " baje", c + " baje", c + " bje")
    r = R.random()
    if r < .30: return b
    if r < .60: return W("subah", "shaam ko", "raat ko", "kal", "kal subah", "dopahar ko", "sham ko", "aaj raat", "aaj shaam", "kal shaam", "parso") + " " + b
    if r < .75: return W("kal", "kal subah", "aaj raat", "shaam ko", "raat ko", "parso", "kal shaam ko", "monday ko", "sunday ko", "subah")
    return W(num(W(5, 10, 15, 20, 30), .2), pick(HNUM), "aadhe") + " " + W("minute", "ghante", "min") + " " + W("baad", "mein", "ke baad")


def math():
    a, b = R.randint(2, 999), R.randint(2, 99)
    r = R.random()
    A, B = num(a, .25), num(b, .25)
    if r < .62: return A + " " + W("plus", "minus", "times", "into", "divided by", "multiplied by", "x", "+", "-", "*", "/", "÷", "×", "by") + " " + B
    if r < .84: return num(W(5, 10, 12, 15, 18, 20, 25, 28, 30, 50), .2) + W(" percent of ", "% of ", " percent of ") + num(W(100, 250, 500, 1000, 1200, 2500, 4999, 15000, a * 10), .15)
    if r < .92: return W("square root of ", "the square root of ", "cube of ", "square of ", "the cube root of ") + num(W(9, 16, 25, 64, 81, 100, 144, 225, 625, b), .2)
    if r < .96: return A + " " + W("plus", "minus", "times") + " " + B + " " + W("plus", "minus", "times", "divided by") + " " + num(R.randint(2, 20), .25)
    return W(B + " squared", B + " cubed", "half of " + A, B + " to the power " + W("2", "3", "4"), "a third of " + A)


RARE = []  # whole words of the base model's vocabulary: names of songs and things nobody could list


def load_words(vocab):
    """Most of what people search for, play or type is in no list. Any word can stand there, and the model has to know it by its place."""
    words_ = [w.strip() for w in open(vocab, encoding="utf-8")]
    RARE[:] = [w for w in words_[2400:] if w.isascii() and w.isalpha() and len(w) > 2 and w not in STEER]


STEER = set("then next also finally please thanks jarvis alexa siri quickly open launch opened opening send sending sent type typed typing message messages messaging call called calling calls text texted texting search searching searched play played playing scroll "
            "turn turned turning switch switched switching close closed closing whatsapp youtube instagram facebook google spotify telegram chrome gmail twitter netflix amazon reply replied tap click press remind reminder alarm timer navigate install installed cancel "
            "monday tuesday wednesday thursday friday saturday sunday january february march april may june july august september october november december morning evening tonight tomorrow today yesterday hour hours minute minutes second seconds percent".split())


def junk(most=4):
    """Words that don't have to mean anything together."""
    if not RARE: return pick(N.THINGS)
    k = R.randint(1, most)
    if R.random() < .3:  # a few words of Hinglish, the way song names are
        w = pick(MSG_H).split()
        if len(w) >= 2:
            a = R.randint(0, max(0, len(w) - k)); return " ".join(w[a:a + max(2, k)])
    ws = [pick(RARE) for _ in range(k)]
    if k > 2 and R.random() < .5: ws[R.randint(1, k - 2)] = W("of", "the", "in", "for", "and", "with", "to", "on", "my", "your")
    if R.random() < .12: ws.insert(0, W("the", "a", "my", "best", "new", "how", "what"))
    if R.random() < .2: ws[-1] += "s" if not ws[-1].endswith("s") else ""
    return " ".join(ws)


MOOD = N.lines("something relaxing, something sad, something happy, something romantic, something upbeat, something slow, something nice, something new, something old, something to sleep to, something for the gym, something for studying, something fun, something soft, something loud, something in hindi, something in punjabi, something good, something calm, something energetic, some soft music, soft music, slow songs, loud music, happy songs")


def song():
    r = R.random()
    if R.random() < .16: return junk(4)
    if R.random() < .05: return W("the latest song of ", "latest song by ", "the new song of ", "old songs of ", "the best songs of ", "the first song of ", "all songs of ") + pick(N.ARTISTS)
    if r < .46: s = pick(N.SONGS)
    elif r < .58: s = pick(N.ARTISTS)
    elif r < .68: s = pick(N.ARTISTS) + W(" songs", " songs", " hits", " music", " latest song", " new song", "'s new song", " playlist", " best songs")
    elif r < .82: s = pick(N.SONGS) + W(" by ", " by ", " from ", " by ") + pick(N.ARTISTS + N.MOVIES)
    elif r < .90: s = pick(N.GENRES) + W(" music", " songs", " songs", " playlist", " beats", " mix")
    elif r < .94: s = pick(N.MOVIES) + W(" songs", " title track", " title song", " soundtrack", " theme song")
    elif r < .97: s = pick(N.SONGS) + W(" remix", " slowed", " lofi version", " acoustic", " cover", " live", " slowed and reverb", " unplugged", " karaoke", " lyrics")
    else: s = W("this song", "my playlist", "my gym playlist", "liked songs", "my liked songs", "discover weekly", "top 50", "top hits", "trending songs", "new songs", "my workout playlist", "hanuman chalisa", "gayatri mantra", "aarti", "bhagavad gita", "the national anthem", "a podcast", "red fm", "radio mirchi")
    return s


def video():
    r = R.random()
    if R.random() < .14: return junk(4)
    if r < .34: return pick(N.TOPICS)
    if r < .62: return pick(N.CHANNELS) + (W(" videos", " latest video", " vlogs", " new video", " roast") if R.random() < .35 else "")
    if r < .74: return pick([p for p in T.PROMPTS if p.startswith("how to")])
    if r < .84: return pick(N.MOVIES) + W(" trailer", " movie", " full movie", "", " scenes", " climax")
    if r < .92: return pick(N.THINGS) + W(" review", " unboxing", " comparison")
    return pick(N.SONGS) + W(" video", " video song", " music video", " official video", " dance")


def question():
    r = R.random()
    if r < .50: return pick(T.QUESTIONS)
    if r < .62: return pick(T.PROMPTS[:47])
    if r < .82 and HUMANQ: return pick(HUMANQ)
    p, c, w = pick(N.PEOPLE), pick(N.COUNTRIES), pick(N.PLACES)
    return W(f"who is {p}", f"how old is {p}", f"how tall is {p}", f"what is the net worth of {p}", f"where was {p} born", f"when was {p} born", f"when is {p}'s birthday", f"is {p} married",
             f"what is the capital of {c}", f"what is the population of {c}", f"what is the currency of {c}", f"what language do they speak in {c}", f"who is the president of {c}",
             f"what is the time in {c}", f"how big is {c}", f"is {w} worth visiting", f"best time to visit {w}", f"things to do in {w}", f"hotels in {w}", f"what is {w} famous for",
             f"price of {pick(N.THINGS)}", f"how to clean {pick(N.THINGS)}", f"how do i choose {pick(N.THINGS)}", f"{p}", f"{p} age", f"{p} net worth", f"{c} vs {pick(N.COUNTRIES)} score")


def thing():
    r = R.random()
    if R.random() < .22: return junk(5)
    if r < .72: return pick(N.THINGS)
    if r < .82: return pick(N.TOPICS)
    if r < .87: return pick(N.SONGS)
    if r < .91: return pick(N.PLACES)
    if r < .95: return pick(N.CHANNELS + N.MOVIES + N.PEOPLE)
    return W("cheap", "best", "good", "new", "second hand", "wireless", "blue", "large", "kids", "top rated") + " " + pick(N.THINGS)


VERBS = ("write", "give", "plan", "explain", "summarize", "summarise", "translate", "tell", "suggest", "make", "create", "compare", "fix", "check", "correct", "help", "solve", "recommend")
PROMPTV = [p for p in T.PROMPTS if p.split()[0] in VERBS]
_a, _b = T.TODO.index("the meeting"), T.TODO.index("i have a meeting")
_c = T.TODO.index("doodh lana hai")
TODO_V, TODO_N, TODO_S, TODO_H = T.TODO[:_a], T.TODO[_a:_b], T.TODO[_b:_c], T.TODO[_c:]


def todo():
    r = R.random()
    if r < .75: return pick(TODO_V)
    if r < .85: return "call " + pick(N.FIRST)
    if r < .92: return W("wish ", "message ", "meet ", "text ", "email ", "pay ", "visit ") + pick(N.FIRST)
    return W("buy ", "order ", "return ", "bring ") + pick(N.THINGS)


NEWSQ = N.lines("cricket, football, politics, the elections, bitcoin, india, ai, technology, bollywood, the stock market, sports, delhi, mumbai, the world cup, ipl, tesla, apple, space, isro, climate change, the budget, business, science, health, movies, gaming, ukraine, america, china, startups, gold prices, petrol prices, modi, elon musk")
TOPICQ = N.lines("the stock market, climate change, healthy food, exercise, my homework, python, relationships, history, the best phone, travelling to goa, cricket, investing, sleep, diet plans, interview tips, artificial intelligence, cooking, black holes, english grammar, side hustles")
TABS = N.lines("reels, shorts, stories, status, explore, my profile, profile, liked songs, library, my library, subscriptions, history, watch later, my orders, orders, cart, my cart, wishlist, drafts, sent, spam, inbox, saved posts, saved, trending, home tab, marketplace, friend requests, requests, archived chats, communities, channels, updates, account, sign up, menu, search bar, comments, description, about, bookmarks, new tab, incognito tab, offers, premium, for you, following, live, music tab, podcasts, albums, artists, playlists")
GAMES = N.lines("ludo king, candy crush, subway surfers, temple run, bgmi, free fire, chess, minecraft, roblox, clash of clans, clash royale, call of duty, pubg, among us, carrom pool, hill climb racing, real cricket, 8 ball pool, asphalt")
MODE2 = N.lines("airplane mode, flight mode, aeroplane mode, dark mode, night mode, do not disturb, do not disturb mode, dnd, focus mode, battery saver mode, power saving mode, low power mode, reading mode, battery saver, dark theme")
TVAPPS = N.lines("netflix, youtube, hotstar, prime video, amazon prime, jio cinema, sony liv, zee5")
ASK = N.lines("""if he is coming, if she is coming, to call me, to bring milk, to send me the notes, where he is, where she is, when she will reach, when he is coming, about the exam, what time the meeting is, how he is, if they want to join us
to come early, to wait for me, what she wants for dinner, if dinner is ready, to pick me up, why he is not picking up, if the match has started, to check the mail, for the address, for the wifi password, where they are, how the exam went, what the plan is, to open the door""")
WISH = N.lines("happy birthday, a very happy birthday, all the best, good luck, happy anniversary, happy new year, happy diwali, eid mubarak, merry christmas, good morning, good night, a safe journey, get well soon, congratulations")
COMMENTS = N.lines("great video, nice work, so beautiful, love this song, amazing, wow, first, very helpful thank you, this made my day, so funny, awesome work, best video ever, nice pic, looking good, love it, keep it up, where is this place, congratulations, bhai mast hai, kya baat hai, please make a part two, underrated, this is so relatable, great content")
SUBJECTS = N.lines("the project update, the invoice, my leave, the meeting tomorrow, the job application, the refund, the report, the assignment, my resume, the event, the contract, the schedule, the payment, the interview, feedback, the internship")
ANAMES = N.lines("gym, medicine, office, school, flight, workout, tuition, exam, morning walk, yoga, pills, class, the train, work, college, prayer, study time")
TNAMES = N.lines("pasta, eggs, tea, laundry, the oven, workout, rice, pizza, maggi, nap, meditation, break, study, the cake, coffee, plank")


def money():
    v = W(50, 100, 200, 500, 1000, 1500, 2000, 5000, 10000, R.randint(1, 99) * 10)
    return W(num(v, .3) + W(" rupees", " rupees", " bucks", " rs", ""), "₹" + str(v), "rs " + str(v), W("some", "the") + " money", num(v, .2) + " rupees")


FILL = {
    "app": ("APP", app), "game": ("APP", lambda: pick(GAMES)), "msgapp": ("APP", lambda: pick(N.MSGAPPS)), "callapp": ("APP", lambda: pick(N.CALLAPPS)),
    "musicapp": ("APP", lambda: pick(N.MUSICAPPS)), "sapp": ("APP", lambda: pick(N.SEARCHAPPS) if R.random() < .85 else W("settings", "gallery", "files", "contacts", "chrome", "gmail", pick(N.APPS))), "ai": ("APP", lambda: pick(N.AIS)), "cabapp": ("APP", lambda: pick(N.CABS)),
    "tvapp": ("APP", lambda: pick(TVAPPS)), "mapsapp": ("APP", lambda: W("maps", "maps", "google maps")), "setapp": ("APP", lambda: "settings"), "gal": ("APP", lambda: W("photos", "gallery", "gallery", "photos", "photo gallery", "albums")), "url": ("APP", lambda: W(pick(N.APPS).replace(" ", ""), fake(), "wikipedia", "github") + W(".com", ".com", ".in", ".org", ".co.in", ".net", ".io")),
    "who": ("CONTACT", who), "num": ("CONTACT", number), "addr": ("CONTACT", lambda: pick(N.FIRST) + W(".", "", "_") + W(pick(N.LAST), str(R.randint(1, 99))) + "@" + W("gmail.com", "gmail.com", "outlook.com", "yahoo.com", "yahoo.co.in")),
    "msg": ("TEXT", msg), "hmsg": ("TEXT", lambda: pick(SHORT_H) if R.random() < .14 else pick(MSG_H) if R.random() < .8 else pick(MSG_E)), "typed": ("TEXT", typed), "ask": ("TEXT", lambda: pick(ASK)), "wish": ("TEXT", lambda: pick(WISH)),
    "comment": ("TEXT", lambda: pick(COMMENTS)), "subject": ("TEXT", lambda: pick(SUBJECTS)), "aname": ("TEXT", lambda: pick(ANAMES)), "tname": ("TEXT", lambda: pick(TNAMES)),
    "todo": ("TEXT", todo), "todo2": ("TEXT", lambda: pick(TODO_N) if R.random() < .7 else pick(TODO_S)), "htodo": ("TEXT", lambda: pick(TODO_H)), "note": ("TEXT", lambda: pick(T.NOTES)),
    "event": ("TEXT", lambda: pick(T.EVENTS)), "li": ("TEXT", lambda: junk(2) if R.random() < .15 else pick(T.LISTITEMS)),
    "song": ("QUERY", song), "genre": ("QUERY", lambda: pick(N.GENRES)), "video": ("QUERY", video), "channel": ("QUERY", lambda: pick(N.CHANNELS)), "movie": ("QUERY", lambda: pick(N.MOVIES)),
    "thing": ("QUERY", thing), "q": ("QUERY", question), "tr": ("QUERY", lambda: pick(T.TRANSLATE) if R.random() < .7 else pick(MSG_E)), "math": ("QUERY", math), "word": ("QUERY", lambda: pick(N.WORDS)),
    "newsq": ("QUERY", lambda: pick(NEWSQ)), "prompt": ("QUERY", prompt), "promptv": ("QUERY", lambda: pick(PROMPTV)), "topic": ("QUERY", lambda: pick(TOPICQ)),
    "place": ("PLACE", lambda: pick(N.PLACES) if R.random() < .62 else pick(N.MYPLACES)), "near": ("PLACE", lambda: pick(N.NEARBY)),
    "btn": ("LABEL", lambda: junk(2) if R.random() < .08 else pick(N.BUTTONS) if R.random() < .93 else pick(N.FIRST + N.APPS)), "tab": ("LABEL", lambda: pick(TABS)), "flip": ("OPT", lambda: pick(N.FLIPS)), "device": ("LABEL", lambda: pick(N.DEVICES)), "net": ("LABEL", lambda: pick(N.NETWORKS)),
    "when": ("WHEN", when), "at": ("WHEN", at), "at0": ("WHEN", at0), "day": ("WHEN", day), "hwhen": ("WHEN", hwhen), "dur": ("DUR", dur),
    "n": ("NUM", n), "pct": ("NUM", pct), "times": ("NUM", times), "ord": ("NUM", ordn),
    "set": ("OPT", lambda: pick(N.SETTINGS) if R.random() < .94 else pick(N.LIGHT)), "torch": ("OPT", lambda: W("torch", "flashlight", "light", "flash light", "torch")), "mode2": ("OPT", lambda: pick(MODE2)),
    "page": ("OPT", lambda: pick(N.PAGES)), "stream": ("OPT", lambda: pick(N.STREAMS)), "way": ("OPT", lambda: pick(N.MODES)), "lang": ("LANG", lambda: pick(N.LANGS)),
    "hm": ("PLACE", lambda: "home"), "mood": ("QUERY", lambda: pick(MOOD)), "lastone": ("NUM", lambda: "last"), "toverb": ("TEXT", lambda: W("to ", "to ", "to ", "not to ") + pick(TODO_V)),
    "money": (None, money), "chat": (None, lambda: pick(T.CHAT)),
}
HUMANQ = []

# ------------------------------------------------------------------ one step

POSS = {"chat", "conversation", "dm", "messages", "message", "msg", "text", "inbox", "notification", "whatsapp"}


def realise(ast, out):
    """Fills in one sentence shape: out gets (word, slot tag) pairs."""
    for k, v in ast:
        if k == "word":
            if v[0] == "'" and out and out[-1][1] == "O": out[-1] = (out[-1][0] + v, "O")
            else: out.append((v, "O"))
        elif k == "alt": realise(pick(v), out)
        elif k == "opt":
            if R.random() < .4: realise(pick(v), out)
        else:
            slot, f = FILL[v]
            for i, w in enumerate(f().split()):
                out.append((w, "O" if slot is None else ("B-" if i == 0 else "I-") + slot))


PRE = N.lines("""can you, can you, can you please, could you, could you please, would you, will you, will you please, i want you to, i need you to, i want to, i want to, i need to, i have to, i'd like to, i would like to
i'd like you to, let's, let me, help me, go ahead and, just, please just, can we, could we, i was wondering if you could, would you please, you need to, you have to, try to, i wanna, do me a favour and, be quick and
why don't you, can you quickly, can you just, i want jarvis to, it would be great if you could, would you be able to, you can, you should, we need to, mind if you, do you think you could, i'm gonna need you to, may you, kindly""")
EDGE = N.lines("jaldi se, jaldi, please, jarvis, hey jarvis, okay jarvis, ok jarvis, hey, okay, ok, now, so, um, uh, yeah, alright, right, hi jarvis, listen, bhai, yaar, zara, quickly, okay so, yes, accha, suno, jarvis please, okay now")
POST = N.lines("please, please, please, for me, for me, now, right now, quickly, real quick, for me please, thanks, thank you, yaar, bhai, jarvis, if you can, asap, will you, would you, na, okay, immediately, fast, for a second, for a minute, na please, real fast, once")
POLITE = N.lines("please, for me, for me please, thanks, thank you, jarvis, yaar, bhai, na")
EDGEW = {"please", "jarvis", "hey", "hi", "okay", "ok", "now", "so", "um", "uh", "yeah", "yes", "alright", "right", "listen", "bhai", "yaar", "zara", "jara", "quickly", "kindly", "accha", "suno", "thanks", "just", "na", "asap", "abhi", "jaldi", "umm", "hmm", "well", "and", "then", "also"}
NOPRE = {"let", "let's", "just", "don't", "do", "can", "could", "i", "please", "how", "on", "in", "here"}


# Things people say before the request itself. They ask for nothing on their own.
WHY = N.lines("""i'm bored, i am so bored, it's getting late, i'm getting late, i'm late, my hands are dirty, my hands are full, i'm driving, i'm cooking, i'm in the kitchen, i'm in bed, i just woke up, i'm going to sleep, i'm about to sleep, i'm heading out, i'm leaving now
i'm going out, i'm at work, i'm in the car, i'm on the bus, i have a meeting, i have nothing to do, i forgot something, i almost forgot, oh i forgot, i was thinking, okay so listen, listen to me, i need your help, i need help, help me out, quick question, one more thing, one thing
wait a second, hold on, let me think, let me see, okay let me see, alright then, that's enough for today, that's done, great, okay great, nice, perfect, cool, awesome, thanks for that, thank you, good job, good morning jarvis, good evening jarvis, are you there, are you listening
my phone is slow, i can't find it, i don't remember, i'm not sure, i'm tired, i'm hungry, i'm feeling low, i'm feeling good, it's too hot, it's cold today, it's raining, the movie is starting, the match is starting, my friend is here, my mom is calling me, everyone is sleeping, i'm studying, i'm working out, i'm at the gym
i changed my mind, you know what, as i said, like i said, before i forget, real quick, if possible, whenever you are ready, if you don't mind, i have a request""")


class Step:
    """words: [(word, tag)], need_end: how many words make it complete, lead: words in front that are not part of it."""
    __slots__ = ("intent", "words", "need_end", "lead")

    def __init__(self, intent, words, need_end, lead=0):
        self.intent, self.words, self.need_end, self.lead = intent, words, need_end, lead


def step(intent, wrap=1.0):
    s = pick(SHAPES[intent])
    ws = []
    realise(s.ast, ws)
    if intent in ("open_chat", "open_notice", "mark_read"):
        for i in range(len(ws) - 1):
            if ws[i][1].endswith("CONTACT") and ws[i + 1][1] == "O" and ws[i + 1][0] in POSS and R.random() < .75:
                ws[i] = (ws[i][0] + W("'s", "'s", "s"), ws[i][1])
    elif intent == "message" and R.random() < .05:  # "tell rahul and priya that ..."
        for i in range(len(ws) - 1):
            if ws[i][1].endswith("-CONTACT") and not ws[i + 1][1].endswith("-CONTACT"):
                ws[i + 1:i + 1] = [("and", "O")] + [(w, ("B-" if j == 0 else "I-") + "CONTACT") for j, w in enumerate(pick(N.FIRST + N.KIN).split())]
                break
    core = len(ws)
    if not s.full:
        if R.random() < .34 * wrap and ws[0][0] not in NOPRE:
            p = pick(PRE).split()
            ws[:0] = [(w, "O") for w in p]; core += len(p)
        last = ws[-1][1]
        if R.random() < .20 * wrap and not last.endswith("TEXT") and not (last.endswith("QUERY") and R.random() < .5):
            # After a question only what can't belong to it: "how to learn coding fast" is one question.
            ws += [(w, "O") for w in pick(POLITE if last.endswith("QUERY") else POST).split()]
    if R.random() < .12 * wrap:
        p = pick(EDGE).split()
        ws[:0] = [(w, "O") for w in p]; core += len(p)
    lead = 0
    if R.random() < .035 * wrap and intent not in ("none", "cancel"):
        p = pick(WHY).split()
        ws[:0] = [(w, "O") for w in p]; core += len(p); lead = len(p)
    return Step(intent, ws, core, lead)


# ------------------------------------------------------------------ many steps

JOIN = N.lines("and, and, and, and, and, then, then, then, and then, and then, and then, after that, and after that, next, also, and also, now, and now, plus, once that's done, after this, when that's done, followed by, okay now, then after that, aur, aur, phir, aur phir, uske baad, fir, and next, and finally, finally, and lastly, then please, and please")
FIRSTLY = N.lines("first, first of all, firstly, okay first, pehle, to start, start by")

LIGHTW = {  # how often an intent turns up, on top of 1
    "open": 17, "message": 9, "play": 9, "google": 7, "search": 7, "type": 8, "send": 5, "call": 6, "on": 7, "off": 7, "alarm": 5, "remind": 6, "timer": 3, "play_video": 4, "tap": 5, "navigate": 4,
    "close": 3, "home": 2, "back": 3, "volume_up": 2, "volume_down": 2, "volume_set": 3, "reply": 4, "open_chat": 6, "ask_ai": 5, "scroll_down": 2, "next": 2, "none": 6, "weather": 3, "event": 3, "nearby": 3,
    "time": 3, "status": 3, "battery": 2, "date": 1, "share": 2, "disconnect": 1, "previous": 2, "call_back": 1, "scroll_bottom": 1, "scroll_top": 1, "reject": 1, "answer": 1, "photos": 1,
    "tap_nth": 3, "note": 3, "translate": 3, "refuse": 3, "video_call": 2, "settings_page": 3, "calendar": 2, "screenshot": 1, "email": 2, "calc": 2, "define": 1, "news": 1, "show_messages": 2, "cab": 1,
    "brightness_set": 1, "resume": 1, "pause": 1, "install": 2, "enter": 1, "connect": 1, "map_search": 1, "list_add": 1, "seek_fwd": 1, "seek_back": 1, "send_photo": 1,
}
POOL = [i for i in G for _ in range(1 + LIGHTW.get(i, 0))]
CHAINPOOL = [i for i in POOL if i not in ("none", "cancel", "help", "refuse", "power_off", "restart", "again", "undo")]


def lists():
    """One verb, many things: "open whatsapp youtube and play store", "wifi aur bluetooth band karo"."""
    k = W(2, 2, 2, 3, 3, 3, 4, 4, 5)
    kind = W("open", "open", "open", "open", "on", "off", "close", "install")
    f = {"open": app, "close": app, "install": app}.get(kind, lambda: pick(N.SETTINGS))
    slot = "APP" if kind in ("open", "close", "install") else "OPT"
    items = []
    while len(items) < k:
        x = f()
        if x not in items: items.append(x)
    tag = lambda x: [(w, ("B-" if j == 0 else "I-") + slot) for j, w in enumerate(x.split())]
    steps, joins = [], []
    if R.random() < .22:  # the verb comes last
        tail = {"open": W("kholo", "khol do", "open karo", "open"), "on": W("on karo", "chalu karo", "on kar do", "on"), "off": W("band karo", "off karo", "band kar do", "off"), "close": W("band karo", "band kar do"),
                "install": W("install karo", "download karo")}[kind].split()
        for i, x in enumerate(items):
            w = tag(x) + ([(t, "O") for t in tail] if i == k - 1 else [])
            steps.append(Step(kind, w, len(w)))
        joins = [W("aur", "aur", "and", "") for _ in items[1:]]
    else:
        head = {"open": W("open", "open", "open", "open up", "launch", "start", "go to", "show me", "i want to open", "can you open", "i need", "i want", "get me"), "on": W("turn on", "switch on", "enable", "turn on the", "can you turn on", "put on"),
                "off": W("turn off", "switch off", "disable", "turn off the", "kill", "can you turn off"), "close": W("close", "close", "kill", "exit", "shut"), "install": W("install", "download", "install the")}[kind].split()
        for i, x in enumerate(items):
            w = ([(t, "O") for t in head] if i == 0 else []) + tag(x)
            steps.append(Step(kind, w, len(w)))
        style = R.random()
        if style < .45: joins = [W("", "", "", "and")] * 0 + ["" for _ in items[1:-1]] + [W("and", "and", "")]
        elif style < .75: j = W("then", "and then", "and", "next", "after that", "phir"); joins = [j for _ in items[1:]]
        else: joins = [W("", "and", "then", "also", "and then", "next") for _ in items[1:]]
    return steps, joins


def fixed(verb, thing, slot="APP"):
    """A plain "verb thing": its words and how many of them it takes."""
    lead, name = (thing.split()[:1], thing.split()[1:]) if thing.startswith("the ") else ([], thing.split())
    ws = [(w, "O") for w in verb.split() + lead] + [(w, ("B-" if j == 0 else "I-") + slot) for j, w in enumerate(name)]
    return ws, len(ws)


def scene():
    """Steps that follow from each other, the way people chain them."""
    s = []
    a = lambda i, w=.5: s.append(step(i, w))
    r = R.random()
    if r < .06:  # get an app from the store
        s.append(Step("open", *fixed(W("open", "open", "launch", "go to", "open up"), W("the play store", "play store", "play store", "playstore", "the playstore"))))
        s.append(Step("search", *fixed(W("search", "search for", "look for", "find", "search"), app() if R.random() < .6 else pick(GAMES), "QUERY")))
        if R.random() < .75: a(W("install", "install", "tap_nth", "scroll_down"))
    elif r < .30:  # ask an AI app, then something else
        st = step("open", .5)
        while not any(t.endswith("APP") for _, t in st.words): st = step("open", .5)
        s.append(st); a("type"); a("send" if R.random() < .8 else "enter")
        if R.random() < .6:
            a("open")
            if R.random() < .7: a(W("play", "play", "search", "type", "play_video"))
            if R.random() < .2: a(W("volume_up", "btn_fullscreen", "volume_set", "tap_nth"))
    elif r < .42:
        a("open"); a("search")
        if R.random() < .6: a("tap_nth")
        if R.random() < .4: a(W("scroll_down", "btn_like", "btn_subscribe", "btn_fullscreen", "tap", "btn_save", "scroll_down"))
    elif r < .56:
        a("open"); a(W("open_chat", "search", "message", "tap"))
        if R.random() < .7: a("type"); a("send")
        if R.random() < .4: a(W("home", "back", "open", "lock"))
    elif r < .64:
        if R.random() < .75: a("open")
        a(W("photo", "photo", "selfie", "video_record", "screenshot"))
        if R.random() < .6: a(W("send_photo", "send_photo", "share", "btn_edit", "open"))
    elif r < .78:
        for _ in range(W(2, 2, 3, 3, 4)): a(W("on", "off", "volume_set", "volume_up", "volume_down", "brightness_set", "brightness_down", "brightness_up", "silent", "vibrate", "alarm", "timer", "lock", "on", "off", "remind", "play", "home"))
    elif r < .86:
        a(W("open", "play", "play_video")); a(W("play", "volume_set", "volume_up", "repeat_on", "shuffle_on", "btn_fullscreen", "volume_down", "next"))
        if R.random() < .4: a(W("lock", "timer", "message", "home", "on"))
    else:
        if R.random() < .45: a(W("navigate", "navigate", "open", "play", "call", "home", "photo", "on", "off", "message", "btn_like"))
        a(W("message", "message", "message", "reply", "type", "note", "remind", "ask_ai")); a(W("call", "message", "open", "open", "play", "navigate", "remind", "alarm", "lock", "home", "on", "off", "video_call", "search"))
        if R.random() < .4: a(pick(CHAINPOOL))
    return s, None


SORRY = N.lines("no, no, no wait, wait no, no no, sorry, no sorry, sorry no, i mean, no i mean, actually, actually no, oh wait, scratch that, wait, nahi, nahi nahi, oops, no actually, not that")


def mend():
    """Someone corrects themselves: "call mom no call dad", "open claude no wait spotify"."""
    i = W("open", "open", "open", "call", "call", "message", "play", "alarm", "timer", "volume_set", "navigate", "search", "on", "off", "video_call", "open_chat", "remind")
    a, b = step(i, .3), step(i, 0)
    if i in ("open", "call", "play", "navigate") and R.random() < .35:  # only the name again
        kind = {"open": "APP", "call": "CONTACT", "play": "QUERY", "navigate": "PLACE"}[i]
        ws = [w for w in b.words if w[1].endswith(kind)]
        if ws: b = Step(i, ws, len(ws))
    out, joins = [a, b], [pick(SORRY)]
    if R.random() < .3: out.append(step(pick(CHAINPOOL), .4)); joins.append(pick(JOIN))
    return out, joins


def chain():
    r = R.random()
    if R.random() < .035: return mend()
    if r < .09: return lists()
    if r < .34: return scene()
    k = 1 if R.random() < .60 else W(2, 2, 2, 3, 3, 4, 5, 6)
    if k == 1: return [step(pick(POOL))], []
    if R.random() < .22:  # app after app after app
        return [step(pick(["open"] * 7 + CHAINPOOL), .4) for _ in range(k)], None
    return [step(pick(CHAINPOOL), .5) for _ in range(k)], None


CONTR = [("i'm", "im"), ("don't", "dont"), ("what's", "whats"), ("let's", "lets"), ("can't", "cant"), ("i'll", "ill"), ("it's", "its"), ("i'd", "id"), ("where's", "wheres"), ("how's", "hows"), ("that's", "thats")]
EXPAND = {"what's": "what is", "i'm": "i am", "i'll": "i will", "don't": "do not", "it's": "it is", "let's": "let us", "where's": "where is", "how's": "how is", "that's": "that is", "i'd": "i would"}


# Words that change nothing when they are missing from the end.
NOISE = set("app application please now for me a an the bit little lot more slightly again quickly quick real right fast slowly once further some page button icon thanks thank you jarvis yaar bhai na okay if can asap immediately second minute already".split())
WHOLE = {}  # requests without names or numbers in them that are complete as they stand


def complete(intent, kept, rest, need_end):
    """Whether the first words of a request already say everything the whole request says."""
    if len(kept) >= need_end: return True
    have = {t[2:] for _, t in kept if t != "O"}
    need = NEED.get(intent, [])
    if any(n_ not in have for n_ in need): return False
    if intent == "google" and sum(t.endswith("QUERY") for _, t in kept) < 3: return False
    # In the middle of a name or a message: the slot is there, it just goes on.
    last = kept[-1][1]
    i = 0
    if last != "O":
        while i < len(rest) and rest[i][1] == "I-" + last[2:]: i += 1
    tail = rest[i:]
    if all(t == "O" and norm(w) in NOISE for w, t in tail): return i > 0 or bool(need) or len(kept) > 1 or WHOLE.get(norm(kept[0][0])) == intent
    if have or need: return False
    return WHOLE.get(" ".join(norm(w) for w, _ in kept)) == intent


def learn_whole(n=60000):
    """Collects the requests that are complete without any name or number ("close all the apps")."""
    seen = {}
    st = R.getstate(); R.seed(11)
    for _ in range(n):
        i = pick(CHAINPOOL if R.random() < .5 else list(G))
        ws = []
        realise(pick(SHAPES[i]).ast, ws)
        if any(t != "O" for _, t in ws) or len(ws) > 9: continue
        k = " ".join(norm(w) for w, _ in ws)
        seen.setdefault(k, {}); seen[k][i] = seen[k].get(i, 0) + 1
    for k, v in seen.items(): WHOLE[k] = max(v, key=v.get)
    R.setstate(st)


def label(steps, joins, cut=False):
    """Puts the steps together: (words, seg, slot tags, step spans with their intents)."""
    ws, seg, tags, spans = [], [], [], []

    def glue(text):
        for w in text.split(): ws.append(w); seg.append(0); tags.append("O")

    if len(steps) > 1 and R.random() < .08: glue(pick(FIRSTLY))
    # Some people never say "and": one command after another, with a breath in between that no recogniser writes down.
    breathless = R.random() < .28
    for i, s in enumerate(steps):
        if i:
            if joins is not None: j = joins[i - 1]
            else:
                free = steps[i - 1].words[-1][1].endswith(("TEXT", "QUERY"))
                j = "" if R.random() < ((.45 if breathless else .06) if free else (1 if breathless else .16)) else pick(JOIN)
            glue(j)
            if R.random() < .02: glue(W("um", "uh", "no wait", "sorry", "i mean", "umm", "okay", "and uh", "uh then"))
        words_ = s.words
        intent = s.intent
        if cut and i == len(steps) - 1 and len(words_) > 1:
            # Short beginnings matter most: that is where acting too early does harm.
            k = R.randint(1, len(words_) - 1) if R.random() < .6 else R.randint(1, min(4, len(words_) - 1))
            ok = k > s.lead and complete(intent, words_[s.lead:k], words_[k:], s.need_end - s.lead)
            words_ = words_[:k]
            if not ok: intent = "more"
            else:
                whole = WHOLE.get(" ".join(norm(w) for w, _ in words_[s.lead:]))
                if whole and whole != intent and intent in ("google", "define", "ask_ai", "search", "translate"): intent = whole; words_ = [(w, "O") for w, _ in words_]
        a, b = 0, len(words_)
        if intent != "more" or b > s.lead: a = min(s.lead, b - 1)
        edge = lambda p: p[1] == "O" and norm(p[0]) in EDGEW
        if not all(edge(p) for p in words_):
            while a < b and edge(words_[a]): a += 1
            while b > a and edge(words_[b - 1]): b -= 1
        idx = []
        for k, (w, t) in enumerate(words_):
            if a <= k < b: idx.append(len(ws)); seg.append(1 if k == a else 2)
            else: seg.append(0)
            ws.append(w); tags.append(t)
        spans.append((idx, intent))
    # what a recogniser does to it
    out = []
    keep = {}
    for i, w in enumerate(ws):
        x = norm(w)
        if not x: continue
        if tags[i] == "O" and x in EXPAND and R.random() < .12: x = EXPAND[x]
        elif R.random() < .12:
            for p, q in CONTR:
                if x == p: x = q
        keep[i] = len(out)
        for j, y in enumerate(x.split()):
            out.append((y, seg[i] if j == 0 else (2 if seg[i] else 0), tags[i]))
    return [o[0] for o in out], [o[1] for o in out], [o[2] for o in out], [([keep[k] for k in ix if k in keep], it) for ix, it in spans]


def sample(cut=.42, human=.10):
    if not WHOLE: learn_whole()
    if HUMANS and R.random() < human:
        steps, joins = [pick(HUMANS)], []
        if R.random() < .25: steps.append(step(pick(CHAINPOOL), .4)); joins = None
        if R.random() < .1: steps.reverse(); joins = None
    else: steps, joins = chain()
    return label(steps, joins, R.random() < cut)


# ------------------------------------------------------------------ what real people said (MASSIVE, Amazon, CC BY 4.0)

HUMANS = []
ANN = re.compile(r"\[(\w+) : ([^\]]+)\]")


def convert(row):
    """One MASSIVE row as a Step, or None where it asks for something the phone assistant does not do."""
    it, utt = row["intent"], row["utt"]
    parts, last = [], 0
    for m in ANN.finditer(row["annot_utt"]):
        parts += [(w, None) for w in row["annot_utt"][last:m.start()].split()]
        parts += [(w, m.group(1), j) for j, w in enumerate(m.group(2).split())]
        last = m.end()
    parts += [(w, None) for w in row["annot_utt"][last:].split()]
    ws = [p[0] for p in parts]; ks = [p[1] for p in parts]
    low = " " + utt.lower() + " "

    def span(kinds, slot, tags, pre=()):
        idx = [i for i, k in enumerate(ks) if k in kinds]
        if not idx: return False
        a, b = idx[0], idx[-1]
        if any(ks[i] is None and ws[i] not in ("at", "on", "in", "the", "for", "of", "by", "and", "a", "from", "o'clock", "this", "'s") for i in range(a, b + 1)): return False
        while a and ws[a - 1] in pre: a -= 1
        for i in range(a, b + 1): tags[i] = ("B-" if i == a else "I-") + slot
        return True
    t = ["O"] * len(ws)
    timeish = ("time", "date", "timeofday", "general_frequency")
    W1 = ("at", "by", "around", "in", "on", "after")
    out = None
    if it == "alarm_set": span(timeish, "WHEN", t, W1); out = "alarm"
    elif it == "alarm_query": out = "show_alarms"
    elif it == "alarm_remove": span(timeish, "WHEN", t, W1); out = "dismiss_alarm"
    elif it == "audio_volume_up": out = "volume_up"
    elif it == "audio_volume_down": out = "volume_down"
    elif it == "audio_volume_mute": out = "mute" if " mute " in low or "off" in low else None
    elif it == "calendar_set":
        if "event_name" in ks and span(("event_name",), "TEXT", t) and (not any(k in timeish for k in ks) or span(timeish, "WHEN", t, W1)):
            out = "remind" if ("remind" in low or "reminder" in low or "alert me" in low or "notify" in low) else "event" if any(w in low for w in (" add ", " schedule ", " set ", " create ", " put ", " calendar ", " make ", " book ")) else None
    elif it == "calendar_query":
        if any(w in low for w in ("calendar", "schedule", "agenda", "meeting", "appointment", "event", "plan")): span(timeish, "WHEN", t, ("on",)); out = "calendar"
    elif it == "datetime_query":
        if "place_name" in ks or "time_zone" in ks: t = ["B-QUERY"] + ["I-QUERY"] * (len(ws) - 1); out = "google"
        elif " time" in low and "date" not in low and " day " not in low: out = "time"
        elif (" date" in low or " day " in low) and not any(k in timeish for k in ks): out = "date"
    elif it == "email_query": out = "show_messages" if ("mail" in low or "inbox" in low) else None; out and span(("person", "relation"), "CONTACT", t)
    elif it == "general_greet": out = "none"
    elif it == "music_query": out = "now_playing" if any(w in low for w in ("what song", "which song", "what's playing", "what is playing", "name of this", "song is this", "who sings this", "who is singing", "what is this song", "what's this song")) else None
    elif it == "news_query": out = "news" if ("news" in low or "headline" in low) else None; out and span(("news_topic", "media_type", "place_name"), "QUERY", t)
    elif it in ("play_music", "play_radio", "play_podcasts"):
        if " play " in low or low.startswith(" play") or " listen " in low or " put on " in low or " start " in low:
            if span(("song_name", "artist_name", "music_genre", "playlist_name", "music_descriptor", "radio_name", "podcast_name", "podcast_descriptor", "music_album"), "QUERY", t): out = "play"
            elif not any(ks): out = "resume" if it == "play_music" and "music" in low else None
    elif it == "play_audiobook": out = "resume" if ("resume" in low or "continue" in low) and "audiobook_name" not in ks else None
    elif it == "qa_definition": out = "define" if span(("definition_word",), "QUERY", t) else None
    elif it in ("qa_factoid", "qa_currency", "qa_stock", "cooking_recipe", "cooking_query", "recommendation_movies"): t = ["B-QUERY"] + ["I-QUERY"] * (len(ws) - 1); out = "google"
    elif it == "recommendation_locations":
        if ("near" in low or "close" in low or "around" in low) and span(("business_type", "food_type", "place_name"), "PLACE", t): out = "nearby"
    elif it == "transport_taxi": out = "cab"; span(("place_name",), "PLACE", t); span(("transport_agency",), "APP", t) if "PLACE" not in str(t) else None
    elif it == "transport_traffic": out = "traffic"; span(("place_name",), "PLACE", t)
    elif it == "transport_query": out = "navigate" if ("direction" in low or "how do i get" in low or "route" in low or "navigate" in low) and span(("place_name",), "PLACE", t) else None
    elif it == "weather_query": out = "weather"; span(timeish, "WHEN", t, ()); span(("place_name",), "PLACE", t)
    elif it == "lists_query": out = "show_notes" if "list" in low else None
    if out is None or not ws: return None
    return Step(out, list(zip(ws, t)), len(ws))


def load_massive(path):
    rows = [json.loads(l) for l in open(path, encoding="utf-8")]
    for r in rows:
        if r["partition"] != "train": continue
        s = convert(r)
        if s: HUMANS.append(s)
        u = r["utt"].lower()
        if 3 <= len(u.split()) <= 12 and " and " not in u and " then " not in u: HUMAN.append(u)
        if r["intent"] in ("qa_factoid", "qa_currency", "qa_stock", "cooking_recipe") and 3 <= len(u.split()) <= 14: HUMANQ.append(u)
    return rows


if __name__ == "__main__":
    import sys, time
    if len(sys.argv) > 1: load_massive(sys.argv[1])
    R.seed(5)
    t = time.time()
    for _ in range(3000): sample()
    print("one sentence takes", round((time.time() - t) / 3000 * 1e6), "us;", len(HUMANS), "real sentences")
    for _ in range(45):
        w, s, g, sp = sample()
        parts = []
        for ix, it in sp:
            sl, cur = [], None
            for k in ix:
                if g[k][0] == "B": cur = [g[k][2:], [w[k]]]; sl.append(cur)
                elif g[k][0] == "I" and cur: cur[1].append(w[k])
            parts.append(it + "(" + "; ".join(a + "=" + " ".join(b) for a, b in sl) + ")")
        print(" ".join(w), " => ", " | ".join(parts))
