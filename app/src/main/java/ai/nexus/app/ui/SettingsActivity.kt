package ai.nexus.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import ai.nexus.app.NexusApp
import ai.nexus.app.ui.Ui.button
import ai.nexus.app.ui.Ui.dp
import ai.nexus.app.ui.Ui.label
import ai.nexus.app.ui.Ui.vbox
import ai.nexus.core.memory.UserSettings

/** Just the essentials: you, the brain, the voice, how to start listening, and safety. */
class SettingsActivity : AppCompatActivity() {
    private val app by lazy { NexusApp.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = app.memory.settings
        val box = vbox(20).apply { setBackgroundColor(Ui.BG) }
        fun update(f: (UserSettings) -> UserSettings) { app.memory.updateSettings(f); app.applySettings() }
        fun card(title: String, sub: String? = null): LinearLayout {
            val c = vbox(0).apply { background = Ui.rounded(Ui.CARD, dp(16).toFloat()); setPadding(dp(16), dp(14), dp(16), dp(14)) }
            c.addView(label(title, 17f, bold = true))
            sub?.let { c.addView(label(it, 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(2) }) }
            box.addView(c, Ui.matchWrap().apply { topMargin = dp(14) })
            return c
        }
        fun LinearLayout.toggle(title: String, value: Boolean, onChange: (Boolean) -> Unit) = addView(Switch(this@SettingsActivity).apply {
            text = title; isChecked = value; setTextColor(Ui.TEXT); textSize = 15f; setPadding(0, dp(10), 0, dp(4))
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }, Ui.matchWrap())
        fun LinearLayout.field(hint: String, value: String?) = EditText(this@SettingsActivity).apply {
            this.hint = hint; setText(value ?: ""); setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); isSingleLine = true
            this@field.addView(this, Ui.matchWrap())
        }

        box.addView(label("Settings", 26f, bold = true))

        // ---- You
        val you = card("You")
        val name = you.field("Your name", s.name)
        val callMe = you.field("What should NEXUS call you? (e.g. Boss)", s.addressAs)

