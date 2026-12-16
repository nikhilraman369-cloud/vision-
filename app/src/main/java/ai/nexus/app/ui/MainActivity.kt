package ai.nexus.app.ui

import ai.nexus.app.sys
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ai.nexus.app.HistoryItem
import ai.nexus.app.JarvisApp
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Source
import ai.nexus.app.listen.Stage
import ai.nexus.app.service.JarvisService
import ai.nexus.app.ui.Theme.chip
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.gone
import ai.nexus.app.ui.Theme.label
import ai.nexus.app.ui.Theme.lp
import ai.nexus.app.ui.Theme.surface
import ai.nexus.app.ui.Theme.text
import ai.nexus.core.command.Act
import ai.nexus.core.command.Cat
import ai.nexus.core.command.Entry
import ai.nexus.core.command.Phrasebook
import ai.nexus.core.exec.Intents
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** Jarvis's own screen: talk or type, finish setup, see what it did; the command guide; and settings. */
class MainActivity : Activity() {
    private val app by lazy { JarvisApp.get(this) }
    private val cleanups = ArrayList<() -> Unit>()

    private lateinit var root: FrameLayout
    private lateinit var pages: FrameLayout
    private lateinit var status: TextView
    private val tabs = ArrayList<Pair<NavIcon, TextView>>()
    private var tab = 0
    private var pageViews = arrayOfNulls<View>(3)

    // Home
    private lateinit var orb: HeroOrb
    private lateinit var orbTitle: TextView
    private lateinit var orbDetail: TextView
    private lateinit var typer: Typewriter
    private lateinit var previewPill: LinearLayout
    private lateinit var previewIcon: Glyph
    private lateinit var previewText: TextView
    private lateinit var bgTag: TextView
    private lateinit var actionRow: LinearLayout
    private lateinit var input: EditText
    private lateinit var nowBox: LinearLayout
    private lateinit var setupBox: LinearLayout
    private lateinit var statsBox: LinearLayout
    private lateinit var historyBox: LinearLayout
    private lateinit var extrasBox: LinearLayout
    private lateinit var homeScroll: ScrollView
    private var shownState: SessionState? = null
    private var resumed = false

