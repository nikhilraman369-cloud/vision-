"""Reads the model's output back into steps, and scores it against the exam."""
import re
from grammar import INTENTS, SLOTS, NEED
from data import TAGS, norm

MORE = INTENTS.index("more")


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
        out.append((INTENTS[order[0]], [(k, " ".join(w)) for k, w, _ in found], logits))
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
