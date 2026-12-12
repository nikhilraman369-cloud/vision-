#!/usr/bin/env python3
"""Builds docs/Jarvis-Phrasebook.pdf, the printable list of everything Jarvis understands.

Every phrase in the book comes from core/build/phrasebook.json, which the core tests write after
checking that each phrase is understood as its own command:

    PHRASEBOOK_EXPORT=1 ./gradlew :core:test --tests "ai.nexus.core.PhrasebookExport"
    python3 tools/phrasebook/make.py

Needs Node with Playwright (Chromium) and poppler's pdftotext. The book is printed twice: the
first print finds the page each section starts on, the second fills in the contents page.
"""
import datetime
import html
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
DATA = os.path.join(ROOT, "core", "build", "phrasebook.json")
BUILD = os.path.join(HERE, "build")
OUT = os.path.join(ROOT, "docs", "Jarvis-Phrasebook.pdf")

COLORS = {
    "APPS": "#3DDCFF", "SCREEN": "#A594FF", "CALLS": "#3DEBA0", "MESSAGES": "#5EB6FF", "MEDIA": "#FF7EB3",
    "CAMERA": "#FFB067", "SETTINGS": "#62E3C8", "CLOCK": "#FFCC5C", "MAPS": "#FF7A6E", "WEB": "#B7E36A",
    "TOOLS": "#E3C493", "INFO": "#A8B3C2", "META": "#3DDCFF",
}
GLYPH = {"APPS": "grid", "SCREEN": "cursor", "CALLS": "phone", "MESSAGES": "chat", "MEDIA": "music", "CAMERA": "camera",
         "SETTINGS": "toggle", "CLOCK": "alarm", "MAPS": "pin", "WEB": "search", "TOOLS": "note", "INFO": "info", "META": "spark"}

# Line icons on a 24-unit grid, drawn like the app's own.
ICONS = {
    "grid": '<rect x="3.5" y="3.5" width="7" height="7" rx="2"/><rect x="13.5" y="3.5" width="7" height="7" rx="2"/>'
            '<rect x="3.5" y="13.5" width="7" height="7" rx="2"/><rect x="13.5" y="13.5" width="7" height="7" rx="2"/>',
    "cursor": '<path d="M6 3.5l12.5 7.2-5.6 1.6-2.4 5.6z"/><path d="M13 12.5l4.5 6"/>',
    "phone": '<path d="M6.5 3.5h3l1.6 4.4-2.2 1.4a11 11 0 0 0 5.8 5.8l1.4-2.2 4.4 1.6v3a2 2 0 0 1-2 2A15.5 15.5 0 0 1 4.5 5.5a2 2 0 0 1 2-2z"/>',
    "chat": '<path d="M6 4.5h12a2.5 2.5 0 0 1 2.5 2.5v8a2.5 2.5 0 0 1-2.5 2.5h-7.5l-5 3.5v-14a2.5 2.5 0 0 1 .5-2.5z"/><path d="M8.5 9.5h7M8.5 13h4.5"/>',
    "music": '<path d="M9 17.5V5.5l11-2v12"/><circle cx="6.5" cy="17.5" r="2.7"/><circle cx="17.3" cy="15.5" r="2.7"/>',
    "camera": '<rect x="3" y="7" width="18" height="13" rx="3"/><path d="M8.5 7l1.6-2.6h3.8L15.5 7"/><circle cx="12" cy="13.5" r="3.5"/>',
    "toggle": '<rect x="2.5" y="7" width="19" height="10" rx="5"/><circle cx="16.5" cy="12" r="2.8"/>',
    "alarm": '<circle cx="12" cy="13" r="7.5"/><path d="M12 9.5V13l2.5 2"/><path d="M4 5.5l3-2.5M20 5.5l-3-2.5"/>',
    "pin": '<path d="M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21z"/><circle cx="12" cy="9.5" r="2.5"/>',
    "search": '<circle cx="10.5" cy="10.5" r="6.5"/><path d="M15.5 15.5l5 5"/>',
    "note": '<rect x="5" y="3" width="14" height="18" rx="2.5"/><path d="M8.5 8h7M8.5 12h7M8.5 16h4"/>',
    "info": '<circle cx="12" cy="12" r="8.5"/><path d="M12 11v5.5"/><path d="M12 7.6v.2"/>',
    "spark": '<path d="M12 3.5l1.9 5.6 5.6 1.9-5.6 1.9L12 18.5l-1.9-5.6L4.5 11l5.6-1.9z"/><path d="M18.5 16.5l.7 2 2 .7-2 .7-.7 2-.7-2-2-.7 2-.7z"/>',
    "bubble": '<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3.2"/>',
    "keys": '<rect x="5.5" y="2.5" width="11" height="19" rx="2.5"/><path d="M19.5 6v3.2M19.5 11.3v3.2"/>',
    "earbuds": '<path d="M7 4.5a3.2 3.2 0 0 1 3.2 3.2V9a3.2 3.2 0 0 1-3.2 3.2V19.5"/><path d="M17 4.5a3.2 3.2 0 0 0-3.2 3.2V9a3.2 3.2 0 0 0 3.2 3.2V19.5"/>',
    "pocket": '<path d="M4.5 4.5h15V12a7.5 7.5 0 0 1-15 0z"/><path d="M4.5 8.5h15"/>',
    "tile": '<rect x="2.5" y="6.5" width="19" height="11" rx="5.5"/><circle cx="8" cy="12" r="2.4"/><path d="M13 12h5"/>',
    "shortcut": '<rect x="4" y="4" width="16" height="16" rx="4.5"/><path d="M10 14l4-4M10.5 10H14v3.5"/>',
    "bell": '<path d="M6 16.5V11a6 6 0 0 1 12 0v5.5l1.8 1.8H4.2z"/><path d="M10 20.5a2 2 0 0 0 4 0"/>',
}


