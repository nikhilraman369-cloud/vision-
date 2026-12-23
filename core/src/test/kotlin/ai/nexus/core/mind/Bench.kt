package ai.nexus.core.mind

import ai.nexus.core.FakeWorld
import ai.nexus.core.command.Act
import ai.nexus.core.command.AppInfo
import ai.nexus.core.command.Command
import ai.nexus.core.command.ContactInfo
import ai.nexus.core.command.Directory
import ai.nexus.core.command.Kind
import ai.nexus.core.command.Vocab
import ai.nexus.core.exec.Intents
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.Random

/** The real model, the exam, and a pretend speaker. */
object Bench {
    private val dir = File(System.getProperty("brain.dir") ?: "../app/src/main/assets")
    val ready: Boolean get() = File(dir, "brain.onnx").exists()

    val pieces by lazy { Pieces(File(dir, "vocab.txt").readLines()) }
    val labels by lazy { Labels.parse(File(dir, "labels.txt").readText()) }
    val net by lazy { OrtNet(RandomAccessFile(File(dir, "brain.onnx"), "r").channel.map(FileChannel.MapMode.READ_ONLY, 0, File(dir, "brain.onnx").length())) }
    val mind by lazy { Mind(net, pieces, labels) }

    /** The owner's phone with a few more apps and people, so every name in the exam is somewhere. */
    val world = FakeWorld().apply {
        for ((l, p) in listOf(
            "Claude" to "com.anthropic.claude", "Reddit" to "com.reddit.frontpage", "BGMI" to "com.pubg.imobile", "Perplexity" to "ai.perplexity.app.android",
            "Discord" to "com.discord", "Canva" to "com.canva.editor", "Pinterest" to "com.pinterest", "Shazam" to "com.shazam.android", "Notion" to "notion.id",
        )) appList += AppInfo(l, p)
        for (n in listOf("Ananya", "Aisha", "Karan", "Simran", "Boss")) contactList += ContactInfo(n, listOf("80000 0000${contactList.size % 10}"), whatsapp = "9180000000${contactList.size}")
    }
    val directory = Directory(world)
    val meaning = Meaning(world, directory).apply { strict = true }

    // ---------------------------------------------------------------- the exam (tools/brain/eval.txt)

    class Question(val said: String, val want: List<Pair<String, List<Pair<String, String>>>>)

    /** "-Dbrain.exam=eval2.txt" takes other questions. A sealed exam is sat once, when everything is finished; eval2 has been. */
    fun exam(name: String = System.getProperty("brain.exam") ?: "eval.txt"): List<Question> = File("../tools/brain/$name").readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { line ->
        val (u, want) = line.split("=>", limit = 2)
        Question(u.trim(), want.split("|").map { part ->
            val m = Regex("""(\w+)\((.*)\)$""").find(part.trim())!!
            m.groupValues[1] to m.groupValues[2].split(";").filter { it.isNotBlank() }.map { s -> s.split("=", limit = 2).let { it[0].trim() to it[1].trim() } }
        })
    }

    private val lead = setOf("the", "a", "an", "my", "some", "any", "that", "this")
    private val timeLead = lead + setOf("at", "on", "in", "by", "for", "around", "to", "after", "about")

    fun tidy(kind: String, text: String): String {
        var ws = Speech.words(text).map { it.w }
        val l = if (kind == "WHEN" || kind == "DUR") timeLead else lead
        while (ws.size > 1 && ws[0] in l) ws = ws.drop(1)
        if (kind == "CONTACT") ws = ws.map { it.removeSuffix("'s") }
        return ws.joinToString(" ")
    }

    fun canon(intent: String, slots: List<Pair<String, String>>): String {
        val s = slots.map { (k, v) -> k + "=" + tidy(k, v) }.sorted().joinToString(";")
        if (intent == "back" && s in setOf("NUM=one", "NUM=1", "NUM=once")) return "back "
        return if ((intent == "photos" && s.isEmpty()) || (intent == "open" && s == "APP=photos")) "open APP=gallery" else "$intent $s"
    }

