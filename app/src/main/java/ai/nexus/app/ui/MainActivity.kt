package ai.nexus.app.ui

import ai.nexus.app.sys
import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ai.nexus.app.JarvisApp
import ai.nexus.app.listen.HeadsetVr
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Source
import ai.nexus.app.listen.Stage
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.service.JarvisService
import ai.nexus.app.ui.Theme.chip
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.gone
import ai.nexus.app.ui.Theme.label
import ai.nexus.app.ui.Theme.lp
import ai.nexus.app.ui.Theme.surface
import ai.nexus.app.ui.Theme.text
import ai.nexus.core.exec.Intents

/** Jarvis's one screen: the orb to talk to, the three ways to reach it from anywhere, and what it did last. Settings lie behind it. */
class MainActivity : Activity() {
    private val app by lazy { JarvisApp.get(this) }
    private val cleanups = ArrayList<() -> Unit>()

    private lateinit var pages: FrameLayout
    private lateinit var home: ScrollView
    private var settings: View? = null

    private lateinit var orb: HeroOrb
    private lateinit var title: TextView
    private lateinit var detail: TextView
    private lateinit var steps: StepsView
    private lateinit var answers: LinearLayout
    private lateinit var input: EditText
    private lateinit var ways: LinearLayout
    private lateinit var needs: LinearLayout
    private lateinit var last: LinearLayout
    private var shown: SessionState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION }
        build()
        cleanups += app.session.observe { render(it) }
        cleanups += app.session.observeLevel { v -> runOnUiThread { orb.level(v) } }
        cleanups += app.prefs.onChange { runOnUiThread { showLast(); showWays() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SETUP, false)) { closeSettings(); home.post { home.smoothScrollTo(0, needs.top) } }
    }

    override fun onResume() {
        super.onResume()
        app.session.stepAside = { moveTaskToBack(true) }
        app.session.screenInFront = true
        showWays(); showNeeds(); showLast()
        render(app.session.state)
        JarvisService.ensure(this)
        app.session.warm()
    }

    override fun onPause() {
        app.session.stepAside = null
        app.session.screenInFront = false
        super.onPause()
    }

    override fun onDestroy() { cleanups.forEach { it() }; super.onDestroy() }

    @Deprecated("Permissions")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        showNeeds()
        JarvisService.ensure(this)
        app.world.invalidateContacts()
        app.session.refreshNames(force = true)
        app.session.warm()
        HeadsetVr.init(this)
    }

    @Deprecated("Back closes the settings first")
    override fun onBackPressed() { if (settings != null) closeSettings() else @Suppress("DEPRECATION") super.onBackPressed() }

    // ================================================================ the screen

    private fun build() {
        pages = FrameLayout(this).apply { setBackgroundColor(Theme.BG) }
        // Takes the focus, so the text box doesn't.
        val col = column().apply { isFocusableInTouchMode = true }

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(20f, Theme.TEXT, Theme.bold, "JARVIS").apply { letterSpacing = 0.3f }, lp(0, -2, l = dp(4), weight = 1f))
        top.addView(iconButton("sliders", "Settings") { openSettings() }, LinearLayout.LayoutParams(dp(46), dp(46)))
        col.addView(top, lp(t = dp(8)))

        orb = HeroOrb(this).apply { setOnClickListener { hideKeyboard(); app.session.toggle(Source.APP) }; contentDescription = "Talk to Jarvis" }
        col.addView(orb, lp(-1, dp(270)))
        title = text(24f, Theme.TEXT, Theme.bold).apply { gravity = Gravity.CENTER; maxLines = 6; ellipsize = TextUtils.TruncateAt.END }
        col.addView(title, lp(l = dp(8), r = dp(8)))
        detail = text(14.5f, Theme.TEXT_DIM).apply { gravity = Gravity.CENTER; maxLines = 8; ellipsize = TextUtils.TruncateAt.END }
        col.addView(detail, lp(t = dp(10), l = dp(16), r = dp(16)))
        steps = StepsView(this, most = 8).apply { setPadding(dp(12), 0, dp(12), 0) }
        col.addView(steps, lp(t = dp(14)))
        answers = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(answers, lp(t = dp(10)))

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Theme.rounded(Theme.SURFACE, dp(26).toFloat(), dp(1), Theme.LINE)
            setPadding(dp(18), dp(4), dp(5), dp(4))
        }
        input = EditText(this).apply {
            hint = "or type it"
            setHintTextColor(Theme.TEXT_FAINT); setTextColor(Theme.TEXT); textSize = 15.5f
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, id, ev -> if (id == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { send(); true } else false }
        }
        row.addView(input, lp(0, -2, weight = 1f))
        row.addView(Glyph(this, "send", Theme.ON_ACCENT).apply {
            val pad = dp(12); setPadding(pad, pad, pad, pad)
            background = Theme.ripple(Theme.rounded(Theme.ACCENT, dp(22).toFloat()))
            isClickable = true
            setOnClickListener { send() }
            contentDescription = "Do it"
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        col.addView(row, lp(t = dp(22)))

        col.addView(section("Three ways to talk"))
        ways = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(ways)
        needs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(needs)
        last = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(last)

        home = scroll(col)
        pages.addView(home, FrameLayout.LayoutParams(-1, -1))
        pages.setOnApplyWindowInsetsListener { v, insets ->
            val (t, b) = if (Build.VERSION.SDK_INT >= 30) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                sys.top to maxOf(sys.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom)
            } else @Suppress("DEPRECATION") (insets.systemWindowInsetTop to insets.systemWindowInsetBottom)
            v.setPadding(0, t, 0, b)
            insets
        }
        setContentView(pages)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), 0, dp(18), dp(28)) }
    private fun section(text: String) = label(text, Theme.TEXT_FAINT).apply { setPadding(dp(4), dp(26), 0, dp(10)) }
    private fun scroll(content: View) = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER; addView(content) }

    private fun iconButton(glyph: String, name: String, go: () -> Unit) = Glyph(this, glyph, Theme.TEXT_DIM).apply {
        val pad = dp(12); setPadding(pad, pad, pad, pad)
        background = Theme.ripple(Theme.rounded(Theme.SURFACE, dp(23).toFloat(), dp(1), Theme.LINE))
        isClickable = true
        contentDescription = name
        setOnClickListener { go() }
    }

    private fun tile(glyph: String, color: Int) = FrameLayout(this).apply {
        background = Theme.rounded(Theme.withAlpha(color, 28), dp(11).toFloat())
        addView(Glyph(this@MainActivity, glyph, color), FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
    }

    // ---------------------------------------------------------------- talking

    private fun render(s: SessionState) {
        val prev = shown
        shown = s
        orb.stage = s.stage; orb.ok = s.ok
        val asking = s.stage == Stage.CONFIRM || s.stage == Stage.CHOOSE
        val told = s.steps.any { it.note != null }
        title.text = when {
            s.stage == Stage.IDLE -> "Tap and say it"
            asking -> s.title
            s.heard.isNotBlank() -> litWords(s, 200)
            s.stage == Stage.RESULT -> s.title
            else -> "Listening"
        }
        title.textSize = if (s.heard.length > 60) 19f else 24f
        detail.text = when {
            s.stage == Stage.IDLE -> "One thing or five, in your own words.\n${app.prefs.pauseSeconds} quiet seconds end it."
            asking -> listOfNotNull(s.detail, if (s.stage == Stage.CONFIRM) "Going ahead in ${s.countdown}" else null).joinToString("\n")
            s.stage == Stage.RESULT && !told && s.heard.isNotBlank() && (!s.ok || s.answer || s.steps.isEmpty()) -> listOfNotNull(s.title, s.detail).joinToString("\n")
            s.stage == Stage.RESULT -> s.detail.takeIf { !told }
            else -> null
        }
        detail.gone(detail.text.isNullOrBlank())
        steps.show(s.steps)
        if (prev?.stage != s.stage || prev.options != s.options || prev.canUndo != s.canUndo) {
            answers.removeAllViews()
            fun add(v: View) = answers.addView(v, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8) })
            when (s.stage) {
                Stage.CHOOSE -> { s.options.forEachIndexed { i, o -> add(chip(o, color = Theme.TEXT) { app.session.answerChoice(i) }) }; add(chip("None of these", color = Theme.TEXT_DIM) { app.session.answerChoice(null) }) }
                Stage.CONFIRM -> { add(chip("Do it now", filled = true, color = Theme.WARN) { app.session.answerConfirm(true) }); add(chip("No", color = Theme.BAD) { app.session.answerConfirm(false) }) }
                Stage.RESULT -> if (s.canUndo) add(chip("Undo") { app.session.undo() })
                else -> {}
            }
            answers.gone(answers.childCount == 0)
        }
    }

    private fun send() {
        val t = input.text.toString().trim()
        hideKeyboard()
        if (t.isEmpty()) { app.session.toggle(Source.APP); return }
        input.setText("")
        app.session.runText(t, Source.APP)
    }

    private fun hideKeyboard() {
        if (!::input.isInitialized) return
        sys<InputMethodManager>().hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    // ---------------------------------------------------------------- the three ways, what's missing, what was last

    private fun showWays() {
        ways.removeAllViews()
        val control = JarvisAccessibility.enabled(this)
        val phoneControl = Setup.items.first { it.title == "Phone control" }
        way("bubble", "Tap", "the bubble on the edge", control && app.prefs.bubble) { if (!control) phoneControl.fix(this) else app.prefs.bubble = true }
        way("power", "Hold power", "pocket or locked", Setup.assistant(this)) { Setup.power.fix(this) }
        way("keys", "Hold volume", "Volume Up; let go when done", control && app.prefs.holdVolume) { if (!control) phoneControl.fix(this) else app.prefs.holdVolume = true }
    }

    private fun way(glyph: String, name: String, note: String, on: Boolean, fix: () -> Unit) {
        val t = surface(20f).apply {
            setPadding(dp(12), dp(14), dp(10), dp(14))
            if (!on) { background = Theme.ripple(Theme.rounded(Theme.SURFACE, dp(20).toFloat(), dp(1), Theme.withAlpha(Theme.WARN, 90))); isClickable = true; setOnClickListener { fix() } }
            contentDescription = "$name, ${if (on) "on" else "set up"}"
        }
        t.addView(tile(glyph, if (on) Theme.ACCENT else Theme.WARN), LinearLayout.LayoutParams(dp(34), dp(34)))
        t.addView(text(14f, Theme.TEXT, Theme.bold, name).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, lp(t = dp(12)))
        t.addView(text(11.5f, Theme.TEXT_DIM, Theme.regular, note).apply { minLines = 2; maxLines = 2 }, lp(t = dp(4)))
        t.addView(text(12f, if (on) Theme.GOOD else Theme.WARN, Theme.bold, if (on) "On" else "Set up"), lp(t = dp(8)))
        ways.addView(t, lp(0, -1, l = if (ways.childCount == 0) 0 else dp(8), weight = 1f))
    }

    private fun showNeeds() {
        needs.removeAllViews()
        val missing = Setup.items.filter { it !== Setup.power && !it.done(this) }
        val must = missing.filter { it.essential }
        val rest = missing.filter { !it.essential }
        for ((name, list) in listOf("Finish setup" to must, "Unlocks more" to rest)) {
            if (list.isEmpty()) continue
            needs.addView(section(name))
            needs.addView(group(*list.map { item ->
                rowBase(item.glyph, item.title, item.detail, if (item.essential) Theme.WARN else Theme.ACCENT).apply { addView(chip(item.button, filled = item.essential, color = if (item.essential) Theme.WARN else Theme.ACCENT) { item.fix(this@MainActivity) }) }
            }.toTypedArray()))
        }
    }

    private fun showLast() {
        last.removeAllViews()
        val items = app.prefs.history().distinctBy { it.heard.lowercase() }.take(4)
        if (items.isEmpty()) return
        last.addView(section("Say it again"))
        last.addView(group(*items.map { h ->
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(14), dp(14))
                addView(text(14.5f, Theme.TEXT, Theme.regular, h.heard).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, lp(0, -2, r = dp(12), weight = 1f))
                addView(Glyph(this@MainActivity, if (h.ok) "return" else "close", if (h.ok) Theme.TEXT_DIM else Theme.BAD), LinearLayout.LayoutParams(dp(17), dp(17)))
                background = Theme.ripple(Theme.rounded(0, dp(20).toFloat()))
                isClickable = true; isLongClickable = true
                setOnClickListener { hideKeyboard(); home.smoothScrollTo(0, 0); app.session.runText(h.heard, Source.APP) }
                setOnLongClickListener { input.setText(h.heard); input.setSelection(h.heard.length); input.requestFocus(); sys<InputMethodManager>().showSoftInput(input, 0); true }
            }
        }.toTypedArray()))
    }

    // ================================================================ settings

    private fun openSettings() {
        if (settings != null) return
        hideKeyboard()
        val v = settingsPage()
        settings = v
        pages.addView(v, FrameLayout.LayoutParams(-1, -1))
        v.alpha = 0f; v.translationX = dp(24).toFloat()
        v.animate().alpha(1f).translationX(0f).setDuration(160).withEndAction { home.visibility = View.INVISIBLE }.start()
    }

    private fun closeSettings() {
        val v = settings ?: return
        settings = null
        home.visibility = View.VISIBLE
        showWays()
        v.animate().alpha(0f).translationX(dp(24).toFloat()).setDuration(130).withEndAction { pages.removeView(v) }.start()
    }

    private fun settingsPage(): View {
        val p = app.prefs
        val col = column()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(iconButton("back", "Back") { closeSettings() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(14) })
        top.addView(text(22f, Theme.TEXT, Theme.bold, "Settings"))
        col.addView(top, lp(t = dp(8)))

        col.addView(section("Talking"))
        val pauses = listOf(2, 3, 4, 5)
        val langs = listOf("en-IN", "en-US", "en-GB")
        val mics = listOf("auto", "always", "never")
        col.addView(group(
            pickRow("wave", "Listening ends after a pause of", pauses.map { "$it s" }, pauses.indexOf(p.pauseSeconds).coerceAtLeast(0), "Steps don't wait for it: they run while you talk.") { p.pauseSeconds = pauses[it] },
            toggleRow("keys", "Hold Volume Up to talk", "A short press still turns the volume up.", p.holdVolume) { p.holdVolume = it },
            pickRow("earbuds", "Earbuds microphone", listOf("Auto", "Always", "Never"), mics.indexOf(p.earbudsMic).coerceAtLeast(0), "Auto: when the phone is locked or in your pocket.") { p.earbudsMic = mics[it] },
            pickRow("globe", "Accent", listOf("India", "US", "UK"), langs.indexOf(p.language).coerceAtLeast(0)) { p.language = langs[it] },
        ))

        col.addView(section("Doing"))
        col.addView(group(
            pickRow("chat", "Messages go by", listOf("WhatsApp", "SMS"), if (p.messagingApp == "sms") 1 else 0) { p.messagingApp = if (it == 1) "sms" else "whatsapp" },
            musicRow(),
            toggleRow("shield", "Work out of sight", "Messages, songs and switches happen behind a still picture of your screen.", p.background) { p.background = it },
        ))

        col.addView(section("Looks"))
        col.addView(group(
            toggleRow("bubble", "Bubble", null, p.bubble) { p.bubble = it },
            pickRow("size", "At rest", listOf("Handle", "Dot", "Orb"), p.bubbleRest) { p.bubbleRest = it },
            toggleRow("spark", "Glow around the screen", null, p.aura) { p.aura = it },
        ))

        col.addView(section("Privacy"))
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
        val speed = app.understanding.speed()?.let { String.format(java.util.Locale.US, " It reads a sentence in %.1f ms on this phone.", it) }.orEmpty()
        col.addView(group(
            rowBase("info", "Jarvis $version", "The language model lives inside this app and works without the internet.$speed Your voice becomes text through Android's own speech recognition."),
            rowBase("shield", "Off limits", "Banking, payments, passwords and one-time codes are never touched. What's on your screen is never stored or sent."),
            rowBase("trash", "Clear what you said", null).apply { isClickable = true; background = Theme.ripple(Theme.rounded(0, dp(20).toFloat())); setOnClickListener { p.clearHistory() } },
        ))
        return scroll(col).apply { setBackgroundColor(Theme.BG); isClickable = true }
    }

    private fun group(vararg rows: View): View {
        val card = surface()
        rows.forEachIndexed { i, r ->
            card.addView(r)
            if (i < rows.lastIndex) card.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, lp(-1, 1, l = dp(16), r = dp(16)))
        }
        return card
    }

    private fun rowBase(glyph: String, title: String, detail: String?, color: Int = Theme.ACCENT): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(14)) }
        row.addView(tile(glyph, color), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(14) })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(15f, Theme.TEXT, Theme.bold, title))
        detail?.let { texts.addView(text(12.5f, Theme.TEXT_DIM, Theme.regular, it), lp(t = dp(4))) }
        row.addView(texts, lp(0, -2, r = dp(12), weight = 1f))
        return row
    }

    private fun toggleRow(glyph: String, title: String, detail: String?, on: Boolean, set: (Boolean) -> Unit): View = rowBase(glyph, title, detail).apply {
        val t = Toggle(this@MainActivity, on, set)
        addView(t)
        isClickable = true
        setOnClickListener { t.performClick() }
    }

    private fun pickRow(glyph: String, title: String, options: List<String>, selected: Int, detail: String? = null, set: (Int) -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(rowBase(glyph, title, detail).apply { setPadding(dp(14), dp(14), dp(14), dp(10)) })
        addView(Segmented(this@MainActivity, options, selected, set), lp(l = dp(14), r = dp(14), b = dp(14)))
    }

    private fun musicRow(): View {
        val installed = Intents.musicPreference.filter { pkg -> runCatching { packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false) }.take(3)
        val names = listOf("Auto") + installed.map { pkg -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }
        val values = listOf<String?>(null) + installed
        return pickRow("music", "Music plays in", names, values.indexOf(app.prefs.musicApp).coerceAtLeast(0)) { app.prefs.musicApp = values[it] }
    }

    companion object {
        const val EXTRA_SETUP = "setup"
    }
}
