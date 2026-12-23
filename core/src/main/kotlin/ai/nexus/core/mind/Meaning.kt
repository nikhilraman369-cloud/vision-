package ai.nexus.core.mind

import ai.nexus.core.command.Act
import ai.nexus.core.command.AppInfo
import ai.nexus.core.command.Command
import ai.nexus.core.command.ContactInfo
import ai.nexus.core.command.Describe
import ai.nexus.core.command.Directory
import ai.nexus.core.command.Kind
import ai.nexus.core.command.Packed
import ai.nexus.core.command.Value
import ai.nexus.core.command.Vocab
import ai.nexus.core.command.World
import ai.nexus.core.text.Calc
import ai.nexus.core.text.Moment
import ai.nexus.core.text.Numbers
import ai.nexus.core.text.When
import ai.nexus.core.text.Words
import java.time.LocalDateTime

/** How soon a step may run while its speaker is still talking. */
enum class Haste {
    /** The moment its last word is heard: open an app, go home, volume up. */
    NOW,
    /** After a breath, because one more word could change it: "volume 20 … 5", "alarm at 7 … 30". */
    WORD,
    /** After a short pause: songs, searches and names have no fixed end. */
    PAUSE,
    /** After a longer pause: a question typed into another app. */
    LONG,
    /** Only when the speaker is clearly done with it, because it can't be taken back: messages, uninstalling. */
    END,
}

/** Where a step takes place: the app an earlier step opened, or the one in front; and what the steps before it were about. */
data class Scene(
    val app: AppInfo?,
    val opened: Boolean = false,
    /** What was done last: "… and open *it*". */
    val last: Command? = null,
    /** Who it was about: "text Mom I'm late and then call *her*". */
    val who: Value? = null,
    /** The kind of picture that was just taken: "… and send *it* to Priya" is that one and no other. */
    val shot: String? = null,
)

/** One step, ready to run. */
data class Step(
    val part: Part,
    val command: Command,
    val haste: Haste,
    /** Everything it names was found exactly as said. */
    val exact: Boolean = true,
    /** A longer name starts with the same words ("YouTube" could still become "YouTube Music"). */
    val canGrow: Boolean = false,
)

/**
 * Turns what the model understood into commands for this phone: which app, which contact, what time.
 * The model decides what is meant; this only looks names and numbers up.
 */
class Meaning(private val world: World, val directory: Directory) {

    /** The model's reading with what belongs together put together: one more person for a message, one more time for an alarm. */
    fun whole(r: Reading): Reading = safely(r) { rejoined(refused(again(errands(people(titles(halved(plainly(parted(timed(r)))))))))) }

    /** Tests want to see a rule that trips over a sentence; somebody talking to Jarvis only that this one step isn't understood. */
    internal var strict = false
    private inline fun <T> safely(otherwise: T, f: () -> T): T = if (strict) f() else try { f() } catch (e: RuntimeException) { otherwise }

    /**
     * "Stop the music in 30 minutes", "at 11 turn on do not disturb", "silent for an hour": the words that say when are taken
     * out, so that the step is read as if they weren't there, and kept with it. The model marks them in many ways.
     */
    private fun timed(r: Reading): Reading {
        fun w(i: Int) = r.words.getOrNull(i)?.w ?: ""
        /** These words are nothing but a time. For somebody to be called, "tomorrow" or "in the evening" is one, too. */
        fun says(from: Int, to: Int, day: Boolean): Boolean {
            if (from >= to) return false
            return when {
                w(to - 1) == "later" -> When.duration(time(plain(r.said(from, to - 1)))) != null
                w(to - 1) == "now" && w(to - 2) == "from" -> When.duration(time(plain(r.said(from, to - 2)))) != null
                w(from) == "in" || w(from) == "after" || w(from) == "within" -> When.duration(time(plain(r.said(from + 1, to)))) != null || day && due(r, from, to) != null
                w(from) in onClock || day && w(from) in onDays -> due(r, from, to)?.let { it.hasTime || day && it.hasDate } == true
                else -> false
            }
        }
        /** How long something lasts: "for an hour", "until 7 am". */
        fun lasts(at: Int, to: Int) = at + 1 < to && if (w(at) == "for") When.duration(time(plain(r.said(at + 1, to)))) != null else w(at) in untilThen && due(r, at + 1, to)?.hasTime == true
        /** Names and texts keep their words, and only a song gives up "… in 10 minutes". */
        fun open(p: Part, from: Int, to: Int) = p.slots.none { it.slot in free + "APP" && it.from < to && it.to > from && !(it.slot == "QUERY" && p.intent in playing && (it.from < from || p.slots.any { q -> q.slot == "QUERY" && q.to <= from })) }
        val out = ArrayList<Part>()
        /** A time that was said first: "in 30 minutes stop the music and lock the phone" is for both. */
        var ahead: Span? = null
        for (q in r.parts) {
            val ws = (q.from until q.to).map(::w)
            val all = ws.joinToString(" ")
            // "After that …" is a link, "after 20 minutes …" a time.
            val from = (q.from until q.to).firstOrNull { w(it) !in Mind.links || w(it) == "after" && (w(it + 1) in setOf("a", "an", "half") || Numbers.isNumberWord(w(it + 1))) } ?: q.from
            var end = q.to
            while (end > from + 1 && w(end - 1) in courtesy) end--
            val last = out.lastOrNull()
            val nap = ws.indices.firstOrNull { ws[it] == "sleep" && ws.getOrNull(it + 1) == "timer" }
            if (nap != null && "screen" !in ws && "display" !in ws) {
                val time = (from until end).firstNotNullOfOrNull { a -> (end downTo a + 1).firstOrNull { b -> When.duration(time(plain(r.said(a, b)))) != null }?.let { Span("WAIT", a, it) } }
                out += if (ws.any { it in endings }) Part("cancel_timer", 0.97f, 0.1f, listOf(Span("OPT", q.from + nap, q.from + nap + 2)), q.from, q.to)
                    else Part(if (time == null) "none" else "pause", 0.97f, if (time == null) 0.95f else 0.1f, emptyList(), q.from, q.to, time)
                continue
            }
            if (lastSong.matches(all)) { out += Part("pause", 0.97f, 0.1f, emptyList(), q.from, q.to, Span("SONG", q.from + ws.indexOfFirst { it in thenEnd }, q.to)); continue }
            // "Stop the music in 10 minutes, no, 20 minutes."
            val said = last?.wait?.to?.takeIf { it >= last.to }
            val a = said?.let { (it until end).firstOrNull { k -> w(k) !in rather } }
            if (a != null && a > said && a >= q.from && (said until a).any { w(it) in corrected } && (says(a, end, day = true) || When.duration(time(plain(r.said(a, end)))) != null)) {
                out[out.size - 1] = last.copy(wait = Span("WAIT", a, end)); continue
            }
            // Nothing but a time. ("Show my calendar | tomorrow" is a day to look at.)
            if (says(from, end, day = true) && (q.intent != "calendar" || last != null && last.to == from && last.intent in puttable)) {
                val text = last?.slots?.lastOrNull()?.takeIf { it.slot == "TEXT" && it.to == from }
                when {
                    // "An alarm for 6 | and tomorrow at 7."
                    last != null && last.intent in nouns -> out += q
                    // "Tell Mom I'll be there | at 5."
                    text != null -> out[out.size - 1] = last.copy(to = end, slots = last.slots.map { if (it === text) it.copy(to = end) else it }, more = q.more)
                    last != null && last.to == from && last.wait == null && last.intent in puttable -> out[out.size - 1] = last.copy(wait = Span("WAIT", from, end))
                    else -> { ahead = Span("WAIT", from, end); if (q === r.parts.last()) out += Part("none", 0.97f, 0.95f, emptyList(), q.from, q.to) }
                }
                continue
            }
            // "Play lofi | for 30 minutes."
            val over = last?.takeIf { it.to == from && it.wait == null && lasts(from, end) }?.let { opposite[it.intent] }
            if (over != null) { out += Part(over, 0.97f, 0.1f, last.slots.filter { it.slot == "OPT" }, from, end, Span("WAIT", from, end)); continue }
            // What it is without its time: the model takes "lock my phone in 5 minutes" for the screen timeout.
            val verb = w(from)
            val intent = when {
                q.intent == "screen_timeout" && "timeout" !in ws && "auto" !in ws && (verb == "lock" || "off" in ws && "in" in ws) -> "lock"
                q.intent in winding && (verb == "stop" || verb == "pause") && "timer" !in ws && "alarm" !in ws -> "pause"
                q.intent == "video_record" && "video" !in ws && ws.any { it in stills } -> if ("selfie" in ws) "selfie" else "photo"
                (q.intent == "alarm" || q.intent == "mute") && (verb == "silent" || verb == "mute") && ws.none { it == "alarm" || it == "alarms" } && (q.intent == "alarm" || "phone" in ws) -> "silent"
                q.intent == "alarm" && verb == "vibrate" -> "vibrate"
                verb == "unmute" -> "unmute"
                q.intent == "alarm" && verb == "play" && ws.none { it == "alarm" || it == "wake" } -> "play"
                q.intent == "tap" && (verb == "open" || verb == "launch") && q.slot("APP") != null -> "open"
                else -> q.intent
            }
            if (intent !in puttable) {
                // "At 5 | remind me to call Mom."
                val a = ahead?.takeIf { it.to == q.from && intent in nouns && q.slot("WHEN") == null && q.slot("DUR") == null }
                out += if (a == null) q else q.copy(slots = listOf(Span(if (intent == "timer") "DUR" else "WHEN", a.from, a.to)) + q.slots, from = a.from)
                ahead = null
                continue
            }
            // "Play music at 6 am" read as an alarm says nothing about what to play.
            val p = q.copy(intent = intent, slots = if (intent == "play" && q.intent == "alarm") listOf(Span("QUERY", from + 1, end)).filter { it.from < it.to } else q.slots)
            val someone = intent in reaching
            fun cut(wait: Span, from: Int, to: Int) = p.copy(
                sure = maxOf(p.sure, 0.8f), more = if (someone && p.slot("TEXT") == null) p.more else minOf(p.more, 0.2f), from = from, to = to, wait = wait,
                slots = p.slots.filter { it.slot != "WHEN" && it.slot != "DUR" }.map { if (it.slot == "QUERY" && it.to > to) it.copy(to = to) else it }.filter { it.from < it.to && (it.to <= wait.from || it.from >= wait.to) })
            val text = if (someone) p.slot("TEXT") else null
            val back = opposite[intent]
            val lasting = if (back == null) null else (from + 1 until end).firstOrNull { lasts(it, end) && open(p, it, end) }
            val tail = if (text != null) null else (maxOf(from + 1, end - 10) until end).firstOrNull { a ->
                // "Set the volume at 20" is no time of day.
                says(a, end, someone) && open(p, a, end) && !(w(a) == "at" && end - a < 3 && (intent.startsWith("volume") || intent.startsWith("brightness")))
            }
            val head = (minOf(end - 1, from + 10) downTo from + 1).firstOrNull { says(from, it, someone) && open(p, from, it) }
            // "Text Mom at 7 am good morning": in the middle of it.
            val inside = if (!someone) null else p.slots.filter { (it.slot == "WHEN" || it.slot == "DUR") && (text == null || it.to <= text.from) }
                .firstNotNullOfOrNull { s -> listOf(s.from, s.from - 1).firstOrNull { it > p.from && says(it, s.to, true) }?.let { Span("WAIT", it, s.to) } }
            when {
                lasting != null -> {
                    val now = cut(Span("WAIT", lasting, end), p.from, lasting).copy(wait = null)
                    out += now
                    out += Part(back!!, 0.97f, 0.1f, now.slots.filter { it.slot == "OPT" }, lasting, end, Span("WAIT", lasting, end))
                    ahead = null
                }
                tail != null -> { out += cut(Span("WAIT", tail, end), p.from, tail); ahead = null }
                head != null -> { ahead = Span("WAIT", from, head); out += cut(ahead, head, p.to) }
                inside != null -> { out += cut(inside, p.from, p.to); ahead = null }
                // "… and lock the phone": at the same time as the step before it. A call is a matter of its own.
                ahead != null && (ahead.to == from || last?.wait == ahead && !someone && last.intent !in reaching && (last.to until p.from).all { w(it) in Mind.links }) -> out += cut(ahead, p.from, p.to)
                else -> { out += q; ahead = null }
            }
        }
        return if (out == r.parts) r else Reading(r.text, r.words, out)
    }

    /** The words that say when are part of their step again: [Live] goes by where a step stands in the sentence. */
    private fun rejoined(r: Reading): Reading = if (r.parts.none { it.wait != null }) r else Reading(r.text, r.words, r.parts.map { p ->
        val w = p.wait
        if (w == null) p else if (w.to == p.from) p.copy(from = w.from) else if (w.from >= p.to) p.copy(to = w.to) else p
    })

    /** The time that these words name. */
    private fun due(r: Reading, from: Int, to: Int): Moment? {
        val said = time(plain(r.said(from, to)))
        val ws = When.repeats(said)?.second ?: said
        val now = world.now()
        return When.moment(ws, now) ?: When.duration(ws)?.let { When.moment(listOf("in") + ws, now) } ?: if (ws.firstOrNull() == "after") When.moment(ws.drop(1), now) else null
    }

    /**
     * What would be done now, kept for the time it was meant for. Nobody is called or written to without their owner
     * looking: for that there is a reminder, with a button that does it.
     */
    private fun putOff(r: Reading, p: Part, now: Step, scene: Scene): Step {
        val w = p.wait ?: return now
        var c = now.command
        if (c.act == Act.CLOSE_CURRENT) scene.app?.let { c = Command(Act.CLOSE_APP, mapOf("app" to Value(Kind.APP, it.label, plain(it.label), 1.0, app = it, key = it.pkg))) }
        val alone = c.act in Packed.alone
        if (!alone && c.act !in toPeople) return now.copy(part = p)
        val time = if (w.to - w.from > 1 && (r.words[w.from].w == "for" || r.words[w.from].w in untilThen)) w.from + 1 else w.from
        return with(Ctx(r, p.copy(intent = if (alone) "later" else "remind", slots = listOf(Span("WHEN", time, w.to))), scene)) {
            // "For 2 hours" isn't "at 2".
            val length = When.duration(time(plain(r.said(time, w.to))))
            if (w.slot == "SONG") set("after", "song")
            else if (length != null) slots["when"] = Value(Kind.WHEN, r.said(w.from, w.to), plain(r.said(w.from, w.to)), 1.0, moment = Moment(world.now().plusSeconds(length).withNano(0), hasDate = false, hasTime = true))
            else moment()
            // It is for some other time, so whatever happens it isn't done now.
            if ("when" !in slots && "after" !in fixed) return Step(p, Command(Act.NOTHING), Haste.END)
            exact = now.exact
            if (alone) { set("do", Packed.write(c)); return done(Act.LATER, Haste.WORD) }
            Describe.line(c).let { slots["text"] = Value(Kind.TEXT, it, plain(it), 1.0) }
            set("say", (p.from until p.to).filter { it !in w.from until w.to && r.words[it].w !in Mind.links }.joinToString(" ") { r.said(it, it + 1) })
            done(Act.REMINDER, if (now.haste == Haste.END) Haste.LONG else Haste.PAUSE)
        }
    }

