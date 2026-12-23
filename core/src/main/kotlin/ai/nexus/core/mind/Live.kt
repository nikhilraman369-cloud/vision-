package ai.nexus.core.mind

import ai.nexus.core.command.Act
import ai.nexus.core.command.Command
import ai.nexus.core.command.Packed
import ai.nexus.core.command.Value

/** What the phone should do about one step. [id] stays the same from the first draft to the end. */
sealed interface Order {
    val id: Int

    /** Do it now. */
    data class Run(override val id: Int, val command: Command) : Order

    /** Get it ready without finishing it: open the chat, put the words in the box as they are spoken. */
    data class Draft(override val id: Int, val command: Command) : Order

    /** The speaker took it back: undo what a draft put on screen. */
    data class Drop(override val id: Int) : Order
}

/** A stretch of the transcript for the card: which step it belongs to and whether that step has run. */
data class Marked(val start: Int, val end: Int, val id: Int?, val ran: Boolean, val command: Command)

/**
 * Acts while you are still talking. Every new bit of transcript is read as a whole, and each step runs as soon as it is
 * certain: opening an app the moment its name is heard, a song after a breath, a message only once you are clearly done
 * with it. Steps always run in the order they were said, and what has run never runs again when the recogniser
 * rewrites an earlier word.
 *
 * Times are handed in, so tests can replay speech exactly.
 */