def icon(kind):
    return ('<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" '
            'stroke-linejoin="round">' + ICONS[kind] + '</svg>')


def cap(s):
    return s[:1].upper() + s[1:]


def nice(s):
    """A list name as it's written: capital first, and "Meta AI" rather than "Meta ai"."""
    return re.sub(r"\bai\b", "AI", cap(s))


def esc(s):
    return html.escape(s, quote=False)


def marked(text):
    """A phrase with the words you change (written ⟦like this⟧ in the data) highlighted."""
    out = []
    for i, part in enumerate(re.split(r"[⟦⟧]", text)):
        out.append(f'<span class="s">{esc(part)}</span>' if i % 2 else esc(part))
    return "".join(out)


def plain(text):
    return re.sub(r"[⟦⟧]", "", text)


def pill(item, cls=""):
    c = "p" + (" " + cls if cls else "") + (" hi" if item.get("hinglish") else "")
    return f'<span class="{c}">{marked(item["text"])}</span>'


# ---------------------------------------------------------------- patterns

class Pattern:
    """Reads a template as printed by the engine: (a / b) is one of, [a / b] is optional, ‹slot› is yours."""

    def __init__(self, avoid, display):
        self.avoid, self.display = avoid, display

    def tidy(self, text, max_alts=6):
        toks = re.findall(r"‹[^›]*›|[()\[\]/]|[^\s()\[\]/‹]+", text)
        seq, _ = self._seq(toks, 0)
        return self._render(seq, max_alts)

    def _seq(self, toks, i):
        items = []
        while i < len(toks) and toks[i] not in (")", "]", "/"):
            t = toks[i]
            if t in ("(", "["):
                alts, i = [], i + 1
                while True:
                    s, i = self._seq(toks, i)
                    alts.append(s)
                    if i >= len(toks):
                        break
                    t2 = toks[i]
                    i += 1
                    if t2 != "/":
                        break
                items.append(("opt" if t == "[" else "one", alts))
            else:
                items.append(("w", t))
                i += 1
        return items, i

    def _words(self, seq):
        for kind, v in seq:
            if kind == "w":
                yield v
            else:
                for a in v:
                    yield from self._words(a)

    def _render(self, seq, max_alts):
        parts = []
        for kind, v in seq:
            if kind == "w":
                if v.startswith("‹"):
                    parts.append(f'<span class="s">{esc(v)}</span>')
                else:
                    parts.append(esc(self.display.get(v, v)))
                continue
            alts = [a for a in v if not any(w.lower() in self.avoid for w in self._words(a))] or v
            shown = [self._render(a, max_alts) for a in alts[:max_alts]]
            if len(alts) > max_alts:
                shown.append("…")
            if kind == "one" and len(shown) == 1:
                parts.append(shown[0])
            else:
                o, c = ("(", ")") if kind == "one" else ("[", "]")
                parts.append(o + " / ".join(shown) + c)
        return " ".join(p for p in parts if p)


