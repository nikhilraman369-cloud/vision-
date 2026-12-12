package ai.nexus.app.ui

import ai.nexus.app.sys
import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
import ai.nexus.core.command.Phrasebook
import ai.nexus.core.exec.Intents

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
    private lateinit var input: EditText
    private lateinit var setupBox: LinearLayout
    private lateinit var historyBox: LinearLayout
    private lateinit var homeScroll: ScrollView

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
        app.session.stepAside = { moveTaskToBack(true) }
        renderSetup()
        renderHistory()
        JarvisService.ensure(this)
    }

    override fun onPause() {
        app.session.stepAside = null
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

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Theme.rounded(0xFF10141C.toInt(), dp(26).toFloat(), dp(1), Theme.LINE)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            elevation = dp(10).toFloat()
        }
        listOf("Home", "Commands", "Settings").forEachIndexed { i, name ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(0, dp(7), 0, dp(6))
                background = Theme.ripple(Theme.rounded(0, dp(20).toFloat()))
                isClickable = true
                setOnClickListener { select(i) }
            }
            val icon = NavIcon(this, i)
            val lbl = text(11f, Theme.TEXT_FAINT, Theme.bold, name)
            cell.addView(icon, LinearLayout.LayoutParams(dp(24), dp(24)))
            cell.addView(lbl, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
            tabs += icon to lbl
            bar.addView(cell, lp(0, -2, weight = 1f))
        }
        val barWrap = FrameLayout(this).apply { setPadding(dp(16), dp(6), dp(16), dp(12)) }
        barWrap.addView(bar)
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
        tab = i
        tabs.forEachIndexed { k, (icon, lbl) -> icon.active = k == i; lbl.setTextColor(if (k == i) Theme.ACCENT else Theme.TEXT_FAINT) }
        val v = pageViews[i] ?: when (i) { 0 -> home(); 1 -> commands(); else -> settings() }.also { pageViews[i] = it; pages.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        if (old != null && old !== v) old.animate().alpha(0f).setDuration(120).withEndAction { old.visibility = View.GONE }.start()
        v.visibility = View.VISIBLE
        v.alpha = 0f; v.translationY = dp(8).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(200).start()
        hideKeyboard()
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
        val col = column()
        orb = HeroOrb(this).apply { setOnClickListener { hideKeyboard(); app.session.toggle(Source.APP) } }
        col.addView(orb, lp(-1, dp(250)))
        orbTitle = text(20f, Theme.TEXT, Theme.bold, "Tap to talk").apply { gravity = Gravity.CENTER; maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
        orbDetail = text(13.5f, Theme.TEXT_DIM, Theme.regular, "Tap, say a command, tap again.").apply { gravity = Gravity.CENTER; maxLines = 4 }
        col.addView(orbTitle, lp(t = dp(2), l = dp(12), r = dp(12)))
        col.addView(orbDetail, lp(t = dp(6), l = dp(18), r = dp(18)))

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
        col.addView(row, lp(t = dp(22)))

        // Try saying.
        col.addView(sectionTitle("Try saying"))
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tryThese().forEach { ex -> chipRow.addView(chip("“$ex”", color = Theme.TEXT) { fill(ex) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }) }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(chipRow) })

        // Setup.
        setupBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(setupBox)

        // History.
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(historyBox)

        homeScroll = scroll(col)
        renderSetup(); renderHistory()
        return homeScroll
    }

    /** A few real examples from the phrasebook (every one of them is tested). */
    private fun tryThese(): List<String> {
        val acts = listOf(Act.PLAY, Act.MESSAGE, Act.CALL, Act.TOGGLE, Act.ALARM, Act.REPLY, Act.OPEN_APP, Act.SCROLL, Act.REMINDER, Act.BRIGHTNESS, Act.SCREENSHOT, Act.NAVIGATE)
        return acts.mapNotNull { a -> Phrasebook.entries.firstOrNull { it.act == a }?.examples?.firstOrNull() }
    }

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
        orb.stage = s.stage
        orb.ok = s.ok
        when (s.stage) {
            Stage.IDLE -> { orbTitle.text = "Tap to talk"; orbDetail.text = if (Setup.ready(this)) "Or tap the bubble anywhere, or press volume up + down together." else "Finish setup below so Jarvis can work everywhere." }
            Stage.LISTENING -> { orbTitle.text = s.heard.ifBlank { "Listening…" }; orbDetail.text = "Tap again when you're done" }
            Stage.WORKING -> { orbTitle.text = s.title; orbDetail.text = if (s.heard.isNotBlank()) "“${s.heard}”" else "" }
            Stage.CONFIRM -> { orbTitle.text = s.title; orbDetail.text = listOfNotNull(s.detail, "Going ahead in ${s.countdown}s · tap to cancel").joinToString("\n") }
            Stage.CHOOSE -> { orbTitle.text = s.title; orbDetail.text = s.options.joinToString(" · ") }
            Stage.RESULT -> { orbTitle.text = s.title; orbDetail.text = s.detail ?: (if (s.heard.isNotBlank()) "“${s.heard}”" else "") }
        }
        orbDetail.gone(orbDetail.text.isNullOrBlank())
    }

    private fun renderSetup() {
        if (!::setupBox.isInitialized) return
        setupBox.removeAllViews()
        val items = Setup.items
        val missing = items.filter { !it.done(this) }
        val ready = Setup.ready(this)
        status.text = if (ready) "● Ready" else "● Setup"
        status.setTextColor(if (ready) Theme.GOOD else Theme.WARN)
        status.background = Theme.rounded(Theme.withAlpha(if (ready) Theme.GOOD else Theme.WARN, 26), dp(14).toFloat())
        if (missing.isEmpty()) return

        setupBox.addView(sectionTitle(if (ready) "Unlock more" else "Set up Jarvis"))
        val card = surface()
        card.setPadding(dp(16), dp(16), dp(16), dp(8))
        val doneCount = items.size - missing.size
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(text(15f, Theme.TEXT, Theme.bold, if (ready) "Jarvis works. These make it do more." else "A few switches, once."), lp(0, -2, weight = 1f))
        head.addView(text(13f, Theme.TEXT_DIM, Theme.bold, "$doneCount / ${items.size}"))
        card.addView(head)
        card.addView(Progress(doneCount.toFloat() / items.size), lp(-1, dp(4), t = dp(12), b = dp(6)))
        // Essentials first; once those are done, the rest.
        missing.sortedByDescending { it.essential }.forEach { item -> card.addView(setupRow(item)) }
        setupBox.addView(card)
    }

    private fun setupRow(item: SetupItem): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        titleRow.addView(text(15f, Theme.TEXT, Theme.bold, item.title))
        if (item.essential) titleRow.addView(label("Needed", Theme.WARN).apply { textSize = 9.5f; setPadding(dp(8), 0, 0, 0) })
        texts.addView(titleRow)
        texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, item.detail), lp(t = dp(4)))
        if (item.title == "Phone control") texts.addView(text(12.5f, Theme.ACCENT, Theme.bold, "Open App info").apply {
            setPadding(0, dp(8), 0, 0); setOnClickListener { Setup.appInfo(this@MainActivity) }
        })
        row.addView(texts, lp(0, -2, weight = 1f, r = dp(12)))
        row.addView(chip(item.button, filled = item.essential) { item.fix(this) })
        return row
    }

    private fun renderHistory() {
        if (!::historyBox.isInitialized) return
        historyBox.removeAllViews()
        val items = app.prefs.history().take(12)
        if (items.isEmpty()) return
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(sectionTitle("Recent"), lp(0, -2, weight = 1f))
        head.addView(text(12.5f, Theme.TEXT_FAINT, Theme.bold, "Clear").apply { setPadding(dp(12), dp(22), dp(4), dp(10)); setOnClickListener { app.prefs.clearHistory() } })
        historyBox.addView(head)
        val card = surface()
        items.forEachIndexed { i, h ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP
                setPadding(dp(16), dp(13), dp(16), dp(13))
                background = Theme.ripple(Theme.rounded(0, 0f))
                isClickable = true
                setOnClickListener { fill(h.heard) }
            }
            val dot = View(this).apply { background = Theme.rounded(if (h.ok) Theme.GOOD else Theme.BAD, dp(4).toFloat()) }
            row.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { topMargin = dp(6); marginEnd = dp(12) })
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(text(14.5f, Theme.TEXT, Theme.regular, h.heard).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            texts.addView(text(12.5f, if (h.ok) Theme.TEXT_DIM else Theme.BAD, Theme.regular, listOfNotNull(h.text, h.detail).joinToString(" — ")).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, lp(t = dp(3)))
            row.addView(texts, lp(0, -2, weight = 1f))
            row.addView(text(11f, Theme.TEXT_FAINT, Theme.regular, DateUtils.getRelativeTimeSpanString(h.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)).apply { setPadding(dp(10), dp(2), 0, 0) })
            card.addView(row)
            if (i < items.lastIndex) card.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, lp(-1, 1, l = dp(36)))
        }
        historyBox.addView(card)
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

    private fun commands(): View {
        val col = column()
        col.addView(text(26f, Theme.TEXT, Theme.bold, "Say it like this"), lp(t = dp(10)))
        col.addView(text(13.5f, Theme.TEXT_DIM, Theme.regular, "Every command Jarvis knows, with real examples. Tap an example to try it. " +
            "Chain two with \"and\": “open YouTube and search lofi”."), lp(t = dp(6)))

        val search = EditText(this).apply {
            hint = "Search: call, wifi, alarm…"
            setHintTextColor(Theme.TEXT_FAINT); setTextColor(Theme.TEXT); textSize = 15f
            background = Theme.rounded(Theme.SURFACE, dp(22).toFloat(), dp(1), Theme.LINE)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        col.addView(search, lp(t = dp(16)))

        var cat: Cat? = null
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, dp(4)) }
        val catChips = ArrayList<Pair<Cat?, TextView>>()
        fun paintCats() = catChips.forEach { (c, v) ->
            val on = c == cat
            v.setTextColor(if (on) Theme.ON_ACCENT else Theme.TEXT_DIM)
            v.background = Theme.ripple(if (on) Theme.rounded(Theme.ACCENT, dp(18).toFloat()) else Theme.rounded(0x10FFFFFF, dp(18).toFloat()))
        }
        fun refresh() = renderGuide(list, search.text.toString(), cat)
        (listOf<Cat?>(null) + Cat.values().toList()).forEach { c ->
            val v = text(13f, Theme.TEXT_DIM, Theme.bold, c?.title?.substringBefore(" &")?.substringBefore(",") ?: "All").apply {
                setPadding(dp(14), dp(8), dp(14), dp(8)); isClickable = true
                setOnClickListener { cat = c; paintCats(); refresh() }
            }
            catChips += c to v
            catRow.addView(v, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        paintCats()
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(catRow) })
        col.addView(list)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        refresh()
        return scroll(col)
    }

    private fun renderGuide(list: LinearLayout, query: String, cat: Cat?) {
        list.removeAllViews()
        val q = query.trim().lowercase()
        val entries = Phrasebook.entries.filter { e ->
            (cat == null || e.cat == cat) && e.act != Act.ANYTHING &&
                (q.isEmpty() || e.title.lowercase().contains(q) || e.examples.any { it.lowercase().contains(q) } || e.cat.title.lowercase().contains(q))
        }
        if (entries.isEmpty()) {
            list.addView(text(14f, Theme.TEXT_DIM, Theme.regular, "Nothing matches. Jarvis still tries anything you say: it taps what you name, opens apps, or searches the web."), lp(t = dp(24)))
            return
        }
        var lastCat: Cat? = null
        for (e in entries) {
            if (e.cat != lastCat && cat == null) { list.addView(sectionTitle(e.cat.title)); lastCat = e.cat }
            val card = surface(18f)
            card.setPadding(dp(16), dp(14), dp(16), dp(12))
            card.addView(text(15.5f, Theme.TEXT, Theme.bold, e.title))
            e.examples.take(if (q.isEmpty()) 3 else 6).forEach { ex ->
                card.addView(text(14f, Theme.ACCENT, Theme.regular, "“$ex”").apply {
                    setPadding(0, dp(8), 0, dp(2)); isClickable = true
                    setOnClickListener { fill(ex) }
                })
            }
            e.tip?.let { card.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, it), lp(t = dp(8))) }
            list.addView(card, lp(b = dp(10)))
        }
    }

    // ================================================================ settings

    private fun settings(): View {
        val p = app.prefs
        val col = column()
        col.addView(text(26f, Theme.TEXT, Theme.bold, "Settings"), lp(t = dp(10)))

        col.addView(sectionTitle("Bubble"))
        col.addView(group(
            toggleRow("Show the bubble", "A slim handle on the edge of the screen. Tap it to talk.", p.bubble) { p.bubble = it },
            pickRow("At rest", listOf("Handle", "Dot", "Orb"), p.bubbleRest) { p.bubbleRest = it },
            pickRow("Size", listOf("Small", "Medium", "Large"), p.bubbleSize) { p.bubbleSize = it },
            pickRow("Side", listOf("Left", "Right"), p.bubbleSide) { p.bubbleSide = it },
        ))

        col.addView(sectionTitle("Shortcuts"))
        col.addView(group(
            toggleRow("Volume up + down", "Press both volume buttons together to talk (screen on).", p.volumeCombo) { p.volumeCombo = it },
            toggleRow("Pocket shortcut", "Screen off, music playing: volume up, down, up. Uses your earbuds' mic.", p.pocketCombo) { p.pocketCombo = it },
            toggleRow("Keep Jarvis ready", "A quiet notification with a Talk button keeps shortcuts working.", p.keepReady) { p.keepReady = it; JarvisService.ensure(this) },
            linkRow("Earbuds button", "Hold your earbud button to talk, even with the phone in your pocket.") { Setup.items.firstOrNull { it.title == "Earbuds button" }?.fix?.invoke(this) },
        ))

        col.addView(sectionTitle("Doing things"))
        val countdowns = listOf(0, 2, 3, 5)
        col.addView(group(
            pickRow("Countdown before sending", listOf("Off", "2 s", "3 s", "5 s"), countdowns.indexOf(p.confirmSeconds).coerceAtLeast(0)) { p.confirmSeconds = countdowns[it] },
            pickRow("Messages go by", listOf("WhatsApp", "SMS"), if (p.messagingApp == "sms") 1 else 0) { p.messagingApp = if (it == 1) "sms" else "whatsapp" },
            musicRow(),
            toggleRow("Come back after sending", "Return to the app you were in after a message goes out.", p.returnAfterSend) { p.returnAfterSend = it },
        ))

        col.addView(sectionTitle("Listening"))
        val mics = listOf("auto", "always", "never")
        val langs = listOf("en-IN", "en-US", "en-GB")
        val silences = listOf(5, 8, 12, 20)
        col.addView(group(
            pickRow("Earbuds microphone", listOf("Auto", "Always", "Never"), mics.indexOf(p.earbudsMic).coerceAtLeast(0), "Auto: when the phone is locked or in your pocket.") { p.earbudsMic = mics[it] },
            pickRow("Accent", listOf("India", "US", "UK"), langs.indexOf(p.language).coerceAtLeast(0)) { p.language = langs[it] },
            pickRow("Stop after silence", listOf("5 s", "8 s", "12 s", "20 s"), silences.indexOf(p.silenceStop).coerceAtLeast(1), "You normally tap to stop; this is the safety net.") { p.silenceStop = silences[it] },
        ))

        col.addView(sectionTitle("Privacy"))
        col.addView(group(
            infoRow("Everything stays on your phone", "Jarvis reads the screen only while doing what you asked, never stores it, and never touches banking, payment or password screens. " +
                "Speech goes through Android's own speech recognition. Your last 40 commands are kept here so you can repeat them."),
            linkRow("Clear history", null) { app.prefs.clearHistory() },
        ))

        col.addView(sectionTitle("About"))
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        col.addView(group(infoRow("Jarvis $version", "${Phrasebook.entries.size} commands, thousands of ways to say them. No voice, no ads, no account.")))
        return scroll(col)
    }

    private fun group(vararg rows: View): View {
        val card = surface()
        rows.forEachIndexed { i, r ->
            card.addView(r)
            if (i < rows.lastIndex) card.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, lp(-1, 1, l = dp(16), r = dp(16)))
        }
        return card
    }

    private fun rowBase(title: String, detail: String?): Pair<LinearLayout, LinearLayout> {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(15f, Theme.TEXT, Theme.bold, title))
        detail?.let { texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, it), lp(t = dp(4))) }
        row.addView(texts, lp(0, -2, weight = 1f, r = dp(12)))
        return row to texts
    }

    private fun toggleRow(title: String, detail: String?, on: Boolean, set: (Boolean) -> Unit): View {
        val (row, _) = rowBase(title, detail)
        val t = Toggle(this, on, set)
        row.addView(t)
        row.isClickable = true
        row.setOnClickListener { t.performClick() }
        return row
    }

    private fun pickRow(title: String, options: List<String>, selected: Int, detail: String? = null, set: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        box.addView(text(15f, Theme.TEXT, Theme.bold, title))
        detail?.let { box.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, it), lp(t = dp(4))) }
        box.addView(Segmented(this, options, selected, set), lp(t = dp(10)))
        return box
    }

    private fun linkRow(title: String, detail: String?, go: () -> Unit): View {
        val (row, _) = rowBase(title, detail)
        row.addView(text(18f, Theme.TEXT_FAINT, Theme.regular, "›"))
        row.background = Theme.ripple(Theme.rounded(0, 0f))
        row.isClickable = true
        row.setOnClickListener { go() }
        return row
    }

    private fun infoRow(title: String, detail: String): View = rowBase(title, detail).first

    private fun musicRow(): View {
        val installed = Intents.musicPreference.filter { pkg -> runCatching { packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false) }.take(3)
        val names = listOf("Auto") + installed.map { pkg -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }
        val values = listOf<String?>(null) + installed
        return pickRow("Music app", names, values.indexOf(app.prefs.musicApp).coerceAtLeast(0), "Where \"play …\" goes when you don't name an app.") { app.prefs.musicApp = values[it] }
    }

    companion object {
        const val EXTRA_SETUP = "setup"
    }
}