    fun got(r: Reading): List<String> = r.parts.map { p -> canon(p.intent, p.slots.map { it.slot to (it.from until it.to).joinToString(" ") { i -> r.words[i].w } }) }
    fun wanted(q: Question): List<String> = q.want.map { (i, s) -> canon(i, s) }

    /** What should happen on this phone for a question: the right answer turned into commands by the same code. */
    fun right(q: Question): List<Command> {
        val words = Speech.words(q.said)
        var at = 0
        val parts = q.want.map { (intent, slots) ->
            val spans = slots.map { (k, v) ->
                val vw = Speech.words(v).map { it.w }
                val from = (at..words.size - vw.size).firstOrNull { i -> vw.indices.all { words[i + it].w == vw[it] } }
                    ?: (0..words.size - vw.size).first { i -> vw.indices.all { words[i + it].w == vw[it] } }
                Span(k, from, from + vw.size)
            }
            val from = at
            at = maxOf(at, spans.maxOfOrNull { it.to } ?: at)
            Part(intent, 1f, 0f, spans, minOf(from, words.size - 1), maxOf(at, from + 1).coerceAtMost(words.size))
        }
        // Each step owns the words up to the next step's first slot, so keyword checks see the right ones.
        val fixed = parts.mapIndexed { i, p -> p.copy(to = if (i + 1 < parts.size) maxOf(p.to, (parts[i + 1].slots.minOfOrNull { it.from } ?: p.to)) else words.size) }
        return meaning.steps(Reading(q.said, words, fixed), Scene(null)).map { it.command }
    }

    // ---------------------------------------------------------------- the speaker

    class Fired(val id: Int, val command: Command, val at: Long, val wordsHeard: Int)
    class Talk(val fired: List<Fired>, val drafts: Int, val endOfSpeech: Long, val words: Int, val missed: String?)

    /**
     * Says [text] at [wordMs] a word. Each word shows up [lag] ms after it was spoken, in bunches of up to [bunch] words
     * the way a recogniser delivers them. With [hush] the phone also reports when the voice goes silent.
     */
    fun say(text: String, wordMs: Long = 330, lag: Long = 200, pauseMs: Long = 3000, scene: Scene = Scene(null), bunch: Int = 1, hush: Boolean = true, dice: Random = Random(text.hashCode().toLong()), learned: Lag = Lag()): Talk {
        val live = Live(mind, meaning, scene, pauseMs, lag = learned)
        val ws = text.trim().split(Regex("\\s+"))
        val out = ArrayList<Fired>()
        var drafts = 0
        fun take(orders: List<Order>, now: Long, heard: Int) {
            for (o in orders) { if (o is Order.Run) out += Fired(o.id, o.command, now, heard); if (o is Order.Draft) drafts += 1 }
        }
        fun run(until: Long, heard: Int) {
            while (true) { val w = live.wakeAt ?: break; if (w >= until) break; take(live.tick(w), w, heard) }
        }
        val spoken = ws.size * wordMs
        if (hush) live.voice(null, 0)
        var n = 0
        while (n < ws.size) {
            val k = minOf(ws.size, n + 1 + dice.nextInt(bunch))
            val at = k * wordMs + lag
            if (hush && k == ws.size && spoken < at) { run(spoken, n); take(live.voice(spoken, spoken), spoken, n) }
            run(at, n)
            n = k
            take(live.heard(ws.take(n).joinToString(" "), at), at, n)
        }
        val end = live.endAt!!
        run(end, n)
        take(live.finish(end), end, n)
        return Talk(out, drafts, spoken, ws.size, live.missed)
    }