# ---------------------------------------------------------------- the book

EVERYDAY = [
    ("Open and move", "APPS", ["open YouTube", "go back", "go home", "close all apps", "take a screenshot"]),
    ("On the screen", "SCREEN", ["scroll down", "tap Settings", "tap the first one", "type hello how are you", "send it"]),
    ("Calls", "CALLS", ["call Mom", "WhatsApp call Rahul", "answer the call", "hang up", "turn on speaker"]),
    ("Messages", "MESSAGES", ["message Rahul I'm on my way", "reply I'm busy", "Rahul ko message karo ki main aa raha hoon",
                              "send the last photo to Mom", "send my location to Dad"]),
    ("Music", "MEDIA", ["play Kesariya", "play lofi on Spotify", "pause", "next song", "volume up"]),
    ("Settings", "SETTINGS", ["turn on Wi-Fi", "put the phone on vibrate", "brightness up", "connect my earbuds", "open battery settings"]),
    ("Time", "CLOCK", ["set an alarm for 7 am", "set a timer for 10 minutes", "remind me to call Mom at 6 pm", "snooze", "what do I have today"]),
    ("Find and ask", "WEB", ["navigate to Connaught Place", "restaurants near me", "what's the weather", "what is 25 times 4",
                             "translate good morning to Hindi"]),
]

KINDS = [
    ("SETTING", "Switches", "turn on / turn off / is it on"),
    ("PAGE", "Settings pages", "open … settings"),
    ("BUTTON", "Buttons on screen", "like, subscribe, follow, save…"),
    ("MSGAPP", "Message apps", "message Rahul on …"),
    ("MUSICAPP", "Music apps", "play … on …"),
    ("SITE", "Sites and apps to search", "search … on …"),
    ("AI", "Assistants", "ask … to …"),
    ("LANG", "Languages", "translate … to …"),
    ("RINGER", "Sound modes", "put the phone on …"),
    ("STREAM", "Volume types", "turn up the … volume"),
    ("TRAVEL", "Ways to travel", "navigate to … by …"),
]

WAYS = [
    ("bubble", "The bubble", "Tap it, talk, tap again. Drag it anywhere along the edge.",
     "Settings → Bubble: rest as a handle, a dot or an orb; size; side."),
    ("keys", "Volume up + down", "Press both volume buttons together while the screen is on.",
     "Settings → Shortcuts → Volume up + down."),
    ("earbuds", "Earbuds button", "Hold your earbud button and talk. The phone stays in your pocket; Jarvis stops when you pause.",
     "Home → Do more → Earbuds button. If asked, pick Jarvis → Always."),
    ("pocket", "Pocket shortcut", "Screen off, music playing: volume up, down, up. Listens through your earbuds.",
     "Settings → Shortcuts → Pocket shortcut."),
    ("tile", "Quick Settings tile", "Swipe down twice and tap Jarvis.",
     "Add it once: the pencil in Quick Settings, then drag Jarvis in."),
    ("shortcut", "Home-screen shortcut", "Long-press the Jarvis icon, then Talk to Jarvis.",
     "Drag Talk to Jarvis onto the home screen for its own icon."),
    ("bell", "Notification", "Tap Talk on Jarvis's quiet notification.",
     "Settings → Shortcuts → Keep Jarvis ready."),
]

FEEL = [
    ("m", 1, "One tap", "Listening. Say it."),
    ("s", 2, "Two light taps", "Got it. Working on it."),
    ("s", 1, "One soft tick", "A countdown started, or there are choices to pick from."),
    ("l", 2, "Two pulses", "Done."),
    ("l", 3, "Three strong buzzes", "Couldn't do it. The card says why."),
]