class Live(
    private val mind: Mind,
    private val meaning: Meaning,
    private val scene: Scene,
    /** Silence that ends listening; a message goes out no earlier than this. Longer than anyone waits while a key is held. */
    var pauseMs: Long = 3000,
    /** The number of the first step, so steps of two sentences never share one. */
    firstId: Int = 1,
    /** How far the words lag behind the voice on this phone. */
    private val lag: Lag = Lag(),
) {
    /** A step that ran (or is being prepared): which words of the transcript it is, and whether more words could belong to it. */
    private class Did(val id: Int, var command: Command, var at: Set<Int>, var words: List<String>, var open: Boolean) {
        val from: Int get() = at.min()
        val to: Int get() = at.max() + 1
    }

    private var words: List<String> = emptyList()
    private var reading: Reading? = null
    private var steps: List<Step> = emptyList()
    private var changedAt = 0L
    private var ended = false
    private val did = ArrayList<Did>()
    /** The step being prepared: its order number, the words it covers, and what was last asked for. */
    private var draft: Did? = null
    /** The number the next step will get. */
    var nextId = firstId
        private set

    /** Since when the voice has been silent, when the phone reports loudness. */
    private var silent: Long? = null
    /** The voice can be heard right now, so more words are on their way. */
    private var talking = false
    /** Since when, when the recogniser said that a sentence was over. The next word ends it. */
    private var paused: Long? = null
    private val quietSince: Long? get() = listOfNotNull(silent, paused).minOrNull()

    /** When [tick] should be called next if nothing new is heard; null when nothing is waiting. */
    var wakeAt: Long? = null
        private set

    /** When listening is over: nobody has spoken for the chosen pause. Null while nothing was said yet. */
    val endAt: Long? get() = if (words.isEmpty()) null else changedAt + pauseMs

    /** When the last new word was heard. */
    val heardAt: Long? get() = if (words.isEmpty()) null else changedAt

    val transcript: String get() = reading?.text ?: ""
    /** Nothing said is left undone. */
    val settled: Boolean get() = steps.indices.all { i -> steps[i].command.act == Act.NOTHING || match(i) != null }
    val ran: Int get() = did.size
    /** Where the phone is now, and what and who this sentence was about, for the next one. */
    val sceneNow: Scene get() = did.sortedBy { it.id }.fold(scene) { sc, d -> meaning.after(sc, d.command) }
    /** What sounded like something to do and made no sense: "open YouTube and *make me a sandwich*". Small talk doesn't count. */
    val missed: String? get() {
        val r = reading ?: return null
        val p = steps.firstOrNull { it.command.act == Act.NOTHING && it.part.intent != "none" && it.part.to - it.part.from > 2 }?.part ?: return null
        return r.text.substring(r.words[p.from].start, r.words[p.to - 1].end)
    }
    /** The sentence hangs in the air: "… and", "… then open". */
    val hanging: Boolean get() = words.lastOrNull() in links || steps.lastOrNull()?.let { it.command.act == Act.NOTHING && it.part.more > 0.5f } == true

    /** A new transcript (everything said so far). [pausedMs]: silence already behind it, when the recogniser says a sentence ended. */
    fun heard(text: String, now: Long, pausedMs: Long = 0): List<Order> {
        val r = read(text)
        val w = r.words.map { it.w }
        if (w != words) {
            if (w.size > words.size) silent?.let { lag.late(now - it) }
            paused = null
            val map = align(words, w)
            for (d in did) d.at = d.at.mapNotNullTo(HashSet()) { map.getOrNull(it)?.takeIf { j -> j >= 0 } }
            draft?.let { d -> d.at = d.at.mapNotNullTo(HashSet()) { map.getOrNull(it)?.takeIf { j -> j >= 0 } } }
            words = w
            changedAt = now
        }
        if (pausedMs > 0) paused = now - pausedMs
        val rest = rest(r)
        reading = rest
        val before = if (rest === r) emptyList() else did.filter { it.at.isNotEmpty() && it.to <= settledTo }
        steps = meaning.steps(rest, before.fold(scene) { sc, d -> meaning.after(sc, d.command) })
        return advance(now)
    }

    /** If the model fails for once, these words mean nothing yet; the next one brings another reading. */
    private fun read(text: String): Reading =
        try { meaning.whole(mind.read(text)) } catch (e: Exception) { if (meaning.strict) throw e; Reading(text, Speech.words(text), emptyList()) }

    /** Words before this one belong to steps that ran and are read no more. */
    private var settledTo = 0

    /**
     * "open WhatsApp open YouTube": once WhatsApp is open, "open YouTube" is a command of its own. When the reading of
     * the whole sentence glues new words onto a step that already ran, the new words are read by themselves, and count
     * as the next step if they make sense that way.
     */
    private fun rest(r: Reading): Reading {
        settledTo = 0
        val d = did.lastOrNull { it.at.isNotEmpty() } ?: return r
        val end = d.to
        if (end >= r.words.size) return r
        val merged = r.parts.indexOfFirst { it.from < end && it.to > end }
        if (merged < 0) return r
        // "open clock open | calendar": the second "open" was taken for the end of the first step, and begins the next one.
        if (merged > 0 && r.parts[merged].from > d.from && sign(meaning.steps(r, scene)[merged - 1].command) == sign(d.command)) {
            d.at = d.at.filterTo(HashSet()) { it < r.parts[merged].from }
            return r
        }
        val next = r.words[end].w
        if (d.open && next !in links) return r
        if (meaning.goesOn(d.command, next)) return r
        // "shut Spotify … down": more words, same thing. After an "and" they would be something else.
        val now = meaning.steps(r, scene)[merged].command
        if (next !in links && sign(now) == sign(d.command)) return r
        // One more time for the alarm that was just set, or a better one: [redo] sees to it.
        if (d.command.act in clocks && now.act == d.command.act || told(d.command, now) || now.act == Act.LATER) return r
        val tail = read(r.text.substring(r.words[end].start))
        val first = tail.parts.firstOrNull() ?: return r
        if (first.intent == "none" || first.sure < 0.75f || first.more > 0.5f && next !in links) return r
        settledTo = end
        return Reading(r.text, r.words, tail.parts.map { it.moved(end) })
    }

    /**
     * The recogniser's guesses at the whole transcript, most likely first. Another one is taken when the first has a name
     * nobody here has ("call Preeya") and the other asks for the same thing with one that exists. What was said from
     * [from] on may still be swapped; not once something of it has run.
     */
    fun best(guesses: List<String>, from: Int): String {
        val top = guesses.first()
        if (guesses.size == 1 || view().any { it.ran && it.end > from }) return top
        fun steps(t: String) = meaning.steps(read(t), scene)
        val a = steps(top)
        if (a.all { it.exact }) return top
        return guesses.drop(1).take(4).firstOrNull { g -> steps(g).let { b -> b.all { it.exact } && b.map { it.part.intent } == a.map { it.part.intent } } } ?: top
    }

    /** Time has passed and nothing new was heard. */
    fun tick(now: Long): List<Order> = advance(now)

    /** The voice went silent at [since], or is speaking (null). */
    fun voice(since: Long?, now: Long): List<Order> {
        if (since == silent && talking == (since == null)) return emptyList()
        talking = since == null
        silent?.let { lag.over(now - it) }
        silent = since
        if (since == null) paused = null
        return if (since == null) emptyList() else advance(now)
    }

    /** Listening is over: everything that is left runs, in order. */
    fun finish(now: Long, text: String? = null): List<Order> {
        ended = true
        silent?.let { lag.over(now - it) }
        return if (text != null) heard(text, now) else advance(now)
    }

    /** Everything is called off: what was being prepared is taken back. */
    fun callOff(): List<Order> {
        ended = true
        val d = draft ?: return emptyList()
        draft = null
        return listOf(Order.Drop(d.id))
    }

    /** The transcript cut into steps, for the card. */
    fun view(): List<Marked> {
        val r = reading ?: return emptyList()
        val done = did.filter { it.at.isNotEmpty() && it.to <= settledTo }.map { d -> Marked(r.words[d.from].start, r.words[d.to - 1].end, d.id, true, d.command) }
        return done + steps.mapIndexedNotNull { i, s ->
            if (s.command.act == Act.NOTHING) return@mapIndexedNotNull null
            val d = match(i)
            Marked(r.words[s.part.from].start, r.words[s.part.to - 1].end, d?.id ?: draft?.id?.takeIf { firstOpen() == i }, d != null, s.command)
        }
    }

    // ---------------------------------------------------------------- deciding

    private fun range(s: Step) = s.part.from until s.part.to

    /** The finished step that these words belong to. */
    private fun match(i: Int): Did? {
        val r = range(steps[i])
        return did.filter { d -> d.at.any { it in r } }.maxByOrNull { d -> d.at.count { it in r } }
    }

    private fun firstOpen(): Int = steps.indices.firstOrNull { steps[it].command.act != Act.NOTHING && match(it) == null } ?: -1

    /** The numbers of the steps that were really done; the others were called off before that. */
    private val carriedOut = HashSet<Int>()

    private fun advance(now: Long): List<Order> {
        val out = ArrayList<Order>()
        wakeAt = null
        val r = reading ?: return out
        val callOff = steps.indexOfLast { it.command.act == Act.CANCEL && it.part.sure >= 0.6f && it.part.more < 0.5f }
        /** Taken back, by the look of it. "Text Rahul I'm coming, no …" can still go on with "problem". */
        val held = ArrayList<Int>()
        for ((i, s) in steps.withIndex()) {
            val d = match(i)
            if (d != null) { redo(d, i, s, now)?.let { out += it }; continue }
            if (s.command.act == Act.NOTHING) continue
            // "… no, cancel": whatever was still waiting is forgotten, and what it had written disappears.
            val back = takenBack(r, i)
            if (i < callOff || back || ended && i == steps.size - 1 && s.haste == Haste.END && Mind.doubtful(words)) {
                draft?.let { out += Order.Drop(it.id); draft = null }
                if (back && !ended && i >= callOff) held += i else remember(nextId++, i, s)
                continue
            }
            if (sameAgain(r, i, s)) { did += did.last().let { Did(it.id, it.command, range(s).toHashSet(), range(s).map { k -> words[k] }, open = false) }; continue }
            val at = readyAt(i, s)
            if (now < at) {
                wakeAt = at
                prepare(i, s, out)
                return out
            }
            val id = newId(s, out)
            // "Set an alarm for 7 … no, cancel": it is set already, because nothing here waits. What was still waiting is forgotten above.
            val before = if (s.command.act == Act.CANCEL && s.command.flag("back")) steps.take(i).indexOfLast { it.command.act != Act.NOTHING }.takeIf { it >= 0 }?.let(::match)?.id?.takeIf { it in carriedOut } else null
            out += Order.Run(id, if (before == null) s.command else s.command.copy(fixed = s.command.fixed + ("step" to "$before")))
            carriedOut += id
            // Something else is done instead: what was taken back before it stays that way.
            for (h in held) remember(nextId++, h, steps[h])
            held.clear()
            remember(id, i, s)
        }
        // Nothing is waiting: a draft whose words turned into something else is taken back.
        draft?.let { out += Order.Drop(it.id); draft = null }
        return out
    }

    /** The draft's number when this step is what was being prepared, else a new one. */
    private fun newId(s: Step, out: MutableList<Order>): Int {
        val d = draft ?: return nextId++
        draft = null
        if (d.command.act == s.command.act && d.at.any { it in range(s) }) return d.id
        out += Order.Drop(d.id)
        return nextId++
    }

    private fun remember(id: Int, i: Int, s: Step) {
        val r = range(steps[i])
        did += Did(id, s.command, r.toHashSet(), r.map { words[it] }, open = s.haste >= Haste.PAUSE)
    }

    /** "I can't hear anything … make it louder" asks once, in two ways. "Volume up, volume up" asks twice. */
    private fun sameAgain(r: Reading, i: Int, s: Step): Boolean {
        val d = did.lastOrNull()?.takeIf { it.at.isNotEmpty() } ?: return false
        if (s.command.act in repeats || sign(d.command) != sign(s.command) || s.part.from < d.to) return false
        // "Find Rahul's number … and call him": one call, however it is put.
        if (s.command.act in calls && s.command.has("contact")) return true
        if ((d.to until s.part.from).any { words[it] in links }) return false
        return range(s).none { words[it] in again || words[it].length > 3 && words[it] in d.words }
    }

    /** "message Rahul … no wait, message Priya": the first one is dropped if it hasn't gone out. */
    private fun takenBack(r: Reading, i: Int): Boolean {
        if (steps[i].haste < Haste.PAUSE) return false
        // "Call Mom, no …": that is enough, whatever comes instead of it. After an "actually" something has to come.
        val doubt = doubts(steps[i].part)
        if (doubt.any { it in halt }) return true
        val next = steps.getOrNull(i + 1) ?: return false
        if (doubt.isNotEmpty() && next.part.to > steps[i].part.to + doubt.size) return true
        val between = (steps[i].part.to until next.part.from).map { r.words[it].w }
        return between.any { it in regret } || between.joinToString(" ").contains("i mean")
    }

    /** "Call Mom, *no wait* …": the words behind a step that take it back. The model can count them to it, or to what comes next. */
    private fun doubts(p: Part): List<String> {
        var at = p.to
        while (at > p.from + 1 && (words[at - 1] in regret || words[at - 1] in links) && p.slots.none { at - 1 in it.from until it.to }) at--
        // "Are you coming or no" takes nothing back.
        if (words.getOrNull(at) == "or") return emptyList()
        return words.drop(at).takeWhile { it in regret || it in links }.let { ws -> if (ws.any { it in regret }) ws else emptyList() }
    }

    /** The moment this step may run if nothing more is said. */
    private fun readyAt(i: Int, s: Step): Long {
        if (ended) return Long.MIN_VALUE
        // "text Rahul and Priya …" is two steps with one text: what follows them counts.
        val said = s.part.slot("TEXT")
        val next = steps.drop(i + 1).firstOrNull { said == null || it.part.slot("TEXT") != said }
        // Something that isn't part of it was said after it: "open WhatsApp and".
        val over = s.part.to < words.size
        val begun = next != null && next.part.more < 0.4f && next.part.sure >= 0.6f
        val linked = next != null && (s.part.to until next.part.from).any { words[it] in links }
        // "Open YouTube" often goes on, but it is a whole command, and "… Music" can still change it.
        val going = words.last() == "go" && words[s.part.from] in lets
        val named = s.exact && s.part.sure >= 0.9f && s.command.act in named && s.part.to - s.part.from > 1 && !going
        // "Please don't …" says nothing yet, or the opposite of what comes.
        if (!over && words.last().let { it in nots || it == "not" && words.getOrNull(words.size - 2) == "do" }) return changedAt + pauseMs
        // "Call Mom, actually …"
        if (s.haste >= Haste.PAUSE && doubts(s.part).isNotEmpty()) return changedAt + pauseMs
        // "Scroll to the …": whatever it means so far, its end is still missing. So is that of "press sign …" and "make Chrome go …".
        val cut = going || !over && !named && (words.last() in open || s.command.act == Act.TAP && words.last() in halfLabels)
        val unsure = s.part.more > 0.5f && !named || s.part.sure < 0.5f || cut
        // "Take a photo in 10 …": not now, by the look of it.
        val timing = !over && s.command.act in Packed.alone && words.size - s.part.from > 2 && (words.last() in timely || words[words.size - 2] in timely && words.last()[0].isDigit())
        // "Take a screenshot and send it … to Rahul": only after "type hello" is "send it" sure to be complete.
        val whom = !over && s.command.act == Act.SEND_NOW && steps.take(i).none { it.command.act == Act.TYPE }
        val quiet = if (timing || whom) Quiet.PAUSE else when (s.haste) {
            Haste.NOW -> when {
                over && !unsure || begun -> Quiet.NONE
                // Even if the sentence goes on ("open WhatsApp … and find Mom"), this is never wrong to have done already.
                !s.canGrow && (named || s.exact && s.command.act in head && !unsure && s.part.sure >= 0.9f && s.part.to - s.part.from > 1) -> Quiet.NONE
                unsure -> Quiet.PAUSE
                s.canGrow || s.part.more > 0.06f || s.part.sure < 0.8f || s.part.to - s.part.from == 1 -> Quiet.BREATH
                else -> Quiet.NONE
            }
            Haste.WORD -> if (over && !unsure || begun) Quiet.NONE else if (unsure) Quiet.PAUSE else Quiet.BREATH
            // "An alarm for 6 and …" may well go on with "7 am", and "text Mom and …" with "Dad".
            Haste.PAUSE -> if (begun || linked) Quiet.NONE else if (unsure) Quiet.LONG else if (over && !(s.command.act in listed && words.last() in links)) Quiet.BREATH else Quiet.PAUSE
            Haste.LONG -> if (begun || linked) Quiet.NONE else if (unsure) Quiet.END else Quiet.LONG
            Haste.END -> when {
                next == null || !next.exact || next.command.act == Act.NOTHING -> Quiet.END
                begun && next.part.sure >= 0.8f -> Quiet.NONE
                // The next command isn't complete yet, but it is one: "… home by nine and open Maps".
                next.part.sure >= 0.9f -> Quiet.PAUSE
                else -> Quiet.END
            }
        }
        if (quiet == Quiet.NONE) return Long.MIN_VALUE
        if (quiet == Quiet.END) return changedAt + pauseMs
        // The voice goes on but no words come, or it went on after the last one: the recogniser is catching its breath, not
        // the speaker.
        val still = talking || quietSince != null
        val byWords = changedAt + minOf(if (still) quiet.words * 8 / 5 else quiet.words, pauseMs)
        // The voice may be silent while its last word is still on the way.
        val byVoice = quietSince?.let { maxOf(changedAt, it + minOf(maxOf(quiet.voice, lag.ms + 60), pauseMs)) } ?: return byWords
        return minOf(byWords, byVoice)
    }

    /**
     * How long it must be quiet before a step runs, in milliseconds: since the [voice] fell silent, or since the last
     * new [words] when the phone gives no loudness or the room is too loud to tell.
     */
    private enum class Quiet(val voice: Long, val words: Long) { NONE(0, 0), BREATH(260, 480), PAUSE(650, 900), LONG(1300, 1600), END(0, 0) }

    // ---------------------------------------------------------------- after it ran

    /**
     * A step that already ran reads differently now ("open YouTube" became "open YouTube Music"): run the new meaning if
     * the words really changed, nothing ran after it, and doing it twice does no harm.
     */
    private fun redo(d: Did, i: Int, s: Step, now: Long): Order? {
        val w = range(s).map { words[it] }
        // "Text Mom and … Dad I'm here": her chat is open already, and now there is something to send.
        if (w == d.words && !(d.command.act == Act.OPEN_CHAT && s.command.act == Act.MESSAGE)) return null
        if (alike(d.command, s.command)) { d.at = range(s).toHashSet(); d.words = w; return null }
        val clock = d.command.act in clocks && s.command.act == d.command.act
        // "Lock the phone … in 5 minutes", "… at 11 … 30".
        val put = s.command.act == Act.LATER && (d.command.act in Packed.alone || d.command.act == Act.LATER)
        if (did.last() !== d || d.command.act !in harmless && !clock && !put && !told(d.command, s.command) || s.command.act == Act.NOTHING) return null
        if (now < readyAt(i, s)) { wakeAt = readyAt(i, s); return null }
        val c = if (clock) more(d.command, s.command) else rest(d.command, s.command)
        d.command = s.command; d.at = range(s).toHashSet(); d.words = w
        return c?.let { Order.Run(d.id, it) }
    }

    /**
     * An alarm that was already set when its owner went on: only the times that are new ("… and another for 7"), or all of
     * it when it was corrected ("7 … 30"), which takes the place of the first. Timers can't be taken back.
     */
    private fun more(old: Command, new: Command): Command? {
        val name = if (new.act == Act.TIMER) "dur" else "when"
        val had = old.all(name); val has = new.all(name)
        val same = old.text("text") == new.text("text") && old.fixed == new.fixed
        // "In 10 minutes" is another minute by now, but still the same words.
        if (same && had.map { it.words } == has.map { it.words } && had.size == has.size) return null
        val fresh = has.filter { v -> had.none { it.seconds == v.seconds && it.moment?.at == v.moment?.at } }
        if (same && fresh.size == has.size - had.size && fresh.isNotEmpty() && had.isNotEmpty())
            return new.copy(slots = new.slots.filterKeys { !it.startsWith(name) } + fresh.mapIndexed { k, v -> (if (k == 0) name else "$name${k + 1}") to v }, fixed = new.fixed + ("plus" to "1"))
        return new.takeIf { new.act != Act.TIMER }
    }

    /** "Reject the call and … text him I'm driving": it is declined already, and now there is something to tell the caller. */
    private fun told(old: Command, new: Command) = (old.act == Act.REJECT || old.act == Act.HANG_UP) && new.act == Act.REJECT && new.text("text") != null

    /** What is left to do: "scroll down" already scrolled once when it turns out to be "scroll down three times". */
    private fun rest(old: Command, new: Command): Command? {
        if (old.act != new.act) return new
        fun less(slot: String, by: Double): Command? {
            val v: Value = new.value(slot) ?: return new
            val left = (v.num ?: return new) - by
            return if (left < 1) null else new.copy(slots = new.slots + (slot to v.copy(num = left)))
        }
        return when (new.act) {
            Act.BACK, Act.SCROLL, Act.SWIPE, Act.DELETE_WORD -> if (old.key("dir") != new.key("dir")) new else less("n", old.num("n") ?: 1.0)
            Act.VOLUME -> if (old.text("op") == new.text("op") && new.text("op") in setOf("up", "down") && old.value("pct") == null) less("pct", 10.0) else new
            Act.BRIGHTNESS -> if (old.text("op") == new.text("op") && new.text("op") in setOf("up", "down") && old.value("pct") == null) less("pct", 15.0) else new
            else -> new
        }
    }

    // ---------------------------------------------------------------- getting ready

    private fun prepare(i: Int, s: Step, out: MutableList<Order>) {
        val d = draft
        val same = d != null && d.command.act == s.command.act && d.at.any { it in range(s) }
        if (!draftable(s)) { if (d != null && !same) { out += Order.Drop(d.id); draft = null }; return }
        val c = soFar(s.command)
        if (d != null && same) {
            if (sign(d.command) == sign(c)) return
            d.command = c; d.at = range(s).toHashSet()
            out += Order.Draft(d.id, c)
            return
        }
        if (d != null) out += Order.Drop(d.id)
        val id = nextId++
        draft = Did(id, c, range(steps[i]).toHashSet(), emptyList(), open = true)
        out += Order.Draft(id, c)
    }

    /** "how to make cake and …": the "and" most likely leads to the next command, so it isn't written yet. */
    private fun soFar(c: Command): Command {
        val v = c.value("text") ?: return c
        val short = v.raw.replace(dangling, "")
        return if (short.isEmpty() || short == v.raw) c else c.copy(slots = c.slots + ("text" to v.copy(raw = short, words = v.words.dropLast(v.raw.substring(short.length).trim().split(' ').size))))
    }

    private fun draftable(s: Step): Boolean {
        val c = s.command
        if (s.part.sure < 0.75f) return false
        return when (c.act) {
            Act.TYPE -> !c.text("text").isNullOrBlank()
            Act.REPLY -> !c.text("text").isNullOrBlank()
            // The chat opens once it is certain whose it is: a word after the name was heard.
            Act.MESSAGE -> s.exact && c.value("text")?.words.orEmpty().isNotEmpty()
            Act.ASK_AI -> c.value("query")?.words.orEmpty().size >= 2
            Act.PLAY -> !c.text("song").isNullOrBlank()
            else -> false
        }
    }

    companion object {
        private val links = Mind.links
        /** No sentence ends with one of these. */
        private val open = setOf("to", "the", "a", "an", "my", "by", "for", "at", "of", "with", "from", "till", "until", "into", "go")
        /** What a time begins with. */
        private val timely = setOf("in", "after")
        private val nots = setOf("don't", "dont", "never", "forget")
        private val lets = setOf("make", "let", "have")
        private val halfLabels = setOf("sign", "log")
        private val dangling = Regex("(\\s+(and|then|aur|phir))+$", RegexOption.IGNORE_CASE)

        private val again = setOf("again", "more", "once", "another", "aur", "phir", "next")

        /** Saying these in different words still means doing them again. */
        private val repeats = setOf(Act.SCROLL, Act.SWIPE, Act.BACK, Act.NEXT, Act.PREVIOUS, Act.NEXT_ITEM, Act.PREV_ITEM, Act.NEXT_TRACK, Act.PREV_TRACK, Act.TAP, Act.TAP_NTH, Act.TAP_NUMBER, Act.ENTER, Act.DELETE_WORD, Act.SEEK_FWD, Act.SEEK_BACK, Act.ZOOM, Act.TYPE)

        private val calls = setOf(Act.CALL, Act.WA_CALL, Act.CALL_SPEAKER, Act.VIDEO_CALL)

        private val regret = Mind.regret
        /** Those that stop somebody by themselves. */
        private val halt = setOf("no", "wait", "nahi", "nahin", "ruko", "oops")

        /** Done the moment the thing they name is heard. */
        private val named = setOf(Act.OPEN_APP, Act.TOGGLE)

        /** More words only add to these ("volume up … by 20"), and [redo] does the rest. */
        private val head = setOf(Act.VOLUME, Act.BRIGHTNESS, Act.SCROLL, Act.RINGER, Act.HOME)

        /** One of these can be set for several times, and their owner may still be adding one. */
        private val clocks = setOf(Act.ALARM, Act.TIMER, Act.REMINDER)

        /** After an "and", these may get one more: "an alarm for 6 and 7", "text Mom and Dad". */
        private val listed = clocks + Act.OPEN_CHAT

        /** Doing one of these again with the corrected words is what the speaker wants. */
        private val harmless = setOf(
            Act.OPEN_APP, Act.HOME, Act.BACK, Act.RECENTS, Act.LAST_APP, Act.NOTIFICATIONS, Act.QUICK_SETTINGS, Act.CLOSE_PANEL,
            Act.SCROLL, Act.SCROLL_EDGE, Act.SWIPE, Act.TAP, Act.TYPE, Act.DELETE_WORD, Act.ZOOM, Act.SHOW_NUMBERS, Act.HIDE_NUMBERS,
            Act.PLAY, Act.RESUME, Act.PAUSE, Act.VOLUME, Act.MUTE, Act.UNMUTE, Act.TOGGLE, Act.RINGER, Act.BRIGHTNESS, Act.SCREEN_TIMEOUT,
            Act.SETTINGS_PAGE, Act.ROTATE, Act.SHOW_ALARMS, Act.SHOW_TIMERS, Act.CALENDAR, Act.NAVIGATE, Act.MAP_SEARCH, Act.NEARBY,
            Act.WHERE_AM_I, Act.CAB, Act.TRAFFIC, Act.SEARCH, Act.GOOGLE, Act.SITE_SEARCH, Act.OPEN_URL, Act.TRANSLATE, Act.CALC,
            Act.WEATHER, Act.NEWS, Act.DEFINE, Act.OPEN_CHAT, Act.SHOW_MESSAGES, Act.PHOTOS, Act.LAST_PHOTO, Act.DOWNLOADS, Act.SHOW_NOTES,
            Act.TIME, Act.DATE, Act.BATTERY, Act.STATUS, Act.STORAGE, Act.DIALER, Act.CALL_LOG, Act.STORE, Act.APP_INFO, Act.SELFIE, Act.PHOTO,
        )

        private val searches = setOf(Act.SEARCH, Act.GOOGLE)

        /** The same thing in other words, or the same search with its place no longer mentioned. */
        private fun alike(old: Command, new: Command): Boolean = sign(old) == sign(new) ||
            // "Open Instagram and go to reels": the app it is in was only named once more.
            old.act == Act.TAP && new.act == Act.TAP && old.text("label") == new.text("label") && (old.value("app") == null) != (new.value("app") == null) ||
            old.act in searches && new.act in searches && old.text("query") == new.text("query") && (new.value("app") == null || new.value("app")?.app == old.value("app")?.app)

        /** Two commands with the same signature do the same thing. */
        fun sign(c: Command): String = c.act.name + c.slots.map { (k, v) ->
            if (k == "n" && v.num == 1.0) "" else k + "=" + (v.app?.pkg ?: v.contact?.name ?: v.keys.takeIf { it.isNotEmpty() }?.joinToString("+") ?: v.key ?: v.num ?: v.seconds ?: v.moment?.at ?: v.raw.trim().lowercase())
        }.filter { it.isNotEmpty() }.sorted() + c.fixed.toSortedMap()

        /** Where each old word went in the new transcript (-1 if it is gone), so finished steps keep their place. */
        fun align(old: List<String>, new: List<String>): IntArray {
            val map = IntArray(old.size) { -1 }
            var a = 0
            while (a < old.size && a < new.size && old[a] == new[a]) { map[a] = a; a++ }
            var eo = old.size
            var en = new.size
            while (eo > a && en > a && old[eo - 1] == new[en - 1]) { eo--; en--; map[eo] = en }
            val n = eo - a
            val m = en - a
            if (n == 0 || m == 0) return map
            // Cheapest way to rewrite the old middle into the new one; a replaced word keeps its place.
            val cost = Array(n + 1) { IntArray(m + 1) }
            for (i in 0..n) cost[i][0] = i
            for (j in 0..m) cost[0][j] = j
            for (i in 1..n) for (j in 1..m) {
                val sub = cost[i - 1][j - 1] + if (old[a + i - 1] == new[a + j - 1]) 0 else 1
                cost[i][j] = minOf(sub, cost[i - 1][j] + 1, cost[i][j - 1] + 1)
            }
            var i = n
            var j = m
            while (i > 0 && j > 0) {
                val sub = cost[i - 1][j - 1] + if (old[a + i - 1] == new[a + j - 1]) 0 else 1
                when {
                    cost[i][j] == sub -> { map[a + i - 1] = a + j - 1; i--; j-- }
                    cost[i][j] == cost[i - 1][j] + 1 -> i--
                    else -> j--
                }
            }
            return map
        }
    }
}