    /**
     * "Don't call Mom", "please don't lock the phone": what comes after a "don't" is never done, and if it was only just
     * asked for, it is taken back. The model hears the "call Mom" in it and can miss what the "don't" does to it.
     */
    private fun refused(r: Reading): Reading {
        fun w(i: Int) = r.words.getOrNull(i)?.w ?: ""
        var parts = r.parts
        for (k in r.words.indices) {
            var v = when {
                w(k) == "don't" || w(k) == "dont" || w(k) == "never" || w(k) == "not" && k > 0 && w(k - 1) in setOf("do", "please", "to") -> k + 1
                w(k) == "no" && w(k + 1) == "need" -> k + 2
                w(k) == "mat" && w(k + 1) in karo -> k + 1
                else -> continue
            }
            // "Type don't worry", "play don't stop me now", "why don't you play something".
            if (parts.any { p -> p.slots.any { it.slot in free && k in it.from until it.to } } || w(k - 1) == "why") continue
            // "I don't like this song, change it" says how it is, "I don't want to open it" what not to do.
            if (w(k - 1) == "i" && w(k) != "never" && w(v) != "want" && w(v) != "wanna" && w(v) != "need") continue
            while (w(v) in before) v++
            // "Don't forget to call Mom", "don't let me forget the milk": quite the opposite.
            if (w(v) == "let" && w(v + 1) == "me") v += 2
            if (w(v) == "forget") {
                val i = parts.indexOfFirst { v in it.from until it.to || it.from > v }
                var to = v + 1
                while (w(to) in setOf("to", "about", "that")) to++
                if (i < 0 || parts[i].intent == "remind" || to >= r.words.size) continue
                val end = parts[i].to
                val times = parts[i].slots.filter { it.slot == "WHEN" || it.slot == "DUR" }
                val text = Span("TEXT", to, times.filter { it.from > to }.minOfOrNull { it.from } ?: end)
                parts = parts.take(i).filter { it.to <= k } + Part("remind", 0.97f, 0.1f, listOf(text).filter { it.from < it.to } + times, k, end) + parts.drop(i + 1)
                continue
            }
            if (w(v) !in doing && w(k) != "mat") continue
            val i = parts.indexOfFirst { v in it.from until it.to }.takeIf { it >= 0 } ?: continue
            val p = parts[i]
            // What the model already made the right thing of: "don't send it", "don't play this one".
            if (p.intent in spared && !(p.intent == "reject" && w(v) in setOf("call", "dial", "phone")) || p.intent == "next" && w(v) == "play") continue
            // A part of its own, in front of what it refuses: "please don't | lock the phone".
            val first = parts.indexOfFirst { k in it.from until it.to }.takeIf { it in 0 until i } ?: i
            val ahead = parts.take(first) + listOfNotNull(parts[first].takeIf { q -> q.slots.any { it.to <= k } }?.let { q -> q.copy(to = k, slots = q.slots.filter { it.to <= k }) })
            var next = i + 1
            // "Don't call Mom or Dad."
            while (next < parts.size && (parts[next - 1].to until parts[next].from).any { w(it) == "or" }) next++
            val back = ahead.isEmpty() || ahead.any { it.intent == p.intent || it.intent == "call" && p.intent == "reject" }
            val from = maxOf(parts[first].from, ahead.lastOrNull()?.to ?: 0)
            parts = ahead + Part(if (back) "cancel" else "none", 0.97f, 0.1f, emptyList(), from, parts[next - 1].to) + parts.drop(next)
        }
        return if (parts === r.parts) r else Reading(r.text, r.words, parts)
    }

    /** "Remind me to call Mom at 5 and Dad at 6": two reminders, the second one with only its own words. */
    private fun errands(r: Reading): Reading {
        fun split(p: Part): List<Part> {
            val times = p.slots.filter { it.slot == "WHEN" }
            for (k in 1 until times.size) {
                val open = (times[k - 1].to until times[k].from).filter { i -> p.slots.none { i >= it.from && i < it.to } && r.words[i].w !in more && r.words[i].w !in aside }
                if (open.isEmpty()) continue
                val text = Span("TEXT", open.first(), open.last() + 1)
                return listOf(p.copy(slots = p.slots.filter { it.to <= text.from }, to = times[k - 1].to)) +
                    split(p.copy(slots = listOf(text) + p.slots.filter { it.from >= text.to }, from = text.from))
            }
            return listOf(p)
        }
        val parts = r.parts.flatMap { if (it.intent == "remind") split(it) else listOf(it) }
        return if (parts.size == r.parts.size) r else Reading(r.text, r.words, parts)
    }

    /**
     * "Set an alarm for 6 am and another for 7 am", "take medicine at 8 am and 8 pm": a step that is nothing but one more
     * time belongs to the alarm, timer or reminder before it.
     */
    private fun again(r: Reading): Reading {
        val out = ArrayList<Part>()
        for (p in r.parts) {
            val last = out.lastOrNull()
            val noun = last?.let { nouns[it.intent] }
            if (last == null || noun == null) { out += p; continue }
            var from = last.to
            while (from < p.to && r.words[from].w.let { it in more || it.removeSuffix("s") == noun }) from++
            val slot = if (last.intent == "timer") "DUR" else "WHEN"
            val ws = time(plain(r.said(from, p.to)))
            val open = from == p.to || last.intent == "timer" && Numbers.parse(ws) != null
            val fits = open || if (slot == "DUR") When.duration(ws) != null else When.moment(ws, world.now())?.hasTime == true
            // "… and set an alarm for 7" is a step of its own.
            if (!fits || p.intent == last.intent && !open && (last.to until from).any { r.words[it].w == "set" || r.words[it].w.removeSuffix("s") == noun }) { out += p; continue }
            out[out.size - 1] = last.copy(slots = if (from == p.to) last.slots else last.slots + Span(slot, from, p.to), to = p.to, more = if (open) 0.9f else minOf(p.more, 0.2f))
        }
        return if (out.size == r.parts.size) r else Reading(r.text, r.words, out)
    }

    /**
     * "text Rahul and Priya I'm coming": a name the model took for the start of the message is one more person to send it to,
     * and in "text Mom I'm coming" the only one.
     */
    private fun people(r: Reading): Reading {
        fun name(said: Span, sure: Double = 0.95): Int? =
            (2 downTo 1).firstOrNull { n -> said.to - said.from > n && (directory.findContacts((0 until n).map { r.words[said.from + it].w }).firstOrNull()?.second ?: 0.0) >= sure }
        /** "Text Mom | thanks", "send Rahul | okay": a lone word of politeness is all there is to write. */
        fun lone(p: Part): Part {
            val said = p.slot("TEXT")
            if (p.intent != "message" && p.intent != "open_chat" && p.intent != "reply" || said != null && p.slot("CONTACT") != null) return p
            // The name itself can be taken for what to write.
            val to = p.slot("CONTACT") ?: said?.takeIf { t -> (directory.findContacts((t.from until t.to).map { r.words[it].w }).firstOrNull()?.second ?: 0.0) >= 0.85 } ?: return p
            val next = r.words.getOrNull(to.to + 1)?.w
            if (r.words.getOrNull(to.to)?.w !in polite || p.to > to.to + 1 || next != null && next !in Mind.links) return p
            if ((p.from until to.from).none { r.words[it].w in tells || r.words[it].w == "send" }) return p
            val slots = listOf(to.copy(slot = "CONTACT"), Span("TEXT", to.to, to.to + 1)) + p.slots.filter { it.slot == "APP" }
            return p.copy(intent = "message", sure = maxOf(p.sure, 0.8f), more = minOf(p.more, 0.2f), slots = slots, to = to.to + 1)
        }
        fun named(p: Part): Part {
            val said = p.slot("TEXT")
            if (p.intent != "message" && p.intent != "reply" || said == null || said.from == p.from || p.text != null) return p
            val whom = p.slots.lastOrNull { it.slot == "CONTACT" && it.to <= said.from }
            // "Text Rahul thanks | bro": still what to write, and nobody else to write to.
            p.slots.firstOrNull { it.slot == "CONTACT" && it.from == said.to }?.takeIf { whom != null }?.let { c ->
                return named(p.copy(slots = p.slots.filter { it !== c }.map { if (it === said) it.copy(to = c.to) else it }))
            }
            // "Text Rahul, no, Priya, I'm coming."
            val at = (said.from until said.to).firstOrNull { r.words[it].w !in rather } ?: said.from
            if (whom != null && at > said.from && (said.from until at).any { r.words[it].w in corrected }) name(said.copy(from = at), 0.85)?.takeIf { r.words.getOrNull(at + it)?.w !in aboutThem }?.let { n ->
                return p.copy(slots = p.slots.map { if (it === whom) it.copy(from = at, to = at + n) else if (it === said) it.copy(from = at + n) else it })
            }
            // "Tell Rahul's | mom I'm coming" is for his mom.
            if (whom != null && whom.to == said.from && said.to - said.from > 1 && r.words[whom.to - 1].w.endsWith("'s") && r.words[said.from].w in family)
                return p.copy(slots = p.slots.map { if (it === whom) it.copy(to = it.to + 1) else if (it === said) it.copy(from = it.from + 1) else it })
            // "Send Mom I'm coming" is for Mom, and no answer to whoever wrote last. "Reply Mom is at home" is about her.
            val intent = if (p.intent == "reply" && (p.from until said.from).any { r.words[it].w in replying }) "reply" else "message"
            if (p.slot("CONTACT") != null) return if (intent == p.intent) p else p.copy(intent = intent)
            val n = name(said, if (p.intent == "reply") 0.85 else 0.95) ?: return p
            if (p.intent == "reply" && r.words.getOrNull(said.from + n)?.w in aboutThem) return p
            return p.copy(intent = intent, slots = p.slots.flatMap { if (it === said) listOf(Span("CONTACT", it.from, it.from + n), it.copy(from = it.from + n)) else listOf(it) })
        }
        /** "Mom Dad": two names in a row, unless somebody is called that. */
        fun persons(s: Span): List<Span> {
            fun known(from: Int, to: Int) = (directory.findContacts((from until to).map { r.words[it].w }).firstOrNull()?.second ?: 0.0) >= 0.85
            if (s.to - s.from < 2 || known(s.from, s.to) || (s.from until s.to - 1).any { r.words[it].w.endsWith("'s") }) return listOf(s)
            val out = ArrayList<Span>()
            var i = s.from
            while (i < s.to) {
                if (r.words[i].w in setOf("and", "aur")) { i++; continue }
                val n = (minOf(3, s.to - i) downTo 1).firstOrNull { known(i, i + it) } ?: return listOf(s)
                out += Span("CONTACT", i, i + n)
                i += n
            }
            return out
        }
        /** "Send good morning to Mom and Dad": one step for each of them, with the same words. */
        fun each(p: Part): List<Part> {
            if (p.intent != "send_photo" && p.intent != "send_location" && !(p.intent == "message" && p.slot("TEXT") != null)) return listOf(p)
            val who = p.slots.filter { it.slot == "CONTACT" }.flatMap(::persons)
            if (who.size < 2) return listOf(p)
            val rest = p.slots.filter { it.slot != "CONTACT" }
            return who.mapIndexed { k, c -> p.copy(slots = (rest + c).sortedBy { it.from }, from = if (k == 0) p.from else c.from, to = if (k == who.size - 1) p.to else c.to) }
        }
        fun split(p: Part): List<Part> {
            val to = p.slots.lastOrNull { it.slot == "CONTACT" } ?: return listOf(p)
            val said = p.slot("TEXT") ?: return listOf(p)
            if (p.intent != "message" || said.from - to.to != 1 || r.words[to.to].w !in setOf("and", "aur")) return listOf(p)
            val n = name(said) ?: return listOf(p)
            val text = said.copy(from = said.from + n)
            return listOf(p.copy(slots = p.slots.map { if (it === said) text else it }, to = to.to)) +
                split(p.copy(slots = listOf(Span("CONTACT", said.from, text.from)) + p.slots.filter { it.slot != "CONTACT" && it !== said } + text, from = said.from))
        }
        fun doubt(from: Int, to: Int) = (from until to).let { ws -> ws.any { r.words[it].w in corrected } && ws.all { r.words[it].w in rather } }
        fun number(i: Int) = Numbers.parse(listOf(r.words[i].w)) != null
        /** Nothing but a time or a number: "6", "at 5 pm". */
        fun clock(s: Span) = (s.from until s.to).let { ws -> ws.any { number(it) || r.words[it].w in days } && ws.all { number(it) || r.words[it].w in days || r.words[it].w in clockwork } }
        /**
         * [p] writes [a], and then [b] puts it right: "I'm coming, no wait, I'm not coming", "at 4, no, at 5", "at 5, no, 6".
         * When it isn't clear what it replaces, it is written the way it was said. [text]: [b] makes sense by itself.
         */
        fun mended(p: Part, a: Span, b: Span, to: Int, text: Boolean): Part {
            val rest = p.slots.filter { it.slot != "TEXT" }
            fun write(s: Span, words: String? = null) = p.copy(slots = (rest + s.copy(slot = "TEXT")).sortedBy { it.from }, to = to, text = words)
            val sure = (a.to until b.from).any { r.words[it].w in instead }
            val again = (a.to - 1 downTo a.from).firstOrNull { r.words[it].w == r.words[b.from].w }?.takeIf { sure || r.words[b.from].w in joints }
            // A number stands for the last one before it.
            val count = (b.from until b.to).firstOrNull(::number)
            val n = if (again == null && (clock(b) || count == b.from && b.to - b.from <= 3)) (a.to - 1 downTo a.from).firstOrNull(::number) else null
            // "… actually I'm not" needs what was before it.
            val open = r.words[b.to - 1].w.let { it == "not" || it.endsWith("n't") }
            if (open || again == null && n == null && !(sure && text)) return write(a.copy(to = b.to))
            if (again == null && n == null || again == a.from) return write(b)
            val start = again ?: (n!! downTo a.from).takeWhile(::number).last()
            // "5 tomorrow, no, 6" keeps the "tomorrow", "10 minutes, no, 20 minutes" says its own.
            val after = if (n == null) "" else r.said(n + 1 + (b.to - 1 - (count ?: (b.to - 1))), a.to)
            return write(a.copy(to = b.to), listOf(r.said(a.from, start), r.said(b.from, b.to), after).filter { it.isNotBlank() }.joinToString(" "))
        }
        /** Begins the way an order does, so it is no more of a message. */
        fun orders(q: Part): Boolean {
            val v = (q.from until q.to).firstOrNull { r.words[it].w !in politely && r.words[it].w !in Mind.links } ?: return true
            return q.intent in calledOff || r.words[v].w in doing || r.words[v].w in refusing || q.sure >= 0.9f && q.more < 0.3f && (v until q.to).any { r.words[it].w in doing }
        }
        val whole = ArrayList<Part>()
        for (part in r.parts) {
            var q = named(lone(part))
            // Put right within one step.
            val texts = if (q.intent in texting && q.text == null) q.slots.filter { it.slot == "TEXT" } else emptyList()
            (1 until texts.size).firstOrNull { doubt(texts[it - 1].to, texts[it].from) }?.let { k -> q = mended(q, texts[k - 1], texts[k], q.to, true) }
            // "Type hello, no wait, hi there": the end may be left over.
            texts.singleOrNull()?.takeIf { t -> t.to < q.to && q.slots.none { it.from >= t.to } }?.let { t ->
                val from = (t.to until q.to).firstOrNull { r.words[it].w !in rather } ?: return@let
                if (doubt(t.to, from) && (from until q.to).any { r.words[it].w !in kindly }) q = mended(q, t, Span("TEXT", from, q.to), q.to, true)
            }
            // Put right by what was taken for a step of its own.
            val before = whole.lastOrNull()
            val a = before?.slot("TEXT")
            if (a != null && before.text == null && before.intent in texting && doubt(a.to, q.from) && q.slot("CONTACT").let { it == null || it.from > q.from } && !orders(q)) {
                whole[whole.size - 1] = mended(before, a, Span("TEXT", q.from, q.to), q.to, q.intent in texting && q.slot("TEXT")?.from == q.from).copy(more = q.more)
                continue
            }
            // "Text Rahul no | Priya I'm coming": one message, whoever it is for.
            val p = whole.lastOrNull(); val said = p?.slot("TEXT")
            if (p == null || said == null || p.intent != "message" || said.to != q.from || (said.from until said.to).any { r.words[it].w !in rather } || (said.from until said.to).none { r.words[it].w in corrected } || name(Span("TEXT", q.from, q.to), 0.85) == null) whole += q
            else whole[whole.size - 1] = p.copy(slots = p.slots.map { if (it === said) it.copy(to = q.to) else it }, to = q.to, more = q.more)
        }
        /** "Tell Mom thank | you", "reply ok | thanks bro": when politeness is all there is to write, all of it is. */
        fun courteous(p: Part, next: Part?): Part {
            val said = p.slot("TEXT") ?: return p
            if (p.intent != "message" && p.intent != "reply" || p.text != null) return p
            var to = said.to
            // "I'm late | sorry bro" is an apology and takes nothing back.
            val sorry = r.words.getOrNull(to)?.w == "sorry"
            if (sorry) to++ else if ((said.from until said.to).any { r.words[it].w !in polite && r.words[it].w !in kindly }) return p
            while (to < r.words.size && r.words[to].w in kindly) to++
            if (sorry && to < r.words.size && r.words[to].w !in Mind.links) return p
            // "Text Mom ok, please open YouTube": that one is for Jarvis.
            if (next != null && to > next.from && (next.from until next.to).any { r.words[it].w !in kindly }) to = maxOf(said.to, next.from)
            if (to == said.to) return p
            return p.copy(slots = p.slots.filter { it.from !in said.to until to }.map { if (it === said) it.copy(to = to) else it }, to = maxOf(p.to, to))
        }
        val polished = ArrayList<Part>()
        for ((k, q) in whole.withIndex()) if (polished.isEmpty() || q.to > polished.last().to) polished += courteous(named(lone(q)), whole.getOrNull(k + 1))
        val parts = polished.flatMap(::split).flatMap(::each)
        return if (parts == r.parts) r else Reading(r.text, r.words, parts)
    }