STATES = [
    ("#3DDCFF", "Listening", "Your words appear as you speak. <span class='chipx'>Done</span> runs it, <span class='chipx'>Cancel</span> drops it."),
    ("#3DDCFF", "Working", "What Jarvis is doing right now. <span class='chipx'>Stop</span> halts it."),
    ("#FFC857", "Going ahead in 3", "Calls and sends wait a moment. <span class='chipx'>Do it now</span> skips the wait, <span class='chipx'>Cancel</span> stops it."),
    ("#FFC857", "Which one?", "Two contacts or apps match: tap the right one. Up to six choices."),
    ("#3DFFA8", "Done / Answer", "What happened, or the answer (time, battery, maths…). <span class='chipx'>Undo</span> appears when it can be undone."),
    ("#FF5C7A", "Couldn't do it", "What went wrong and what to try instead."),
]

PREFS = [
    ("Countdown before sending", "Off · 2 · 3 · 5 s"),
    ("Messages go by", "WhatsApp · SMS"),
    ("Music app", "Auto, or your pick"),
    ("Come back after sending", "On · Off"),
    ("Earbuds microphone", "Auto · Always · Never"),
    ("Accent", "India · US · UK"),
    ("Stop after silence", "5 · 8 · 12 · 20 s"),
    ("Bubble at rest", "Handle · Dot · Orb"),
]

HABITS = [
    ("Start with the action.", "call, open, play, turn on, set, send. The verb tells Jarvis which command you mean.",
     ["call Mom", "open battery settings"]),
    ("Name the app last.", "Say what you want, then where.", ["play lofi on Spotify", "search for headphones on Amazon"]),
    ("Say what you see.", "Jarvis reads the screen: say a word on it, or its position. For anything without words, "
     "show numbers, then tap a number.", ["tap Downloads", "tap the first one", "show numbers", "tap 5"]),
    ("Two at once? Join with “and”.", "Jarvis does them one after the other.", ["turn on Wi-Fi and open YouTube", "call Mom and turn on speaker"]),
    ("Fix it in a word.", "Undo puts back toggles, volume, brightness and sound mode. Again repeats the last command.",
     ["undo", "again", "cancel"]),
]

# Phrases in the habits that aren't in the exported list (two commands joined by "and", or a word read off the
# screen). Each was run through the engine with ProbeTest; recheck them there after changing the grammar.
HAND_CHECKED = ["turn on Wi-Fi and open YouTube", "call Mom and turn on speaker", "tap ⟦Downloads⟧", "tap ⟦5⟧"]

LIMITS = [
    ("Locked phone", "Replying to a message notification works locked. Tapping and opening apps need the phone unlocked: make your "
     "earbuds a Smart Lock trusted device and Jarvis unlocks at once, otherwise Android asks for your PIN. Jarvis never sees it."),
    ("Pocket shortcut", "Works while music is playing: that's when Android passes the volume keys to apps with the screen off."),
    ("Volume up + down", "Works with the screen on. In your pocket, use the earbuds button or the pocket shortcut."),
    ("Phone control switch", "Android hides it for apps installed from a file. Open App info, tap the three-dot menu → Allow restricted settings, then switch it on."),
    ("Alarms far ahead", "Alarms more than a day away are saved as reminders."),
    ("Cabs", "Jarvis opens the cab app with your destination. You confirm the ride yourself."),
    ("Rotate", "Needs the System settings switch (Home → Do more)."),
    ("Not yet", "Playback speed, closing browser tabs and posting a status. Jarvis will tap through the screen if you say each step."),
]


