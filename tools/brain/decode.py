"""Reads the model's output back into steps, and scores it against the exam."""
import re
import numpy as np
from grammar import INTENTS, SLOTS, NEED
from data import TAGS, norm

MORE = INTENTS.index("more")
# What an intent makes no sense without, where that is exactly one thing ("open" what?).
ONE = {k: v[0] for k, v in NEED.items() if len(v) == 1}
HINT = .12
PLACES = {"in", "on", "from", "inside", "using", "with", "via", "through", "of"}
EACH = {"open", "close", "install", "update", "uninstall", "on", "off", "toggle"}  # said in rows without their verb


def likeliest(slot, ix, kind):
    """"open" has to open something: the words most likely to be it, when none was marked for sure. The same as Mind.kt."""
    b, i = TAGS.index("B-" + kind), TAGS.index("I-" + kind)
    def chance(w):
        e = np.exp(slot[w] - slot[w].max()); return (e[b] + e[i]) / e.sum()
    c = [chance(w) for w in ix]
    a = int(np.argmax(c))
    if c[a] < HINT: return None
    z = a + 1
    while a > 0 and ix[a - 1] == ix[a] - 1 and c[a - 1] >= HINT: a -= 1
    while z < len(ix) and ix[z] == ix[z - 1] + 1 and c[z] >= HINT: z += 1
    return ix[a], ix[z - 1]


def steps(words, seg, slot, intent, final=True):
    """seg [W,3], slot [W,tags], intent [W,intents] as arrays → [(intent, [(slot, words)], score)]"""
    s = seg.argmax(-1).tolist(); g = slot.argmax(-1).tolist()
    groups = []
    for i, k in enumerate(s):
        if k == 1 or (k == 2 and not groups): groups.append([i])
        elif k == 2: groups[-1].append(i)
    out = []
    for ix in groups:
        logits = intent[ix].mean(0)
        found = []
        for i in ix:
            t = TAGS[g[i]]
            if t == "O": continue
            kind = t[2:]
            # the same as Mind.kt: pieces of one kind next to each other are one thing
            if found and found[-1][0] == kind and i - found[-1][2] <= (2 if kind in ("TEXT", "QUERY", "WHEN", "DUR") else 1):
                found[-1][1] += words[found[-1][2] + 1:i + 1]; found[-1][2] = i
            else: found.append([kind, [words[i]], i])
        order = (-logits).argsort().tolist()
        if final: order = [k for k in order if k != MORE]
        intent_ = INTENTS[order[0]]
        need = ONE.get(intent_)
        if need and all(f[0] != need for f in found):
            hit = likeliest(slot, ix, need)
            if hit: found.append([need, words[hit[0]:hit[1] + 1], hit[1]])
        things = [f for f in found if f[0] == need]
        if len(things) > 1 and intent_ in EACH and not any(words[t[2] - len(t[1])] in PLACES for t in things[1:]):
            # "open WhatsApp open YouTube open Play Store" in one breath: one step for each
            for n, t in enumerate(things):
                lo = things[n - 1][2] if n else -1; hi = t[2] if n < len(things) - 1 else 10 ** 6
                out.append((intent_, [(k, " ".join(w)) for k, w, e in found if lo < e <= hi], logits))
        else: out.append((intent_, [(k, " ".join(w)) for k, w, _ in found], logits))
    return out


LEAD = {"the", "a", "an", "my", "some", "any", "that", "this"}
TLEAD = LEAD | {"at", "on", "in", "by", "for", "around", "to", "after", "about"}


def tidy(kind, text):
    ws = [norm(w) for w in text.split()]
    lead = TLEAD if kind in ("WHEN", "DUR") else LEAD
    while len(ws) > 1 and ws[0] in lead: ws = ws[1:]
    if kind == "CONTACT": ws = [re.sub(r"'s$", "", w) for w in ws]
    return " ".join(ws)


SAME = {("photos", ()): ("open", (("APP", "gallery"),)), ("open", (("APP", "photos"),)): ("open", (("APP", "gallery"),))}


def canon(st):
    k = (st[0], tuple(sorted((a, tidy(a, b)) for a, b in st[1])))
    if k in (("back", (("NUM", "one"),)), ("back", (("NUM", "1"),)), ("back", (("NUM", "once"),))): return ("back", ())
    return SAME.get(k, k)


def read_exam(path):
    out = []
    for line in open(path, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"): continue
        u, want = line.split("=>", 1)
        st = []
        for part in want.split("|"):
            m = re.match(r"(\w+)\((.*)\)$", part.strip())
            assert m, line
            st.append((m.group(1), [tuple(x.strip() for x in s.split("=", 1)) for s in m.group(2).split(";") if s.strip()]))
        out.append((u.strip(), st))
    return out


def show(st): return " | ".join(f"{i}({'; '.join(a + '=' + b for a, b in s)})" for i, s, *_ in st)