    /** What was or will be, not what to do. "I told you to open YouTube" is an order, given twice. */
    private fun recounts(said: List<String>, intent: String): Boolean {
        val ws = if (said.size > 2 && said[0] == "i" && said[1] in setOf("think", "guess", "hope", "believe")) said.drop(2) else said
        val who = ws.firstOrNull() ?: return false
        if (who in others && ws.getOrNull(1) in states) return true
        if (who == "i" && ws.getOrNull(1) == "was" && intent in reaching && ws.any { it == "thinking" || it == "planning" }) return true
        val v = ws.indexOfFirst { it in past }
        if (v !in 1..4 || ws.take(v).any { it in doing || it in inquiring }) return false
        if (who == "i" && (ws[v] == "said" || ws.getOrNull(v + 1) == "you")) return false
        return who in others || who in setOf("i", "i've", "i'd", "we've", "he's", "she's", "they've") || (intent in reaching || intent == "call_log") && who !in setOf("anyone", "anybody", "someone") && ws[v] in setOf("called", "texted", "messaged", "said", "told", "asked", "emailed", "replied")
    }

    /** "Can you tell Mom I called", "tell Rahul Mom called": a message, if the model took it for something else. */
    private fun told(r: Reading, p: Part, from: Int): Part? {
        if (p.intent !in mistaken) return null
        val k = (from until p.to).firstOrNull { r.words[it].w !in politely } ?: return null
        if (r.words[k].w !in setOf("tell", "text", "message", "msg")) return null
        val n = (2 downTo 1).firstOrNull { n -> k + 1 + n < p.to && (directory.findContacts((1..n).map { r.words[k + it].w }).firstOrNull()?.second ?: 0.0) >= 0.88 } ?: return null
        val at = k + 1 + n
        val start = if (r.words[at].w == "that" && at + 1 < p.to) at + 1 else at
        return p.copy(intent = "message", sure = 0.97f, slots = listOf(Span("CONTACT", k + 1, at), Span("TEXT", start, p.to)), from = from)
    }

    /** "Call Rahul and text him …" is two steps, even when the model sees one. */
    private fun parted(r: Reading): Reading {
        fun w(i: Int) = r.words.getOrNull(i)?.w ?: ""
        val parts = r.parts.flatMap { p ->
            val k = (p.from + 2 until p.to - 1).firstOrNull { k ->
                w(k) in toThem && w(k + 1) in them && p.slots.none { k in it.from until it.to } &&
                    // "She wants to talk to me, call her."
                    (w(k - 1) in Mind.joins && k > p.from + 2 || recounts((p.from until k).map { w(it) }.dropWhile { it in Mind.links }, "call"))
            } ?: return@flatMap listOf(p)
            // "Find Rahul's number and call him" is one call.
            if (p.intent == "call" && w(k) in dialling && w(p.from) !in dialling) return@flatMap listOf(p)
            var end = k
            while (end > p.from + 1 && w(end - 1) in Mind.links) end--
            val begin = (p.from until end).firstOrNull { w(it) !in Mind.links } ?: return@flatMap listOf(p)
            val first = when (w(begin)) { in dialling -> "call"; "text", "message", "msg", "tell", "send" -> "message"; "find", "search" -> "search"; "open", "launch" -> if (p.slots.any { it.slot == "CONTACT" && it.to <= end }) "open_chat" else "open"; else -> p.intent }
            listOf(p.copy(intent = first, sure = maxOf(p.sure, 0.8f), more = 0f, slots = p.slots.filter { it.to <= end }, to = end),
                p.copy(intent = if (w(k) in dialling) "call" else "message", sure = maxOf(p.sure, 0.8f), slots = p.slots.filter { it.from > k }, from = k))
        }
        return if (parts == r.parts) r else Reading(r.text, r.words, parts)
    }

    /** "I'm bored, so …", "it's too loud, so …". */
    private fun because(r: Reading, p: Part): Boolean = r.words.getOrNull(p.to)?.w == "so" && r.words.getOrNull(p.to + 1)?.w !in setOf("that", "i", "we") &&
        (p.from until p.to).firstOrNull { r.words[it].w !in Mind.links }?.let { r.words[it].w in reasons } == true

    /** "Turn the Wi-Fi off and on" is two steps, "pull the notification shade | down" is one. */
    private fun halved(r: Reading): Reading {
        fun w(i: Int) = r.words.getOrNull(i)?.w ?: ""
        val out = ArrayList<Part>()
        for (p in r.parts) {
            val last = out.lastOrNull()
            if (last != null && last.to == p.from) {
                if (p.to - p.from == 1 && w(p.from) in setOf("down", "open") && (last.intent == "notifications" || last.intent == "quick_settings")) { out[out.size - 1] = last.copy(to = p.to); continue }
                // "Like | the first post": what to like, and no tap on it.
                if (last.intent.startsWith("btn_") && p.intent == "tap_nth" && w(p.from) !in doing && w(p.from) !in Mind.links) { out[out.size - 1] = last.copy(to = p.to, more = minOf(last.more, p.more)); continue }
                // "Google | Virat Kohli" is one thing to look up, and no trip to Google.
                if (last.intent == "open" && w(last.to - 1) == "google" && (last.from until last.to - 1).all { w(it) in Mind.links } && w(p.from) !in Mind.links && w(p.from) !in doing) {
                    out[out.size - 1] = p.copy(intent = "google", sure = 0.97f, slots = listOf(Span("QUERY", p.from, p.to)), from = last.from); continue
                }
                // "Send him | I'm on my way", "send her | my location".
                val to = last.slot("CONTACT")?.takeIf { last.intent == "message" && last.slot("TEXT") == null && last.more > 0.9f && w(it.from) in them }
                if (to != null) {
                    out[out.size - 1] = if (p.intent == "send_location" || p.intent == "send_photo") p.copy(from = last.from, slots = listOf(to) + p.slots.filter { it.slot != "CONTACT" })
                    else last.copy(more = p.more, slots = last.slots.filter { it.slot == "APP" } + Span("TEXT", if (w(p.from) in setOf("that", "saying") && p.to - p.from > 1) p.from + 1 else p.from, p.to), to = p.to)
                    continue
                }
                // "… asking for two days | leave": the last word of what is written, and not an order of its own.
                val said = last.slots.lastOrNull()?.takeIf { it.to == last.to && (it.slot == "TEXT" || it.slot == "QUERY" && (last.intent == "ask_ai" || last.intent == "google")) }
                // "Search Spotify | gift card": without a verb of its own it is more of the same.
                val more = p.slots.singleOrNull()?.takeIf { p.intent == last.intent && p.intent in lookingFor && it.slot == "QUERY" && it.from == p.from && it.to == p.to }
                val first = last.slots.lastOrNull()?.takeIf { it.slot == "QUERY" && it.to == last.to }
                if (more != null && first != null) { out[out.size - 1] = last.copy(more = p.more, slots = last.slots.map { if (it === first) it.copy(to = p.to) else it }, to = p.to); continue }
                if (said != null && p.to - p.from == 1 && w(p.from) in nounish) { out[out.size - 1] = last.copy(slots = last.slots.map { if (it === said) it.copy(to = p.to) else it }, to = p.to); continue }
            }
            out += p
        }
        for (i in out.indices.reversed()) {
            val p = out[i]
            if (p.intent != "on" && p.intent != "off") continue
            val j = (p.from + 2..p.to).firstOrNull { w(it) in Mind.joins && (w(it - 1) == "on" || w(it - 1) == "off" || it == p.to) } ?: continue
            var at = j
            while (w(at) in Mind.joins) at++
            var end = at
            while (end < r.words.size && w(end) in switching) end++
            if (end == at || (at until end).none { w(it) == "on" || w(it) == "off" } || end < r.words.size && w(end) !in Mind.links || out.any { it !== p && it.from < at && it.to > at || it.from in at until end && it.to > end }) continue
            val half = Part(if ((at until end).any { w(it) == "on" }) "on" else "off", 0.97f, 0.1f, emptyList(), at, end)
            out[i] = p.copy(to = minOf(p.to, j), slots = p.slots.filter { it.to <= j })
            out.removeAll { it.from >= at && it.to <= end }
            out.add(i + 1, half)
        }
        return if (out == r.parts) r else Reading(r.text, r.words, out)
    }

    /** "Play love me like you do": here "do" ends the title, and not the command as in "believer chala do". */
    private fun titles(r: Reading): Reading {
        fun title(p: Part) = p.slot("QUERY")?.takeIf { q ->
            p.intent == "play" && r.words.getOrNull(q.to)?.w == "do" && (q.to == r.words.lastIndex || r.words[q.to + 1].w in Mind.links) && (p.from until q.from).any { r.words[it].w == "play" }
        }
        val i = r.parts.indexOfFirst { title(it) != null }
        if (i < 0) return r
        val p = r.parts[i]; val q = title(p)!!; val end = q.to + 1
        return Reading(r.text, r.words, r.parts.take(i) + p.copy(to = maxOf(p.to, end), slots = p.slots.map { if (it == q) it.copy(to = end) else it }) +
            r.parts.drop(i + 1).filter { it.to > end }.map { if (it.from < end) it.copy(from = end) else it })
    }

    /**
     * What is plain from the words alone, however unsure the model is: "open calendar", word for word the name of an app,
     * and "play this song".
     */
    private fun plainly(r: Reading): Reading {
        val opens = setOf("open", "launch")
        fun literally(p: Part): Part {
            val from = (p.from until p.to).firstOrNull { r.words[it].w !in Mind.links } ?: return p
            val verb = r.words[from].w
            // "Call her", and never the last number dialled.
            val ws = (from until p.to).map { r.words[it].w }
            if (callThem.matches(ws.joinToString(" "))) return p.copy(
                intent = if (verb == "video" || verb == "facetime") "video_call" else "call", sure = 0.97f, more = minOf(p.more, 0.2f),
                slots = p.slots.filter { it.slot == "APP" } + (from + ws.indexOfFirst { it in them }).let { Span("CONTACT", it, it + 1) }, from = from)
            val all = ws.joinToString(" ")
            // "Tell Mom I called": what follows the name is what to tell her, whatever it sounds like.
            told(r, p, from)?.let { return it }
            // Nothing that wipes the phone, whatever the model makes of it.
            if (wiping.containsMatchIn(all)) return p.copy(intent = "none", sure = 0.97f, more = minOf(p.more, 0.3f), slots = emptyList(), from = from)
            // "I already called Mom", "he said he will call me later": telling something is no order.
            if (p.intent != "none" && recounts(ws, p.intent)) return p.copy(intent = "none", sure = 0.97f, more = minOf(p.more, 0.3f), slots = p.slots.filter { it.slot == "CONTACT" }, from = from)
            // "Send him …": a message whose words are still to come, and no press on Send.
            (ws.size downTo 2).firstOrNull { sendThem.matches(ws.take(it).joinToString(" ")) }?.let { head ->
                val whom = Span("CONTACT", from + 1, from + 2)
                if (head == ws.size) return p.copy(intent = "message", sure = 0.97f, more = 0.95f, slots = listOf(whom) + p.slots.filter { it.slot == "APP" }, from = from)
                // "Send him the last photo", "send her that screenshot".
                if (aPicture.matches(ws.drop(head).joinToString(" "))) return p.copy(intent = "send_photo", sure = 0.97f, more = minOf(p.more, 0.2f), slots = listOf(whom), from = from)
                // "Send him a message saying I tried calling you" is no way to decline a call. Whom it means, the scene knows.
                if (p.intent !in written || p.intent == "send" && ws[head] in vaguely) return@let
                val start = from + head + if (ws[head] == "that" && head + 1 < ws.size) 1 else 0
                val text = p.slot("TEXT")?.let { it.copy(from = maxOf(it.from, start)) }?.takeIf { it.from < it.to } ?: Span("TEXT", start, p.to)
                return p.copy(intent = if (p.intent == "reply") "reply" else "message", sure = 0.97f, more = minOf(p.more, 0.2f), slots = p.slots.filter { it.slot == "APP" } + text, from = from)
            }
            fun means(intent: String) = p.copy(intent = intent, sure = 0.97f, more = minOf(p.more, 0.2f), slots = p.slots.filter { it.slot == "CONTACT" || it.slot == "APP" })
            // "Pull the notification shade down" has nothing to do with brightness, nor "pull the notifications down" with volume.
            if (verb in pulling && "down" in ws && ws.any { it.startsWith("notification") } && ws.none { it in shutting }) return means("notifications")
            if (ws.any { it.startsWith("notification") } && ws.any { it in shades } && p.intent !in setOf("clear_notifications", "close_panel", "notifications")) return means("notifications")
            if (p.intent == "call" && ("face to face" in all || "facetime" in all || "video" in ws)) return means("video_call")
            if (verb in setOf("end", "finish", "hang") && ws.any { it == "call" || it == "conversation" }) return means("hang_up")
            if (takeBack.matches(all)) return means("undo")
            // "Delete this" at the beginning: there is nothing yet that it could take back.
            if (p.from == 0 && p.intent == "cancel" && verb == "delete") return means("btn_delete")
            if (repeatIt.matches(all)) return means("again")
            if (newest.matches(all)) return means("last_photo")
            // "Open Claude, start a new chat and type hello."
            if (newChat.matches(all)) return p.copy(intent = "tap", sure = 0.97f, more = minOf(p.more, 0.2f), slots = listOf(Span("LABEL", from + ws.indexOf("new"), p.to)), from = from)
            // "Search Spotify gift card on Amazon": the last one is the place, the first is part of what to look for.
            if (p.intent in lookingFor) {
                val apps = p.slots.filter { it.slot == "APP" }
                val what = p.slot("QUERY")
                if (apps.size == 2 && what != null && apps[0].to == what.from && apps[1].from > what.to && r.words[apps[1].from - 1].w in setOf("on", "in"))
                    return p.copy(slots = listOf(Span("QUERY", apps[0].from, what.to), apps[1]))
            }
            // "Google how to cook rice" is on its way to a question, "Google Maps" to an app.
            if (verb == "google" && p.intent == "open" && ws.size > 1) {
                val longer = directory.findApp(ws.take(2))
                if (longer == null || longer.second < 0.9 || longer.first == directory.findApp(listOf("google"))?.first)
                    return p.copy(intent = "google", sure = 0.97f, slots = listOf(Span("QUERY", p.to - ws.size + 1, p.to)), from = from)
            }
            // "Increase the volume to max."
            if (p.intent in louder && ws.any { it in most }) return means(p.intent.substringBefore('_') + "_max")
            if (p.intent in louder && ws.any { it in least }) return means(p.intent.substringBefore('_') + "_min")
            // "Find the song …" is about to name it, and doesn't ask which one is playing.
            if (p.intent == "now_playing" && verb in seekers && ws.none { it == "this" || it == "playing" || it == "that" }) return p.copy(intent = "none", more = 0.95f)
            // "Find a video on YouTube …": looking for it isn't playing it yet.
            if ((p.intent == "play_video" || p.intent == "play") && verb in seekers && "play" !in ws && ws.any { it in screens }) return p.copy(intent = "search")
            // Your liked songs are a list of your own, and no song by that name.
            if (likes.containsMatchIn(ws.joinToString(" "))) {
                val app = p.slot("APP")
                return p.copy(intent = "play", sure = 0.97f, more = minOf(p.more, 0.2f), slots = listOf(Span("QUERY", from + 1, app?.from?.coerceAtLeast(from + 2) ?: p.to)) + listOfNotNull(app), from = from)
            }
            // "WhatsApp, YouTube, Play Store, YouTube Music": the names of apps, word for word, are enough.
            if (p.intent == "open" && p.sure < 0.9f && p.slot("APP")?.let { it.from == from && it.to == p.to } == true && (directory.findApp(names(ws))?.second ?: 0.0) >= 0.97)
                return p.copy(sure = maxOf(p.sure, 0.8f), more = minOf(p.more, if (p.from > 0) 0.2f else 0.9f))
            if (p.sure >= 0.9f && (verb !in opens || p.intent == "open")) return p
            if (verb == "play" && from + 1 < p.to && whatever.matches(r.said(from + 1, p.to)))
                return p.copy(intent = "play", sure = 0.97f, more = minOf(p.more, 0.2f), slots = listOf(Span("QUERY", from + 1, p.to)), from = from)
            if (verb !in opens) return p
            // The "open" of the next step is often taken for the end of this one.
            val to = if (r.words[p.to - 1].w in opens) p.to - 1 else p.to
            // "Open the message" is the one that just came, not the app.
            if (from + 1 < to && r.words[from + 1].w == "the") return p
            val conf = directory.findApp(names((from + 1 until to).map { r.words[it].w }))?.second ?: 0.0
            return if (conf < 0.97) p else p.copy(intent = "open", sure = 0.97f, more = minOf(p.more, 0.2f), slots = listOf(Span("APP", from + 1, to)), from = from)
        }
        // "… and at the end open Maps": a figure of speech, not the end of the page.
        fun plain(p: Part): Part {
            if (p.intent !in setOf("scroll_bottom", "scroll_top", "tap_nth")) return p
            val ws = (p.from until p.to).map { r.words[it].w }.dropWhile { it in Mind.links }.joinToString(" ") + " "
            return if (turns.any { ws.startsWith("$it ") }) p.copy(intent = "none", sure = 1f, more = 0.97f, slots = emptyList()) else p
        }
        val each = r.parts.map(::plain).map(::literally)
        // "Not this one, next song": one request, said in two ways.
        val parts = each.filterIndexed { i, p ->
            !(p.intent == "next" && r.words[p.from].w == "not" && each.getOrNull(i + 1)?.intent.let { it == "next" || it == "previous" }) &&
                // "I want to sleep, set an alarm for 8": why, and not what.
                !(p.intent == "lock" && each.size > 1 && (p.from until p.to).none { r.words[it].w in locking }) &&
                // "I want to listen to some music, so open Spotify": the same.
                !(because(r, p) && i < each.lastIndex)
        }.map { p -> if (because(r, p)) p.copy(more = 0.95f) else p }
        return if (parts == r.parts) r else Reading(r.text, r.words, parts)
    }

