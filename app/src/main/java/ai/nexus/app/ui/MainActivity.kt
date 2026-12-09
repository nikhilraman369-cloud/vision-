package ai.nexus.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import ai.nexus.app.NexusApp
import ai.nexus.app.service.NexusAccessibilityService
import ai.nexus.app.service.OverlayService
import ai.nexus.app.ui.Ui.dp
import ai.nexus.app.voice.NexusVoiceService
import ai.nexus.app.voice.VoiceState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * JARVIS: the home screen. A boot sequence, a living holographic core (tap to talk), live telemetry, one-tap
 * system switches, glass conversation cards with typed-out replies, and a glass command dock.
 */
class MainActivity : AppCompatActivity() {
    private val app by lazy { NexusApp.get(this) }
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var status: TextView
    private lateinit var homeBox: LinearLayout
    private lateinit var setupBox: LinearLayout
    private lateinit var input: EditText
    private lateinit var core: NexusCoreView
    private lateinit var chips: LinearLayout
    private lateinit var toggles: LinearLayout
    private lateinit var clock: TextView
    private lateinit var telemetry: TextView
    private lateinit var micOrb: TextView
    private var shownLines = 0
    private var typing: Job? = null

    private val prefs by lazy { getSharedPreferences("nexus", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        val frame = FrameLayout(this)
        frame.addView(HudBackground(this), FrameLayout.LayoutParams(-1, -1))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))

