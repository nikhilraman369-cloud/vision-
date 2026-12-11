package ai.nexus.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.nexus.app.NexusApp
import ai.nexus.app.ui.Ui.button
import ai.nexus.app.ui.Ui.dp
import ai.nexus.app.ui.Ui.label
import ai.nexus.app.ui.Ui.vbox
import ai.nexus.app.voice.JarvisKws
import ai.nexus.app.voice.NexusVoiceService
import ai.nexus.app.voice.VoiceId
import ai.nexus.app.voice.VoicePackManager
import ai.nexus.core.memory.UserSettings

/** Only what matters: you, Jarvis (wake word, double-tap, wave), your earbuds, the voice, and safety. */
class SettingsActivity : AppCompatActivity() {
    private val app by lazy { NexusApp.get(this) }
    private val jp by lazy { getSharedPreferences("nexus", MODE_PRIVATE) }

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
        val callMe = you.field("What should Jarvis call you? (e.g. Boss)", s.addressAs)

        // ---- Jarvis
        val jv = card("🤖  Jarvis", "Wake him with \"Hey Jarvis\" or a double-tap on the back of the phone. Say your command; he does it and goes back to sleep.")
        val live = label("", 13f, Hud.CYAN)
        jv.addView(live, Ui.matchWrap().apply { topMargin = dp(8) })
        lifecycleScope.launch { while (true) { live.text = NexusVoiceService.summary(); delay(700) } }
        jv.toggle("\"Hey Jarvis\"", jp.getBoolean("jarvis_on", true)) { v ->
            jp.edit().putBoolean("jarvis_on", v).apply()
            if (v) NexusVoiceService.start(this) else NexusVoiceService.stop(this)
        }
        jv.addView(label("How easily \"Hey Jarvis\" wakes him", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        val sensRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun renderSens() {
            sensRow.removeAllViews()
            val cur = jp.getInt("wake_sensitivity", 1)
            listOf("Low", "Normal", "High").forEachIndexed { i, t ->
                sensRow.addView(button(if (cur == i) "✓ $t" else t, if (cur == i) Ui.ACCENT else Ui.BG) {
                    jp.edit().putInt("wake_sensitivity", i).apply(); NexusVoiceService.restart(this); renderSens()
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            }
        }
        renderSens()
        jv.addView(sensRow, Ui.matchWrap().apply { topMargin = dp(4) })
        val trainNote = label(trainStatus(), 12.5f, Ui.MUTED)
        jv.addView(trainNote, Ui.matchWrap().apply { topMargin = dp(10) })
        jv.addView(button("Train Jarvis to my voice") { trainVoice(trainNote) }, Ui.matchWrap().apply { topMargin = dp(6) })
        jv.toggle("Double-tap the back of the phone to wake him", jp.getBoolean("knock_on", true)) { v -> jp.edit().putBoolean("knock_on", v).apply() }
        jv.addView(button("Set double-tap strength", Ui.BG) { calibrateTap() }, Ui.matchWrap().apply { topMargin = dp(4) })
        jv.toggle("Wave over the screen to skip a song (hold to pause)", jp.getBoolean("wave_on", true)) { v -> jp.edit().putBoolean("wave_on", v).apply() }
        val waveLive = label("", 13f, Ui.MUTED).also { jv.addView(it, Ui.matchWrap().apply { topMargin = dp(2) }) }
        lifecycleScope.launch { while (true) { waveLive.text = NexusVoiceService.waveStatus(); delay(300) } }

        // ---- Earbuds
        val eb = card("🎧  Earbuds", "These only work while your earbuds are in.")
        eb.toggle("Tell me when someone says my name", jp.getBoolean("name_alert_on", true)) { v -> jp.edit().putBoolean("name_alert_on", v).apply(); NexusVoiceService.restart(this) }
        val alertName = eb.field("Name to listen for (default: your first name)", jp.getString("alert_name", null))
        eb.toggle("Lower my music when other people talk", jp.getBoolean("duck_on", true)) { v -> jp.edit().putBoolean("duck_on", v).apply() }
        eb.toggle("Announce who's calling", jp.getBoolean("announce_calls", true)) { v -> jp.edit().putBoolean("announce_calls", v).apply() }
        eb.toggle("Quick briefing when I put them in", jp.getBoolean("earbuds_briefing", true)) { v -> jp.edit().putBoolean("earbuds_briefing", v).apply() }

        // ---- Jarvis's brain (Qwen 2.5 1.5B on the phone)
        val brain = card("🧠  Jarvis's brain", "Free and offline, on your phone. Commands stay instant; the brain talks, explains and plans (first word in about 2 s).")
        val jb = app.jarvisBrain
        val brainStatus = label("", 13f, Hud.CYAN)
        brain.addView(brainStatus, Ui.matchWrap().apply { topMargin = dp(8) })
        val brainAction = button("", Ui.ACCENT) {
            when (jb.state.value) {
                is ai.nexus.app.brain.JarvisBrain.State.Downloading -> jb.stopDownload()
                is ai.nexus.app.brain.JarvisBrain.State.Off -> { update { it.copy(usePhoneBrain = true) }; jb.start(true) }
                else -> if (jb.downloaded) jb.start(app.memory.settings.usePhoneBrain) else jb.download()
            }
        }
        brain.addView(brainAction, Ui.matchWrap().apply { topMargin = dp(6) })
        brain.toggle("Use the brain for conversation", s.usePhoneBrain) { v -> update { it.copy(usePhoneBrain = v) }; jb.start(v) }
        brain.addView(button("Run brain speed test →", Ui.BG) { startActivity(Intent(this, BrainTestActivity::class.java)) }, Ui.matchWrap().apply { topMargin = dp(6) })
        brain.addView(button("Delete the brain (frees ${"%.1f".format(jb.sizeBytes / 1e9)} GB)", Ui.BG) {
            android.app.AlertDialog.Builder(this).setMessage("Delete Jarvis's brain? You can download it again any time.")
                .setPositiveButton("Delete") { _, _ -> jb.delete() }.setNegativeButton("Keep", null).show()
        }, Ui.matchWrap().apply { topMargin = dp(6) })
        lifecycleScope.launch {
            jb.state.collect { st ->
                val size = "%.1f GB".format(jb.sizeBytes / 1e9)
                brainStatus.text = when (st) {
                    is ai.nexus.app.brain.JarvisBrain.State.NotDownloaded -> "Not downloaded yet ($size, Wi-Fi recommended)."
                    is ai.nexus.app.brain.JarvisBrain.State.Downloading -> "Downloading… ${st.percent}% of $size (you can leave this screen)"
                    is ai.nexus.app.brain.JarvisBrain.State.Loading -> "Waking the brain up… (about 10 s)"
                    is ai.nexus.app.brain.JarvisBrain.State.Ready -> "✓ Ready on the ${st.backend}" + (jb.lastFirstWordMs.takeIf { it > 0 }?.let { " · last answer started in %.1f s".format(it / 1000.0) } ?: "")
                    is ai.nexus.app.brain.JarvisBrain.State.Off -> "Switched off (downloaded, not using memory)."
                    is ai.nexus.app.brain.JarvisBrain.State.Resting -> "Resting because ${st.why}. It wakes up with you next time."
                    is ai.nexus.app.brain.JarvisBrain.State.Error -> "⚠ " + st.message
                }
                brainAction.text = when (st) {
                    is ai.nexus.app.brain.JarvisBrain.State.NotDownloaded -> "Download the brain ($size)"
                    is ai.nexus.app.brain.JarvisBrain.State.Downloading -> "Stop download"
                    is ai.nexus.app.brain.JarvisBrain.State.Off -> "Switch it on"
                    is ai.nexus.app.brain.JarvisBrain.State.Error -> "Try again"
                    is ai.nexus.app.brain.JarvisBrain.State.Resting -> "Wake it now"
                    else -> ""
                }
                brainAction.visibility = if (brainAction.text.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
            }
        }

        // ---- Voice
        val voice = card("🔊  Voice")
        voice.toggle("Speak replies", s.speakResponses) { v -> update { it.copy(speakResponses = v) } }
        voice.toggle("Say \"done\" after a task (off: just a vibration)", s.spokenAcks) { v -> update { it.copy(spokenAcks = v) } }
        val packTitle = VoicePackManager.PACKS.firstOrNull { it.id == s.voicePack && app.voicePacks.available(it.id) }?.title ?: "Jarvis"
        voice.addView(label("Voice: " + if (app.cinematic.ready) packTitle else "starting… (the phone's voice covers until then)", 12.5f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(6) })
        voice.addView(button("Choose Jarvis's voice →", Ui.BG) { startActivity(Intent(this, PanelActivity::class.java).putExtra("section", "voice")) }, Ui.matchWrap().apply { topMargin = dp(6) })
        voice.addView(label("Speaking speed", 13f, Ui.MUTED), Ui.matchWrap().apply { topMargin = dp(8) })
        voice.addView(SeekBar(this).apply {
            max = 100; progress = ((s.speechRate - 0.6f) * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) update { it.copy(speechRate = 0.6f + p / 100f) } }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }, Ui.matchWrap())

        // ---- Safety
        val safety = card("🛡  Safety", "Banking, payments, passwords and OTPs are never touched.")
        safety.toggle("Ask before sending messages", s.confirmBeforeSending) { v -> update { it.copy(confirmBeforeSending = v) } }

        // ---- What Jarvis learned
        val learned = card("🧠  What Jarvis learned", "Say something he doesn't get, then say it the way he does: he learns the pattern for good.")
        learned.addView(button("See what he learned (${app.nexus.cortex.size})", Ui.BG) {
            val rules = app.nexus.cortex.all()
            val msg = if (rules.isEmpty()) "Nothing yet. Teach him by rephrasing, or say \"when I say X, do Y\"." else rules.joinToString("\n\n") { "\"${it.pattern()}\"\n→ ${it.output()}" }
            android.app.AlertDialog.Builder(this).setTitle("What Jarvis learned").setMessage(msg)
                .setPositiveButton("OK", null)
                .setNeutralButton("Forget all") { _, _ -> app.nexus.cortex.clear(); app.memory.items.filter { it.kind == ai.nexus.core.memory.MemoryKind.REWRITE }.forEach { app.memory.forget(it.id) } }
                .show()
        }, Ui.matchWrap().apply { topMargin = dp(8) })

        box.addView(button("Save") {
            update { it.copy(name = name.text.toString().trim().ifBlank { null }, addressAs = callMe.text.toString().trim().ifBlank { "Boss" }) }
            val newAlert = alertName.text.toString().trim().ifBlank { null }
            if (newAlert != jp.getString("alert_name", null)) { jp.edit().putString("alert_name", newAlert).apply(); NexusVoiceService.restart(this) }
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            finish()
        }, Ui.matchWrap().apply { topMargin = dp(16) })

        setContentView(ScrollView(this).apply { fitsSystemWindows = true; setBackgroundColor(Ui.BG); addView(box, LinearLayout.LayoutParams(-1, -2)) })
    }

    private fun trainStatus(): String {
        val tuned = jp.getFloat("wake_threshold", -1f) > 0f
        val voice = VoiceId(this).enrolled()
        return when {
            tuned && voice -> "✅ Trained: \"Hey Jarvis\" is tuned to your voice, and your own voice won't lower your music."
            tuned -> "✅ \"Hey Jarvis\" is tuned to your voice."
            voice -> "✅ Jarvis knows your voice. Train again to tune \"Hey Jarvis\" too."
            else -> "Not trained yet (30 seconds): you say \"Hey Jarvis\" 3 times and 3 short sentences."
        }
    }

    /** Double-tap a few times: Jarvis measures how your phone feels a tap and sets the trigger to match. */
    private fun calibrateTap() {
        val svc = NexusVoiceService.instance
        if (svc == null) { Toast.makeText(this, "Turn on \"Hey Jarvis\" first", Toast.LENGTH_LONG).show(); return }
        val d = android.app.AlertDialog.Builder(this).setTitle("Double-tap strength").setMessage("Double-tap the back of your phone, like you'd knock on a door. Now. (4 seconds)").setCancelable(false).show()
        svc.calibrateKnock { strength ->
            d.dismiss()
            val msg = if (strength >= 1.2f) "Done. Your taps measure ${"%.1f".format(strength)}; Jarvis now wakes at ${"%.1f".format(strength * 0.55f)}. Double-tap to try it."
                else "I barely felt that (${"%.1f".format(strength)}). Tap a little harder, with the phone in your hand or on a table, and try again."
            android.app.AlertDialog.Builder(this).setTitle("Double-tap strength").setMessage(msg).setPositiveButton("OK", null).show()
        }
    }

    /**
     * Train Jarvis to your voice, two parts:
     *  1. You say "Hey Jarvis" three times: the wake word is tuned to how YOU say it (accent, distance, your mic).
     *  2. Three short sentences: your voiceprint, so only other people's voices lower your music (26 MB model, once).
     */
    private fun trainVoice(status: TextView) {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 11); return
        }
        val dlg = android.app.AlertDialog.Builder(this).setTitle("Train Jarvis to your voice").setMessage("Getting ready…").setCancelable(false).create()
        dlg.show()
        lifecycleScope.launch {
            val wasOn = NexusVoiceService.instance != null
            var report = ""
            try {
                if (wasOn) { NexusVoiceService.stop(this@SettingsActivity); delay(700) }
                val rec = ai.nexus.app.hearing.WavRecorder(this@SettingsActivity)
                // 1) "Hey Jarvis", three times
                val wake = ArrayList<FloatArray>()
                for (i in 1..3) {
                    dlg.setMessage("Part 1 of 2 · say \"Hey Jarvis\" ($i of 3)\n\nThe way you normally would, from where you normally hold the phone.")
                    val pcm = rec.record(useEarbuds = false, waitForSpeechMs = 7000, endSilenceMs = 600)
                    if (pcm.size > 8000) wake += ai.nexus.app.voice.pcmToFloats(pcm)
                    delay(300)
                }
                dlg.setMessage("Tuning \"Hey Jarvis\" to your voice…")
                val levels = if (wake.isEmpty()) null else withContext(Dispatchers.Default) { runCatching { JarvisKws.measure(this@SettingsActivity, wake) }.getOrNull() }
                val tuned = levels?.let { JarvisKws.tunedLevel(it) }
                val caught = levels?.count { it != null } ?: 0
                report = when {
                    wake.isEmpty() -> "I didn't hear \"Hey Jarvis\". Check the microphone and try again."
                    levels == null -> "I couldn't test the wake word on this phone."
                    tuned != null -> { jp.edit().putFloat("wake_threshold", tuned).putInt("wake_sensitivity", 1).apply(); "✅ \"Hey Jarvis\" is tuned to your voice (caught $caught of ${wake.size})." }
                    else -> { jp.edit().putFloat("wake_threshold", 0.09f).putInt("wake_sensitivity", 1).apply(); "\"Hey Jarvis\" caught only $caught of ${wake.size}, so I set it to its most sensitive. Say it clearly, a little slower; double-tap always works too." }
                }
                // 2) your voiceprint
                val vid = VoiceId(this@SettingsActivity)
                if (!vid.modelReady()) {
                    dlg.setMessage("Part 2 of 2 · downloading the voice model (26 MB, once)…")
                    val ok = withContext(Dispatchers.IO) { vid.download { p -> runOnUiThread { dlg.setMessage("Part 2 of 2 · downloading the voice model… $p%") } } }
                    if (!ok) { report += "\n\nPart 2 skipped: the voice model didn't download (check the internet and train again)."; return@launch }
                }
                val lines = listOf("What's the weather like today?", "Play some music and call Mom after that.", "I'm on my way, I'll be there in ten minutes.")
                val clips = ArrayList<FloatArray>()
                for ((i, l) in lines.withIndex()) {
                    dlg.setMessage("Part 2 of 2 · sentence ${i + 1} of ${lines.size}. Say, in your normal voice:\n\n\"$l\"")
                    val pcm = rec.record(useEarbuds = false, waitForSpeechMs = 8000, endSilenceMs = 900)
                    if (pcm.size > 16000) clips += ai.nexus.app.voice.pcmToFloats(pcm)
                }
                dlg.setMessage("Learning your voice…")
                val ok = withContext(Dispatchers.Default) { clips.size >= 2 && vid.enroll(clips) }
                report += if (ok) "\n\n✅ Jarvis knows your voice: your own voice won't lower your music." else "\n\nI couldn't learn your voice (too noisy?). Try again somewhere quieter."
            } finally {
                dlg.dismiss()
                if (wasOn) NexusVoiceService.start(this@SettingsActivity)
                status.text = trainStatus()
                if (report.isNotBlank() && !isFinishing) android.app.AlertDialog.Builder(this@SettingsActivity).setTitle("Train Jarvis").setMessage(report.trim()).setPositiveButton("OK", null).show()
            }
        }
    }
}