    fun steps(r: Reading, scene: Scene): List<Step> {
        var here = scene
        return r.parts.map { p ->
            safely(Step(p, Command(Act.NOTHING), Haste.END)) { p.own.let { q -> putOff(r, p, flipped(r, q, here) ?: step(r, pointed(r, q, here), here), here) } }.also { here = after(here, it.command); if (p.intent == "none") here = heardOf(r, p, here) }
        }
    }

    /** "Mom called, call her back", "I took a screenshot, send it to Priya": what was told, and not asked for. */
    private fun heardOf(r: Reading, p: Part, scene: Scene): Scene {
        val ws = (p.from until p.to).map { r.words[it].w }
        val named = p.slot("CONTACT") ?: ws.indexOfFirst { it in past }.takeIf { it in 1..2 }?.let { Span("CONTACT", p.from, p.from + it) }
        val who = named?.let { c ->
            val said = Speech.words(r.said(c.from, c.to)).map { it.w.removeSuffix("'s") }
            directory.findContacts(said).firstOrNull()?.takeIf { it.second >= 0.88 }?.let { (found, conf) -> Value(Kind.CONTACT, r.said(c.from, c.to), said, 1.0, contact = found, contactConf = conf, key = found.name) }
        }
        val shot = if (ws.none { it == "took" || it == "clicked" || it == "captured" }) null else if ("screenshot" in ws) "screenshot" else if (ws.any { it in setOf("photo", "picture", "pic", "selfie") }) "photo" else null
        return if (who == null && shot == null) scene else scene.copy(who = who ?: scene.who, shot = shot ?: scene.shot)
    }

    /** "Turn on the flashlight … and turn it off", "Wi-Fi off, then on again": the switch that was used last. */
    private fun flipped(r: Reading, p: Part, scene: Scene): Step? {
        val last = scene.last ?: return null
        val ws = (p.from until p.to).map { r.words[it].w }.dropWhile { it in Mind.links }
        if (!flip.matches(ws.joinToString(" "))) return null
        // "… and turn on" is still waiting for what to turn on.
        if (ws.size > 1 && ws.none { it in setOf("it", "that", "this", "them", "again", "back") }) return null
        val on = "on" in ws
        val c = when (last.act) {
            Act.TOGGLE, Act.SHUFFLE, Act.REPEAT, Act.SPEAKER, Act.MIC -> last.copy(fixed = last.fixed + ("onoff" to if (on) "on" else "off"))
            Act.PLAY, Act.RESUME -> if (on) return null else Command(Act.PAUSE)
            Act.PAUSE -> if (on) Command(Act.RESUME) else return null
            Act.MUTE -> if (on) Command(Act.UNMUTE) else return null
            Act.RINGER -> if (last.text("ringer") == "normal") return null else last.copy(fixed = last.fixed + ("ringer" to "normal"))
            else -> return null
        }
        return Step(p.copy(intent = if (on) "on" else "off", sure = 0.97f, more = 0.1f, slots = emptyList()), c, Haste.WORD)
    }

    /** "… and open it", "… show it to me", "… tell him I'm outside": what and who the steps before were about. */
    private fun pointed(r: Reading, p: Part, scene: Scene): Part {
        val ws = (p.from until p.to).map { r.words[it].w }.dropWhile { it in Mind.links }
        val telling = ws.size > 2 && ws[0] in tells
        if (ws.getOrNull(1) in them && p.slot("CONTACT") == null && (p.intent == "message" || p.intent == "reply" || telling && p.sure < 0.9f)) {
            // "Reject the call and text him …": the caller.
            if (scene.who == null && scene.last?.act == Act.REJECT) return p.copy(intent = "reject", sure = maxOf(p.sure, 0.9f), slots = listOfNotNull(p.slot("TEXT")))
            // In an open chat it goes to whoever is there.
            if (scene.who == null && (p.intent == "reply" || ws[0] == "send") && scene.app?.let { keyOf(Kind.MSGAPP, it) } != null) return p.copy(intent = "reply")
            val at = p.to - ws.size + 1
            val text = p.slot("TEXT")?.let { it.copy(from = maxOf(it.from, at + 1)) } ?: Span("TEXT", if (ws.getOrNull(2) == "that") at + 2 else at + 1, p.to)
            return p.copy(intent = "message", sure = if (telling) maxOf(p.sure, 0.9f) else p.sure, slots = p.slots.filter { it.slot == "APP" } + Span("CONTACT", at, at + 1) + listOf(text).filter { it.from < it.to })
        }
        // "Rahul texted me, reply to him …"
        if (p.intent == "reply" && scene.who != null && p.slot("CONTACT") == null) (p.from until p.to).firstOrNull { k -> r.words[k].w in them && p.slots.none { k in it.from until it.to } }?.let { k ->
            return p.copy(slots = (p.slots + Span("CONTACT", k, k + 1)).sortedBy { it.from })
        }
        val last = scene.last ?: return p
        if (!openIt.matches(ws.joinToString(" "))) return p
        val intent = when (last.act) {
            // "Find the song Perfect … and play it": that's what is happening.
            Act.PLAY -> if (ws[0] == "play" || ws[0] == "start") "none" else return p
            Act.SEARCH, Act.GOOGLE, Act.SITE_SEARCH -> "tap_nth"
            Act.STORE -> if (ws[0] == "play") return p else "open_installed"
            Act.SCREENSHOT, Act.PHOTO, Act.SELFIE -> "last_photo"
            Act.NOTE -> "show_notes"
            else -> return p
        }
        return p.copy(intent = intent, sure = 0.97f, more = 0.1f, slots = emptyList())
    }

    /** Where the phone is once [c] has run. */
    fun after(scene: Scene, c: Command): Scene {
        if (c.act == Act.NOTHING) return scene
        val here = when (c.act) {
            Act.OPEN_APP -> scene.copy(app = c.value("app")?.app, opened = true)
            Act.HOME, Act.CLOSE_APP, Act.CLOSE_CURRENT, Act.CLOSE_ALL, Act.LAST_APP -> scene.copy(app = null, opened = true)
            else -> scene
        }
        val shot = when (c.act) { Act.SCREENSHOT -> "screenshot"; Act.PHOTO, Act.SELFIE -> "photo"; Act.VIDEO -> "video"; else -> scene.shot }
        // "Find Rahul and send him …", in an app with people in it.
        val found = c.value("query")?.takeIf { c.act == Act.SEARCH && here.app?.let { a -> keyOf(Kind.MSGAPP, a) } != null }?.let { q ->
            directory.findContacts(q.words).firstOrNull()?.takeIf { it.second >= 0.88 }?.let { (p, conf) -> Value(Kind.CONTACT, q.raw, q.words, 1.0, contact = p, contactConf = conf, key = p.name) }
        }
        return here.copy(last = c, who = c.value("contact") ?: found ?: scene.who, shot = shot)
    }

    /** [next] carries on the name in [c]: "YouTube" + "Music". */
    fun goesOn(c: Command, next: String): Boolean =
        c.act == Act.OPEN_APP && c.value("app")?.let { v -> directory.startsWith(Speech.words(v.raw).map { it.w } + next) } == true

    // ---------------------------------------------------------------- one step

    private inner class Ctx(val r: Reading, val p: Part, val scene: Scene) {
        val heard = r.said(p.from, p.to)
        val low = " " + (p.from until p.to).joinToString(" ") { r.words[it].w } + " "
        val slots = LinkedHashMap<String, Value>()
        val fixed = LinkedHashMap<String, String>()
        var exact = true
        var canGrow = false

        /** The step's own words, without the names and texts in it. */
        val loose by lazy { (p.from until p.to).filter { i -> p.slots.none { i >= it.from && i < it.to } }.map { r.words[it].w } }

        fun said(vararg w: String) = w.any { low.contains(" $it ") }
        fun raw(slot: String): String? = (p.text?.takeIf { slot == "TEXT" } ?: p.slot(slot)?.let { r.said(it.from, it.to) })?.takeIf { it.isNotBlank() }
        fun words(slot: String): List<String> = raw(slot)?.let { plain(it) } ?: emptyList()
        fun put(name: String, v: Value?) { if (v != null) slots[name] = v }
        fun set(name: String, v: String?) { if (v != null) fixed[name] = v }

        fun free(name: String, slot: String, kind: Kind): Boolean {
            var s = raw(slot) ?: return false
            if (kind == Kind.PLACE) s = s.replace(article, "").ifEmpty { s }
            if (kind == Kind.LABEL) s = s.replace(owned, "").ifEmpty { s }
            slots[name] = Value(kind, s, plain(s), 1.0)
            return true
        }

        fun done(act: Act, haste: Haste = Haste.NOW) =
            Step(p, Command(act, slots, fixed, heard, p.sure.toDouble()), haste, exact, canGrow)
    }