class Book:
    def __init__(self, data):
        self.data = data
        self.pattern = Pattern(set(data.get("avoid", [])), data.get("display", {}))
        self.refuse = None
        self.cats = []
        for c in data["categories"]:
            entries = []
            for e in c["entries"]:
                if e["act"] == "REFUSE":
                    self.refuse = e
                else:
                    entries.append(e)
            self.cats.append(dict(c, entries=entries))
        self.commands = sum(len(c["entries"]) for c in self.cats)
        self.phrases = sum(len(e["examples"]) + len(e["more"]) for c in self.cats for e in c["entries"])
        self.hinglish = sum(1 for c in self.cats for e in c["entries"] for x in e["examples"] + e["more"] if x["hinglish"])
        self.lookup = {}
        for c in self.cats:
            for e in c["entries"]:
                for x in e["examples"] + e["more"]:
                    self.lookup.setdefault(plain(x["text"]).lower(), x)

    def find(self, text):
        x = self.lookup.get(text.lower())
        if x is None:
            sys.exit(f"make.py: \"{text}\" is not one of the checked phrases; pick one from phrasebook.json")
        return x

    # ------------------------------------------------------------ pages

    def cover(self):
        return f"""
<section class="cover">
  <div class="brand"><span class="word">JARVIS</span><span class="ver">VERSION 6</span></div>
  <div class="orbwrap"><div class="halo"></div><div class="ring r3"></div><div class="ring r2"></div><div class="ring r1"></div><div class="orb"></div></div>
  <div class="titles">
    <h1>Phrasebook</h1>
    <p class="lede">Every command Jarvis knows, with <b>{self.phrases:,} ways to say them</b>. Each one checked against the app itself.</p>
  </div>
  <div class="stats">
    <div class="stat"><div class="v">{self.commands}</div><div class="k">commands</div></div>
    <div class="stat"><div class="v">{len(self.cats)}</div><div class="k">groups</div></div>
    <div class="stat"><div class="v">{self.phrases:,}</div><div class="k">phrases</div></div>
  </div>
  <div class="rhythm">TAP<i>•</i>TALK<i>•</i>TAP</div>
</section>"""

    def how(self):
        feel = "".join(
            f'<div class="row"><div class="dots">{"".join(f"<span class={chr(34)}{size}{chr(34)}></span>" for _ in range(n))}</div>'
            f'<div><div class="what">{esc(what)}</div><div class="how">{esc(how)}</div></div></div>'
            for size, n, what, how in FEEL)
        return f"""
<section class="page">
  <div class="eyebrow">Start here</div>
  <h2>How it works</h2>
  <p class="lead">No wake word, no voice. Tap, talk, and Jarvis does it on your phone. When it's done, you feel it.</p>
  <div class="card steps">
    <div class="step"><div class="num">1</div><div><div class="t">Tap</div><div class="d">Tap the bubble on the edge of your screen, or use any shortcut on the next page.</div></div></div>
    <div class="step"><div class="num">2</div><div><div class="t">Talk</div><div class="d">Say it the way you'd tell a friend. English or Hinglish, short or long.</div></div></div>
    <div class="step"><div class="num">3</div><div><div class="t">Tap</div><div class="d">Tap the bubble again when you're done. With earbuds or in your pocket, just pause.</div></div></div>
  </div>
  <h3>Feel it, don't look</h3>
  <div class="card feel">{feel}</div>
  <div class="note" style="margin-top:12px"><b>Calls and messages wait 3 seconds</b> before they go. Tap the bubble to cancel. Change the wait in Settings → Doing things.</div>
</section>"""

    def ways(self):
        rows = "".join(
            f'<div class="way"><div class="icon">{icon(g)}</div><div><div class="t">{esc(t)}</div><div class="d">{esc(d)}</div>'
            f'<div class="on">{esc(on)}</div></div></div>' for g, t, d, on in WAYS)
        return f"""
<section class="page">
  <div class="eyebrow">Seven ways in</div>
  <h2>Start from anywhere</h2>
  <p class="lead">Any of these starts listening. Use whichever is closest.</p>
  <div class="card ways" style="margin-top:12px">{rows}</div>
</section>"""

    def screen(self):
        states = "".join(
            f'<div class="st"><div class="dot" style="background:{col}"></div><div><div class="lbl" style="color:{col}">{esc(lbl)}</div>'
            f'<div class="d">{d}</div></div></div>' for col, lbl, d in STATES)
        prefs = "".join(f'<div class="pr"><span class="k">{esc(k)}</span><span class="v">{esc(v)}</span></div>' for k, v in PREFS)
        return f"""
<section class="page">
  <div class="eyebrow">On screen</div>
  <h2>What you'll see</h2>
  <p class="lead">A small card floats over whatever you're doing. Its dot tells you where things are.</p>
  <div class="card states" style="margin-top:12px">{states}</div>
  <h3>Make it yours</h3>
  <div class="card prefs">{prefs}</div>
</section>"""

    def habits(self):
        for t in HAND_CHECKED:
            self.lookup.setdefault(plain(t).lower(), {"text": t, "hinglish": False})
        rows = []
        for i, (t, d, says) in enumerate(HABITS, 1):
            pills = " ".join(pill(self.find(s)) for s in says)
            rows.append(f'<div class="habit keep"><div class="n">{i}</div><div><div class="t">{esc(t)}</div><div class="d">{esc(d)}</div>'
                        f'<div class="ex" style="display:flex;flex-wrap:wrap;gap:4px;margin-top:7px">{pills}</div></div></div>')
        return f"""
<section class="page">
  <div class="eyebrow">Five habits</div>
  <h2>Talk like this</h2>
  <p class="lead">No exact words needed. These habits make almost anything work first time.</p>
  <div class="card" style="margin-top:12px; padding-top:4px; padding-bottom:4px">{"".join(rows)}</div>
  <div class="note" style="margin-top:12px"><b>Hinglish works too</b>, marked with an amber dot in this book: <span class="p hi">Papa ko call karo</span> <span class="p hi">gaana band karo</span></div>
</section>"""

    def everyday(self):
        groups = []
        for title, key, says in EVERYDAY:
            pills = "".join(pill(self.find(s)) for s in says)
            groups.append(f'<div class="dgroup" style="--c:{COLORS[key]}"><div class="h"><i></i>{esc(title)}</div><div class="l">{pills}</div></div>')
        half = len(groups) // 2
        return f"""
<section class="page" id="everyday">
  <div class="eyebrow">If you learn nothing else</div>
  <h2>The everyday 40</h2>
  <p class="lead">Forty phrases for most of a normal day. <b>Coloured words</b> are yours to change.</p>
  {"".join(groups[:half])}
</section>
<section class="page">
  <div class="eyebrow">The everyday 40</div>
  <h2>And the rest of your day</h2>
  <p class="lead">Music, switches, time and answers.</p>
  {"".join(groups[half:])}
</section>"""

    def contents(self, pages):
        def pg(key):
            return str(pages.get(key, "")) if pages else ""

        rows = [f'<a href="#everyday"><span class="sw" style="background:rgba(61,220,255,.12);color:#3DDCFF">{icon("spark")}</span>'
                f'<span class="nm">The everyday 40</span><span class="pg">{pg("everyday")}</span></a>']
        for c in self.cats:
            col = COLORS[c["key"]]
            rows.append(f'<a href="#sec-{c["key"]}"><span class="sw" style="background:{col}22;color:{col}">{icon(GLYPH[c["key"]])}</span>'
                        f'<span class="nm">{esc(c["title"])}</span><span class="pg">{pg(c["key"])}</span></a>')
        rows.append(f'<a href="#names"><span class="sw" style="background:rgba(152,162,179,.14);color:#98A2B3">{icon("note")}</span>'
                    f'<span class="nm">Names for things</span><span class="pg">{pg("names")}</span></a>')
        rows.append(f'<a href="#limits"><span class="sw" style="background:rgba(255,200,87,.14);color:#FFC857">{icon("info")}</span>'
                    f'<span class="nm">Never, and good to know</span><span class="pg">{pg("limits")}</span></a>')
        sample = {"text": "call ⟦Mom⟧", "hinglish": False}
        return f"""
<section class="page">
  <div class="eyebrow">Contents</div>
  <h2>Find a command</h2>
  <div class="card toc">{"".join(rows)}</div>
  <div class="legend">
    <div class="row">{pill(sample)}<span>Coloured words: put in your own.</span></div>
    <div class="row"><span class="p hi">Papa ko call karo</span><span>Amber dot: Hinglish.</span></div>
    <div class="row"><span class="p more">ring Mom</span><span>Outlined: more ways that work.</span></div>
  </div>
</section>"""

    def section(self, c, marks):
        col = COLORS[c["key"]]
        n_ph = sum(len(e["examples"]) + len(e["more"]) for e in c["entries"])
        cards = []
        for e in c["entries"]:
            n = len(e["examples"]) + len(e["more"])
            pat = self.pattern.tidy(e["patterns"][0]) if e["patterns"] else ""
            ex = "".join(pill(x) for x in e["examples"])
            more = "".join(pill(x, "more") for x in e["more"])
            tip = f'<div class="tip">{esc(e["tip"].replace(" - ", " – "))}</div>' if e.get("tip") else ""
            cards.append(f'<div class="cmd"><div class="hd"><span class="t">{esc(e["title"])}</span><span class="n">{n} WAYS</span></div>'
                         f'<div class="pat">{pat}</div><div class="ex">{ex}</div>' + (f'<div class="ex">{more}</div>' if more else "") + f'{tip}</div>')
        mark = f'<span class="mark">@@{c["key"]}@@</span>' if marks else ""
        return f"""
<section class="page" id="sec-{c["key"]}" style="--c:{col}">
  <div class="sec-head">{mark}
    <div class="badge" style="background:{col}22;color:{col}">{icon(GLYPH[c["key"]])}</div>
    <div class="eyebrow">{len(c["entries"])} commands · {n_ph} phrases</div>
    <h2>{esc(c["title"])}</h2>
    <p class="lead">{esc(c["blurb"])}</p>
  </div>
  {"".join(cards)}
</section>"""

    def names(self, marks):
        words = self.data["words"]
        blocks = []
        for key, title, use in KINDS:
            w = words.get(key)
            if not w:
                continue
            items = [i["ways"] for i in w["items"] if i["ways"]]
            if sum(len(i) > 1 for i in items) < len(items) / 3:
                # Mostly single names (languages): one flowing list reads better than a table.
                flow = " · ".join(esc(nice(i[0])) + (f' <span class="b">({esc(", ".join(i[1:]))})</span>' if len(i) > 1 else "") for i in items)
                body = f'<div class="items flow">{flow}</div>'
            else:
                body = '<div class="items">' + "".join(
                    f'<div class="it"><span class="a">{esc(nice(i[0]))}</span><span class="b">{esc(" · ".join(i[1:]))}</span></div>' for i in items) + "</div>"
            blocks.append(f'<div class="kind"><div class="kh"><span class="kt">{esc(title)}</span><span class="ku">{esc(use)}</span></div>{body}</div>')
        mark = '<span class="mark">@@names@@</span>' if marks else ""
        return f"""
<section class="page" id="names" style="position:relative">{mark}
  <div class="eyebrow" style="color:#98A2B3">Vocabulary</div>
  <h2>Names for things</h2>
  <p class="lead">Jarvis knows these by any of their names. Anything else (apps, contacts, songs, places) is matched by what's on your phone.</p>
  {"".join(blocks)}
</section>"""

    def limits(self, marks):
        no = "".join(pill(x, "no") for x in (self.refuse or {}).get("examples", []))
        rows = "".join(f'<div class="limit"><div class="k"></div><div><div class="t">{esc(t)}</div><div class="d">{esc(d)}</div></div></div>'
                       for t, d in LIMITS)
        mark = '<span class="mark">@@limits@@</span>' if marks else ""
        return f"""
<section class="page" id="limits" style="position:relative">{mark}
  <div class="eyebrow" style="color:#FF5C7A">By design</div>
  <h2>Never</h2>
  <p class="lead">Jarvis <b>never</b> touches money, banking, passwords or OTPs. It won't read or reply to OTP and bank messages,
  and in the Play Store it only presses Install on free apps. Say any of these and it simply says no:</p>
  <div class="ex" style="display:flex;flex-wrap:wrap;gap:4px;margin-top:10px">{no}</div>
  <h3 style="margin-top:22px">Private by design</h3>
  <div class="card">
    <div class="limit"><div class="k" style="background:#3DFFA8"></div><div><div class="t">Stays on your phone</div><div class="d">No account, no ads, no cloud of its own. Jarvis reads the screen only while doing what you asked and never stores it.</div></div></div>
    <div class="limit"><div class="k" style="background:#3DFFA8"></div><div><div class="t">Your speech</div><div class="d">Goes through Android's own speech recognition, the same one your keyboard's mic uses.</div></div></div>
    <div class="limit"><div class="k" style="background:#3DFFA8"></div><div><div class="t">History</div><div class="d">Your last 40 commands are kept on the phone so you can repeat them. Settings → Privacy → Clear history.</div></div></div>
  </div>
</section>
<section class="page">
  <div class="eyebrow" style="color:#FFC857">Limits</div>
  <h2>Good to know</h2>
  <p class="lead">The few things that work differently from what you might expect.</p>
  <div class="card" style="margin-top:12px">{rows}</div>
</section>"""

    def back(self):
        today = datetime.date.today().strftime("%-d %B %Y")
        return f"""
<section class="back" style="break-before:page">
  <div class="orbwrap"><div class="halo"></div><div class="ring r2"></div><div class="ring r1"></div><div class="orb"></div></div>
  <div class="big">Tap. Talk. <i>Tap.</i></div>
  <p class="sub">That's all there is to it. Keep this book on your phone and try a new phrase each day.</p>
  <div class="foot">JARVIS 6 · {today.upper()}</div>
</section>"""

    def html(self, pages=None):
        marks = pages is None
        body = [self.cover(), self.how(), self.ways(), self.screen(), self.habits(), self.contents(pages), self.everyday()]
        if marks:
            body[-1] = body[-1].replace('id="everyday">', 'id="everyday" style="position:relative"><span class="mark">@@everyday@@</span>', 1)
        body += [self.section(c, marks) for c in self.cats]
        body += [self.names(marks), self.limits(marks), self.back()]
        return f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Jarvis Phrasebook</title>