        // ---- top bar: wordmark + status, telemetry, settings
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(14), dp(14), 0) }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "J A R V I S"; textSize = 22f; setTextColor(Color.WHITE); typeface = Hud.THIN; letterSpacing = 0.18f
            setShadowLayer(18f, 0f, 0f, Hud.CYAN)
        })
        status = TextView(this).apply { textSize = 11.5f; setTextColor(Hud.CYAN); typeface = Hud.MONO; letterSpacing = 0.08f; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; text = "● ONLINE" }
        titles.addView(status)
        top.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        val clocks = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; setPadding(0, 0, dp(10), 0) }
        clock = TextView(this).apply { textSize = 24f; setTextColor(Color.WHITE); typeface = Hud.THIN; gravity = Gravity.END }
        telemetry = TextView(this).apply { textSize = 10f; setTextColor(Ui.MUTED); typeface = Hud.MONO; gravity = Gravity.END; letterSpacing = 0.06f }
        clocks.addView(clock); clocks.addView(telemetry)
        top.addView(clocks)
        top.addView(glassIcon("☰") { startActivity(Intent(this, PanelActivity::class.java)) }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { rightMargin = dp(8) })
        top.addView(glassIcon("⚙") { startActivity(Intent(this, SettingsActivity::class.java)) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        // ---- the core
        core = NexusCoreView(this).apply {
            contentDescription = "Talk to Jarvis"
            setOnClickListener { if (ensureMic()) app.talk() }
            setOnLongClickListener { startActivity(Intent(this@MainActivity, PanelActivity::class.java)); true }
            alpha = 0f; scaleX = 0.5f; scaleY = 0.5f
        }
        root.addView(core, LinearLayout.LayoutParams(-1, dp(230)))

        // ---- system switches
        toggles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(dp(10), 0, dp(10), dp(4)) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(toggles) }, LinearLayout.LayoutParams(-1, -2))

        setupBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(14), 0) }
        root.addView(setupBox, LinearLayout.LayoutParams(-1, -2))
        homeBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(14), 0) }
        root.addView(homeBox, LinearLayout.LayoutParams(-1, -2))

        // ---- conversation
        chatScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(40)) }
        chatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(6)) }
        chatScroll.addView(chatBox)
        root.addView(chatScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---- Next Move + quick commands
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), 0, dp(12), 0) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, LinearLayout.LayoutParams(-1, -2))

        // ---- command dock
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply { cornerRadius = dp(30).toFloat(); setColor(0x22FFFFFF); setStroke(dp(1), Hud.GLASS_EDGE) }
        }
        input = EditText(this).apply {
            hint = "Ask Jarvis anything…"; setTextColor(Color.WHITE); setHintTextColor(0x88B8C7DD.toInt()); textSize = 15f
            background = null; imeOptions = EditorInfo.IME_ACTION_SEND; isSingleLine = true; typeface = Hud.LIGHT
            setOnEditorActionListener { _, id, ev -> if (id == EditorInfo.IME_ACTION_SEND || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { send(); true } else false }
        }
        dock.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        micOrb = TextView(this).apply {
            text = "🎙"; textSize = 20f; gravity = Gravity.CENTER; contentDescription = "Talk to Jarvis"
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF00E5FF.toInt(), 0xFF7C4DFF.toInt())).apply { shape = GradientDrawable.OVAL }
            elevation = dp(8).toFloat()
            setOnClickListener { if (ensureMic()) { pop(this); app.talk() } }
        }
        dock.addView(micOrb, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(8) })
        root.addView(dock, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(8), dp(12), dp(14)) })
        setContentView(frame)

        lifecycleScope.launch { app.chat.collect { render(it) } }
        lifecycleScope.launch { app.status.collect { if (it.isNotBlank() && it != "Ready") status.text = "● " + it.uppercase(Locale.ENGLISH) } }
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(app.voice.state, app.nexus.state, NexusVoiceService.ui) { v, s, e -> Triple(v, s, e) }.collect { (v, s, e) ->
                core.mode = when {
                    v == VoiceState.LISTENING || v == VoiceState.HEARING || e.phase == NexusVoiceService.Phase.LISTENING -> NexusCoreView.Mode.LISTENING
                    v == VoiceState.SPEAKING -> NexusCoreView.Mode.SPEAKING
                    s == ai.nexus.core.agent.AgentState.THINKING || s == ai.nexus.core.agent.AgentState.EXECUTING || e.phase == NexusVoiceService.Phase.THINKING -> NexusCoreView.Mode.THINKING
                    else -> NexusCoreView.Mode.IDLE
                }
                status.text = when (core.mode) {
                    NexusCoreView.Mode.LISTENING -> "● LISTENING"
                    NexusCoreView.Mode.THINKING -> "● PROCESSING"
                    NexusCoreView.Mode.SPEAKING -> "● SPEAKING"
                    NexusCoreView.Mode.IDLE -> if (NexusVoiceService.instance != null) "● SAY \"HEY JARVIS\"" else "● ONLINE · TAP THE CORE"
                }
                core.ringText = when (core.mode) {
                    NexusCoreView.Mode.LISTENING -> "LISTENING  ·  GO AHEAD  ·  LISTENING  ·  GO AHEAD  ·  "
                    NexusCoreView.Mode.THINKING -> "PROCESSING  ·  CORTEX ACTIVE  ·  PROCESSING  ·  "
                    NexusCoreView.Mode.SPEAKING -> "RESPONDING  ·  VOICE ONLINE  ·  RESPONDING  ·  "
                    NexusCoreView.Mode.IDLE -> "HEY JARVIS  ·  ONLINE  ·  CORTEX ${app.nexus.cortex.size} PATTERNS  ·  ALL SYSTEMS NOMINAL  ·  "
                }
            }
        }
        lifecycleScope.launch { NexusVoiceService.level.collect { core.level = it } }
        lifecycleScope.launch { while (true) { tickTelemetry(); delay(15_000) } }

        if (intent?.action == Intent.ACTION_ASSIST && ensureMic()) app.talk()
        handleAction(intent)
        lifecycleScope.launch { app.mode.collect { renderHome() } }
        boot(frame)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleAction(intent) }

    override fun onResume() {
        super.onResume(); renderSetup(); renderHome(); app.ensureHandsFree(this); renderChips(); renderToggles(); tickTelemetry()
    }

    // ------------------------------------------------------------ boot sequence

    private fun boot(frame: FrameLayout) {
        val first = savedBoot
        savedBoot = true
        if (first) { core.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(350).start(); return }
        val overlay = FrameLayout(this).apply { setBackgroundColor(0xFF020306.toInt()); isClickable = true }
        val lines = TextView(this).apply { setTextColor(Hud.CYAN); typeface = Hud.MONO; textSize = 12.5f; setPadding(dp(28), 0, dp(28), 0); letterSpacing = 0.05f }
        overlay.addView(lines, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        frame.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        val ears = if (NexusVoiceService.instance != null || prefs.getBoolean("jarvis_on", true)) "ONLINE" else "STANDBY"
        val script = listOf(
            "> INITIALIZING J.A.R.V.I.S.", "> EARS ............ $ears", "> VOICE ........... ONLINE", "> CORTEX .......... ${app.nexus.cortex.size} PATTERNS",
            "> SENSES .......... KNOCK · WAVE · NAME", "> REWIND .......... ${app.nexus.screenMemory.size} MEMORIES", "> ALL SYSTEMS NOMINAL.",
        )
        var done = false
        fun finish() {
            if (done) return; done = true
            overlay.animate().alpha(0f).setDuration(380).withEndAction { frame.removeView(overlay) }.start()
            core.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(700).setInterpolator(OvershootInterpolator(1.1f)).start()
        }
        overlay.setOnClickListener { finish() }
        lifecycleScope.launch {
            val sb = StringBuilder()
            for (l in script) {
                for (ch in l) { if (done) return@launch; sb.append(ch); lines.text = sb.toString() + "▌"; delay(9) }
                sb.append('\n'); delay(70)
            }
            lines.text = sb.toString()
            delay(260); finish()
        }
    }

    // ------------------------------------------------------------ telemetry & switches

    private fun tickTelemetry() {
        if (!::clock.isInitialized) return
        val now = Date()
        clock.text = SimpleDateFormat("HH:mm", Locale.ENGLISH).format(now)
        val batt = getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val buds = if (runCatching { app.headsetConnected() }.getOrDefault(false)) "◉ BUDS" else "○ BUDS"
        telemetry.text = SimpleDateFormat("EEE d MMM", Locale.ENGLISH).format(now).uppercase(Locale.ENGLISH) + "  ·  " + (batt?.let { "$it%" } ?: "") + "  ·  " + buds
    }

    private fun renderToggles() {
        if (!::toggles.isInitialized) return
        toggles.removeAllViews()
        data class T(val key: String, val label: String, val def: Boolean)
        val ts = listOf(T("jarvis_on", "HEY JARVIS", true), T("knock_on", "KNOCK", true), T("wave_on", "WAVE", true), T("name_alert_on", "NAME ALERT", true), T("duck_on", "AUTO-DUCK", true), T("edge_glow", "EDGE GLOW", true))
        for (t in ts) {
            val on = prefs.getBoolean(t.key, t.def)
            val v = TextView(this).apply {
                text = (if (on) "◉ " else "○ ") + t.label; textSize = 10.5f; typeface = Hud.MONO; letterSpacing = 0.1f
                setTextColor(if (on) Hud.CYAN else Ui.MUTED); setPadding(dp(12), dp(7), dp(12), dp(7))
                background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(if (on) 0x1A00E5FF else 0x0FFFFFFF); setStroke(dp(1), if (on) 0x8800E5FF.toInt() else 0x22FFFFFF) }
                setOnClickListener {
                    pop(this)
                    prefs.edit().putBoolean(t.key, !on).apply()
                    when (t.key) {
                        "jarvis_on" -> if (!on) { if (ensureMic()) NexusVoiceService.start(this@MainActivity) } else NexusVoiceService.stop(this@MainActivity)
                        "name_alert_on" -> NexusVoiceService.restart(this@MainActivity)
                    }
                    renderToggles()
                }
            }
            toggles.addView(v, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
        }
        val bubbleOn = OverlayService.running
        toggles.addView(TextView(this).apply {
            text = (if (bubbleOn) "◉ " else "○ ") + "BUBBLE"; textSize = 10.5f; typeface = Hud.MONO; letterSpacing = 0.1f
            setTextColor(if (bubbleOn) Hud.CYAN else Ui.MUTED); setPadding(dp(12), dp(7), dp(12), dp(7))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(if (bubbleOn) 0x1A00E5FF else 0x0FFFFFFF); setStroke(dp(1), if (bubbleOn) 0x8800E5FF.toInt() else 0x22FFFFFF) }
            setOnClickListener {
                pop(this)
                if (OverlayService.running) OverlayService.stop(this@MainActivity) else if (Settings.canDrawOverlays(this@MainActivity)) startBubble() else startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                postDelayed({ renderToggles() }, 400)
            }
        }, LinearLayout.LayoutParams(-2, -2))
    }

    /** Glass chips: Next Move predictions first (tap = open the app), then quick commands. */
    private fun renderChips() {
        if (!::chips.isInitialized) return
        chips.removeAllViews()
        fun chip(text: String, accent: Boolean, onClick: () -> Unit) = TextView(this).apply {
            this.text = text; textSize = 12.5f; setTextColor(if (accent) Color.WHITE else 0xFFCFE9F5.toInt()); typeface = Hud.LIGHT
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat(); setColor(if (accent) 0x2600E5FF else 0x14FFFFFF)
                setStroke(dp(1), if (accent) 0x9900E5FF.toInt() else 0x22FFFFFF)
            }
            setOnClickListener { pop(this); onClick() }
        }
        val lp = { LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8); bottomMargin = dp(2) } }
        val predictions = runCatching { app.nexus.predictor.predict(System.currentTimeMillis(), null, 3, setOf(packageName)) }.getOrDefault(emptyList())
        predictions.forEach { (pkg, _) -> chips.addView(chip("↗ " + app.nexus.apps.labelFor(pkg), true) { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }, lp()) }
        listOf("What's the weather?", "How was my day?", "Tell me a joke", "What's next?", "Who called me?", "Catch me up", "Read this to me", "Latest news")
            .forEach { s ->
                val ask = when (s) { "What's next?" -> "what's my next meeting"; "Latest news" -> "what's the news"; else -> s }
                chips.addView(chip(s, false) { app.ask(ask) }, lp())
            }
        chips.alpha = 0f; chips.translationX = dp(40).toFloat()
        chips.animate().alpha(1f).translationX(0f).setDuration(450).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun glassIcon(t: String, onClick: () -> Unit) = TextView(this).apply {
        text = t; textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x1AFFFFFF); setStroke(dp(1), Hud.GLASS_EDGE) }
        setOnClickListener { pop(this); onClick() }
    }

    private fun pop(v: View) { v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(70).withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(OvershootInterpolator(2f)).start() }.start() }

    // ------------------------------------------------------------ conversation

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        input.setText("")
        app.ask(t)
    }

    private fun card(text: String, fromUser: Boolean, detail: Boolean): Pair<View, TextView> {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = if (fromUser) Gravity.END else Gravity.START; setPadding(if (fromUser) dp(48) else 0, dp(5), if (fromUser) 0 else dp(36), dp(5)) }
        if (!fromUser && !detail) wrap.addView(TextView(this).apply { this.text = "JARVIS"; textSize = 9.5f; typeface = Hud.MONO; letterSpacing = 0.3f; setTextColor(Hud.CYAN); setPadding(dp(4), 0, 0, dp(3)) })
        val tv = TextView(this).apply {
            this.text = text; textSize = if (detail) 12.5f else 15.5f; setTextIsSelectable(true)
            setTextColor(if (detail) Ui.MUTED else if (fromUser) 0xFFE2E8F0.toInt() else Color.WHITE)
            typeface = if (fromUser) Hud.LIGHT else Hud.MEDIUM
            setLineSpacing(0f, 1.12f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadii = if (fromUser) floatArrayOf(dp(18).f, dp(18).f, dp(4).f, dp(4).f, dp(18).f, dp(18).f, dp(18).f, dp(18).f)
                else floatArrayOf(dp(4).f, dp(4).f, dp(18).f, dp(18).f, dp(18).f, dp(18).f, dp(18).f, dp(18).f)
                setColor(if (fromUser) 0x26FFFFFF else 0x1A00E5FF); setStroke(dp(1), if (fromUser) 0x1FFFFFFF else 0x4400E5FF)
            }
        }
        wrap.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return wrap to tv
    }

    private val Int.f get() = this.toFloat()

    private fun render(lines: List<ai.nexus.app.ChatLine>) {
        chatBox.removeAllViews()
        if (lines.isEmpty()) {
            chatBox.addView(TextView(this).apply {
                text = "Say \"Hey Jarvis\", knock twice on the back of your phone, or tap the core.\n\nTry: \"Hey Jarvis, play Kesariya\" · \"Hit up Rahul saying I'm 10 minutes away\" · \"What's the weather tomorrow?\" · \"Who is Ratan Tata?\" · \"Roast me\""
                textSize = 13.5f; setTextColor(Ui.MUTED); typeface = Hud.LIGHT; gravity = Gravity.CENTER; setPadding(dp(18), dp(10), dp(18), dp(10)); setLineSpacing(0f, 1.2f)
            })
        }
        lines.forEachIndexed { i, l ->
            val (v, tv) = card(l.text, l.fromUser, l.detail)
            chatBox.addView(v)
            if (i >= shownLines) {
                v.alpha = 0f; v.translationY = dp(16).toFloat()
                v.animate().alpha(1f).translationY(0f).setStartDelay(((i - shownLines) * 60L).coerceAtMost(240)).setDuration(300).setInterpolator(DecelerateInterpolator(1.6f)).start()
                // Jarvis's newest reply types itself out.
                if (!l.fromUser && !l.detail && i == lines.lastIndex && l.text.length < 600) {
                    typing?.cancel()
                    val full = l.text
                    typing = lifecycleScope.launch {
                        val step = maxOf(1, full.length / 70)
                        var n = 0
                        while (n < full.length) { n = minOf(full.length, n + step); tv.text = full.substring(0, n); delay(14) }
                    }
                }
            }
        }
        shownLines = lines.size
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    /** Mode, next deadline and top tasks at a glance. */
    private fun renderHome() {
        if (!::homeBox.isInitialized) return
        homeBox.removeAllViews()
        val now = System.currentTimeMillis()
        val d = app.life.data
        val top = ai.nexus.core.life.Briefs.rank(app.life.store.openTasks(), d.activeMode, now).take(2)
        if (d.activeMode == null && top.isEmpty()) return
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0x14FFFFFF); setStroke(dp(1), 0x22FFFFFF) }
        }
        d.activeMode?.let { m -> c.addView(TextView(this).apply { text = "◉ ${m.uppercase(Locale.ENGLISH)} MODE"; setTextColor(Ui.OK); typeface = Hud.MONO; textSize = 11f; letterSpacing = 0.15f }) }
        top.forEach { t -> c.addView(TextView(this).apply { text = "▸ ${t.title}" + (t.dueMs?.let { " — " + ai.nexus.core.life.Briefs.whenText(it, now) } ?: ""); setTextColor(0xFFDDE7F2.toInt()); textSize = 13f }) }
        c.setOnClickListener { startActivity(Intent(this, PanelActivity::class.java).putExtra("section", "tasks")) }
        homeBox.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(4) })
    }

    /** The bubble's stuck card sends "Type instruction" here. */
    private fun handleAction(i: Intent?) {
        i?.getStringExtra("runScheduled")?.let { id -> i.removeExtra("runScheduled"); app.runScheduledAction(id, force = true); moveTaskToBack(true); return }
        if (i?.getStringExtra("action") != "instruct") return
        i.removeExtra("action")
        val e = EditText(this).apply { hint = "e.g. tap the three dots, then Settings" }
        android.app.AlertDialog.Builder(this).setTitle("Tell Jarvis what to do").setView(e)
            .setPositiveButton("Go") { _, _ -> val t = e.text.toString().trim(); if (t.isNotEmpty()) { app.clearStuck(); app.nexus.stuckInstruction(t); moveTaskToBack(true) } }
            .setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------ setup checklist

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun accessibilityOn(): Boolean {
        if (NexusAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains(ComponentName(this, NexusAccessibilityService::class.java).flattenToString())
    }

    private fun notificationsOn(): Boolean = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)

    private fun renderSetup() {
        if (!::setupBox.isInitialized) return
        setupBox.removeAllViews()
        data class Step(val title: String, val why: String, val ok: Boolean, val fix: () -> Unit)
        val steps = listOf(
            Step("Microphone", "So Jarvis can hear \"Hey Jarvis\"", granted(Manifest.permission.RECORD_AUDIO)) { ensureMic() },
            Step("Phone control", "Accessibility, so Jarvis can operate apps", accessibilityOn()) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            Step("Display over apps", "For the edge glow and the bubble", Settings.canDrawOverlays(this)) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) },
            Step("Contacts & calls", "To call and message people by name", granted(Manifest.permission.READ_CONTACTS) && granted(Manifest.permission.CALL_PHONE)) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS, Manifest.permission.ANSWER_PHONE_CALLS), 2)
            },
            Step("Notifications", "To read messages and control music", notificationsOn()) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        )
        val missing = steps.filter { !it.ok }
        if (missing.isEmpty()) return
        setupBox.addView(TextView(this).apply { text = "SETUP · ${steps.size - missing.size}/${steps.size}"; setTextColor(Hud.CYAN); typeface = Hud.MONO; textSize = 10.5f; letterSpacing = 0.2f; setPadding(dp(2), dp(2), 0, dp(4)) })
        for (s in missing.take(2)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(8), dp(8), dp(8))
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0x14FFFFFF); setStroke(dp(1), 0x33FF6E4A) }
            }
            val txt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            txt.addView(TextView(this).apply { text = s.title; setTextColor(Color.WHITE); textSize = 14f; typeface = Hud.MEDIUM })
            txt.addView(TextView(this).apply { text = s.why; setTextColor(Ui.MUTED); textSize = 12f })
            row.addView(txt, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = "ALLOW"; setTextColor(Color.BLACK); typeface = Hud.MONO; textSize = 11f; letterSpacing = 0.1f; setPadding(dp(14), dp(8), dp(14), dp(8))
                background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Hud.CYAN) }
                setOnClickListener { s.fix() }
            })
            setupBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
    }

    private fun startBubble() {
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4)
        OverlayService.start(this)
    }

    private fun ensureMic(): Boolean {
        if (granted(Manifest.permission.RECORD_AUDIO)) return true
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        return false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        renderSetup()
        if (requestCode == 1 && granted(Manifest.permission.RECORD_AUDIO)) app.ensureHandsFree(this)
    }

    companion object { @Volatile private var savedBoot = false }

}