    private fun step(r: Reading, p: Part, scene: Scene): Step = with(Ctx(r, p, scene)) {
        // Better to ask again than to do something nobody asked for.
        if (p.sure < 0.45f || p.sure < 0.7f && p.more > 0.9f) return done(Act.NOTHING, Haste.END)
        // "Open Chrome and search weather in Delhi": typed in there, though it could be answered another way.
        if (p.intent in facts && scene.opened && scene.app != null) {
            val k = (p.from until p.to).firstOrNull { r.words[it].w !in Mind.links } ?: p.from
            var at = k + 1
            while (at < p.to && r.words[at].w in setOf("for", "up")) at++
            if (r.words[k].w in seekers + "google" && at < p.to) return step(r, p.copy(intent = "search", slots = listOf(Span("QUERY", at, p.to))), scene)
        }
        when (val i = p.intent) {
            // ------------------------------------------------ apps and getting around
            "open" -> open()
            "close" -> { val a = app(); if (a == null) done(Act.CLOSE_CURRENT) else { put("app", a); done(Act.CLOSE_APP) } }
            "close_all" -> done(Act.CLOSE_ALL, Haste.WORD)
            "home" -> done(Act.HOME)
            "back" -> { count("n"); done(Act.BACK) }
            "recents" -> done(Act.RECENTS)
            "last_app" -> done(Act.LAST_APP)
            "notifications" -> done(Act.NOTIFICATIONS)
            "quick_settings" -> done(Act.QUICK_SETTINGS)
            "close_panel" -> done(Act.CLOSE_PANEL)
            "clear_notifications" -> done(Act.CLEAR_NOTIFICATIONS)
            "lock" -> done(Act.LOCK, if (loose.any { it in locking }) Haste.WORD else Haste.END)
            "screenshot" -> done(Act.SCREENSHOT)
            "long_screenshot" -> { set("long", "1"); done(Act.SCREENSHOT) }
            "restart", "power_off" -> if (said("factory", "reset", "format", "wipe", "erase")) done(Act.NOTHING, Haste.END) else { set("power", if (i == "restart") "restart" else "off"); done(Act.POWER_MENU, Haste.END) }
            "power_menu" -> done(Act.POWER_MENU, Haste.WORD)
            "split_screen" -> done(Act.SPLIT_SCREEN)
            "app_info" -> { put("app", app()); done(Act.APP_INFO) }
            "uninstall" -> { put("app", app()); done(Act.UNINSTALL, Haste.END) }
            "install" -> {
                set("op", "install")
                // "Search for Telegram and install it": without a name it is what was looked for.
                if (!free("query", "APP", Kind.QUERY) && !free("query", "QUERY", Kind.QUERY)) put("query", sought(scene.last))
                done(Act.STORE, Haste.PAUSE)
            }
            "open_installed" -> { set("op", "open"); put("query", sought(scene.last)); done(Act.STORE, Haste.WORD) }
            "update" -> { set("op", "update"); put("app", app()); done(Act.STORE, Haste.PAUSE) }

            // ------------------------------------------------ touch and typing
            "scroll_down", "scroll_up", "scroll_left", "scroll_right" -> { set("dir", i.substringAfter('_')); count("n"); done(Act.SCROLL) }
            "scroll_top", "scroll_bottom" -> { set("edge", i.substringAfter('_')); done(Act.SCROLL_EDGE) }
            "swipe_left", "swipe_right", "swipe_up", "swipe_down" -> { set("dir", i.substringAfter('_')); count("n"); done(Act.SWIPE) }
            "tap" -> if (p.slot("LABEL") == null && p.slot("QUERY") != null) search() else if (p.slot("LABEL") == null && p.slot("APP") != null) open() else {
                free("label", "LABEL", Kind.LABEL)
                // "Open Instagram and go to reels": it is open, and nowhere else to go first.
                app()?.takeIf { !scene.opened || it.app?.pkg != scene.app?.pkg }?.let { put("app", it) }
                done(Act.TAP, Haste.WORD)
            }
            "tap_nth" -> { ordinal("ord"); done(Act.TAP_NTH) }
            "tap_number" -> { count("n"); done(Act.TAP_NUMBER, Haste.WORD) }
            "long_press" -> { free("label", "LABEL", Kind.LABEL); done(Act.LONG_PRESS, Haste.WORD) }
            "double_tap" -> { free("label", "LABEL", Kind.LABEL); done(Act.DOUBLE_TAP, Haste.WORD) }
            "show_numbers" -> done(Act.SHOW_NUMBERS)
            "hide_numbers" -> done(Act.HIDE_NUMBERS)
            "type" -> { free("text", "TEXT", Kind.TEXT); done(Act.TYPE, Haste.PAUSE) }
            "clear_text" -> done(Act.CLEAR_TEXT, Haste.WORD)
            "delete_word" -> { count("n"); set("unit", if (said("letter", "letters", "character", "characters", "digit", "akshar", "backspace")) "char" else "word"); done(Act.DELETE_WORD) }
            "select_all" -> done(Act.SELECT_ALL)
            "copy" -> done(Act.COPY)
            "paste" -> done(Act.PASTE)
            // "Cut …" may be on its way to "cut the call", and "send …" to "send Neha a message".
            "cut" -> done(Act.CUT, if (p.to - p.from == 1) Haste.PAUSE else Haste.WORD)
            "enter" -> if (p.to - p.from == 1 && said("enter")) done(Act.ENTER, Haste.PAUSE) else if (said("search") && said("button", "icon", "bar", "box", "symbol", "go", "open")) { slots["label"] = Value(Kind.LABEL, "search", listOf("search"), 1.0); done(Act.TAP, Haste.WORD) } else done(Act.ENTER, Haste.WORD)
            "send" -> done(Act.SEND_NOW, if (p.to - p.from == 1) Haste.PAUSE else Haste.WORD)
            "zoom_in", "zoom_out" -> { set("dir", i.substringAfter('_')); done(Act.ZOOM) }
            "refresh" -> done(Act.REFRESH)
            "next", "previous" -> {
                val next = i == "next"
                val song = said("song", "songs", "track", "gaana", "gana", "music", "tune")
                val item = said("reel", "reels", "short", "shorts", "photo", "picture", "image", "pic", "story", "stories", "status", "video", "post", "episode", "page", "tweet")
                // "Skip" can go on with "… 30 seconds", and "not this one" with what it should be instead.
                done(if (song) (if (next) Act.NEXT_TRACK else Act.PREV_TRACK) else if (item) (if (next) Act.NEXT_ITEM else Act.PREV_ITEM) else if (next) Act.NEXT else Act.PREVIOUS,
                    if (said("skip") && p.to - p.from == 1 || r.words[p.from].w == "not") Haste.PAUSE else Haste.NOW)
            }
            "comment" -> { free("text", "TEXT", Kind.TEXT); done(Act.COMMENT, Haste.END) }

            // ------------------------------------------------ calls
            "call" -> {
                person()
                // "I missed a call, call her back": whoever that was.
                if ("contact" !in slots && loose.isNotEmpty() && said("back") && p.slot("CONTACT")?.let { r.words[it.from].w in them } == true) return done(Act.CALL_BACK, Haste.PAUSE)
                val wa = messenger(); done(if (wa == "whatsapp" || wa == "w4b") Act.WA_CALL else Act.CALL, Haste.PAUSE) }
            "call_speaker" -> { person(); done(Act.CALL_SPEAKER, Haste.PAUSE) }
            "video_call" -> { person(); done(Act.VIDEO_CALL, Haste.PAUSE) }
            "redial" -> done(Act.REDIAL, Haste.PAUSE)
            "call_back" -> done(Act.CALL_BACK, Haste.PAUSE)
            "answer" -> done(Act.ANSWER, Haste.WORD)
            "reject" -> { val t = free("text", "TEXT", Kind.TEXT); if (t || said("text", "message", "msg", "reply", "tell")) set("sms", "1"); done(Act.REJECT, if (t) Haste.END else Haste.WORD) }
            "hang_up" -> done(Act.HANG_UP, Haste.WORD)
            "speaker_on", "speaker_off" -> { set("onoff", i.substringAfter('_')); done(Act.SPEAKER) }
            "mic_on", "mic_off" -> { set("onoff", i.substringAfter('_')); done(Act.MIC) }
            "hold_call" -> { set("label", "Hold"); done(Act.TAP) }
            "unhold_call" -> { set("label", "Resume"); done(Act.TAP) }
            "dialer" -> done(Act.DIALER)
            "call_log" -> done(Act.CALL_LOG)

            // ------------------------------------------------ messages
            "message" -> if (secret()) done(Act.REFUSE, Haste.END) else { person(); set("msgapp", messenger()); done(Act.MESSAGE, if (free("text", "TEXT", Kind.TEXT)) Haste.END else Haste.PAUSE) }
            // "I want to chat on WhatsApp" names nobody: the app itself.
            "open_chat" -> if (p.slot("CONTACT") == null && p.slot("APP") != null) open() else {
                person(); set("msgapp", messenger())
                // "What are you doing, bro": nobody by that name, and nothing to do with them.
                if (loose.isEmpty() && (slots["contact"]?.contactConf ?: 0.0) < 0.8) return done(Act.NOTHING, Haste.END)
                // "Text Mom …" goes on with what to tell her, or with somebody else.
                done(Act.OPEN_CHAT, if (exact && p.slot("CONTACT") != null && !(said("text", "message", "msg", "tell", "send", "whatsapp") && !said("open", "chat", "show"))) Haste.WORD else Haste.PAUSE)
            }
            "reply" -> {
                // A lone "haan" is talk, not something to send to whoever wrote last.
                if (loose.isEmpty()) return done(Act.NOTHING, Haste.END)
                if (secret()) return done(Act.REFUSE, Haste.END)
                free("text", "TEXT", Kind.TEXT)
                // "Send him …" is for the chat that is open. Only "reply …" may go to whoever wrote last.
                if (p.slot("CONTACT") == null && (loose.any { it in them } && !said("reply", "answer", "respond", "back") || loose.none { it in replying })) set("here", "1")
                if (p.slot("CONTACT") != null) { person(); set("msgapp", appKey(Kind.MSGAPP)); done(Act.REPLY_TO, Haste.END) } else done(Act.REPLY, Haste.END)
            }
            "send_photo" -> sendIt(Haste.LONG)
            "send_location" -> { person(); set("msgapp", messenger()); done(Act.SEND_LOCATION, Haste.LONG) }
            "email" -> {
                person(); free("text", "TEXT", Kind.TEXT)
                p.slot("TEXT")?.let { t -> if (t.from > 0 && r.words[t.from - 1].w in setOf("about", "regarding", "re", "subject", "titled")) set("field", "subject") }
                // "Compose a new email" is a whole wish; an email to somebody still needs its words.
                done(Act.EMAIL, if (p.slots.none { it.slot == "TEXT" || it.slot == "CONTACT" }) Haste.PAUSE else Haste.END)
            }
            "show_messages" -> {
                person(); set("msgapp", appKey(Kind.MSGAPP))
                if (said("email", "emails", "mail", "mails", "inbox", "gmail", "e-mail", "e-mails")) set("kind", "email")
                done(Act.SHOW_MESSAGES, Haste.WORD)
            }
            "open_notice" -> { person(); put("app", app()); if (said("message", "messages", "msg", "text", "chat", "sms", "dm")) set("msg", "1"); done(Act.OPEN_NOTICE, Haste.WORD) }
            "mark_read" -> { person(); set("action", "read"); if (said("all", "everything", "sab", "messages", "notifications", "chats")) set("all", "1"); done(Act.OPEN_NOTICE, Haste.WORD) }

            // ------------------------------------------------ music and video
            "play" -> play(video = false)
            "play_video" -> play(video = true)
            "resume" -> done(Act.RESUME, Haste.WORD)
            "pause" -> done(Act.PAUSE)
            "stop" -> done(Act.STOP)
            "restart_track" -> done(Act.RESTART_TRACK)
            "seek_fwd", "seek_back" -> { duration("dur"); done(if (i == "seek_fwd") Act.SEEK_FWD else Act.SEEK_BACK, if (p.slot("DUR") != null) Haste.WORD else Haste.NOW) }
            "shuffle_on", "shuffle_off" -> { set("onoff", i.substringAfter('_')); done(Act.SHUFFLE) }
            "repeat_on", "repeat_off" -> { set("onoff", i.substringAfter('_')); set("mode", if (said("all", "playlist", "queue", "album", "everything", "songs")) "all" else "one"); done(Act.REPEAT) }
            "now_playing" -> done(Act.NOW_PLAYING)
            "volume_up", "volume_down", "volume_set", "volume_max", "volume_min" -> level(Act.VOLUME, i.substringAfter('_'))
            "mute" -> done(Act.MUTE)
            "unmute" -> done(Act.UNMUTE)

            // ------------------------------------------------ camera
            "photo" -> { if (scene.opened) scene.app?.takeIf { it.pkg == SNAPCHAT }?.let { put("app", Value(Kind.APP, it.label, listOf(it.label.lowercase()), 1.0, app = it, key = it.pkg)) }; done(Act.PHOTO, Haste.WORD) }
            "selfie" -> done(Act.SELFIE, Haste.WORD)
            "front_camera" -> { set("shoot", "0"); done(Act.SELFIE, Haste.WORD) }
            "video_record" -> done(Act.VIDEO, Haste.WORD)
            "screen_record" -> { set("onoff", "on"); done(Act.SCREEN_RECORD, Haste.WORD) }
            "stop_record" -> { set("onoff", "off"); done(if (said("screen")) Act.SCREEN_RECORD else Act.STOP) }
            "scan" -> done(Act.SCAN)
            "photos" -> done(Act.PHOTOS)
            "last_photo" -> { set("media", scene.shot?.takeIf { pictures.none { said(it) } } ?: media()); done(Act.LAST_PHOTO) }

            // ------------------------------------------------ settings
            // "Turn the internet …" isn't finished: on or off is still to come.
            "on", "off", "toggle" -> setting(i).let { if (i == "toggle" && !said("toggle") && it.command.act == Act.TOGGLE) it.copy(haste = Haste.END) else it }
            "silent", "vibrate" -> { set("ringer", i); done(Act.RINGER) }
            "ringer_normal" -> { set("ringer", "normal"); done(Act.RINGER) }
            "brightness_up", "brightness_down", "brightness_set", "brightness_max", "brightness_min" -> level(Act.BRIGHTNESS, i.substringAfter('_'))
            "screen_timeout" -> { duration("dur"); done(Act.SCREEN_TIMEOUT, Haste.WORD) }
            "settings_page" -> page()
            "connect", "disconnect" -> { free("label", "LABEL", Kind.LABEL); set("onoff", if (i == "connect") "on" else "off"); done(Act.CONNECT_BT, Haste.PAUSE) }
            "connect_wifi" -> { free("label", "LABEL", Kind.LABEL); done(Act.CONNECT_WIFI, Haste.PAUSE) }
            "rotate" -> { set("mode", "flip"); done(Act.ROTATE) }
            "landscape", "portrait" -> { set("mode", i); done(Act.ROTATE) }

            // ------------------------------------------------ clock and calendar
            "alarm" -> { if (said("wake", "uthana", "utha", "jagana", "jaga", "up", "sleep")) set("wake", "1"); moment(); free("text", "TEXT", Kind.TEXT); done(Act.ALARM, whole("when", then = Haste.PAUSE)) }
            "timer" -> { durations("dur"); free("text", "TEXT", Kind.TEXT); done(Act.TIMER, whole("dur", then = Haste.PAUSE)) }
            "stopwatch_start" -> done(Act.STOPWATCH)
            "stopwatch_stop" -> { set("op", "stop"); done(Act.STOPWATCH) }
            "show_alarms" -> done(Act.SHOW_ALARMS)
            "show_timers" -> done(Act.SHOW_TIMERS)
            "dismiss_alarm" -> {
                time(words("WHEN")).let { ws -> When.clock(ws)?.let { put("time", Value(Kind.TIME, raw("WHEN")!!, ws, 1.0, clock = it)) } }
                if (said("all", "every", "alarms", "saare", "sab", "sare")) set("all", "1")
                done(Act.DISMISS_ALARM, Haste.WORD)
            }
            // "Give me a minute" is said to people.
            "snooze" -> { duration("dur"); if ("dur" !in slots && !said("snooze", "alarm", "sleep", "more", "later", "aur")) done(Act.NOTHING, Haste.END) else done(Act.SNOOZE, Haste.WORD) }
            "cancel_timer" -> { if (said("sleep")) set("sleep", "1"); done(Act.CANCEL_TIMER) }
            "remind" -> {
                moment()
                // "Write a note saying call the bank and set a reminder for it at 10."
                if (!free("text", "TEXT", Kind.TEXT) && said("it", "that", "this")) scene.last?.takeIf { it.act == Act.NOTE || it.act == Act.EVENT || it.act == Act.TYPE }?.value("text")?.let { put("text", it) }
                done(Act.REMINDER, whole("when", "text", then = Haste.LONG))
            }
            "event" -> { moment(); free("text", "TEXT", Kind.TEXT); done(Act.EVENT, whole("when", "text", then = Haste.LONG)) }
            "calendar" -> { moment(); if (said("tomorrow", "tomorrow's", "kal")) set("day", "1"); done(Act.CALENDAR, Haste.WORD) }

            // ------------------------------------------------ places
            "navigate" -> {
                free("place", "PLACE", Kind.PLACE)
                words("OPT").takeIf { it.isNotEmpty() }?.let { ws -> (Vocab.lookup(Kind.TRAVEL, ws) ?: ws.firstNotNullOfOrNull { Vocab.lookup(Kind.TRAVEL, listOf(it)) })?.let { set("travel", it) } }
                if ("travel" !in fixed) set("travel", loose.firstNotNullOfOrNull { moving[it] })
                if (said("far", "long", "distance", "door", "kitna", "kitni") || low.contains(" time will it take ") || low.contains(" time to reach ")) set("preview", "1")
                done(Act.NAVIGATE, if (words("PLACE").joinToString(" ") in ownPlaces) Haste.WORD else Haste.PAUSE)
            }
            "map_search" -> { free("place", "PLACE", Kind.PLACE); done(Act.MAP_SEARCH, Haste.PAUSE) }
            "nearby" -> { free("place", "PLACE", Kind.PLACE); done(Act.NEARBY, Haste.PAUSE) }
            "where_am_i" -> done(Act.WHERE_AM_I)
            "cab" -> {
                free("place", "PLACE", Kind.PLACE)
                val a = low
                if ("place" !in slots && !said("cab", "taxi", "uber", "ola", "rapido", "auto", "ride", "rickshaw", "rikshaw", "bike", "car")) return done(Act.NOTHING, Haste.END)
                set("cab", when { " uber " in a -> "uber"; " ola " in a -> "ola"; " rapido " in a -> "rapido"; " auto " in a -> "auto"; else -> null })
                done(Act.CAB, Haste.PAUSE)
            }
            "traffic" -> { free("place", "PLACE", Kind.PLACE); done(Act.TRAFFIC, Haste.PAUSE) }

            // ------------------------------------------------ searching and asking
            "search" -> search()
            // "Search on YouTube how to tie a tie" is asked there, whatever kind of question it is.
            "google" -> if (p.slot("APP") != null || inThere()) search() else { if (!query()) set("whole", "1"); done(Act.GOOGLE, Haste.PAUSE) }
            "translate" -> {
                free("text", "QUERY", Kind.TEXT)
                set("lang", words("LANG").lastOrNull()?.let { Vocab.lookup(Kind.LANG, listOf(it)) } ?: "hi")
                done(Act.TRANSLATE, Haste.PAUSE)
            }
            "calc" -> {
                val ws = words("QUERY").ifEmpty { plain(heard) }
                val c = Calc.parse(ws)
                if (c != null) { put("math", Value(Kind.MATH, raw("QUERY") ?: heard, ws, 1.0, calc = c, num = c.value)); done(Act.CALC, Haste.PAUSE) }
                else { free("query", "QUERY", Kind.QUERY); done(Act.GOOGLE, Haste.PAUSE) }
            }
            "weather" -> { free("place", "PLACE", Kind.PLACE); done(Act.WEATHER, Haste.PAUSE) }
            "news" -> if (p.slot("APP") != null && p.slot("QUERY") == null) open() else { free("query", "QUERY", Kind.QUERY); done(Act.NEWS, Haste.PAUSE) }
            "define" -> { free("query", "QUERY", Kind.QUERY); done(Act.DEFINE, Haste.PAUSE) }
            // "Search YouTube for how to tie a tie": YouTube is nobody to ask.
            "ask_ai" -> if (said("search", "find", "look") && names(words("APP")).let { it.isNotEmpty() && Vocab.lookup(Kind.AI, it) == null && (directory.findApp(it)?.let { a -> a.second >= 0.9 && aiKey(a.first) == null } ?: false) }) search() else {
                raw("QUERY")?.let { q -> val t = q.replace(asking, "").ifEmpty { q }; slots["query"] = Value(Kind.QUERY, t, plain(t), 1.0) }
                set("ai", assistant()); done(Act.ASK_AI, Haste.LONG)
            }

            // ------------------------------------------------ notes, sharing, facts
            "note" -> { free("text", "TEXT", Kind.TEXT); done(Act.NOTE, Haste.LONG) }
            "list_add" -> { set("list", "1"); free("item", "TEXT", Kind.ITEM); done(Act.NOTE, Haste.LONG) }
            "show_notes" -> done(Act.SHOW_NOTES)
            "downloads" -> done(Act.DOWNLOADS)
            "share" -> if (scene.shot != null && p.slot("CONTACT") != null) sendIt(Haste.LONG) else { person(); set("msgapp", appKey(Kind.MSGAPP)); done(Act.SHARE, Haste.PAUSE) }
            "time" -> done(Act.TIME)
            "date" -> done(Act.DATE)
            "battery" -> done(Act.BATTERY)
            "status" -> status()
            "storage" -> {
                if (said("ram", "memory")) set("what", "ram")
                if (loose.firstOrNull() == "open") { fixed.clear(); set("page", "storage"); done(Act.SETTINGS_PAGE, Haste.WORD) } else done(Act.STORAGE)
            }

            // ------------------------------------------------ Jarvis itself
            // "Don't …" is no more than that; "no, cancel" is about what was just done, too.
            "cancel" -> { if (!said("don't", "dont", "never", "need") || said("never mind")) set("back", "1"); done(Act.CANCEL) }
            "help" -> done(Act.HELP)
            "again" -> done(Act.AGAIN)
            "undo" -> done(Act.UNDO)
            "refuse" -> done(Act.REFUSE, Haste.END)
            // "Switch to the front camera" also has to work when the camera isn't open yet.
            "btn_flipcam" -> if (said("front", "selfie")) { set("shoot", "0"); done(Act.SELFIE, Haste.WORD) } else { set("btn", "flipcam"); done(Act.BUTTON) }
            // One thing at a time, and with a moment to say no.
            "btn_delete" -> if (said("all", "every", "everything", "sab") || p.slot("APP") != null) done(Act.NOTHING, Haste.END) else { set("btn", "delete"); done(Act.BUTTON, Haste.LONG) }
            else -> if (i.startsWith("btn_")) { set("btn", i.removePrefix("btn_")); done(Act.BUTTON) } else done(Act.NOTHING, Haste.END)
        }
    }

    // ---------------------------------------------------------------- apps