<meta name="author" content="Jarvis"><meta name="description" content="Every command Jarvis understands, with tested ways to say each one.">
<link rel="stylesheet" href="../book.css"></head>
<body>{"".join(body)}</body></html>"""


# Inter's latin files have no arrow, so arrows are drawn.
ARROW = ('<svg class="arr" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" '
         'stroke-linejoin="round"><path d="M2 6h7.6M6.6 3l3 3-3 3"/></svg>')


def commands_md(book):
    """COMMANDS.md: every command with a few ways to say it, for reading on GitHub."""
    pdf = "https://github.com/nikhilraman369-cloud/vision-/releases/download/latest-build/Jarvis-Phrasebook.pdf"
    out = ["# Jarvis — everything you can say", "",
           f"{book.commands} commands in {len(book.cats)} groups. Below are a few ways to say each one; the "
           f"[phrasebook PDF]({pdf}) has all {book.phrases:,}, every one tested against the app. "
           "Chain two with \"and\": *turn on Wi-Fi and open YouTube*.", "",
           "This file is written by `tools/phrasebook/make.py`; change the phrasebook in "
           "`core/src/main/kotlin/ai/nexus/core/command/Phrasebook.kt`, not here.", ""]
    for c in book.cats:
        out += [f"## {c['title']}", "", c["blurb"], "", "| Command | Say |", "|---|---|"]
        for e in c["entries"]:
            says = " · ".join(plain(x["text"]) for x in e["examples"][:4])
            out.append(f"| {e['title']} | {says.replace('|', '/')} |")
        out.append("")
    if book.refuse:
        out += ["## Never", "", "Payments, banking, passwords and OTPs are refused by design: "
                + " · ".join(f"~~{plain(x['text'])}~~" for x in book.refuse["examples"]), ""]
    return "\n".join(out)


def render(book_html, pdf):
    book_html = book_html.replace("→", ARROW)
    os.makedirs(BUILD, exist_ok=True)
    src = os.path.join(BUILD, "book.html")
    with open(src, "w", encoding="utf-8") as f:
        f.write(book_html)
    subprocess.run(["node", os.path.join(HERE, "render.js"), src, pdf], check=True)


def page_text(pdf):
    text = subprocess.run(["pdftotext", "-layout", pdf, "-"], check=True, capture_output=True, text=True).stdout
    return text.split("\f")


def main():
    if not os.path.exists(DATA):
        sys.exit("make.py: run the PhrasebookExport test first (see the top of this file)")
    with open(DATA, encoding="utf-8") as f:
        book = Book(json.load(f))

    first = os.path.join(BUILD, "pass1.pdf")
    render(book.html(), first)
    pages = {}
    for n, text in enumerate(page_text(first), 1):
        for m in re.findall(r"@@(\w+)@@", text):
            pages.setdefault(m, n)
    wanted = ["everyday", "names", "limits"] + [c["key"] for c in book.cats]
    missing = [k for k in wanted if k not in pages]
    if missing:
        sys.exit(f"make.py: couldn't find where these start: {missing}")

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    render(book.html(pages), OUT)
    n1, n2 = len(page_text(first)), len(page_text(OUT))
    if n1 != n2:
        sys.exit(f"make.py: the second print has {n2} pages, the first {n1}; page numbers would be wrong")
    with open(os.path.join(ROOT, "COMMANDS.md"), "w", encoding="utf-8") as f:
        f.write(commands_md(book))
    print(f"{os.path.relpath(OUT, ROOT)}: {n2 - 1} pages, {book.commands} commands, {book.phrases:,} phrases ({book.hinglish} Hinglish)")


if __name__ == "__main__":
    main()