    // The tab bar's sliding light.
    private lateinit var indicator: View
    private val tabCells = ArrayList<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION }
        build()
        cleanups += app.session.observe { renderSession(it) }
        cleanups += app.session.observeLevel { v -> runOnUiThread { orb.level(v) } }
        cleanups += app.prefs.onChange { runOnUiThread { renderHistory() } }
        if (intent?.getBooleanExtra(EXTRA_SETUP, false) == true) select(0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SETUP, false)) { select(0); homeScroll.post { homeScroll.smoothScrollTo(0, setupBox.top) } }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        app.session.stepAside = { moveTaskToBack(true) }
        app.session.screenInFront = true
        renderSetup()
        renderHistory()
        renderSession(app.session.state)
        JarvisService.ensure(this)
    }

    override fun onPause() {
        resumed = false
        if (::typer.isInitialized) typer.stop()
        app.session.stepAside = null
        app.session.screenInFront = false
        super.onPause()
    }

    override fun onDestroy() { cleanups.forEach { it() }; super.onDestroy() }

    @Deprecated("Permissions")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        renderSetup()
        JarvisService.ensure(this)
        app.world.invalidateContacts()
        app.session.refreshBias(force = true)
        ai.nexus.app.listen.HeadsetVr.init(this)
    }

    // ================================================================ frame: top bar, pages, tab bar

    private fun build() {
        root = FrameLayout(this).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF0F1622.toInt(), Theme.BG, Theme.BG)) }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(22), dp(14), dp(18), dp(8)) }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(text(22f, Theme.TEXT, Theme.bold, "JARVIS").apply { letterSpacing = 0.28f })
        brand.addView(text(11.5f, Theme.TEXT_FAINT, Theme.regular, "Your phone, by voice").apply { letterSpacing = 0.04f }, lp(t = dp(3)))
        top.addView(brand, lp(0, -2, weight = 1f))
        status = label().apply { setPadding(dp(12), dp(7), dp(12), dp(7)) }
        top.addView(status, LinearLayout.LayoutParams(-2, -2))
        column.addView(top)

        pages = FrameLayout(this)
        column.addView(pages, lp(-1, 0, weight = 1f))

        // The tab bar: a floating dock with a light that slides to the chosen tab.
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        indicator = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Theme.withAlpha(Theme.AURORA_A, 60), Theme.withAlpha(Theme.AURORA_B, 38))).apply {
                cornerRadius = dp(20).toFloat(); setStroke(dp(1), Theme.withAlpha(Theme.AURORA_A, 92))
            }
        }
        listOf("Home", "Commands", "Settings").forEachIndexed { i, name ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(0, dp(7), 0, dp(6))
                background = Theme.ripple(Theme.rounded(0, dp(20).toFloat()))
                isClickable = true
                contentDescription = name
                setOnClickListener { select(i) }
            }
            val icon = NavIcon(this, i)
            val lbl = text(11f, Theme.TEXT_FAINT, Theme.bold, name)
            cell.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
            cell.addView(lbl, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
            tabs += icon to lbl
            tabCells += cell
            bar.addView(cell, lp(0, -2, weight = 1f))
        }
        val dock = FrameLayout(this).apply {
            background = Theme.rounded(0xF20D0D12.toInt(), dp(26).toFloat(), dp(1), Theme.LINE)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            elevation = dp(12).toFloat()
        }
        // Sized from the chosen tab once laid out; a size of its own would stretch the dock.
        dock.addView(indicator, FrameLayout.LayoutParams(0, 0))
        dock.addView(bar, FrameLayout.LayoutParams(-1, -2))
        val barWrap = FrameLayout(this).apply { setPadding(dp(16), dp(6), dp(16), dp(12)) }
        barWrap.addView(dock)
        column.addView(barWrap)

        root.setOnApplyWindowInsetsListener { _, insets ->
            val (t, b) = if (Build.VERSION.SDK_INT >= 30) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                sys.top to maxOf(sys.bottom, ime.bottom)
            } else @Suppress("DEPRECATION") (insets.systemWindowInsetTop to insets.systemWindowInsetBottom)
            column.setPadding(0, t, 0, b)
            insets
        }
        setContentView(root)
        select(0)
    }

    private fun select(i: Int) {
        val old = pageViews[tab]
        val moved = i != tab
        tab = i
        tabs.forEachIndexed { k, (icon, lbl) -> icon.active = k == i; lbl.setTextColor(if (k == i) Theme.TEXT else Theme.TEXT_FAINT) }
        moveIndicator(i, animate = moved)
        if (::typer.isInitialized) { if (i == 0 && resumed && app.session.state.stage == Stage.IDLE) typer.start() else typer.stop() }
        val v = pageViews[i] ?: when (i) { 0 -> home(); 1 -> commands(); else -> settings() }.also { pageViews[i] = it; pages.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        if (old != null && old !== v) old.animate().alpha(0f).setDuration(120).withEndAction { old.visibility = View.GONE }.start()
        v.visibility = View.VISIBLE
        v.alpha = 0f; v.translationY = dp(8).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(200).start()
        hideKeyboard()
    }

    /** Slides the tab bar's light under tab [i]. */
    private fun moveIndicator(i: Int, animate: Boolean) {
        val cell = tabCells.getOrNull(i) ?: return
        if (cell.width == 0) { cell.post { moveIndicator(i, false) }; return }
        if (indicator.layoutParams.width != cell.width || indicator.layoutParams.height != cell.height) indicator.layoutParams = indicator.layoutParams.apply { width = cell.width; height = cell.height }
        val x = cell.left.toFloat()
        if (animate) indicator.animate().translationX(x).setDuration(300).setInterpolator(OvershootInterpolator(0.9f)).start()
        else { indicator.animate().cancel(); indicator.translationX = x }
    }

    private fun scroll(content: View) = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        isFillViewport = true
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(content)
    }

    private fun column(padTop: Int = 4) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(padTop), dp(18), dp(28)) }

    private fun sectionTitle(text: String) = label(text, Theme.TEXT_FAINT).apply { setPadding(dp(4), dp(22), 0, dp(10)) }

    // ================================================================ home

    private fun home(): View {
        val col = column(padTop = 0)

        // The living orb on its glowing floor. Tap it to talk.
        orb = HeroOrb(this).apply { setOnClickListener { hideKeyboard(); app.session.toggle(Source.APP) }; contentDescription = "Talk to Jarvis" }
        col.addView(orb, lp(-1, dp(286)))
        orbTitle = text(25f, Theme.TEXT, Theme.bold, greeting()).apply { gravity = Gravity.CENTER; maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
        col.addView(orbTitle, lp(l = dp(12), r = dp(12)))

        // A hint that types real commands, one after another. Tap it to put the one on screen in the box.
        typer = Typewriter(this).apply {
            gravity = Gravity.CENTER
            phrases = hints()
            setOnClickListener { current?.let { fill(it) } }
        }
        col.addView(typer, lp(t = dp(10), l = dp(8), r = dp(8)))

        // While you talk: what Jarvis is about to do, read live from your words.
        previewIcon = Glyph(this, "spark", Theme.ACCENT)
        previewText = text(14f, Theme.TEXT, Theme.bold).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        previewPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(15), dp(9))
            addView(previewIcon, LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(9) })
            addView(previewText, LinearLayout.LayoutParams(-2, -2))
            visibility = View.GONE
        }
        col.addView(centered(previewPill, top = dp(14)), lp(l = dp(8), r = dp(8)))
        bgTag = label("In the background", Theme.ACCENT).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        col.addView(bgTag, lp(t = dp(12)))
        orbDetail = text(13.5f, Theme.TEXT_DIM, Theme.regular).apply { gravity = Gravity.CENTER; maxLines = 4; visibility = View.GONE }
        col.addView(orbDetail, lp(t = dp(8), l = dp(18), r = dp(18)))

        // Answers to a question, or the natural next steps after a result.
        actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE }
        col.addView(centered(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
            addView(actionRow)
        }, top = dp(12)))

        // Type instead of talking.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Theme.rounded(Theme.SURFACE, dp(26).toFloat(), dp(1), Theme.LINE)
            setPadding(dp(18), dp(4), dp(5), dp(4))
        }
        input = EditText(this).apply {
            hint = "Type a command"
            setHintTextColor(Theme.TEXT_FAINT); setTextColor(Theme.TEXT); textSize = 15.5f
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, id, ev -> if (id == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { send(); true } else false }
        }
        row.addView(input, lp(0, -2, weight = 1f))
        val go = text(18f, Theme.ON_ACCENT, Theme.bold, "→").apply {
            gravity = Gravity.CENTER
            background = Theme.ripple(Theme.rounded(Theme.ACCENT, dp(22).toFloat()))
            isClickable = true
            setOnClickListener { send() }
            contentDescription = "Run"
        }
        row.addView(go, LinearLayout.LayoutParams(dp(44), dp(44)))
        col.addView(row, lp(t = dp(24)))

        // One-tap commands for right now: your habits at this hour first.
        nowBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(nowBox)

        // What Jarvis still needs (only the essentials).
        setupBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(setupBox)

        // Today, the week, the streak.
        statsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(statsBox)

        // What you said lately, as a timeline.
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(historyBox)

        // Optional switches, each unlocking more.
        extrasBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(extrasBox)

        // Every way to start Jarvis.
        col.addView(sectionTitle("Start Jarvis from anywhere"))
        col.addView(waysCard())

        homeScroll = scroll(col)
        renderSetup(); renderHistory()
        return homeScroll
    }

    /** [v] centred on its row; its top margin only counts while it shows. */
    private fun centered(v: View, top: Int = 0) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(v, LinearLayout.LayoutParams(-2, -2).apply { topMargin = top })
    }

    private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..23 -> "Good evening"
        else -> "Hello, night owl"
    }

    /** Real commands for the typing hint, in a fresh order each day. Every phrasebook example is tested. */
    private fun hints(): List<String> {
        val acts = listOf(Act.PLAY, Act.MESSAGE, Act.TOGGLE, Act.ALARM, Act.CALL_SPEAKER, Act.REMINDER, Act.NAVIGATE, Act.BRIGHTNESS, Act.TIMER,
            Act.CALC, Act.SEND_LOCATION, Act.NEARBY, Act.VOLUME, Act.REPLY_TO, Act.WA_CALL, Act.NOTE, Act.OPEN_APP, Act.SEND_PHOTO)
        val picks = acts.flatMap { a -> Phrasebook.entries.filter { it.act == a }.flatMap { it.examples.take(2) } }.filter { it.trim().split(' ').size >= 3 }
        return (picks + "turn on wifi and open YouTube").distinct().shuffled(kotlin.random.Random(LocalDate.now().toEpochDay()))
    }

    /**
     * Up to four one-tap commands for right now. First the things you often say around this hour (from your own
     * history, on the phone), then good bets for the time of day.
     */
    private fun suggestions(): List<Pair<String, Boolean>> {
        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60f
        class Habit(val phrase: String) { var count = 0; var weight = 0.0 }
        val habits = LinkedHashMap<String, Habit>()
        val cal = Calendar.getInstance()
        for (h in app.prefs.history()) {
            if (!h.ok) continue
            val key = h.heard.lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")
            if (key.split(' ').size < 2 || key in META) continue
            cal.timeInMillis = h.at
            val at = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f
            val gap = abs(at - hour).let { min(it, 24f - it) }
            val habit = habits.getOrPut(key) { Habit(h.heard.trim()) }
            habit.count++
            habit.weight += exp(-(gap * gap) / 4.5)
        }
        val usual = habits.values.filter { it.count >= 2 && it.weight >= 0.8 }.sortedByDescending { it.weight }.take(2).map { it.phrase to true }
        val bets = timeOfDay(hour).filter { b -> usual.none { it.first.equals(b, ignoreCase = true) } }.map { it to false }
        return (usual + bets).take(4)
    }

    /** Good bets for the time of day; each one checked against how Jarvis understands it. */
    private fun timeOfDay(hour: Float): List<String> = when {
        hour >= 5 && hour < 11 -> listOf("what's the weather", "turn on bluetooth", "what's on my calendar today", "play some music")
        hour >= 11 && hour < 17 -> listOf("turn on do not disturb", "remind me to drink water in 1 hour", "set a timer for 25 minutes", "how much battery is left")
        hour >= 17 && hour < 22 -> listOf("play some music", "find restaurants near me", "how's the traffic", "set an alarm for 7 am")
        else -> listOf("set an alarm for 7 am", "turn on do not disturb", "brightness 20 percent", "turn on battery saver")
    }

    private fun renderNow() {
        if (!::nowBox.isInitialized) return
        nowBox.removeAllViews()
        val picks = suggestions()
        if (picks.isEmpty()) return
        nowBox.addView(sectionTitle(if (picks.any { it.second }) "Your usual, right now" else "Right now"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        picks.forEach { (phrase, habit) -> row.addView(nowChip(phrase, habit), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }) }
        nowBox.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(row) })
    }

    /** One tap runs it; a long press puts it in the box to change first. */
    private fun nowChip(phrase: String, habit: Boolean): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = Theme.ripple(Theme.rounded(if (habit) Theme.withAlpha(Theme.ACCENT, 22) else 0x10FFFFFF, dp(20).toFloat(), dp(1),
            if (habit) Theme.withAlpha(Theme.ACCENT, 96) else Theme.LINE))
        setPadding(dp(12), dp(10), dp(16), dp(10))
        addView(Glyph(this@MainActivity, if (habit) "return" else "spark", if (habit) Theme.ACCENT else Theme.TEXT_DIM), LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(8) })
        addView(text(14f, Theme.TEXT, Theme.bold, phrase.replaceFirstChar { it.uppercaseChar() }))
        isClickable = true; isLongClickable = true
        contentDescription = "Run: $phrase"
        setOnClickListener { hideKeyboard(); app.session.runText(phrase, Source.APP) }
        setOnLongClickListener { fill(phrase); true }
    }

    // ------------------------------------------------------------ today: counts only, kept on the phone

    private fun renderStats() {
        if (!::statsBox.isInitialized) return
        statsBox.removeAllViews()
        val p = app.prefs
        val total = p.total
        if (total == 0) return
        val days = p.days()
        val today = LocalDate.now().toEpochDay()
        val week = IntArray(7) { k -> days[today - 6 + k] ?: 0 }
        statsBox.addView(sectionTitle("Today"))

        // Today's count with the week beside it.
        val tile = surface(20f)
        tile.setPadding(dp(16), dp(14), dp(14), dp(12))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(12.5f, Theme.TEXT_DIM, Theme.bold, "Commands"))
        left.addView(text(34f, Theme.TEXT, Theme.bold, compact(week[6])), lp(t = dp(8)))
        fun usual() = "${week[5]} yesterday · ${week.sum()} this week"
        val sub = text(12f, Theme.TEXT_FAINT, Theme.regular, usual())
        left.addView(sub, lp(t = dp(8)))
        row.addView(left, lp(0, -2, weight = 1f, r = dp(10)))
        val bars = WeekBars(this).apply {
            values = week
            letters = (0..6).map { dayName(today - 6 + it, TextStyle.NARROW) }
            contentDescription = "Last 7 days: " + (0..6).joinToString(", ") { "${dayLabel(today - 6 + it, today)} ${week[it]}" }
            onRead = { k -> sub.text = if (k == null) usual() else "${dayLabel(today - 6 + k, today)} · ${week[k]} command${if (week[k] == 1) "" else "s"}" }
        }
        row.addView(bars, LinearLayout.LayoutParams(dp(136), dp(70)))
        tile.addView(row)
        statsBox.addView(tile)

        // The streak and the all-time count, side by side.
        val streak = streak(days, today)
        val best = maxOf(bestStreak(days), streak)
        val pair = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val streakNote = when {
            streak == 0 -> "Use Jarvis today to start one"
            streak >= best -> "Your best yet"
            else -> "Best: $best day${if (best == 1) "" else "s"}"
        }
        pair.addView(smallTile("Day streak", streak.toString(), if (streak == 1) " day" else " days", streakNote), lp(0, -2, weight = 1f, r = dp(5)))
        val okPct = if (total >= 5) (100f * p.totalOk / total).roundToInt() else null
        pair.addView(smallTile("All time", compact(total), "", okPct?.let { "$it% went through" } ?: "commands so far"), lp(0, -2, weight = 1f, l = dp(5)))
        statsBox.addView(pair, lp(t = dp(10)))
    }

    private fun smallTile(label: String, value: String, unit: String, note: String): View {
        val t = surface(20f)
        t.setPadding(dp(16), dp(14), dp(14), dp(14))
        t.addView(text(12.5f, Theme.TEXT_DIM, Theme.bold, label))
        val v = SpannableString(value + unit).apply {
            if (unit.isNotEmpty()) { setSpan(RelativeSizeSpan(0.46f), value.length, length, 0); setSpan(ForegroundColorSpan(Theme.TEXT_DIM), value.length, length, 0) }
        }
        t.addView(text(28f, Theme.TEXT, Theme.bold, v), lp(t = dp(8)))
        t.addView(text(12f, Theme.TEXT_FAINT, Theme.regular, note).apply { maxLines = 2 }, lp(t = dp(8)))
        return t
    }

    /** Days in a row with at least one command, ending today (or yesterday, until today is over). */
    private fun streak(days: Map<Long, Int>, today: Long): Int {
        var d = if ((days[today] ?: 0) > 0) today else today - 1
        var n = 0
        while ((days[d] ?: 0) > 0) { n++; d-- }
        return n
    }

    private fun bestStreak(days: Map<Long, Int>): Int {
        var best = 0; var run = 0; var prev = Long.MIN_VALUE
        for (d in days.filterValues { it > 0 }.keys.sorted()) { run = if (prev != Long.MIN_VALUE && d == prev + 1) run + 1 else 1; best = maxOf(best, run); prev = d }
        return best
    }

    /** 1,284 · 12.9K · 1.2M */
    private fun compact(n: Int): String = when {
        n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1e6).replace(".0M", "M")
        n >= 10_000 -> String.format(Locale.US, "%.1fK", n / 1e3).replace(".0K", "K")
        else -> java.text.NumberFormat.getIntegerInstance().format(n)
    }

    private fun dayName(day: Long, style: TextStyle): String = LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(style, Locale.getDefault())
    private fun dayLabel(day: Long, today: Long): String = when (day) { today -> "Today"; today - 1 -> "Yesterday"; else -> dayName(day, TextStyle.FULL) }

    // ------------------------------------------------------------ talking and typing

    private fun fill(text: String) {
        select(0)
        input.setText(text)
        input.setSelection(text.length)
        input.requestFocus()
        sys<InputMethodManager>().showSoftInput(input, 0)
    }

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) { app.session.toggle(Source.APP); return }
        input.setText("")
        hideKeyboard()
        app.session.runText(t, Source.APP)
    }

    private fun hideKeyboard() {
        if (!::input.isInitialized) return
        sys<InputMethodManager>().hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    private fun renderSession(s: SessionState) {
        if (!::orb.isInitialized) return
        val prev = shownState
        shownState = s
        orb.stage = s.stage
        orb.ok = s.ok
        val idle = s.stage == Stage.IDLE
        when (s.stage) {
            Stage.IDLE -> { orbTitle.text = greeting(); orbDetail.text = if (Setup.ready(this)) "" else "Finish setup below so Jarvis can work everywhere." }
            Stage.LISTENING -> { orbTitle.text = s.heard.ifBlank { "Listening…" }; orbDetail.text = if (s.handsFree) "Pause when you're done" else "Tap the orb when you're done" }
            Stage.WORKING -> { orbTitle.text = s.title; orbDetail.text = listOfNotNull(s.detail, s.heard.takeIf { it.isNotBlank() }?.let { "“$it”" }).joinToString("\n") }
            Stage.CONFIRM -> { orbTitle.text = s.title; orbDetail.text = listOfNotNull(s.detail, "Going ahead in ${s.countdown}s").joinToString("\n") }
            Stage.CHOOSE -> { orbTitle.text = s.title; orbDetail.text = "" }
            Stage.RESULT -> { orbTitle.text = s.title; orbDetail.text = s.detail ?: (if (s.heard.isNotBlank()) "“${s.heard}”" else "") }
        }
        orbDetail.gone(orbDetail.text.isNullOrBlank())

        // The hint types only while nothing else is happening.
        typer.gone(!idle)
        if (idle && tab == 0 && resumed) typer.start() else typer.stop()

        // What Jarvis is about to do, live while you talk.
        val pv = s.preview?.takeIf { s.stage == Stage.LISTENING }
        if (pv != null) {
            val c = s.cat?.let { catColor(it) } ?: Theme.ACCENT
            previewText.text = pv
            previewIcon.kind = s.cat?.let { catGlyph(it) } ?: "spark"
            previewIcon.color = c
            previewPill.background = Theme.rounded(Theme.withAlpha(c, 24), dp(20).toFloat(), dp(1), Theme.withAlpha(c, 90))
            if (previewPill.visibility != View.VISIBLE) {
                previewPill.visibility = View.VISIBLE
                previewPill.alpha = 0f; previewPill.translationY = dp(6).toFloat()
                previewPill.animate().alpha(1f).translationY(0f).setDuration(180).start()
            }
        } else previewPill.visibility = View.GONE
        bgTag.gone(!(s.stage == Stage.WORKING && s.background))
        if (prev == null || prev.stage != s.stage || prev.followUps != s.followUps || prev.options != s.options || prev.canUndo != s.canUndo) renderActions(s)
    }

    /** The buttons under the orb: answers to a question, or the natural next steps after a result. */
    private fun renderActions(s: SessionState) {
        actionRow.removeAllViews()
        actionRow.orientation = if (s.stage == Stage.CHOOSE) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        fun add(v: View) = actionRow.addView(v, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        when (s.stage) {
            Stage.CONFIRM -> {
                add(chip("Cancel", color = Theme.BAD) { app.session.answerConfirm(false) })
                add(chip("Do it now", filled = true, color = Theme.WARN) { app.session.answerConfirm(true) })
            }
            Stage.CHOOSE -> {
                s.options.forEachIndexed { i, o -> add(chip(o, color = Theme.TEXT) { app.session.answerChoice(i) }) }
                add(chip("Cancel", color = Theme.TEXT_DIM) { app.session.answerChoice(null) })
            }
            Stage.RESULT -> {
                s.followUps.forEach { f -> add(chip(f.replaceFirstChar { it.uppercaseChar() }, color = Theme.TEXT) { app.session.runText(f, Source.APP) }) }
                if (s.canUndo) add(chip("Undo", color = Theme.TEXT_DIM) { app.session.undo() })
            }
            else -> {}
        }
        actionRow.gone(actionRow.childCount == 0)
        for (k in 0 until actionRow.childCount) actionRow.getChildAt(k).apply {
            alpha = 0f; translationY = dp(6).toFloat()
            animate().alpha(1f).translationY(0f).setStartDelay(60L * k).setDuration(200).start()
        }
    }

    private fun renderSetup() {
        if (!::extrasBox.isInitialized) return
        setupBox.removeAllViews(); extrasBox.removeAllViews()
        val ready = Setup.ready(this)
        status.text = if (ready) "● Ready" else "● Setup"
        status.setTextColor(if (ready) Theme.GOOD else Theme.WARN)
        status.background = Theme.rounded(Theme.withAlpha(if (ready) Theme.GOOD else Theme.WARN, 26), dp(14).toFloat())

        val essentials = Setup.items.filter { it.essential }
        val missing = essentials.filter { !it.done(this) }
        if (missing.isNotEmpty()) {
            setupBox.addView(sectionTitle("Set up Jarvis"))
            val card = surface()
            card.setPadding(dp(16), dp(16), dp(16), dp(6))
            val done = essentials.size - missing.size
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(text(15.5f, Theme.TEXT, Theme.bold, "${missing.size} switch${if (missing.size == 1) "" else "es"} and Jarvis is ready"), lp(0, -2, weight = 1f))
            head.addView(text(13f, Theme.TEXT_DIM, Theme.bold, "$done / ${essentials.size}"))
            card.addView(head)
            card.addView(Progress(done.toFloat() / essentials.size), lp(-1, dp(4), t = dp(12), b = dp(4)))
            missing.forEach { card.addView(setupRow(it)) }
            setupBox.addView(card)
        }

        val extras = Setup.items.filter { !it.essential && !it.done(this) }
        if (extras.isNotEmpty()) {
            extrasBox.addView(sectionTitle("Do more"))
            val card = surface()
            card.setPadding(dp(16), dp(10), dp(16), dp(4))
            card.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, "Optional. Each one lets Jarvis do a little more."), lp(t = dp(4), b = dp(2)))
            extras.forEach { card.addView(setupRow(it)) }
            extrasBox.addView(card)
        }
    }

    private fun setupRow(item: SetupItem): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        row.addView(iconTile(item.glyph, if (item.essential) Theme.WARN else Theme.ACCENT), LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(15f, Theme.TEXT, Theme.bold, item.title))
        texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, item.detail), lp(t = dp(4)))
        if (item.title == "Phone control") texts.addView(text(12.5f, Theme.ACCENT, Theme.bold, "Open App info").apply {
            setPadding(0, dp(8), 0, 0); setOnClickListener { Setup.appInfo(this@MainActivity) }
        })
        row.addView(texts, lp(0, -2, weight = 1f, r = dp(12)))
        row.addView(chip(item.button, filled = item.essential) { item.fix(this) })
        return row
    }

    /** The seven ways to start listening, so none of them stays a secret. */
    private fun waysCard(): View {
        val ways = listOf(
            Triple("bubble", "The bubble", "Tap it, talk, tap again. Drag it anywhere along the edge."),
            Triple("keys", "Volume up + down", "Press both together while the screen is on."),
            Triple("earbuds", "Earbuds button", "Hold it and talk. The phone stays in your pocket."),
            Triple("pocket", "Pocket shortcut", "Screen off, music on: volume up, down, up."),
            Triple("tile", "Quick Settings tile", "Swipe down twice, tap the pencil, add Jarvis."),
            Triple("shortcut", "Home-screen shortcut", "Long-press the Jarvis icon, then Talk to Jarvis."),
            Triple("bell", "Notification", "Tap Talk on Jarvis's notification."),
        )
        val card = surface()
        card.setPadding(dp(16), dp(6), dp(16), dp(6))
        ways.forEach { (g, title, detail) ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
            row.addView(iconTile(g, Theme.ACCENT, small = true), LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(14) })
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(text(14.5f, Theme.TEXT, Theme.bold, title))
            texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, detail), lp(t = dp(3)))
            row.addView(texts, lp(0, -2, weight = 1f))
            card.addView(row)
        }
        return card
    }

    /** An icon on a soft tinted tile. */
    private fun iconTile(kind: String, color: Int, small: Boolean = false): View = Glyph(this, kind, color).apply {
        background = Theme.rounded(Theme.withAlpha(color, 30), dp(if (small) 10 else 12).toFloat())
        val pd = dp(if (small) 6.5f else 8f); setPadding(pd, pd, pd, pd)
    }

    private fun renderHistory() {
        if (!::historyBox.isInitialized) return
        renderStats(); renderNow()
        historyBox.removeAllViews()
        val items = app.prefs.history().take(12)
        if (items.isEmpty()) return
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(sectionTitle("Recent"), lp(0, -2, weight = 1f))
        head.addView(text(12.5f, Theme.TEXT_FAINT, Theme.bold, "Clear").apply { setPadding(dp(12), dp(22), dp(4), dp(10)); setOnClickListener { app.prefs.clearHistory() } })
        historyBox.addView(head)
        val today = LocalDate.now().toEpochDay()
        val card = surface()
        card.setPadding(0, dp(4), 0, dp(6))
        items.groupBy { val d = app.prefs.day(it.at); if (d >= today - 1) d else Long.MIN_VALUE }.entries.forEachIndexed { gi, (d, list) ->
            val name = when (d) { today -> "Today"; today - 1 -> "Yesterday"; else -> "Earlier" }
            card.addView(label(name, Theme.TEXT_FAINT).apply { textSize = 10.5f; setPadding(dp(48), dp(if (gi == 0) 10 else 16), dp(16), 0) })
            list.forEachIndexed { i, h -> card.addView(timelineRow(h, i == 0, i == list.lastIndex, d != Long.MIN_VALUE)) }
        }
        historyBox.addView(card)
    }

    /** One command on the timeline: tap to put it back in the box, long-press to run it again. */
    private fun timelineRow(h: HistoryItem, first: Boolean, last: Boolean, recent: Boolean): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), 0, dp(16), 0)
            background = Theme.ripple(Theme.rounded(0, 0f))
            isClickable = true; isLongClickable = true
            setOnClickListener { fill(h.heard) }
            setOnLongClickListener { app.session.runText(h.heard, Source.APP); true }
        }
        row.addView(Rail(this, first, last, if (h.ok) Theme.GOOD else Theme.BAD), LinearLayout.LayoutParams(dp(22), -1).apply { marginEnd = dp(12) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        texts.addView(text(14.5f, Theme.TEXT, Theme.regular, h.heard).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        texts.addView(text(12.5f, if (h.ok) Theme.TEXT_DIM else Theme.BAD, Theme.regular, listOfNotNull(h.text, h.detail).joinToString(" — ")).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, lp(t = dp(4)))
        row.addView(texts, lp(0, -2, weight = 1f))
        val time = if (recent) android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(h.at)) else dayName(app.prefs.day(h.at), TextStyle.SHORT)
        row.addView(text(11f, Theme.TEXT_FAINT, Theme.regular, time).apply { setPadding(dp(10), dp(15), 0, 0) })
        return row
    }

    private inner class Progress(private val f: Float) : View(this@MainActivity) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: android.graphics.Canvas) {
            val r = height / 2f
            p.color = 0x14FFFFFF; c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
            p.color = Theme.ACCENT; c.drawRoundRect(0f, 0f, width * f.coerceIn(0.03f, 1f), height.toFloat(), r, r, p)
        }
    }

    // ================================================================ commands guide

    private val openGroups = HashSet<Cat>()

    private fun commands(): View {
        val col = column()
        col.addView(text(26f, Theme.TEXT, Theme.bold, "Say it like this"), lp(t = dp(10)))
        col.addView(text(13.5f, Theme.TEXT_DIM, Theme.regular, "$commandCount commands in ${Cat.entries.size} groups, each with tested examples. " +
            "Tap an example to try it."), lp(t = dp(6)))

        val search = EditText(this).apply {
            hint = "Search: call, wifi, alarm…"
            setHintTextColor(Theme.TEXT_FAINT); setTextColor(Theme.TEXT); textSize = 15f
            background = Theme.rounded(Theme.SURFACE, dp(22).toFloat(), dp(1), Theme.LINE)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        col.addView(search, lp(t = dp(16)))

        // Two habits that make everything work better.
        val tips = surface(18f, Theme.withAlpha(Theme.ACCENT, 18))
        tips.setPadding(dp(16), dp(12), dp(16), dp(12))
        tips.addView(text(13f, Theme.TEXT, Theme.regular, "Chain two with “and”: “turn on wifi and open YouTube”."))
        tips.addView(text(13f, Theme.TEXT, Theme.regular, "Anything else, Jarvis taps, opens or searches for you."), lp(t = dp(6)))
        col.addView(tips, lp(t = dp(14)))

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, lp(t = dp(6)))

        // The printable phrasebook.
        val book = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Theme.ripple(Theme.rounded(Theme.SURFACE, dp(22).toFloat(), dp(1), Theme.LINE))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PHRASEBOOK_URL))) } }
        }
        book.addView(iconTile("book", Theme.ACCENT), LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(14) })
        val bt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bt.addView(text(15f, Theme.TEXT, Theme.bold, "Printable phrasebook"))
        bt.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, "Every command and over a thousand tested ways to say them, as a PDF."), lp(t = dp(3)))
        book.addView(bt, lp(0, -2, weight = 1f, r = dp(8)))
        book.addView(Glyph(this, "chevron", Theme.TEXT_FAINT), LinearLayout.LayoutParams(dp(18), dp(18)))
        col.addView(book, lp(t = dp(18)))

        fun refresh() = renderGuide(list, search.text.toString())
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        refresh()
        return scroll(col)
    }

    private fun renderGuide(list: LinearLayout, query: String) {
        list.removeAllViews()
        val q = squash(query)
        val all = Phrasebook.entries.filter { it.act != Act.ANYTHING }
        if (q.isEmpty()) {
            for (cat in Cat.entries) {
                val entries = all.filter { it.cat == cat }
                if (entries.isNotEmpty()) list.addView(catGroup(cat, entries), lp(t = dp(10)))
            }
            return
        }
        val hits = all.filter { e ->
            squash(e.title).contains(q) || e.examples.any { squash(it).contains(q) } || squash(e.cat.title).contains(q) || (e.tip?.let { squash(it).contains(q) } == true)
        }
        if (hits.isEmpty()) {
            list.addView(text(14f, Theme.TEXT_DIM, Theme.regular, "Nothing here matches. Jarvis still tries anything you say: it taps what you name, opens apps, or searches the web."), lp(t = dp(20)))
            return
        }
        list.addView(sectionTitle("${hits.size} found"))
        for (e in hits) {
            val card = surface(18f)
            card.setPadding(dp(16), dp(14), dp(16), dp(12))
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(Glyph(this, catGlyph(e.cat), catColor(e.cat)), LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(8) })
            head.addView(label(e.cat.title, Theme.TEXT_FAINT).apply { textSize = 10.5f })
            card.addView(head)
            entryBody(card, e, 6)
            list.addView(card, lp(b = dp(10)))
        }
    }

    /** Letters and digits only, so "wifi" finds "Wi-Fi" and "whats app" finds "WhatsApp". */
    private fun squash(t: String) = t.lowercase().filter { it.isLetterOrDigit() }

    /** Commands you can use (not counting the list of things Jarvis refuses). */
    private val commandCount by lazy { Phrasebook.entries.count { it.act != Act.ANYTHING && it.act != Act.REFUSE } }

    /** One group of commands: a header you tap to open, then each command with its examples. */
    private fun catGroup(cat: Cat, entries: List<Entry>): View {
        val card = surface()
        val color = catColor(cat)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(16), dp(14))
            background = Theme.ripple(Theme.rounded(0, dp(22).toFloat()))
            isClickable = true
        }
        head.addView(iconTile(catGlyph(cat), color), LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(16f, Theme.TEXT, Theme.bold, cat.title))
        texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, cat.blurb).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, lp(t = dp(3)))
        head.addView(texts, lp(0, -2, weight = 1f, r = dp(10)))
        head.addView(text(12.5f, Theme.TEXT_FAINT, Theme.bold, entries.size.toString()).apply { setPadding(0, 0, dp(8), 0) })
        val chevron = Glyph(this, "chevron", Theme.TEXT_FAINT)
        head.addView(chevron, LinearLayout.LayoutParams(dp(18), dp(18)))
        card.addView(head)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, dp(16), dp(8)) }
        entries.forEachIndexed { i, e ->
            body.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, lp(-1, 1, b = dp(12)))
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(10)) }
            entryBody(box, e, 3, first = true)
            body.addView(box)
        }
        card.addView(body)
        fun show(open: Boolean) {
            body.gone(!open)
            chevron.rotation = if (open) 90f else 0f
        }
        show(cat in openGroups)
        head.setOnClickListener {
            val open = cat !in openGroups
            if (open) openGroups += cat else openGroups -= cat
            show(open)
            chevron.animate().rotation(if (open) 90f else 0f).setDuration(160).start()
        }
        return card
    }

    private fun entryBody(box: LinearLayout, e: Entry, examples: Int, first: Boolean = false) {
        box.addView(text(15f, Theme.TEXT, Theme.bold, e.title), lp(t = if (first) 0 else dp(8)))
        e.examples.take(examples).forEach { ex ->
            box.addView(text(14f, Theme.ACCENT, Theme.regular, "“$ex”").apply {
                setPadding(0, dp(7), 0, dp(1)); isClickable = true
                setOnClickListener { fill(ex) }
            })
        }
        e.tip?.let { box.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, it), lp(t = dp(7))) }
    }

    private fun catGlyph(c: Cat) = when (c) {
        Cat.APPS -> "grid"; Cat.SCREEN -> "cursor"; Cat.CALLS -> "phone"; Cat.MESSAGES -> "chat"; Cat.MEDIA -> "music"
        Cat.CAMERA -> "camera"; Cat.SETTINGS -> "toggle"; Cat.CLOCK -> "alarm"; Cat.MAPS -> "pin"; Cat.WEB -> "search"
        Cat.TOOLS -> "note"; Cat.INFO -> "info"; Cat.META -> "spark"
    }

    private fun catColor(c: Cat): Int = when (c) {
        Cat.APPS -> 0xFF3DDCFF; Cat.SCREEN -> 0xFFA594FF; Cat.CALLS -> 0xFF3DEBA0; Cat.MESSAGES -> 0xFF5EB6FF
        Cat.MEDIA -> 0xFFFF7EB3; Cat.CAMERA -> 0xFFFFB067; Cat.SETTINGS -> 0xFF62E3C8; Cat.CLOCK -> 0xFFFFCC5C
        Cat.MAPS -> 0xFFFF7A6E; Cat.WEB -> 0xFFB7E36A; Cat.TOOLS -> 0xFFE3C493; Cat.INFO -> 0xFFA8B3C2; Cat.META -> 0xFF9A8CFF
    }.toInt()

    // ================================================================ settings

    private fun settings(): View {
        val p = app.prefs
        val col = column()
        col.addView(text(26f, Theme.TEXT, Theme.bold, "Settings"), lp(t = dp(10)))

        col.addView(sectionTitle("Look and feel"))
        col.addView(group(
            toggleRow("spark", "Screen glow", "The edges of your screen light up while Jarvis listens and works, then flash green or red.", p.aura) { p.aura = it },
            toggleRow("bubble", "Show the bubble", "A slim handle on the edge of the screen. Tap it to talk.", p.bubble) { p.bubble = it },
            pickRow("moon", "At rest", listOf("Handle", "Dot", "Orb"), p.bubbleRest) { p.bubbleRest = it },
            pickRow("size", "Size", listOf("Small", "Medium", "Large"), p.bubbleSize) { p.bubbleSize = it },
            pickRow("side", "Side", listOf("Left", "Right"), p.bubbleSide) { p.bubbleSide = it },
        ))

        col.addView(sectionTitle("Shortcuts"))
        col.addView(group(
            toggleRow("keys", "Volume up + down", "Press both volume buttons together to talk (screen on).", p.volumeCombo) { p.volumeCombo = it },
            toggleRow("pocket", "Pocket shortcut", "Screen off, music playing: volume up, down, up. Uses your earbuds' mic.", p.pocketCombo) { p.pocketCombo = it },
            toggleRow("bolt", "Keep Jarvis ready", "A quiet notification with a Talk button keeps shortcuts working.", p.keepReady) { p.keepReady = it; JarvisService.ensure(this) },
            linkRow("earbuds", "Earbuds button", "Hold your earbud button to talk, even with the phone in your pocket.") { Setup.items.firstOrNull { it.title == "Earbuds button" }?.fix?.invoke(this) },
        ))

        col.addView(sectionTitle("Doing things"))
        val countdowns = listOf(0, 2, 3, 5)
        col.addView(group(
            pickRow("timer", "Countdown before sending", listOf("Off", "2 s", "3 s", "5 s"), countdowns.indexOf(p.confirmSeconds).coerceAtLeast(0),
                "Calls, messages and other sends wait this long. Tap the bubble to cancel.") { p.confirmSeconds = countdowns[it] },
            pickRow("chat", "Messages go by", listOf("WhatsApp", "SMS"), if (p.messagingApp == "sms") 1 else 0) { p.messagingApp = if (it == 1) "sms" else "whatsapp" },
            musicRow(),
            toggleRow("shield", "Work in the background", "Messages, songs and switches happen behind a still picture of your screen. You never see WhatsApp or Quick Settings open.", p.background) { p.background = it },
            toggleRow("send", "Come back after sending", "Return to the app you were in after a message goes out.", p.returnAfterSend) { p.returnAfterSend = it },
        ))

        col.addView(sectionTitle("Listening"))
        val mics = listOf("auto", "always", "never")
        val langs = listOf("en-IN", "en-US", "en-GB")
        val silences = listOf(5, 8, 12, 20)
        col.addView(group(
            pickRow("earbuds", "Earbuds microphone", listOf("Auto", "Always", "Never"), mics.indexOf(p.earbudsMic).coerceAtLeast(0), "Auto: when the phone is locked or in your pocket.") { p.earbudsMic = mics[it] },
            pickRow("globe", "Accent", listOf("India", "US", "UK"), langs.indexOf(p.language).coerceAtLeast(0)) { p.language = langs[it] },
            pickRow("wave", "Stop after silence", listOf("5 s", "8 s", "12 s", "20 s"), silences.indexOf(p.silenceStop).coerceAtLeast(1), "You normally tap to stop; this is the safety net.") { p.silenceStop = silences[it] },
        ))

        col.addView(sectionTitle("Privacy"))
        col.addView(group(
            infoRow("shield", "Everything stays on your phone", "Jarvis reads the screen only while doing what you asked, never stores it, and never touches banking, payment or password screens. " +
                "Speech goes through Android's own speech recognition. Your last 40 commands are kept here so you can repeat them, " +
                "plus a count per day (no words) for the home screen."),
            linkRow("trash", "Clear history", null) { app.prefs.clearHistory() },
        ))

        col.addView(sectionTitle("About"))
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        col.addView(group(
            infoRow("spark", "Jarvis $version", "$commandCount commands, thousands of ways to say them. No voice, no ads, no account."),
            linkRow("book", "Printable phrasebook", "Every command with tested ways to say it (PDF).") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PHRASEBOOK_URL))) } },
        ))
        return scroll(col)
    }

    private fun group(vararg rows: View): View {
        val card = surface()
        rows.forEachIndexed { i, r ->
            card.addView(r)
            if (i < rows.lastIndex) card.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, lp(-1, 1, l = dp(64), r = dp(16)))
        }
        return card
    }

    private fun rowBase(glyph: String, title: String, detail: String?): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(14), dp(16), dp(14)) }
        row.addView(iconTile(glyph, Theme.ACCENT, small = true), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(15f, Theme.TEXT, Theme.bold, title))
        detail?.let { texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, it), lp(t = dp(4))) }
        row.addView(texts, lp(0, -2, weight = 1f, r = dp(12)))
        return row
    }

    private fun toggleRow(glyph: String, title: String, detail: String?, on: Boolean, set: (Boolean) -> Unit): View {
        val row = rowBase(glyph, title, detail)
        val t = Toggle(this, on, set)
        row.addView(t)
        row.isClickable = true
        row.setOnClickListener { t.performClick() }
        return row
    }

    private fun pickRow(glyph: String, title: String, options: List<String>, selected: Int, detail: String? = null, set: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = rowBase(glyph, title, detail)
        head.setPadding(dp(14), dp(14), dp(16), dp(10))
        box.addView(head)
        box.addView(Segmented(this, options, selected, set), lp(l = dp(62), r = dp(16), b = dp(14)))
        return box
    }

    private fun linkRow(glyph: String, title: String, detail: String?, go: () -> Unit): View {
        val row = rowBase(glyph, title, detail)
        row.addView(Glyph(this, "chevron", Theme.TEXT_FAINT), LinearLayout.LayoutParams(dp(18), dp(18)))
        row.background = Theme.ripple(Theme.rounded(0, 0f))
        row.isClickable = true
        row.setOnClickListener { go() }
        return row
    }

    private fun infoRow(glyph: String, title: String, detail: String): View = rowBase(glyph, title, detail)

    private fun musicRow(): View {
        val installed = Intents.musicPreference.filter { pkg -> runCatching { packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false) }.take(3)
        val names = listOf("Auto") + installed.map { pkg -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }
        val values = listOf<String?>(null) + installed
        return pickRow("music", "Music app", names, values.indexOf(app.prefs.musicApp).coerceAtLeast(0), "Where \"play …\" goes when you don't name an app.") { app.prefs.musicApp = values[it] }
    }

    companion object {
        const val EXTRA_SETUP = "setup"
        /** Phrases about the last command, never worth suggesting on their own. */
        private val META = setOf("do it again", "do that again", "repeat that", "undo that", "cancel that", "never mind", "help me")
        /** The printable phrasebook, published next to the app on every build. */
        const val PHRASEBOOK_URL = "https://github.com/nikhilraman369-cloud/vision-/releases/download/latest-build/Jarvis-Phrasebook.pdf"
    }
}