    private fun Ctx.open(): Step {
        val said = raw("APP") ?: return done(Act.NOTHING, Haste.END)
        val url = said.lowercase().replace(" ", "").removeSuffix("/")
        if (looksUrl(url)) { slots["url"] = Value(Kind.URL, url, listOf(url), 1.0, key = url); return done(Act.OPEN_URL, Haste.WORD) }
        // "Open Instagram and go to my messages": the ones in there.
        if (scene.opened && scene.app?.pkg in sociable && names(words("APP")).joinToString(" ") in inboxes) { slots["label"] = Value(Kind.LABEL, "messages", listOf("messages"), 1.0); return done(Act.TAP, Haste.WORD) }
        app()?.let { put("app", it); return done(Act.OPEN_APP, if (exact) Haste.NOW else Haste.PAUSE) }
        // Not an app: a person's chat, else whatever is called that on screen, else the web.
        val ws = names(words("APP"))
        directory.findContacts(ws).firstOrNull()?.takeIf { it.second >= 0.95 }?.let { (c, conf) ->
            slots["contact"] = Value(Kind.CONTACT, said, ws, 1.0, contact = c, contactConf = conf, key = c.name)
            set("msgapp", p.slots.filter { it.slot == "APP" }.getOrNull(1)?.let { a -> names(plain(r.said(a.from, a.to))) }?.let { a -> Vocab.lookup(Kind.MSGAPP, a) } ?: named())
            return done(Act.OPEN_CHAT, Haste.PAUSE)
        }
        exact = false
        Vocab.lookup(Kind.PAGE, ws)?.takeIf { ws.size > 1 || low.contains(" settings ") }?.let { set("page", it); return done(Act.SETTINGS_PAGE, Haste.PAUSE) }
        slots["label"] = Value(Kind.LABEL, said, ws, 1.0)
        set("soft", "1")
        return done(Act.TAP, Haste.PAUSE)
    }

    /** The app a step names, if it is on this phone. */
    private fun Ctx.app(): Value? {
        val said = raw("APP") ?: return null
        val ws = names(words("APP"))
        val (app, conf) = directory.findApp(ws) ?: return null
        exact = conf >= 0.97
        canGrow = p.slot("APP")!!.to == p.to && directory.startsLonger(Speech.words(said).map { it.w }, app.pkg)
        return Value(Kind.APP, said, ws, conf, app = app, key = app.pkg)
    }

    private fun names(ws: List<String>): List<String> {
        var w = ws
        while (w.size > 1 && w.first() in setOf("the", "my", "a", "an")) w = w.drop(1)
        while (w.size > 1 && w.last() in setOf("app", "application", "ko", "wala")) w = w.dropLast(1)
        return w
    }

    /** "on whatsapp", "in spotify" as one of a fixed set of apps. */
    private fun Ctx.appKey(kind: Kind): String? {
        val ws = names(words("APP")).ifEmpty { return null }
        return Vocab.lookup(kind, ws) ?: directory.findApp(ws)?.first?.let { a -> keyOf(kind, a) }
    }

    private fun keyOf(kind: Kind, app: AppInfo): String? {
        val map = when (kind) { Kind.MSGAPP -> ai.nexus.core.exec.Intents.messagingApps; Kind.MUSICAPP -> ai.nexus.core.exec.Intents.musicApps; else -> return null }
        return map.entries.firstOrNull { app.pkg in it.value }?.key
    }

    /** A chat app the speaker just opened: "open Telegram and message Rahul …". */
    private fun Ctx.chatApp(): String? = scene.app?.takeIf { scene.opened }?.let { keyOf(Kind.MSGAPP, it) }

    /** "WhatsApp Amit", "the Telegram chat with Neha": the app is in the words themselves. */
    private fun Ctx.named(): String? = loose.firstNotNullOfOrNull { chatNames[it] }

    private fun Ctx.messenger(): String? = appKey(Kind.MSGAPP) ?: named() ?: chatApp()

    private fun aiKey(app: AppInfo?): String? = app?.let { a -> ai.nexus.core.exec.Intents.aiApps.entries.firstOrNull { it.value.first == a.pkg }?.key }

    /** Which AI to ask: the one named, the one open, else the first one installed. */
    private fun Ctx.assistant(): String {
        val ws = names(words("APP"))
        if (ws.isNotEmpty()) (Vocab.lookup(Kind.AI, ws) ?: aiKey(directory.findApp(ws)?.first))?.let { return it }
        return aiKey(scene.app) ?: listOf("claude", "chatgpt", "gemini", "perplexity", "copilot").firstOrNull { directory.installed(ai.nexus.core.exec.Intents.aiApps.getValue(it).first) } ?: "chatgpt"
    }

    /**
     * "Send it to Priya": the picture that was just taken, or the last one if the words speak of a picture. Anything else
     * is what's on the screen, and never a photo nobody mentioned.
     */
    private fun Ctx.sendIt(haste: Haste): Step {
        person()
        val kind = if (said("video", "videos", "recording", "clip")) "video" else scene.shot ?: if (pictures.any { said(it) }) media() else null
        set("msgapp", if (kind == null) appKey(Kind.MSGAPP) else messenger())
        if (kind == null) return done(Act.SHARE, Haste.PAUSE)
        set("media", kind)
        return done(Act.SEND_PHOTO, haste)
    }

    /** The app that was just looked for in the Play Store, or being installed. */
    private fun sought(c: Command?): Value? = c?.takeIf { it.act == Act.STORE || it.act == Act.SEARCH && it.value("app")?.app?.pkg == "com.android.vending" }?.value("query")

    private fun Ctx.play(video: Boolean): Step {
        if (!free("song", "QUERY", Kind.SONG)) return done(Act.RESUME, Haste.WORD)
        slots["song"]!!.let { v ->
            // "Something by Arijit" is anything by him, "something relaxing" relaxing music, and just "something" whatever comes.
            if (v.raw.trim().lowercase() == "something else") { slots.clear(); return done(Act.NEXT_TRACK, Haste.PAUSE) }
            if (whatever.matches(v.raw.trim())) { slots.clear(); return done(Act.RESUME, Haste.PAUSE) }
            if (likes.containsMatchIn("play " + v.raw.trim().lowercase())) {
                slots["song"] = Value(Kind.SONG, ai.nexus.core.exec.Intents.LIKED, plain(ai.nexus.core.exec.Intents.LIKED), 1.0)
                set("musicapp", appKey(Kind.MUSICAPP) ?: scene.app?.let { keyOf(Kind.MUSICAPP, it) } ?: if (said("video", "videos")) "youtube" else null)
                return done(Act.PLAY, Haste.WORD)
            }
            // "Some sad songs": "sad" alone would be a song of that name.
            val some = p.slot("QUERY")!!.from.let { it > 0 && r.words[it - 1].w in setOf("some", "few", "any", "nice", "good") }
            val more = p.slot("QUERY")!!.to.takeIf { it < p.to && r.words[it].w in songs && (some || plain(v.raw).all { w -> w in moods }) }?.let { " " + r.words[it].w } ?: ""
            val s = (v.raw.trim() + more).replace(anyBy, "").let { t -> something.find(t)?.let { t.substring(it.range.last + 1) + if (video) "" else " music" } ?: t }
            if (s.isNotEmpty() && s != v.raw) slots["song"] = v.copy(raw = s, words = plain(s))
        }
        if (said("watch later")) { slots.clear(); slots["url"] = Value(Kind.URL, "Watch later", listOf("watch", "later"), 1.0, key = WATCH_LATER); return done(Act.OPEN_URL, Haste.WORD) }
        val named = p.slot("APP") != null
        val key = appKey(Kind.MUSICAPP)
        // "Open Netflix and play Stranger Things": in there.
        if (!named && scene.opened) scene.app?.takeIf { it.pkg in theatres }?.let { a -> slots["query"] = slots.remove("song")!!; slots["app"] = Value(Kind.APP, a.label, emptyList(), 1.0, app = a, key = a.pkg); return done(Act.SEARCH, Haste.PAUSE) }
        if (named && key == null) {
            // "Play Friends on Netflix": that app's own search.
            val a = directory.findApp(names(words("APP")))?.first
            if (a != null) { slots["query"] = slots.remove("song")!!; slots["app"] = Value(Kind.APP, a.label, emptyList(), 1.0, app = a, key = a.pkg); return done(Act.SEARCH, Haste.PAUSE) }
        }
        set("musicapp", key ?: scene.app?.let { keyOf(Kind.MUSICAPP, it) } ?: if (video) "youtube" else null)
        return done(Act.PLAY, Haste.PAUSE)
    }

    /** "Search gluten free menus": words right behind a search that the model left over belong to it, unless they start something else. */
    private fun Ctx.query(): Boolean {
        if (!free("query", "QUERY", Kind.QUERY)) return false
        val s = p.slot("QUERY")!!
        var to = s.to
        while (to < p.to && r.words[to].w !in after && p.slots.none { to >= it.from && to < it.to }) to++
        // "Search for" itself sometimes ends up in what is searched for.
        val whole = r.said(s.from, to)
        val bare = if ((p.from until s.from).all { r.words[it].w in Mind.links }) whole.replace(seeking, "") else whole
        if (bare != raw("QUERY")) slots["query"] = Value(Kind.QUERY, bare, plain(bare), 1.0)
        return true
    }

    /** "… what's trending on YouTube": an app at the very end that the model didn't mark as one. */
    private fun Ctx.tail(): List<String>? = (2 downTo 1).firstNotNullOfOrNull { n ->
        val at = p.to - n
        if (at - 1 <= p.from || r.words[at - 1].w !in setOf("on", "in") || p.slots.any { it.to > at - 1 }) null
        else (at until p.to).map { r.words[it].w }.takeIf { (directory.findApp(it)?.second ?: 0.0) >= 0.95 }
    }

    /** "Open YouTube and search how to cook rice": in there, unless the web was named. */
    private fun Ctx.inThere(): Boolean {
        val a = scene.app ?: return false
        if (p.slot("QUERY") == null || !said("search", "find", "look") || said("google", "web", "internet", "online", "browser", "net")) return false
        return scene.opened || a.pkg in ai.nexus.core.exec.Intents.sitePackages.values && keyOf(Kind.MSGAPP, a) == null
    }

    private fun Ctx.search(): Step {
        // "Open Maps and search for coffee shops."
        if (p.slot("QUERY") == null && p.slot("TEXT") == null && free("place", "PLACE", Kind.PLACE)) return done(Act.MAP_SEARCH, Haste.PAUSE)
        // "Go to the search and type Cristiano Ronaldo."
        val q = query() || free("query", "TEXT", Kind.QUERY)
        // "Find a recipe video on YouTube for butter chicken": both halves say what to look for.
        halves.matchEntire(heard)?.let { m ->
            val (front, app, back) = m.destructured
            val a = directory.findApp(names(plain(app)))
            if (a != null && a.second >= 0.9) {
                val what = if (plain(front).all { it in vague }) back else "$front for $back"
                slots["query"] = Value(Kind.QUERY, what, plain(what), 1.0)
                put("app", Value(Kind.APP, app, plain(app), a.second, app = a.first, key = a.first.pkg))
                return done(Act.SEARCH, Haste.PAUSE)
            }
        }
        var ws = names(words("APP"))
        // In Gmail, "search for the invoice from Amazon" is no trip to Amazon.
        if (ws.isEmpty()) tail()?.let { ws = it }
        val place = p.slot("APP")
        if (q && place != null && scene.opened && scene.app != null && place.from > p.slot("QUERY")!!.from && r.words[place.from - 1].w in setOf("from", "by", "of", "about") && directory.findApp(ws)?.first?.pkg != scene.app.pkg) {
            r.said(p.slot("QUERY")!!.from, place.to).let { slots["query"] = Value(Kind.QUERY, it, plain(it), 1.0) }
            ws = emptyList()
        }
        // … and neither is "search for the Amazon invoice".
        if (q && place != null && scene.opened && scene.app != null && place.to == p.slot("QUERY")!!.from && r.words[place.from - (if (place.from > p.from) 1 else 0)].w in setOf("the", "my", "an", "a", "that", "this", "all", "any", "last", "latest", "for") && directory.findApp(ws)?.first?.pkg != scene.app.pkg) {
            r.said(place.from, p.slot("QUERY")!!.to).let { slots["query"] = Value(Kind.QUERY, it, plain(it), 1.0) }
            ws = emptyList()
        }
        // "Google Maps", and not one word about what to look for.
        if (place != null && (p.from until p.to).all { it in place.from until place.to || r.words[it].w in Mind.links } && app() != null) { slots.remove("query"); return open() }
        // "Search on YouTube" and nothing more yet: get there, the words will come.
        if (!q) app()?.let { put("app", it); return done(Act.OPEN_APP, Haste.PAUSE) }
        if (ws.isNotEmpty()) {
            val a = directory.findApp(ws)
            val site = Vocab.lookup(Kind.SITE, ws)
            if (site == "google") return done(Act.GOOGLE, Haste.PAUSE)
            if (a != null) put("app", Value(Kind.APP, raw("APP") ?: ws.joinToString(" "), ws, a.second, app = a.first, key = a.first.pkg))
            else if (site != null) { set("site", site); return done(Act.SITE_SEARCH, Haste.PAUSE) }
        } else if (scene.opened && scene.app != null) {
            if (scene.app.pkg == ai.nexus.core.exec.Intents.GOOGLE) return done(Act.GOOGLE, Haste.PAUSE)
            slots["app"] = Value(Kind.APP, scene.app.label, emptyList(), 1.0, app = scene.app, key = scene.app.pkg)
        }
        // "Open Claude and look up how to tie a tie": that is a question for it.
        aiKey(slots["app"]?.app)?.takeIf { q && !said("chat", "chats", "history", "conversation", "conversations") }?.let { set("ai", it); return done(Act.ASK_AI, Haste.LONG) }
        return done(if (q || slots.containsKey("app")) Act.SEARCH else Act.GOOGLE, Haste.PAUSE)
    }

    // ---------------------------------------------------------------- people

    /** "Tell Rahul the OTP is 4521": codes are never passed on, whoever asks. */
    private fun Ctx.secret(): Boolean = raw("TEXT")?.let { ai.nexus.core.exec.Privacy.secret(it) } == true

    private fun Ctx.person() {
        val named = raw("CONTACT")?.removeSuffix("'s")?.removeSuffix("’s")?.let { it.replace(article, "").ifBlank { it } }
        // "Text Mom I'm late and then call her."
        // Nobody was mentioned before: it stays open who is meant, and nothing goes to the wrong one.
        val whom = if (named == null) loose.firstOrNull { it in them } else named.trim().lowercase().takeIf { it in them }
        if (whom != null) { scene.who?.takeIf { suits(whom, it) }?.let { slots["contact"] = it }; return }
        val said = named ?: return
        var ws = names(plain(said).map { it.removeSuffix("'s") })
        val at = said.trim()
        if (at.contains('@') && at.contains('.')) { slots["contact"] = Value(Kind.CONTACT, at, ws, 1.0, contact = ContactInfo(at, email = at), contactConf = 1.0, key = at); return }
        var found = directory.findContacts(ws)
        if (found.isEmpty() && ws.size > 1 && ws.last() in setOf("ji", "sir", "bhai", "bhaiya", "didi", "ko")) { ws = ws.dropLast(1); found = directory.findContacts(ws) }
        val top = found.firstOrNull()
        exact = exact && top != null && top.second >= 0.93
        slots["contact"] = if (top != null) Value(Kind.CONTACT, said, ws, 1.0, contact = top.first, contactConf = top.second, key = top.first.name)
        else Value(Kind.CONTACT, said, ws, 0.5, key = said)
    }

    /** "Tell Mom … and text him …" can't mean Mom. Names say nothing about it, only words like "Mom" do. */
    private fun suits(whom: String, who: Value): Boolean {
        val called = who.words + Speech.words(who.contact?.name ?: "").map { it.w }
        return when (whom) { "him", "he" -> called.none { it in women }; "her", "she" -> called.none { it in men }; else -> true }
    }

    // ---------------------------------------------------------------- numbers and times

    private val times = mapOf("once" to 1, "twice" to 2, "thrice" to 3)

    private fun number(ws: List<String>): Double? {
        val w = ws.map { hindi[it] ?: it }.filter { it !in setOf("times", "time", "baar", "bar", "x", "number", "option", "the", "steps", "step", "pages", "page", "words", "word", "letters", "songs") }
        times[w.singleOrNull()]?.let { return it.toDouble() }
        return Numbers.parse(w) ?: Numbers.ordinal(w)?.toDouble()
    }

    private fun Ctx.count(name: String) { val ws = words("NUM"); number(ws)?.let { put(name, Value(Kind.NUMBER, raw("NUM")!!, ws, 1.0, num = it)) } }

    private fun Ctx.ordinal(name: String) {
        val ws = words("NUM").filter { it !in setOf("the", "very", "wala", "wale", "wali", "one", "number") }.ifEmpty { words("NUM") }
        val n = places[ws.joinToString(" ")] ?: Numbers.ordinal(ws) ?: number(ws)?.toInt() ?: 1
        put(name, Value(Kind.ORDINAL, raw("NUM") ?: "first", ws, 1.0, num = n.toDouble()))
    }