    /**
     * What a run comes to: opening an app and then doing something in that same app is the same as doing it there, and
     * so is opening Settings before one of its pages.
     */
    fun effect(cs: List<Command>): List<String> {
        val out = ArrayList<Command>()
        for (c in cs) {
            val last = out.lastOrNull()
            if (last?.act == Act.OPEN_APP && home(c) == last.value("app")?.app?.pkg) out.removeAt(out.size - 1)
            out += c
        }
        return out.map { c -> if (c.act == Act.PHOTOS) "OPEN_APP[app=${world.defaultApp("gallery")}]{}" else Live.sign(c) }
    }

    /**
     * [effect] in the words of phrases.txt, without the ways two readings can be written differently and still do the
     * same: which list a value sits in, a leading "the", an alarm "in 30 minutes" or "at 3", two switches in one step.
     */
    fun plainly(effects: List<String>): List<String> = effects.flatMap { e ->
        val m = Regex("""^(\w+)\[(.*)]\{(.*)}$""").find(e) ?: return@flatMap listOf(e)
        var act = m.groupValues[1]
        val v = (m.groupValues[2].split(", ") + m.groupValues[3].split(", ")).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }.toMutableMap()
        for (k in listOf("place", "text", "label", "query", "song", "item")) v[k]?.let { t -> v[k] = tidy("", t) }
        fun app(site: String) = Intents.sitePackages[site]?.takeIf { directory.installed(it) }
        when (act) {
            "SITE_SEARCH" -> v["site"]?.let { app(it) }?.let { a -> act = "SEARCH"; v.remove("site"); v["app"] = a }
            "GOOGLE" -> if (v.containsKey("whole")) { v.remove("whole"); v.remove("query") }
            "REFUSE" -> v.clear()
            "CANCEL" -> v.remove("back")
            "ALARM" -> v.remove("dur")?.let { d -> v["when"] = world.now().plusSeconds(d.toLong()).toString() }
            "SCROLL" -> v.putIfAbsent("dir", "down")
            "SEEK_FWD" -> v.putIfAbsent("dur", "30"); "SEEK_BACK" -> v.putIfAbsent("dur", "10")
            "REPEAT" -> if (v["onoff"] == "off") v.remove("mode") else v["onoff"] = "on"
            "CALENDAR" -> v.remove("when")
            "CONNECT_BT" -> v.putIfAbsent("onoff", "on")
            "TAP" -> { v.remove("soft"); v["label"] = v["label"]?.lowercase() ?: ""; if (Vocab.lookup(Kind.BUTTON, v["label"]!!.split(' ')) != null) { act = "BUTTON"; v["btn"] = Vocab.lookup(Kind.BUTTON, v.remove("label")!!.split(' '))!! } }
            "OPEN_CHAT", "MESSAGE" -> if (v["msgapp"] == "whatsapp") v.remove("msgapp")
            "NAVIGATE" -> if (v["place"] == "home") v.remove("place")
            "BACK" -> v["n"] = (v["n"]?.toDouble()?.toInt() ?: 1).toString()
            "PLAY" -> v["song"]?.let { v["song"] = it.removeSuffix(" songs").removeSuffix(" music") }
        }
        val each = v["setting"]?.takeIf { act == "TOGGLE" }?.split('+') ?: listOf(null)
        each.map { x -> if (x != null) v["setting"] = x; act + v.toSortedMap().entries.joinToString(", ", "[", "]") }
    }

    /** The app a command ends up in by itself. */
    private fun home(c: Command): String? = when (c.act) {
        Act.OPEN_APP, Act.SEARCH -> c.value("app")?.app?.pkg
        Act.SETTINGS_PAGE -> "com.android.settings"
        Act.ASK_AI -> c.key("ai")?.let { Intents.aiApps[it]?.first }
        Act.PLAY -> c.key("musicapp")?.let { k -> Intents.musicApps[k]?.firstOrNull { directory.installed(it) } }
        Act.MESSAGE, Act.OPEN_CHAT -> c.key("msgapp")?.let { k -> Intents.messagingApps[k]?.firstOrNull { directory.installed(it) } }
        Act.STORE -> "com.android.vending"
        else -> null
    }
}
