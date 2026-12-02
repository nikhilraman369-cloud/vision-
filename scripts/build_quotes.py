"""Builds public/quotes.json for Kharcha from public quote collections.

Every quote keeps the author name given by its source; quotes without a named
author are dropped. Output: [[text, author, topic], ...] where topic is
"m" (money / earning / work / success) or "l" (living well / motivation).
"""
import csv, io, json, re, sys, unicodedata, collections

SRC = sys.argv[1]
OUT = sys.argv[2]

MONEY_GENRES = {"money", "finance", "business", "success", "work"}
LIFE_GENRES = {"best", "great", "good", "positive", "smile", "thankful", "motivational", "inspirational", "dreams", "attitude", "courage", "failure", "positive", "strength",
               "time", "happiness", "life", "patience", "leadership", "future", "change", "wisdom", "experience", "learning", "hope"}
MONEY_WORDS = re.compile(r"\b(money|rich|riches|wealth|wealthy|poor|poverty|save|saving|savings|spend|spending|spent|earn|earning|earned|income|invest|investing|investment|debt|budget|price|cost|buy|bought|afford|profit|business|work|working|hustle|career|job|salary|success|successful|fortune|dollar|dollars|cash|bank|economy|financial|finance|frugal|thrift|luxury|value|opportunit\w*|goal|goals|ambition|discipline|habit|habits|effort|hard work|achieve\w*|dream|dreams)\b", re.I)
LIFE_WORDS = re.compile(r"\b(life|live|living|happy|happiness|time|today|tomorrow|future|courage|fail|failure|try|start|begin|action|grow|growth|learn|chance|believe|mind|attitude|persist\w*|patience|purpose|focus|great|best|better|win|winning|strength|strong|hope|change|choice|choose|decid\w*|journey|step|progress)\b", re.I)

BAD = re.compile(r"\b(sex|sexy|sexual|kill|killed|killing|murder|rape|suicide|drunk|whisk(e)?y|beer|vodka|damn|hell|shit|fuck\w*|bitch|ass|asshole|bastard|nigg\w*|gay|lesbian|porn\w*|naked|nude|breasts?|penis|vagina|gun|guns|bomb|terror\w*|nazi|jew\w*|muslim\w*|christian\w*|hindu\w*|god|gods|lord|jesus|christ|allah|church|pray\w*|bible|satan|devil|abortion|war|wars|wife|wives|husband|divorce|women|woman|girls?|ugly|fat|stupid|idiot\w*|moron|democrat\w*|republican\w*|congress|president|politic\w*|tax|taxes|liberal\w*|conservative\w*|dead|die|dies|death|funeral|cancer|cigarette\w*|smok\w*)\b", re.I)
BAD_AUTHORS = re.compile(r"(hitler|stalin|mussolini|mao zedong|osama|unknown|anonymous|anon\b|proverb|^$)", re.I)


def clean(s):
    s = unicodedata.normalize("NFKC", s or "")
    s = s.replace("’", "'").replace("‘", "'").replace("“", '"').replace("”", '"').replace("—", "—").replace("–", "–")
    s = re.sub(r"\s+", " ", s).strip().strip('"').strip()
    return s


def clean_author(a):
    a = clean(a)
    a = re.sub(r",\s*(type:|source:).*$", "", a, flags=re.I)
    a = a.split(",")[0].strip() if len(a) > 40 else a
    return a


M_STRONG = re.compile(r"\b(money|rich|riches|richest|wealth|wealthy|poor|poverty|save|saves|saving|savings|saved|spend|spending|spent|spends|earn|earns|earning|earned|income|invest\w*|debt|debts|budget|afford|profit|fortune|frugal\w*|thrift\w*|millionaire|billionaire|cash|salary|wages|penny|pennies|rupee\w*|dollar\w*|bank|financ\w*|economy|economic\w*|luxury|price|cost|buy|buying|value|worth|abundance|prosper\w*|business|entrepreneur\w*|customer\w*)\b", re.I)
M_DRIVE = re.compile(r"\b(success|successful|succeed\w*|work|works|working|hard work|effort|discipline\w*|habit\w*|goal\w*|dream\w*|achiev\w*|persist\w*|persever\w*|fail\w*|opportunit\w*|ambition\w*|hustle|focus\w*|action|act|start|begin|progress|determination|determined|commit\w*|excellen\w*|winner\w*|win|winning|results?|productiv\w*|patience|patient|consisten\w*|grit|courage|confiden\w*|believe|possible|impossible|potential|purpose|vision|future|tomorrow|today|time|opportunity|chance|risk\w*|decision\w*|choice\w*|choose|grow|growth|learn\w*|improve\w*|better|best|great|greatness)\b", re.I)
M_LIFE = re.compile(r"\b(life|live|living|lives|happy|happiness|joy|content\w*|enough|simple|simplicity|gratitude|grateful|peace|freedom|free|enjoy\w*|moment|present|meaning\w*)\b", re.I)
OFF_TOPIC = re.compile(r"\b(bush|obama|clinton|reagan|nixon|kennedy|leper\w*|art|arts|artist\w*|museum\w*|universit\w*|tenure|professor\w*|presiden\w*|america\w*|nobel|washington|senat\w*|ceo|ceos|shareholder\w*|wall street|stock market|oil|energy|healthcare|insurance|welfare|minister\w*|parliament|union\w*|climate|planet|nation|national|country|countries|government|organization|organisation|internet|computer\w*|technology|science|scientist\w*|movie\w*|film\w*|actor|actress|album|song\w*|music|band|football|baseball|basketball|hockey|golf|wrestl\w*|team|teams|coach|fans?|season|league|election\w*|vote\w*|law|laws|lawyer\w*|doctor\w*|hospital|patients?|school|students?|teacher\w*|church|soldiers?|army|military|police|crime\w*|criminal\w*|prison|drug\w*|alcohol|gemini|zodiac|cats?|dogs?|horse\w*|novel\w*|poem\w*|poet\w*|writer\w*|writing|book\w*|newspaper\w*|journalis\w*|media|television|tv|hollywood|broadway|theatre|theater|stage|audience|show business|fashion|marriage|married|kids?|children|child|son|daughter|mother|father|mom|dad|baby)\b", re.I)
SHADY = re.compile(r"(weinstein|cosby|o\.?\s?j\.? simpson|r\. kelly|epstein|manson|madoff|trump|bin laden|saddam|pol pot|kim jong|gaddafi|qaddafi|ted bundy|charles ponzi|martha stewart)", re.I)