    private fun Ctx.duration(name: String) {
        val slot = if (p.slot("DUR") != null) "DUR" else if (p.slot("WHEN") != null) "WHEN" else "NUM"
        val said = raw(slot) ?: return
        val ws = time(plain(said)).filter { it != "in" && it != "after" && it != "baad" && it != "mein" }
        val s = When.duration(ws) ?: return
        put(name, Value(Kind.DURATION, said, ws, 1.0, seconds = s))
    }

    /** Every length of a timer: "5 and 10 minutes" are two. */
    private fun Ctx.durations(name: String) {
        val slot = if (p.slot("DUR") != null) "DUR" else if (p.slot("WHEN") != null) "WHEN" else "NUM"
        val ws = apart(slot).filter { it != "in" && it != "after" && it != "baad" && it != "mein" }
        // "5 minutes and 30 seconds" is one, even if the model hears two.
        val several = When.lengths(ws).ifEmpty { listOf(When.duration(ws) ?: return duration(name)) }
        several.forEachIndexed { k, s -> put(if (k == 0) name else "$name${k + 1}", Value(Kind.DURATION, all(slot), ws, 1.0, seconds = s)) }
    }

    /** "Set an alarm …": without a time it isn't finished, however long its owner thinks about it. */
    private fun Ctx.whole(vararg names: String, then: Haste): Haste = if (names.all { it in slots }) then else Haste.END

    /** What stands in the step's [slot]s, wherever in the sentence they were said. */
    private fun Ctx.all(slot: String): String = p.slots.filter { it.slot == slot }.joinToString(" ") { r.said(it.from, it.to) }

    /** The words of [all]. "Tomorrow … at 5 pm" is one time in two places; with an "and" between them they are two. */
    private fun Ctx.apart(slot: String): List<String> {
        val spans = p.slots.filter { it.slot == slot }
        val out = ArrayList<String>()
        for ((k, s) in spans.withIndex()) {
            if (k > 0) {
                val between = (spans[k - 1].to until s.from).filter { i -> p.slots.none { i >= it.from && i < it.to } }.map { r.words[it].w }
                // "… at 5 and Dad at 6": whatever that is, it isn't another time for the same thing.
                if (between.any { w -> w !in more && w !in aside && nouns.values.none { it == w.removeSuffix("s") } }) break
                if (between.any { it in setOf("and", "aur", "another", "again", "also", "one") }) out += "and"
            }
            // "Every | weekday at 7": what makes it repeat belongs to the time, whichever words the model marked.
            var from = s.from
            while (k == 0 && from > p.from && r.words[from - 1].w in repeating && p.slots.none { from - 1 in it.from until it.to }) from--
            out += time(plain(r.said(from, s.to)))
        }
        return out
    }

    /** When it is for: one time or several, on one day or every so often. */
    private fun Ctx.moment() {
        val slot = if (p.slot("WHEN") != null) "WHEN" else if (p.slot("DUR") != null) "DUR" else return
        val now = world.now()
        fun soon(w: List<String>): Moment? = When.duration(w)?.let { When.moment(listOf("in") + w, now) }
        fun one(w: List<String>): Moment? = When.moment(w, now) ?: soon(w)
            ?: w.filter { it !in setOf("before", "every", "daily", "after", "lunch", "bed", "later", "sharp", "about") }.let { soon(it) ?: When.moment(it, now) }
        val said = apart(slot)
        // "Remind me to drink water every 2 hours", the first time two hours from now.
        if (p.intent == "remind") When.every(said)?.let { (secs, rest) ->
            set("every", "$secs")
            val first = one(rest)?.takeIf { it.hasTime } ?: Moment(now.plusSeconds(secs).withNano(0), hasDate = false, hasTime = true)
            return put("when", Value(Kind.WHEN, all(slot), said, 1.0, moment = first))
        }
        // "Set a daily alarm for 7": it doesn't have to stand next to the time.
        val (days, ws) = When.repeats(said) ?: (When.repeats(loose)?.first to said)
        if (p.intent != "event") days?.let { set("days", it.joinToString("")) }
        val found = When.several(ws, now).ifEmpty {
            // If all of it makes no sense, the part that does: "at 5 Dad at 6".
            listOfNotNull(one(ws) ?: p.slots.filter { it.slot == slot }.firstNotNullOfOrNull { one(time(plain(r.said(it.from, it.to)))) }
                ?: (ws.size - 1 downTo 1).firstNotNullOfOrNull { one(ws.take(it)) })
        }
        found.forEachIndexed { k, m -> put(if (k == 0) "when" else "when${k + 1}", Value(Kind.WHEN, all(slot), ws, 1.0, moment = half(m, now))) }
    }

    /** Which half of the day "at six" means: waking up and what is done every day happen in the morning, and so does "an alarm for 5 tomorrow". */
    private fun Ctx.half(m: Moment, now: LocalDateTime): Moment {
        if (!m.ambiguous || !m.hasTime) return m
        val h = m.at.hour % 12
        val early = "wake" in fixed || "days" in fixed && h in 4..11 || p.intent == "alarm" && m.hasDate && h in 4..6
        return if (early || "days" in fixed) When.settle(m, now, early) else m
    }

