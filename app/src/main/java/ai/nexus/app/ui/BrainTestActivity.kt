package ai.nexus.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ai.nexus.app.NexusApp
import ai.nexus.app.brain.BrainBench
import ai.nexus.app.ui.Ui.button
import ai.nexus.app.ui.Ui.dp
import ai.nexus.app.ui.Ui.label
import ai.nexus.app.ui.Ui.vbox
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Downloads free phone brains and measures them on this phone, so we pick one on real numbers. */
class BrainTestActivity : AppCompatActivity() {
    private val bench by lazy { BrainBench(this) }
    private var job: Job? = null
    private val results = ArrayList<BrainBench.Result>()
    private val picks = LinkedHashMap<BrainBench.Candidate, CheckBox>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Free the GPU and memory for the test; Jarvis's brain comes back when you leave.
        NexusApp.get(this).jarvisBrain.unload()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val box = vbox(20).apply { setBackgroundColor(Ui.BG) }
        box.addView(label("🧠  Brain speed test", 24f, bold = true))
        box.addView(label(
            "Downloads free on-device AI models and asks each the same 10 questions on this phone. It measures how fast the first word comes, words per second, " +
                "how steady that is, memory and heat. Nothing is sent anywhere. Keep this screen open; the phone may get warm. Wi-Fi recommended.", 13.5f, Ui.MUTED,
        ), Ui.matchWrap().apply { topMargin = dp(6) })

        val list = vbox(0)
        box.addView(list, Ui.matchWrap().apply { topMargin = dp(12) })
        val gpu = CheckBox(this).apply { text = "Also test on the graphics chip (GPU)"; isChecked = true; setTextColor(Ui.TEXT) }
        box.addView(gpu)
        val status = label("Getting the list of models…", 14f, Hud.CYAN)
        box.addView(status, Ui.matchWrap().apply { topMargin = dp(10) })
        val out = label("", 13f, Ui.TEXT).apply { setTextIsSelectable(true) }

        lateinit var runBtn: android.widget.Button
        runBtn = button("Start test") {
            if (job?.isActive == true) { job?.cancel(); status.text = "Stopped."; runBtn.text = "Start test"; return@button }
            val chosen = picks.filter { it.value.isChecked }.keys.toList()
            if (chosen.isEmpty()) { Toast.makeText(this, "Pick at least one model", Toast.LENGTH_SHORT).show(); return@button }
            runBtn.text = "Stop"
            results.clear(); out.text = ""
            job = lifecycleScope.launch {
                try {
                    for (c in chosen) {
                        if (!bench.downloaded(c)) bench.download(c) { p -> runOnUiThread { status.text = "Downloading ${c.title}: $p% of ${gb(c.bytes)}" } }
                        val backends = if (gpu.isChecked) listOf(LlmInference.Backend.CPU, LlmInference.Backend.GPU) else listOf(LlmInference.Backend.CPU)
                        for (b in backends) {
                            results += bench.run(c, b) { s -> runOnUiThread { status.text = s } }
                            out.text = BrainBench.report(results, phone())
                        }
                    }
                    status.text = "✓ Done. Tap \"Copy results\" and paste them to Claude."
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                    status.text = "⚠ ${e.message}"
                    out.text = BrainBench.report(results, phone())
                } finally { runBtn.text = "Start test" }
            }
        }
        box.addView(runBtn, Ui.matchWrap().apply { topMargin = dp(10) })
        box.addView(button("Copy results", Ui.CARD) {
            val text = BrainBench.report(results, phone())
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Jarvis brain test", text))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }, Ui.matchWrap().apply { topMargin = dp(8) })
        box.addView(button("Share results", Ui.CARD) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, BrainBench.report(results, phone())), "Share results"))
        }, Ui.matchWrap().apply { topMargin = dp(8) })
        box.addView(out, Ui.matchWrap().apply { topMargin = dp(12) })
        val space = label("", 12.5f, Ui.MUTED)
        box.addView(button("Delete downloaded models", Ui.CARD) {
            if (job?.isActive == true) return@button
            val freed = bench.deleteAll(); space.text = "Freed ${gb(freed)}."; refreshList(list)
        }, Ui.matchWrap().apply { topMargin = dp(16) })
        box.addView(space)

        setContentView(ScrollView(this).apply { fitsSystemWindows = true; setBackgroundColor(Ui.BG); addView(box, LinearLayout.LayoutParams(-1, -2)) })

        lifecycleScope.launch {
            try {
                val cands = bench.candidates()
                picks.clear()
                for (c in cands) picks[c] = CheckBox(this@BrainTestActivity).apply { isChecked = true; setTextColor(Ui.TEXT) }
                refreshList(list)
                status.text = if (cands.isEmpty()) "⚠ No models available right now. Try again later." else
                    "${cands.size} free models. All ticked = ${gb(cands.filterNot { bench.downloaded(it) }.sumOf { it.bytes })} to download. Untick any you want to skip."
            } catch (e: Exception) {
                status.text = "⚠ Couldn't get the model list (${e.message}). Check the internet and reopen this screen."
            }
        }
    }

    private fun refreshList(list: LinearLayout) {
        list.removeAllViews()
        for ((c, cb) in picks) {
            cb.text = "${c.title}  ·  ${gb(c.bytes)}" + if (bench.downloaded(c)) "  ·  downloaded" else ""
            (cb.parent as? LinearLayout)?.removeView(cb)
            list.addView(cb)
        }
    }

    override fun onDestroy() {
        job?.cancel()
        NexusApp.get(this).let { it.jarvisBrain.start(it.memory.settings.usePhoneBrain) }
        super.onDestroy()
    }

    private fun gb(b: Long) = if (b >= 1e9) "%.1f GB".format(b / 1e9) else "%.0f MB".format(b / 1e6)
    private fun phone() = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE}"
}
