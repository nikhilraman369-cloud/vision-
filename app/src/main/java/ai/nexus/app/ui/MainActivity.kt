package ai.nexus.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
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
import ai.nexus.app.ui.Ui.bubble
import ai.nexus.app.ui.Ui.button
import ai.nexus.app.ui.Ui.dp
import ai.nexus.app.ui.Ui.label
import ai.nexus.app.ui.Ui.vbox
import ai.nexus.app.voice.VoiceState
import kotlinx.coroutines.launch

/** Conversation screen + setup checklist for the permissions NEXUS needs. */
class MainActivity : AppCompatActivity() {
    private val app by lazy { NexusApp.get(this) }
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var status: TextView
    private lateinit var homeBox: LinearLayout
    private lateinit var setupBox: LinearLayout
    private lateinit var mic: TextView
    private lateinit var input: EditText
    private lateinit var bubbleBtn: TextView
    private lateinit var core: NexusCoreView
    private lateinit var chips: LinearLayout
    private var shownLines = 0

    private fun refreshBubbleBtn() { bubbleBtn.text = if (OverlayService.running) "Hide bubble" else "Show bubble" }
    private var brainJob: kotlinx.coroutines.Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vbox(0).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF0B0B1A.toInt(), 0xFF14142B.toInt(), 0xFF0B0B14.toInt()))
        }

        // Header: name + live status on the left, settings on the right.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(12), dp(4))
        }
        val titles = vbox(0).apply {
            addView(label("NEXUS", 26f, bold = true).apply { letterSpacing = 0.12f })
            status = label("Ready", 13f, Ui.MUTED).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END }; addView(status)
        }
        header.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(label("⚙", 22f).apply {
            gravity = Gravity.CENTER; background = Ui.rounded(Ui.CARD, dp(22).toFloat()); contentDescription = "Settings"
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(header, Ui.matchWrap())

        // The living core: tap to talk.
        core = NexusCoreView(this).apply {
            contentDescription = "Talk to NEXUS"
            setOnClickListener { if (ensureMic()) app.talk() }
            alpha = 0f; scaleX = 0.6f; scaleY = 0.6f
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(700).setInterpolator(android.view.animation.OvershootInterpolator(1.2f)).start()
        }
        root.addView(core, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(190)))

        // Three equal buttons — nothing cut off at the edge.
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(14), dp(8), dp(14), dp(6)) }
        fun navBtn(t: String, color: Int, f: () -> Unit) = button(t, color, f).apply { textSize = 13.5f; isAllCaps = false; minHeight = 0; minimumHeight = 0; setPadding(dp(6), dp(12), dp(6), dp(12)) }
        bubbleBtn = navBtn("Bubble", Ui.CARD) {
            if (OverlayService.running) OverlayService.stop(this) else if (Settings.canDrawOverlays(this)) startBubble() else renderSetup()
            bubbleBtn.postDelayed({ refreshBubbleBtn() }, 300)
        }
        nav.addView(bubbleBtn, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(navBtn("🎓 Teach", Ui.ACCENT) { startActivity(Intent(this, TeachActivity::class.java)) }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        nav.addView(navBtn("Panel", Ui.CARD) { startActivity(Intent(this, PanelActivity::class.java)) }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        nav.addView(navBtn("Help", Ui.CARD) { startActivity(Intent(this, HelpActivity::class.java)) }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        root.addView(nav, Ui.matchWrap())

        setupBox = vbox(12)
        root.addView(setupBox, Ui.matchWrap())
        homeBox = vbox(0).apply { setPadding(dp(12), 0, dp(12), 0) }
        root.addView(homeBox, Ui.matchWrap())

        chatScroll = ScrollView(this)
        chatBox = vbox(12)
        chatScroll.addView(chatBox)
        root.addView(chatScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Next Move (what you're about to do) + superpowers
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), 0, dp(8), 0) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, Ui.matchWrap())
        renderChips()

        // Input row
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(12)) }
        input = EditText(this).apply {
            hint = "Ask or tell NEXUS anything…"; setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED)
            background = Ui.rounded(Ui.CARD, dp(22).toFloat()); setPadding(dp(16), dp(12), dp(16), dp(12))
            imeOptions = EditorInfo.IME_ACTION_SEND; isSingleLine = true
            setOnEditorActionListener { _, id, ev -> if (id == EditorInfo.IME_ACTION_SEND || ev?.keyCode == KeyEvent.KEYCODE_ENTER) { send(); true } else false }
        }
        row.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        mic = label("🎤", 22f).apply {
            gravity = Gravity.CENTER; background = Ui.rounded(Ui.ACCENT, dp(26).toFloat())
            contentDescription = "Talk to NEXUS"
            setOnClickListener { if (ensureMic()) app.talk() }
        }
        row.addView(mic, LinearLayout.LayoutParams(dp(52), dp(52)).apply { leftMargin = dp(8) })
        root.addView(row, Ui.matchWrap())
        root.fitsSystemWindows = true
        setContentView(root)

        lifecycleScope.launch { app.chat.collect { render(it) } }
        lifecycleScope.launch { app.status.collect { status.text = it } }
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(app.voice.state, app.nexus.state) { v, s -> v to s }.collect { (v, s) ->
                core.mode = when {
                    v == VoiceState.LISTENING || v == VoiceState.HEARING -> NexusCoreView.Mode.LISTENING
                    v == VoiceState.SPEAKING -> NexusCoreView.Mode.SPEAKING
                    s == ai.nexus.core.agent.AgentState.THINKING || s == ai.nexus.core.agent.AgentState.EXECUTING -> NexusCoreView.Mode.THINKING
                    else -> NexusCoreView.Mode.IDLE
                }
            }
        }
        lifecycleScope.launch {
            app.voice.state.collect { v ->
                mic.background = Ui.rounded(if (v == VoiceState.LISTENING || v == VoiceState.HEARING) Ui.OK else Ui.ACCENT, dp(26).toFloat())
                if (v == VoiceState.LISTENING) status.text = "Listening…"
            }
        }
        lifecycleScope.launch { app.voice.partial.collect { if (it.isNotBlank()) status.text = "“$it”" } }

        if (intent?.action == Intent.ACTION_ASSIST && ensureMic()) app.voice.startListening()
        handleAction(intent)
        lifecycleScope.launch { app.mode.collect { renderHome() } }
        offerVoicePack()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleAction(intent) }

    /** Glass chips: Next Move predictions first (tap = open the app), then the superpowers. */
    private fun renderChips() {
        if (!::chips.isInitialized) return
        chips.removeAllViews()
        fun chip(text: String, accent: Boolean, onClick: () -> Unit) = TextView(this).apply {
            this.text = text; textSize = 13f; setTextColor(Ui.TEXT)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18).toFloat(); setColor(if (accent) 0x336C5CE7 else 0x22FFFFFF)
                setStroke(dp(1), if (accent) 0xAA8E7DFF.toInt() else 0x33FFFFFF)
            }
            setOnClickListener { animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(120).start(); onClick() }.start() }
        }
        val lp = { LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) } }
        val predictions = runCatching { app.nexus.predictor.predict(System.currentTimeMillis(), null, 3, setOf(packageName)) }.getOrDefault(emptyList())
        predictions.forEach { (pkg, _) ->
            val label = app.nexus.apps.labelFor(pkg)
            chips.addView(chip("↗ $label", true) { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }, lp())
        }
        listOf("How was my day?", "What did I see today?", "Catch me up", "Who called me?", "What's next?", "Read this to me", "Feel Mom")
            .forEach { s ->
                val ask = when (s) { "What did I see today?" -> "what was I looking at an hour ago"; "What's next?" -> "what's my next meeting"; "Feel Mom" -> "what does Mom feel like"; else -> s }
                chips.addView(chip(s, false) { app.ask(ask) }, lp())
            }
        chips.alpha = 0f; chips.translationX = dp(40).toFloat()
        chips.animate().alpha(1f).translationX(0f).setDuration(450).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    override fun onResume() {
        super.onResume(); renderSetup(); renderHome(); refreshBubbleBtn(); app.ensureHandsFree(this); renderChips()
        if (app.brainManager.state.value is ai.nexus.app.brain.PhoneBrainManager.State.Downloading) watchBrain()
    }

    /** The bubble's stuck card sends "Type instruction" here. */
    private fun handleAction(i: Intent?) {
        i?.getStringExtra("runScheduled")?.let { id -> i.removeExtra("runScheduled"); app.runScheduledAction(id, force = true); moveTaskToBack(true); return }
        if (i?.getStringExtra("action") != "instruct") return
        i.removeExtra("action")
        val e = EditText(this).apply { hint = "e.g. tap the three dots, then Settings" }
        android.app.AlertDialog.Builder(this).setTitle("Tell NEXUS what to do").setView(e)
            .setPositiveButton("Go") { _, _ -> val t = e.text.toString().trim(); if (t.isNotEmpty()) { app.clearStuck(); app.nexus.stuckInstruction(t) ; moveTaskToBack(true) } }
            .setNegativeButton("Cancel", null).show()
    }

    /** Mode, next deadline and top tasks at a glance. */
    private fun renderHome() {
        if (!::homeBox.isInitialized) return
        homeBox.removeAllViews()
        val now = System.currentTimeMillis()
        val d = app.life.data
        val top = ai.nexus.core.life.Briefs.rank(app.life.store.openTasks(), d.activeMode, now).take(3)
        if (d.activeMode == null && top.isEmpty()) return
        val card = vbox(0).apply { background = Ui.rounded(Ui.CARD, dp(12).toFloat()); setPadding(dp(12), dp(8), dp(12), dp(8)) }
        d.activeMode?.let { m -> card.addView(label("● $m mode is on", 14f, Ui.OK, bold = true)) }
        top.forEach { t -> card.addView(label("• ${t.title}" + (t.dueMs?.let { " — " + ai.nexus.core.life.Briefs.whenText(it, now) } ?: ""), 13.5f)) }
        card.setOnClickListener { startActivity(Intent(this, PanelActivity::class.java).putExtra("section", "tasks")) }
        homeBox.addView(card, Ui.matchWrap().apply { topMargin = dp(4); bottomMargin = dp(4) })
    }

    /** First run (and once after updating to 2.1): offer the brain and the butler voice in one go. */
    private fun offerVoicePack() {
        val prefs = getSharedPreferences("nexus", MODE_PRIVATE)
        val id = app.memory.settings.voicePack
        val needVoice = !app.voicePacks.installed(id)
        val needBrain = app.brainManager.installedModel() == null && app.brainManager.state.value !is ai.nexus.app.brain.PhoneBrainManager.State.Downloading
        if (prefs.getBoolean("offered21", false) || (!needVoice && !needBrain)) return
        prefs.edit().putBoolean("offered21", true).apply()
        val what = listOfNotNull(if (needBrain) "• Brain — answers your questions and chats (1.6 GB)" else null, if (needVoice) "• Butler voice — natural British voice (≈64 MB)" else null)
        android.app.AlertDialog.Builder(this).setTitle("Finish setting up NEXUS")
            .setMessage("One-time free downloads, then everything works offline:\n\n" + what.joinToString("\n") + "\n\nWi-Fi recommended.")
            .setPositiveButton("Download") { _, _ ->
                if (needBrain) { app.brainManager.download(ai.nexus.app.brain.PhoneBrainManager.MODELS.first { it.id == "smart" }); watchBrain() }
                if (needVoice) app.voicePacks.download(id, wifiOnly = false) { app.loadVoice() }
            }
            .setNegativeButton("Later", null).show()
    }

    /**
     * Copies what NEXUS saw on the last app screen plus the recent conversation,
     * so you can paste it to whoever is helping you improve NEXUS.
     */
    private fun copyDebug() {
        lifecycleScope.launch {
            val screen = app.lastAppScreen ?: "(no app screen captured yet — use NEXUS in another app first)"
            val chat = app.chat.value.takeLast(15).joinToString("\n") { (if (it.fromUser) "You: " else "NEXUS: ") + it.text }
            val text = "NEXUS ${packageManager.getPackageInfo(packageName, 0).versionName} debug\n--- last screen ---\n$screen\n--- recent ---\n$chat"
            getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("NEXUS debug", text))
            android.widget.Toast.makeText(this@MainActivity, "Copied. Paste it in your chat with Claude.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        input.setText("")
        app.ask(t)
    }

    private fun render(lines: List<ai.nexus.app.ChatLine>) {
        chatBox.removeAllViews()
        if (lines.isEmpty()) {
            chatBox.addView(label("Good to see you, ${app.memory.settings.addressAs}.\n\nTap 🎤, the floating N, or the NEXUS tile in your quick settings, and just talk. Ask me anything, or tell me what to do on your phone. English, Hindi or Hinglish.\n\nTry: “Open YouTube and play the first video”, “Rahul ko WhatsApp pe bolo main 10 minute mein aa raha hoon”, or “Explain GST in simple words”.", 15f, Ui.MUTED))
        }
        lines.forEachIndexed { i, l ->
            val v = bubble(l.text, l.fromUser, l.detail)
            chatBox.addView(v)
            if (i >= shownLines) {   // new lines slide and fade in
                v.alpha = 0f; v.translationY = dp(18).toFloat(); v.translationX = (if (l.fromUser) dp(24) else -dp(24)).toFloat()
                v.animate().alpha(1f).translationY(0f).translationX(0f).setStartDelay(((i - shownLines) * 60L).coerceAtMost(240)).setDuration(320)
                    .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
            }
        }
        shownLines = lines.size
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ------------------------------------------------------------ setup checklist

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun accessibilityOn(): Boolean {
        if (NexusAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains(ComponentName(this, NexusAccessibilityService::class.java).flattenToString())
    }

    private fun notificationsOn(): Boolean =
        (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)

    private fun renderSetup() {
        setupBox.removeAllViews()
        data class Step(val title: String, val why: String, val ok: Boolean, val fix: () -> Unit)
        val steps = listOf(
            Step("Phone control", "Accessibility service, so NEXUS can see and operate the screen", accessibilityOn()) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            Step("Microphone", "To hear you", granted(Manifest.permission.RECORD_AUDIO)) { ensureMic() },
            Step("Floating bubble", "Display over other apps", Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            Step("Contacts, calls & SMS", "To call and message people by name", granted(Manifest.permission.READ_CONTACTS) && granted(Manifest.permission.CALL_PHONE)) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS, Manifest.permission.ANSWER_PHONE_CALLS), 2)
            },
            Step("Notifications", "To read notifications and control media", notificationsOn()) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            Step("Files", "To find your photos, videos and documents", if (Build.VERSION.SDK_INT >= 33) granted(Manifest.permission.READ_MEDIA_IMAGES) else granted(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                ActivityCompat.requestPermissions(this, perms, 3)
            },
            Step("Brain (free)", brainText(), app.brainManager.installedModel() != null) {
                app.brainManager.download(ai.nexus.app.brain.PhoneBrainManager.MODELS.first { it.id == "smart" })
                watchBrain()
            },
        )
        val missing = steps.filter { !it.ok }
        if (missing.isEmpty()) return
        setupBox.setPadding(dp(14), dp(4), dp(14), dp(4))
        setupBox.addView(label("Set up NEXUS · ${steps.size - missing.size} of ${steps.size} done", 13f, Ui.MUTED, bold = true))
        for (s in missing.take(3)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = Ui.rounded(Ui.CARD, dp(12).toFloat()); setPadding(dp(12), dp(8), dp(8), dp(8))
            }
            val txt = vbox(0).apply { addView(label(s.title, 15f, bold = true)); addView(label(s.why, 12.5f, Ui.MUTED)) }
            row.addView(txt, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val downloading = s.title.startsWith("Brain") && app.brainManager.state.value is ai.nexus.app.brain.PhoneBrainManager.State.Downloading
            row.addView(button(if (s.title.startsWith("Brain")) (if (downloading) "…" else "Download") else "Allow") { if (!downloading) s.fix() }.apply { isAllCaps = false })
            setupBox.addView(row, Ui.matchWrap().apply { topMargin = dp(6) })
        }
    }

    private fun brainText(): String = when (val st = app.brainManager.state.value) {
        is ai.nexus.app.brain.PhoneBrainManager.State.Downloading -> "Downloading… ${st.percent}% (keep NEXUS open on Wi-Fi)"
        is ai.nexus.app.brain.PhoneBrainManager.State.Error -> st.message
        else -> "So NEXUS can answer your questions and chat. 1.6 GB, once, works offline."
    }

    /** Live download progress on the setup card. */
    private fun watchBrain() {
        if (brainJob?.isActive == true) return
        brainJob = lifecycleScope.launch {
            app.brainManager.state.collect { st ->
                renderSetup()
                if (st is ai.nexus.app.brain.PhoneBrainManager.State.Ready) { status.text = "Brain ready"; brainJob?.cancel() }
            }
        }
    }

    private fun startBubble() {
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4)
        }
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
    }

}