    /** Hindi clock words into the ones [When] reads: "sade saat baje" is 7:30, "das minute baad" is in 10 minutes. */
    private fun time(ws: List<String>): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < ws.size) {
            val w = ws[i]
            val h = ws.getOrNull(i + 1)?.let { (hindi[it] ?: it).toIntOrNull() }
            when {
                w == "sade" && h != null -> { out += "$h:30"; i++ }
                w == "sava" && h != null -> { out += "$h:15"; i++ }
                w == "paune" && h != null -> { out += "${if (h == 1) 12 else h - 1}:45"; i++ }
                w == "aadhe" || w == "aadha" || w == "adhe" -> { out += listOf("half", "an", "hour"); if (ws.getOrNull(i + 1)?.startsWith("ghant") == true) i++ }
                w == "dedh" -> { out += listOf("1.5"); }
                w in setOf("ko", "ke", "ka", "ki", "par", "pe", "tak") -> {}
                else -> out += hindi[w] ?: w
            }
            i++
        }
        return out
    }

    private fun Ctx.level(act: Act, said: String): Step {
        // "Increase the volume to 80" sets it; "… by 20" adds to it.
        val to = p.slot("NUM")?.let { n -> n.from > p.from && r.words[n.from - 1].w == "to" || r.words[n.from].w == "to" } == true
        val op = if (to && said in setOf("up", "down")) "set" else if (said == "up" && loose.any { it in quieter }) "down" else said
        set("op", op)
        var ws = words("NUM").filter { it != "to" && it != "by" }
        // "… by 20 | percent": the number belongs to it.
        p.slot("NUM")?.takeIf { it.from > p.from && ws.isNotEmpty() && percent(ws) == null }?.let { n -> ws = listOf(r.words[n.from - 1].w) + ws }
        val pct = percent(ws)
        if (pct != null) put("pct", Value(Kind.PERCENT, raw("NUM")!!, ws, 1.0, num = pct))
        else if (ws.isNotEmpty()) count("n")
        else loose.firstNotNullOfOrNull { w -> w.removeSuffix("%").toDoubleOrNull()?.takeIf { it in 0.0..100.0 } }?.let { put("pct", Value(Kind.PERCENT, "$it", loose, 1.0, num = it)) }
        if (act == Act.VOLUME) words("OPT").takeIf { it.isNotEmpty() }?.let { o -> Vocab.lookup(Kind.STREAM, o)?.let { set("stream", it) } }
        return done(act, if (op == "set") Haste.WORD else Haste.NOW)
    }

    // ---------------------------------------------------------------- settings

    private fun settings(ws: List<String>): List<String>? {
        val w = names(ws).map { it.removeSuffix("'s") }.filter { it !in setOf("phone", "phone's", "your", "its", "all", "ko") || ws.size == 1 }
        return Vocab.lookupList(Kind.SETTING, w) ?: Vocab.lookupList(Kind.SETTING, w.filter { it != "mode" && it != "the" && it != "setting" && it != "settings" })
    }

    private fun Ctx.setting(onoff: String): Step {
        // "Lights off", "don't let anyone disturb me": the thing itself is all that is left without the small words.
        val ws = words("OPT").ifEmpty { if (loose.any { it.startsWith("disturb") }) listOf("dnd") else plain(loose.filter { it !in small }.joinToString(" ")) }
        val said = raw("OPT") ?: ws.joinToString(" ")
        // "No calls, please", "turn off notifications": nothing may ring.
        if (names(ws).singleOrNull() in ringing && (onoff == "off" || "back" in loose || "again" in loose)) { slots["setting"] = Value(Kind.SETTING, said, ws, 1.0, key = "dnd", keys = listOf("dnd")); set("onoff", if (onoff == "off") "on" else "off"); return done(Act.TOGGLE, Haste.WORD) }
        // "Light mode" is the dark one switched off, not the torch.
        if (names(ws) in light) { slots["setting"] = Value(Kind.SETTING, said, ws, 1.0, key = "dark", keys = listOf("dark")); set("onoff", if (onoff == "off") "on" else "off"); return done(Act.TOGGLE) }
        val keys = settings(ws)
        set("onoff", onoff)
        if (keys == null) {
            // Not a phone setting: a switch on the screen with that name ("turn on backup").
            Vocab.lookup(Kind.RINGER, ws)?.takeIf { it != "normal" }?.let { fixed.clear(); set("ringer", if (onoff == "off") "normal" else it); return done(Act.RINGER) }
            Vocab.lookup(Kind.BUTTON, names(ws))?.takeIf { it == "captions" || it == "fullscreen" }?.let { set("btn", it); return done(Act.BUTTON, Haste.WORD) }
            exact = false
            if (raw("OPT") == null) return done(Act.NOTHING, Haste.END)
            free("label", "OPT", Kind.LABEL)
            return done(Act.TOGGLE_LABEL, Haste.PAUSE)
        }
        slots["setting"] = Value(Kind.SETTING, said, ws, 1.0, key = keys.first(), keys = keys)
        // "Turn on Wi-Fi" could still become "Wi-Fi hotspot", "data" "data saver", and "switch to light" "light mode".
        canGrow = p.slot("OPT")?.let { o ->
            o.to == p.to && (Vocab.setting.any { (k, ways) -> k !in keys && ways.any { it.startsWith(ws.joinToString(" ") + " ") } } ||
                ws == listOf("light") && o.from > 0 && r.words[o.from - 1].w != "the")
        } == true
        return done(Act.TOGGLE)
    }

    private fun Ctx.page(): Step {
        val ws = names(words("OPT")).filter { it !in setOf("settings", "setting", "page", "options", "option", "menu") || it == "options" && low.contains(" developer ") }
        val key = (if (said("update", "updates")) "update" else null) ?: Vocab.lookup(Kind.PAGE, ws) ?: Vocab.lookup(Kind.PAGE, words("OPT")) ?: Vocab.lookup(Kind.SETTING, ws)?.let { ai.nexus.core.exec.settingPage(it) }
        if (key != null) { set("page", key); return done(Act.SETTINGS_PAGE, Haste.WORD) }
        if (ws.isEmpty()) { set("page", "system"); return done(Act.SETTINGS_PAGE, Haste.WORD) }
        exact = false
        slots["query"] = Value(Kind.QUERY, raw("OPT")!!, ws, 1.0)
        // "Open Instagram and find the Netflix page": the one in there.
        val there = scene.app?.takeIf { scene.opened && said("search", "find", "look") && !said("setting", "settings") }
        if (there != null) { slots["app"] = Value(Kind.APP, there.label, emptyList(), 1.0, app = there, key = there.pkg); return done(Act.SEARCH, Haste.PAUSE) }
        directory.findApp(listOf("settings"))?.first?.let { slots["app"] = Value(Kind.APP, it.label, emptyList(), 1.0, app = it, key = it.pkg) }
        return done(Act.SEARCH, Haste.PAUSE)
    }

    private fun Ctx.status(): Step {
        val keys = settings(words("OPT"))
        when {
            keys != null -> slots["setting"] = Value(Kind.SETTING, raw("OPT")!!, words("OPT"), 1.0, key = keys.first(), keys = keys)
            said("volume", "loud", "awaaz") -> set("what", "volume")
            said("brightness", "bright") -> set("what", "brightness")
            said("silent", "vibrate", "ringer", "ring", "ringing", "mute", "vibration") -> { set("what", "ringer"); set("ringer", if (said("vibrate", "vibration")) "vibrate" else if (said("silent", "mute")) "silent" else "normal") }
        }
        return done(Act.STATUS)
    }

    private fun Ctx.media(): String = when {
        said("screenshot", "screenshots", "ss", "screen shot") -> "screenshot"
        said("video", "videos", "recording", "clip") -> "video"
        else -> "photo"
    }

    companion object {
        /** Words the lookups understand: split names joined ("you tube"), punctuation gone, nothing stripped from the front. */
        fun plain(s: String): List<String> = Words.merged(s).map { it.w }

        /** The steps that can have several times, by what they are called. */
        private val nouns = mapOf("alarm" to "alarm", "timer" to "timer", "remind" to "reminder", "event" to "event")
        /** What people say around one more time: "and another one for …". */
        private val more = setOf("and", "aur", "another", "again", "also", "one", "other", "second", "third", "then", "plus", "a", "an", "the", "for", "at", "around", "by", "set", "too")
        /** What stands between the two halves of one time: "remind me *tomorrow* to call mom *at 5*". */
        private val aside = setOf("to", "that", "me", "about", "remind", "of", "please", "it", "is", "on", "in")
        private val small = setOf(
            "no", "any", "more", "turn", "switch", "turned", "put", "make", "set", "get", "keep", "on", "off", "the", "my", "a", "an", "all", "please", "can", "could", "would", "will", "you", "it", "me", "i",
            "want", "need", "like", "to", "enable", "disable", "start", "stop", "activate", "deactivate", "just", "now", "this", "that", "and", "up", "down", "hey", "jarvis", "for", "some",
            "karo", "kar", "do", "de", "dena", "band", "bandh", "chalu", "shuru", "jalao", "jala", "bujhao", "bujha", "ko",
        )
        private val ringing = setOf("calls", "call", "notifications", "notification", "alerts", "interruptions", "people")
        private val quieter = setOf("quiet", "quieter", "softer", "softly", "lower", "kam", "dheere", "dhire")
        /** What can follow a search without being part of it. */
        private val after = setOf(
            "on", "in", "for", "from", "using", "with", "and", "then", "now", "please", "to", "at", "by", "via", "through", "again", "karo", "kar", "do", "na", "yaar", "bro", "jarvis",
            "me", "mein", "pe", "par", "ko", "or", "online", "search", "find", "look", "google", "open", "play", "click", "tap", "press", "select", "scroll",
        )
        private val whatever = Regex("(just )?((something|anything|whatever)( (nice|good|cool|new|random|fun|(that )?you (like|want|think)|i like|from my playlist))?|(a|any|some|the) (random |good |nice )?(song|songs|music|tunes?|track)|music|songs?|(this|that)( (song|one|music|track|video))?|it|the video)", RegexOption.IGNORE_CASE)
        private val likes = Regex("^(play|shuffle|start|put on) (on |my |all |the |some |from |of |music )*(liked (songs?|music|tracks?|videos?|ones|playlist|list)|(favou?rite|loved) (songs?|music|tracks?|videos?)|favou?rites|likes|(songs|music|tracks) (that )?i(ve| have)? (liked?|loved?))\\b")
        /** Slots with words of the speaker's own, where a "don't" is only a word. */
        private val free = setOf("TEXT", "QUERY", "LABEL", "CONTACT")
        /** Verbs that can be told not to happen, and what may stand between them and the "don't". */
        private val doing = setOf(
            "open", "launch", "start", "run", "call", "dial", "phone", "video", "lock", "unlock", "send", "share", "forward", "play", "pause", "stop", "resume", "turn", "switch", "put", "set",
            "cancel", "delete", "remove", "clear", "close", "quit", "exit", "kill", "type", "write", "enter", "press", "tap", "click", "hit", "select", "take", "capture", "text", "message", "msg",
            "tell", "whatsapp", "reply", "search", "google", "look", "find", "scroll", "swipe", "go", "restart", "reboot", "shut", "power", "mute", "unmute", "silence", "record", "save", "add",
            "remind", "install", "uninstall", "update", "download", "navigate", "book", "order", "change", "increase", "decrease", "raise", "lower", "reduce", "skip", "shuffle", "repeat",
            "connect", "disconnect", "read", "copy", "paste", "cut", "post", "comment", "like", "subscribe", "follow", "email", "mail", "hang", "end",
        )
        private val past = setOf(
            "called", "texted", "messaged", "whatsapped", "sent", "told", "asked", "said", "emailed", "replied", "opened", "closed", "played", "paused", "skipped", "turned", "switched", "installed",
            "uninstalled", "deleted", "locked", "unlocked", "muted", "took", "clicked", "captured", "paid", "bought", "watched", "booked",
        )
        private val inquiring = setOf("can", "could", "would", "will", "please", "did", "do", "does", "have", "has", "who", "what", "when", "where", "which", "why", "how", "if")
        private val others = setOf("we", "he", "she", "they")
        private val states = setOf("should", "will", "would", "is", "was", "are", "were", "can", "could", "might", "may", "has", "have", "had", "wants", "want", "won't", "didn't", "doesn't", "isn't", "needs", "need")
        /** What reaches another person. */
        private val reaching = setOf("call", "video_call", "call_back", "call_speaker", "redial", "message", "reply", "open_chat", "send_photo", "send_location", "email")
        private val lookingFor = setOf("search", "google", "play")
        private val wiping = Regex("^((please|can you|could you|just|do a|perform a) )*((factory|hard) reset|(wipe|erase|format) (my |the |this )?(phone|device|mobile))")
        private val repeatIt = Regex("(repeat|redo) (that|it)( again| please)*")
        /** What "tell Mom I called" can be taken for. */
        private val mistaken = setOf("call", "call_back", "call_log", "video_call", "reply", "reject", "answer", "refuse", "none", "open_chat")
        private val politely = setOf("can", "could", "would", "will", "you", "please", "just", "go", "and", "hey", "ok", "okay", "now", "then", "also", "so")
        private val before = setOf("you", "ever", "even", "just", "please", "want", "wanna", "to", "have", "need", "u", "actually")
        private val karo = setOf("kholo", "kholna", "karo", "karna", "bhejo", "bhejna", "chalao", "chalana", "bajao", "bajana", "lagao", "lagana", "dabao", "likho", "likhna")
        /** What the model makes of a "don't" that already says it right: "don't answer", "don't forget", "don't send it". */
        private val spared = setOf("cancel", "reject", "remind", "none", "silent", "vibrate", "btn_dislike")
        private val flip = Regex("((turn|switch|put|shut|set|bring) )?((it|that|this|them) )?((back|right) )?(on|off)( (it|that|them))?( (again|back|now|please))*")
        private val switching = setOf("on", "off", "back", "again", "it", "turn", "switch")
        private val takeBack = Regex("take (that|it|this) back( please| again)?")
        private val newest = Regex("(show|open|see|view)( me)?( the| my)? (last|latest|newest|most recent|recent) (photo|picture|pic|image|screenshot|selfie)( i took| that i took)?( please)?")
        private val louder = setOf("volume_up", "volume_down", "volume_set", "brightness_up", "brightness_down", "brightness_set")
        private val most = setOf("max", "maximum", "full", "highest", "fullest")
        private val least = setOf("min", "minimum", "lowest")
        private val locking = setOf("lock", "screen", "phone", "display", "off", "band", "bandh")
        private val sendThem = Regex("(send|text|message|msg|write|write to) (him|her|them)( (a|another)( quick| short)? (message|text|msg|note))?( (on|in|over|via) (whatsapp|telegram|instagram|insta|sms))?( (saying|that says|to say))?")
        private val aPicture = Regex("((the|my|this|that|a|your) )?((last|latest|newest|new|recent) )?(photo|picture|pic|selfie|screenshot|video|image)( i( just)? took)?( please)?")
        /** Only these may go to whoever wrote last; "send …" and "write …" are for the chat that is open. */
        private val replying = setOf("reply", "answer", "respond", "back", "say", "bolo", "bol", "keh", "kehna", "kaho", "jawab")
        private val polite = setOf("thanks", "okay", "ok", "sorry", "yes", "no", "hi", "hello", "hey", "bye", "welcome", "congratulations", "congrats")
        private val texting = setOf("message", "reply", "email", "type", "note")
        /** "No, *wait*", "I *mean*": what was said before is wrong. After a mere "no" that isn't certain. */
        private val instead = setOf("wait", "mean", "meant", "make", "rather")
        private val calledOff = setOf("cancel", "undo", "stop")
        private val refusing = setOf("don't", "dont", "never", "leave", "forget", "nothing", "nevermind", "ignore", "abort", "undo", "scratch", "turn", "switch")
        private val joints = setOf("at", "by", "in", "on", "with", "to", "from", "for", "after", "before", "near", "around", "until", "till")
        /** What polite words are followed by. */
        private val kindly = setOf("thanks", "thank", "you", "please", "so", "much", "very", "a", "lot", "bro", "bhai", "yaar", "dude", "man", "buddy", "dear", "sir", "ma'am", "maam", "madam", "ok", "okay", "bye", "again")
        private val days = setOf("today", "tomorrow", "tonight", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "noon", "midnight")
        private val amPm = setOf("am", "pm", "a.m.", "p.m.")
        private val clockwork = amPm + setOf("at", "by", "in", "on", "around", "about", "after", "before", "half", "past", "quarter", "to", "o'clock", "minute", "minutes", "mins", "hour", "hours", "days", "morning", "evening", "afternoon", "night", "next", "the")
        private val family = setOf(
            "mom", "mum", "mother", "mummy", "dad", "father", "papa", "brother", "sister", "wife", "husband", "son", "daughter", "uncle", "aunt", "aunty", "auntie", "cousin", "friend", "girlfriend",
            "boyfriend", "boss", "teacher", "doctor", "driver", "bhai", "didi", "grandma", "grandpa", "grandmother", "grandfather",
        )
        private val aboutThem = setOf(
            "is", "isn't", "isnt", "was", "wasn't", "are", "aren't", "were", "has", "hasn't", "had", "will", "won't", "would", "can", "can't", "does", "doesn't", "did", "didn't", "and", "or",
            "said", "says", "called", "wants", "needs", "knows", "came", "left", "went", "ka", "ki", "ke", "ko", "ne", "se", "hai", "hain", "nahi", "nahin", "bhi", "to", "aa", "ja", "aur", "aayi", "aaya", "gayi", "gaya",
        )
        private val dialling = setOf("call", "ring", "phone", "dial")
        private val women = setOf("mom", "mum", "mummy", "mumma", "mama", "maa", "ma", "mother", "mommy", "ammi", "amma", "sis", "sister", "didi", "behen", "wife", "biwi", "grandma", "nani", "dadi", "granny", "aunt", "aunty", "chachi", "mausi", "bua", "girlfriend", "daughter")
        private val men = setOf("dad", "papa", "daddy", "father", "pappa", "pa", "abbu", "baba", "pitaji", "bro", "brother", "bhai", "bhaiya", "husband", "hubby", "pati", "grandpa", "dadaji", "grandfather", "uncle", "chacha", "mamu", "boyfriend", "son")
        private val toThem = setOf("send", "text", "message", "msg", "write", "tell", "call", "ring", "phone", "dial")
        private val written = setOf("message", "reply", "reject", "email", "send")
        private val vaguely = setOf("all", "it", "this", "that", "the", "my", "now", "please")
        /** What can be put off, and what then undoes it when it is only for a while. */
        private val puttable = setOf(
            "pause", "stop", "resume", "play", "play_video", "lock", "on", "off", "silent", "vibrate", "ringer_normal", "volume_up", "volume_down", "volume_set", "volume_max", "volume_min",
            "brightness_up", "brightness_down", "brightness_set", "brightness_max", "brightness_min", "mute", "unmute", "close", "close_all", "open", "home", "screenshot", "photo", "selfie",
            "call", "video_call", "call_speaker", "message", "open_chat", "email",
        )
        private val opposite = mapOf(
            "on" to "off", "off" to "on", "silent" to "ringer_normal", "vibrate" to "ringer_normal", "mute" to "unmute", "play" to "pause", "play_video" to "pause", "resume" to "pause", "pause" to "resume", "stop" to "resume",
        )
        private val toPeople = setOf(Act.CALL, Act.CALL_SPEAKER, Act.WA_CALL, Act.VIDEO_CALL, Act.MESSAGE, Act.OPEN_CHAT, Act.EMAIL)
        private val playing = setOf("play", "play_video")
        private val winding = setOf("seek_fwd", "seek_back", "timer", "cancel_timer", "next")
        private val stills = setOf("photo", "picture", "pic", "selfie")
        private val facts = setOf("weather", "news", "define")
        private val onClock = setOf("at", "around", "tomorrow", "tonight", "every", "everyday")
        private val onDays = setOf("today", "on", "this", "next", "by", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
        private val corrected = setOf("no", "sorry", "actually", "wait", "mean", "meant", "make", "rather", "nahi", "nahin")
        private val rather = corrected + setOf("i", "it", "that")
        private val untilThen = setOf("till", "until", "til")
        private val courtesy = setOf("please", "jarvis", "na", "yaar", "bro", "ok", "okay", "thanks")
        private val endings = setOf("cancel", "stop", "off", "delete", "remove", "end", "disable", "kill", "clear")
        private val thenEnd = setOf("after", "when", "once", "as")
        private val lastSong = Regex("((and|then|please|can you) )*(stop|pause|end|turn off|switch off|shut off)( the| this| my)?( music| playing| playback| playlist| it| songs?)?( playing)? (after|when|once|as soon as) (this|the|that|the current|this current)( song| track| one| video| episode| podcast)?( ends| is over| finishes| is done| is finished| has ended| stops| end)?( please)?")
        private val newChat = Regex("((and|then|please) )*(start|open|begin|create|make)( me)?( a| the)?( brand)? new (chat|conversation)")
        private const val WATCH_LATER = "https://www.youtube.com/playlist?list=WL"
        /** Apps with films and series that Jarvis can only search. */
        private val theatres = setOf(
            "com.netflix.mediaclient", "in.startv.hotstar", "com.amazon.avod.thirdpartyclient", "com.sonyliv", "com.graymatrix.did", "com.mxtech.videoplayer.ad", "com.jio.media.ondemand", "com.disney.disneyplus",
            "com.crunchyroll.crunchyroid", "com.balaji.alt",
        )
        private val reasons = setOf("i", "i'm", "im", "it's", "its", "it", "my", "we", "we're", "this", "there's")
        /** Orders of one word that are just as often the last word of a text. */
        private val nounish = setOf("leave", "home", "back", "off", "on", "up", "down", "out", "over", "call", "lock", "rest", "break", "more", "later", "now", "alarm", "photo", "screenshot")
        private const val SNAPCHAT = "com.snapchat.android"
        private val sociable = setOf("com.instagram.android", "com.facebook.katana", "com.twitter.android", "com.linkedin.android", SNAPCHAT, "com.reddit.frontpage")
        internal val inboxes = setOf("messages", "message", "dms", "dm", "inbox", "direct messages", "chats", "message requests")
        private val repeating = setOf("every", "each", "har")
        private val pulling = setOf("pull", "drag", "slide", "swipe", "bring", "drop", "roll")
        private val shutting = setOf("close", "hide", "away", "up", "clear", "dismiss", "volume", "sound")
        private val shades = setOf("shade", "panel", "bar", "drawer", "tray", "center", "centre")
        private val seekers = setOf("find", "search", "look", "get")
        private val screens = setOf("video", "videos", "youtube", "clip", "clips", "tutorial")
        private val vague = setOf("a", "an", "some", "the", "video", "videos", "something", "anything", "clip", "clips", "me")
        private val halves = Regex("(?:find|search|look)(?: for| up| me)*(?: a| an| some| the)? (.+?) (?:on|in) ((?:\\S+ ){0,1}\\S+) (?:for|about|on) (.+)", RegexOption.IGNORE_CASE)
        private val openIt = Regex("(open|show|view|see|play|launch|check|start)( me)? (it|that|this)( up| out| to me| now| please)*")
        private val seeking = Regex("^(search( on)?( google| online| the web| the internet)?( for)?|look (up|for)|google( for)?) (?=\\S)", RegexOption.IGNORE_CASE)
        private val callThem = Regex("(call|ring|phone|dial|video call|facetime) (him|her|them|usko|unko)( up| now| back| please| on (speaker|whatsapp|video))*")
        private val tells = setOf("text", "message", "msg", "tell", "whatsapp", "ping", "ask", "inform")
        private val them = setOf("him", "her", "them", "he", "she", "usko", "use", "unko", "unhe")
        private val turns = setOf("at the end", "in the end", "at last", "at the very end", "in the last", "last of all", "first of all")
        private val pictures = arrayOf("photo", "photos", "pic", "pics", "picture", "pictures", "image", "images", "selfie", "selfies", "snap", "snaps", "screenshot", "screenshots", "ss", "foto", "tasveer")
        private val songs = setOf("songs", "song", "music", "tunes", "beats", "playlist", "gaane", "gane", "gaana", "gana", "hits")
        private val moods = setOf(
            "sad", "happy", "romantic", "love", "old", "new", "latest", "party", "workout", "gym", "relaxing", "calm", "slow", "soft", "chill", "peaceful",
            "hindi", "english", "punjabi", "bollywood", "tamil", "telugu", "haryanvi", "bhojpuri", "marathi", "bengali", "korean", "lofi", "devotional", "motivational",
            "energetic", "dance", "sleep", "study", "focus", "trending", "top", "best", "rap", "rock", "pop", "jazz", "classical", "indie", "90s", "80s", "2000s",
        )
        private val anyBy = Regex("^(something|anything|(a |any |some |the )?(songs?|music|tracks?)) (by|from|of) ", RegexOption.IGNORE_CASE)
        private val something = Regex("^(something|anything) (?!in |on |about |called |just )", RegexOption.IGNORE_CASE)

        private val article = Regex("^(the|a|an) ", RegexOption.IGNORE_CASE)
        private val asking = Regex("^(to|that|for) ", RegexOption.IGNORE_CASE)
        private val owned = Regex("^((the|my|a|an) )+", RegexOption.IGNORE_CASE)
        private val light = setOf(listOf("light", "mode"), listOf("light", "theme"), listOf("day", "mode"), listOf("bright", "mode"))
        /** Places whose names have an end, unlike "the station in …". */
        private val ownPlaces = setOf("home", "my home", "my house", "ghar", "work", "office", "my office")
        private val moving = mapOf("walk" to "w", "walking" to "w", "drive" to "d", "driving" to "d", "ride" to "l", "riding" to "l", "cycle" to "b", "cycling" to "b")
        private val chatNames = mapOf(
            "whatsapp" to "whatsapp", "telegram" to "telegram", "instagram" to "instagram", "insta" to "instagram", "snapchat" to "snapchat", "messenger" to "messenger",
        )

        private val hindi = mapOf(
            "ek" to "1", "do" to "2", "teen" to "3", "char" to "4", "chaar" to "4", "paanch" to "5", "panch" to "5", "chhe" to "6", "che" to "6", "chay" to "6",
            "saat" to "7", "sat" to "7", "aath" to "8", "ath" to "8", "nau" to "9", "das" to "10", "dus" to "10", "gyarah" to "11", "barah" to "12", "baarah" to "12",
            "pandrah" to "15", "bees" to "20", "bis" to "20", "tees" to "30", "tis" to "30", "chalis" to "40", "pachas" to "50", "sau" to "100",
        )
        private val places = mapOf(
            "last" to -1, "bottom" to -1, "final" to -1, "aakhri" to -1, "akhri" to -1, "second last" to -2, "top" to 1, "topmost" to 1, "pehla" to 1, "pehle" to 1, "pehli" to 1,
            "dusra" to 2, "doosra" to 2, "dusre" to 2, "doosre" to 2, "dusri" to 2, "teesra" to 3, "tisra" to 3, "teesre" to 3, "teesri" to 3, "chautha" to 4, "chauthe" to 4,
        )
        private val fractions = mapOf("half" to 50.0, "half way" to 50.0, "halfway" to 50.0, "fifty fifty" to 50.0, "aadha" to 50.0, "a quarter" to 25.0, "quarter" to 25.0, "a third" to 33.0, "three quarters" to 75.0, "full" to 100.0)

        fun percent(words: List<String>): Double? {
            var w = words.map { hindi[it] ?: it }
            if (w.isEmpty()) return null
            fractions[w.joinToString(" ")]?.let { return it }
            if (w.last() in setOf("percent", "%", "pc", "percentage", "pratishat")) w = w.dropLast(1)
            return Numbers.parse(w)?.takeIf { it in 0.0..100.0 }
        }

        private val site = Regex("""^(https?://)?(www\.)?[a-z0-9-]+(\.[a-z0-9-]+)*\.(com|in|org|net|co|io|ai|app|dev|me|tv|info|edu|gov|uk|us|xyz|store|shop|online|site|tech)(/\S*)?$""")
        fun looksUrl(w: String) = site.matches(w) && !w.contains('@')
    }
}