def relevance(text):
    m = len(M_STRONG.findall(text))
    d = len(M_DRIVE.findall(text))
    l = len(M_LIFE.findall(text))
    return m * 3 + d * 1.5 + l


def ok(text, author):
    if SHADY.search(author) or OFF_TOPIC.search(text):
        return False
    if re.match(r"^(I|I'm|I've|I'd|I'll|My|We're|We've|When I|As a)\b", text) and relevance(text) < 6:
        return False
    if relevance(text) < 2.5:
        return False
    if not (24 <= len(text) <= 190):
        return False
    if BAD_AUTHORS.search(author) or len(author) > 40 or not re.search(r"[A-Za-z]", author):
        return False
    if BAD.search(text):
        return False
    if not text[0].isupper() and not text[0] in "'\"":
        return False
    if text.count('"') % 2 or re.search(r"[<>{}\\|@#]|http", text):
        return False
    if "?" in text and text.count("?") > 1:
        return False
    return True


def key(text):
    return re.sub(r"[^a-z0-9]", "", text.lower())[:80]


def read(path):
    raw = open(path, "rb").read()
    for enc in ("utf-8-sig", "cp1252", "latin-1"):
        try:
            return raw.decode(enc)
        except UnicodeDecodeError:
            pass


out, seen = [], set()
stats = collections.Counter()


def add(text, author, topic, src):
    text, author = clean(text), clean_author(author)
    if not text.endswith((".", "!", "?", '"', "'")):
        text += "."
    if not ok(text, author):
        stats["rejected"] += 1
        return
    k = key(text)
    if k in seen:
        stats["dupe"] += 1
        return
    seen.add(k)
    out.append([text, author, "m" if M_STRONG.search(text) else topic])
    stats[src] += 1


# 1. large collection with genres
rows = list(csv.reader(io.StringIO(read(f"{SRC}/akhiltak.csv")), delimiter=";"))[1:]
for r in rows:
    if len(r) < 3:
        continue
    q, a, g = r[0], r[1], r[2].strip().lower()
    if g in MONEY_GENRES:
        add(q, a, "m", "akhiltak")
    elif g in LIFE_GENRES and (MONEY_WORDS.search(q) or LIFE_WORDS.search(q)):
        add(q, a, "m" if MONEY_WORDS.search(q) else "l", "akhiltak")

# 2. other collections, kept when on topic
def topical(q):
    return "m" if MONEY_WORDS.search(q) else "l" if LIFE_WORDS.search(q) else None

for x in json.loads(read(f"{SRC}/quotable.json")):
    t = topical(x["content"])
    tags = {s.lower() for s in x.get("tags", [])}
    if t or tags & {"success", "business", "motivational", "inspirational", "life", "wisdom", "happiness", "work"}:
        add(x["content"], x["author"], t or "l", "quotable")
for x in json.loads(read(f"{SRC}/jamesft.json")):
    t = topical(x["quoteText"])
    if t:
        add(x["quoteText"], x["quoteAuthor"], t, "jamesft")
for x in json.loads(read(f"{SRC}/dwyl.json")):
    t = topical(x["text"])
    if t:
        add(x["text"], x["author"], t, "dwyl")
for x in json.loads(read(f"{SRC}/vinit.json")):
    add(x["text"], x["from"], topical(x["text"]) or "l", "vinit")
for x in json.loads(read(f"{SRC}/atag.json")):
    add(x["quote"], x["author"], topical(x["quote"]) or "l", "atag")

json.dump(out, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
print(len(out), "quotes;", collections.Counter(t for _, _, t in out), dict(stats))
print("authors:", len({a for _, a, _ in out}))