        // ---- Jarvis (wake word, senses, voice, brain)
        val jp = getSharedPreferences("nexus", MODE_PRIVATE)
        val jv = card("🤖  Jarvis", "\"Hey Jarvis\" runs on your phone only (offline, no key). Knock twice on the back to talk. Wave over the screen to skip a song, hold to pause.")
        jv.toggle("Listen for \"Hey Jarvis\"", jp.getBoolean("jarvis_on", true)) { v ->
            jp.edit().putBoolean("jarvis_on", v).apply()
            if (v) ai.nexus.app.voice.NexusVoiceService.start(this) else ai.nexus.app.voice.NexusVoiceService.stop(this)
        }
        val live = label("", 12.5f, Hud.CYAN)
        jv.addView(live, Ui.matchWrap().apply { topMargin = dp(6) })
        lifecycleScope.launch {
            while (true) {
                live.text = "● " + ai.nexus.app.voice.NexusVoiceService.diagnostics()
                kotlinx.coroutines.delay(500)
            }
        }
        jv.toggle("Also with the screen off (uses a little more battery)", jp.getBoolean("listen_screen_off", true)) { v -> jp.edit().putBoolean("listen_screen_off", v).apply(); ai.nexus.app.voice.NexusVoiceService.restart(this) }
        jv.addView(label("Wake word sensitivity", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        val sens = listOf("Strict (fewer false wakes)", "Balanced", "Eager (hears you from further)")
        jv.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, sens)
            setSelection(jp.getInt("wake_sensitivity", 1))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                    if (pos != jp.getInt("wake_sensitivity", 1)) { jp.edit().putInt("wake_sensitivity", pos).apply(); ai.nexus.app.voice.NexusVoiceService.restart(this@SettingsActivity) }
                }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }, Ui.matchWrap())
        jv.toggle("Knock twice on the back to talk", jp.getBoolean("knock_on", true)) { v -> jp.edit().putBoolean("knock_on", v).apply() }
        jv.addView(button("Calibrate knock (knock twice when asked)", Ui.BG) {
            val svc = ai.nexus.app.voice.NexusVoiceService.instance
            if (svc == null) { Toast.makeText(this, "Turn on \"Hey Jarvis\" first", Toast.LENGTH_LONG).show(); return@button }
            val d = android.app.AlertDialog.Builder(this).setTitle("Calibrate knock").setMessage("Knock twice on the back of your phone, like you'd knock on a door. Now.").setCancelable(false).show()
            svc.calibrateKnock { strength ->
                d.dismiss()
                val msg = if (strength >= 1.2f) "Done. Your knocks measure ${"%.1f".format(strength)}. Jarvis now triggers at ${"%.1f".format(strength * 0.55f)}. Knock twice to try it."
                    else "I barely felt that (${"%.1f".format(strength)}). Knock a little harder, with the phone in your hand or on a table, and try again."
                android.app.AlertDialog.Builder(this).setTitle("Calibrate knock").setMessage(msg).setPositiveButton("OK", null).show()
            }
        }, Ui.matchWrap().apply { topMargin = dp(4) })
        jv.toggle("Wave to skip a song, hold to pause", jp.getBoolean("wave_on", true)) { v -> jp.edit().putBoolean("wave_on", v).apply() }
        jv.toggle("Name alert in my earbuds", jp.getBoolean("name_alert_on", true)) { v -> jp.edit().putBoolean("name_alert_on", v).apply(); ai.nexus.app.voice.NexusVoiceService.restart(this) }
        val alertName = jv.field("Name to listen for (default: your first name)", jp.getString("alert_name", null))
        jv.toggle("Lower my music when other people talk (earbuds in)", jp.getBoolean("duck_on", true)) { v -> jp.edit().putBoolean("duck_on", v).apply() }
        jv.toggle("Glowing screen edges while Jarvis listens", jp.getBoolean("edge_glow", true)) { v -> jp.edit().putBoolean("edge_glow", v).apply() }
        val vid = ai.nexus.app.voice.VoiceId(this)
        val vidStatus = label(if (vid.enrolled()) "✅ Jarvis knows your voice: your own voice won't lower the music." else "Teach Jarvis your voice so only OTHER people's voices lower the music (26 MB, once).", 12.5f, Ui.MUTED)
        jv.addView(vidStatus, Ui.matchWrap().apply { topMargin = dp(8) })
        jv.addView(button(if (vid.enrolled()) "Re-teach my voice" else "Teach Jarvis my voice") { teachVoice(vid, vidStatus) }, Ui.matchWrap().apply { topMargin = dp(6) })
        val brainInfo = label("🧠 Cortex: ${app.nexus.cortex.size} things learned. Say something it doesn't get, then say it the way it understands: it learns the pattern and remembers it for good.", 12.5f, Ui.MUTED)
        jv.addView(brainInfo, Ui.matchWrap().apply { topMargin = dp(10) })
        jv.addView(button("See what Jarvis learned", Ui.BG) {
            val rules = app.nexus.cortex.all()
            val msg = if (rules.isEmpty()) "Nothing yet. Teach it by rephrasing, or say \"when I say X, do Y\"." else rules.joinToString("\n\n") { "\"${it.pattern()}\"\n→ ${it.output()}" }
            android.app.AlertDialog.Builder(this).setTitle("What Jarvis learned").setMessage(msg)
                .setPositiveButton("OK", null)
                .setNeutralButton("Forget all") { _, _ -> app.nexus.cortex.clear(); app.memory.items.filter { it.kind == ai.nexus.core.memory.MemoryKind.REWRITE }.forEach { app.memory.forget(it.id) }; brainInfo.text = "🧠 Cortex: 0 things learned." }
                .show()
        }, Ui.matchWrap().apply { topMargin = dp(6) })

        // ---- Voice
        val voice = card("🔊  Voice & conversation", "NEXUS's voice and character. Online through Sarvam (same key as hearing).")
        val P = ai.nexus.app.voice.Persona
        val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val voicePick = Spinner(this)
        val styleNote = label("", 12.5f, Ui.MUTED)
        fun showStyle() {
            val st = P.style(this)
            styleRow.removeAllViews()
            for (x in P.ALL) styleRow.addView(button(if (x.key == st.key) "✓ ${x.title}" else x.title, if (x.key == st.key) Ui.ACCENT else Ui.BG) {
                P.setStyle(this, x.key); showStyle()
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            styleNote.text = st.blurb
            voicePick.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, st.voices.map { it.title })
            voicePick.setSelection(st.voices.indexOfFirst { it.id == P.voice(this, st) }.coerceAtLeast(0))
            voicePick.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { P.setVoice(this@SettingsActivity, st, st.voices[pos].id) }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }
        voice.addView(styleRow, Ui.matchWrap().apply { topMargin = dp(10) })
        voice.addView(styleNote, Ui.matchWrap().apply { topMargin = dp(4) })
        voice.addView(voicePick, Ui.matchWrap().apply { topMargin = dp(6) })
        voice.addView(button("▶  Hear it") {
            val line = if (P.style(this).key == "cute") "Hiii ${s.addressAs.ifBlank { "Boss" }}! I'm right here. What are we doing today?"
                else "Good to hear you, ${s.addressAs.ifBlank { "Boss" }}. Everything's under control. What do you need?"
            if (ai.nexus.app.hearing.SpeechKeys.get(this, ai.nexus.app.hearing.SpeechKeys.SARVAM) == null) Toast.makeText(this, "Save your Sarvam key below (Listening) first", Toast.LENGTH_LONG).show()
            app.voice.speak(line)
        }, Ui.matchWrap().apply { topMargin = dp(6) })
        showStyle()
        voice.toggle("Online voice (Sarvam)", P.onlineVoice(this)) { v -> P.setOnlineVoice(this, v) }
        voice.toggle("Online conversation (Sarvam)", P.onlineTalk(this)) { v -> P.setOnlineTalk(this, v); app.refreshTalker() }
        voice.addView(label("If the internet drops, NEXUS falls back to the downloaded voice or the phone's voice.", 12f, Ui.MUTED))
        voice.addView(button("Offline voices →", Ui.BG) { startActivity(Intent(this, PanelActivity::class.java).putExtra("section", "voice")) }, Ui.matchWrap().apply { topMargin = dp(8) })
        voice.toggle("Speak replies", s.speakResponses) { v -> update { it.copy(speakResponses = v) } }
        voice.addView(label("Speaking speed", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        voice.addView(SeekBar(this).apply {
            max = 100; progress = ((s.speechRate - 0.6f) * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) update { it.copy(speechRate = 0.6f + p / 100f) } }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }, Ui.matchWrap())

        // ---- Superpowers (NEXUS 3)
        val sp = getSharedPreferences("nexus", MODE_PRIVATE)
        val pw = card("⚡  Superpowers", "All on this phone. Nothing leaves it, no API keys.")
        pw.toggle("Rewind: remember what I see on screen (7 days, never banking or OTP screens)", sp.getBoolean("rewind", true)) { v -> sp.edit().putBoolean("rewind", v).apply() }
        pw.toggle("Feel who it is: a unique vibration for each person", sp.getBoolean("feel_who", true)) { v -> sp.edit().putBoolean("feel_who", v).apply() }
        pw.toggle("Announce callers in my earbuds", sp.getBoolean("announce_calls", true)) { v -> sp.edit().putBoolean("announce_calls", v).apply() }
        pw.toggle("Briefing when I put my earbuds in", sp.getBoolean("earbuds_briefing", true)) { v -> sp.edit().putBoolean("earbuds_briefing", v).apply() }
        pw.addView(label("Doomscroll Breaker (Reels / Shorts)", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        val limits = listOf(0 to "Off", 10 to "Nudge at 10 min, pull out at 20", 20 to "Nudge at 20 min, pull out at 40", 30 to "Nudge at 30 min, pull out at 60")
        pw.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, limits.map { it.second })
            setSelection(limits.indexOfFirst { it.first == sp.getInt("scroll_limit", 20) }.coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { sp.edit().putInt("scroll_limit", limits[pos].first).apply() }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }, Ui.matchWrap())
        pw.addView(label("SOS shake: shake the phone hard 3 times → 10-second countdown (say \"cancel\") → SMS with your location to these people. Works while the bubble is on.", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        val sos = EditText(this).apply {
            setText(sp.getString("sos_contacts", "")); hint = "Names or numbers, comma separated (e.g. Mom, Papa)"
            setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); textSize = 13.5f
            setOnFocusChangeListener { _, has -> if (!has) sp.edit().putString("sos_contacts", text.toString().trim()).apply() }
        }
        pw.addView(sos, Ui.matchWrap())
        pw.addView(button("Save SOS contacts", Ui.BG) {
            sp.edit().putString("sos_contacts", sos.text.toString().trim()).apply()
            if (sos.text.isNotBlank() && checkSelfPermission(android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.SEND_SMS, android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.READ_CONTACTS), 9)
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        }, Ui.matchWrap().apply { topMargin = dp(4) })
        pw.addView(button("Test SOS (nothing is sent)", Ui.BG) { if (app.powersReady()) app.powers.sosCountdown(dryRun = true) }, Ui.matchWrap().apply { topMargin = dp(4) })

        // ---- Listening
        val listen = card("🎙  Listening",
            "Tap the floating N, the mic button, or the NEXUS tile in your quick settings (swipe down, tap the pencil, drag NEXUS up). NEXUS listens, does it, then keeps listening 6 seconds for a follow-up and goes back to sleep. Your volume buttons are never touched.")
        listen.addView(button("Use NEXUS as my phone's assistant (power button)", Ui.BG) {
            val i = Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)
            runCatching { startActivity(i) }.onFailure { runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } }
        }, Ui.matchWrap().apply { topMargin = dp(8) })
        listen.addView(label("Pick NEXUS under “Digital assistant app”. Then the phone's assistant gesture (usually a long-press of the power button) starts NEXUS. A normal power-button press still locks and wakes the screen.", 12f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(4) })
        // Ears: Sarvam (online, best for Hinglish) or the phone's own recogniser
        val np = getSharedPreferences("nexus", MODE_PRIVATE)
        val haveKey = ai.nexus.app.hearing.SpeechKeys.get(this, ai.nexus.app.hearing.SpeechKeys.SARVAM) != null
        listen.addView(label("Hearing", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        val ears = listOf("sarvam" to "Sarvam AI (online, best for Hinglish)", "phone" to "Phone's recogniser")
        listen.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, ears.map { it.second })
            setSelection(ears.indexOfFirst { it.first == np.getString("ear_engine", "sarvam") }.coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { np.edit().putString("ear_engine", ears[pos].first).apply() }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }, Ui.matchWrap())
        val sarvamKey = EditText(this).apply {
            hint = if (haveKey) "Sarvam key saved (type to replace)" else "Sarvam API key (needed for Sarvam)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); textSize = 13f
            setOnFocusChangeListener { _, has -> if (!has && text.isNotBlank()) { ai.nexus.app.hearing.SpeechKeys.set(this@SettingsActivity, ai.nexus.app.hearing.SpeechKeys.SARVAM, text.toString()); app.refreshTalker() } }
        }
        listen.addView(sarvamKey, Ui.matchWrap())
        listen.addView(Switch(this).apply {
            text = "Listen through my earbuds' microphone"; isChecked = np.getBoolean("hearing_earbuds", true); setTextColor(Ui.TEXT)
            setOnCheckedChangeListener { _, v -> np.edit().putBoolean("hearing_earbuds", v).apply() }
        }, Ui.matchWrap())
        listen.addView(label("Language", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        val langs = listOf("auto" to "English + Hinglish", "en" to "English only", "hi" to "Hindi (हिन्दी)")
        listen.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, langs.map { it.second })
            setSelection(langs.indexOfFirst { it.first == s.language }.coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { update { it.copy(language = langs[pos].first) } }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }, Ui.matchWrap())

        // ---- Safety
        val safety = card("🛡  Safety", "Banking, payments, passwords and OTPs are never touched.")
        safety.toggle("Ask before sending messages", s.confirmBeforeSending) { v -> update { it.copy(confirmBeforeSending = v) } }

        box.addView(button("Memory — what NEXUS knows about you", Ui.CARD) { startActivity(Intent(this, MemoryActivity::class.java)) }.apply { gravity = Gravity.CENTER }, Ui.matchWrap().apply { topMargin = dp(14) })
        box.addView(button("Save") {
            update { it.copy(name = name.text.toString().trim().ifBlank { null }, addressAs = callMe.text.toString().trim().ifBlank { "Boss" }) }
            val newAlert = alertName.text.toString().trim().ifBlank { null }
            if (newAlert != jp.getString("alert_name", null)) { jp.edit().putString("alert_name", newAlert).apply(); ai.nexus.app.voice.NexusVoiceService.restart(this) }
            if (sarvamKey.text.isNotBlank()) { ai.nexus.app.hearing.SpeechKeys.set(this, ai.nexus.app.hearing.SpeechKeys.SARVAM, sarvamKey.text.toString()); app.refreshTalker() }
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            finish()
        }, Ui.matchWrap().apply { topMargin = dp(10) })

        setContentView(ScrollView(this).apply { fitsSystemWindows = true; setBackgroundColor(Ui.BG); addView(box, LinearLayout.LayoutParams(-1, -2)) })
    }

    /** Teach Jarvis your voice: download the speaker model once, record three short sentences, save your voiceprint. */
    private fun teachVoice(vid: ai.nexus.app.voice.VoiceId, status: android.widget.TextView) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 11); return
        }
        val lines = listOf("Hey Jarvis, what's the weather like today?", "Play some music and call Mom after that.", "I'm on my way, I'll be there in ten minutes.")
        val dlg = android.app.AlertDialog.Builder(this).setTitle("Teach Jarvis your voice").setMessage("Getting ready…").setCancelable(false).create()
        dlg.show()
        lifecycleScope.launch {
            val wasOn = ai.nexus.app.voice.NexusVoiceService.instance != null
            try {
                if (!vid.modelReady()) {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        vid.download { p -> runOnUiThread { dlg.setMessage("Downloading the voice model… $p%") } }
                    }
                    if (!ok) { dlg.setMessage("Download failed. Check the internet and try again."); kotlinx.coroutines.delay(2500); return@launch }
                }
                if (wasOn) { ai.nexus.app.voice.NexusVoiceService.stop(this@SettingsActivity); kotlinx.coroutines.delay(500) }
                val rec = ai.nexus.app.hearing.WavRecorder(this@SettingsActivity)
                val clips = ArrayList<FloatArray>()
                for ((i, l) in lines.withIndex()) {
                    dlg.setMessage("${i + 1} of ${lines.size}. Say, in your normal voice:\n\n\"$l\"")
                    val pcm = rec.record(useEarbuds = false, waitForSpeechMs = 8000, endSilenceMs = 900)
                    if (pcm.size > 16000) clips += ai.nexus.app.voice.pcmToFloats(pcm)
                }
                dlg.setMessage("Learning your voice…")
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { clips.size >= 2 && vid.enroll(clips) }
                status.text = if (ok) "✅ Jarvis knows your voice: your own voice won't lower the music." else "Couldn't learn it. Try again somewhere quieter."
                dlg.setMessage(if (ok) "Done. Jarvis knows your voice now." else "Couldn't learn it. Try again somewhere quieter.")
                kotlinx.coroutines.delay(1600)
            } finally {
                dlg.dismiss()
                if (wasOn) ai.nexus.app.voice.NexusVoiceService.start(this@SettingsActivity)
            }
        }
    }
}
