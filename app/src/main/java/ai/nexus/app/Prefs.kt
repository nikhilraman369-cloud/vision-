package ai.nexus.app

import android.content.Context
import ai.nexus.core.exec.ExecSettings
import org.json.JSONArray
import org.json.JSONObject

/** One line of history: what you said and what happened. Kept on the phone only (last 40). */
data class HistoryItem(val heard: String, val ok: Boolean, val text: String, val detail: String?, val at: Long)

/** Every setting in one place. Changes apply at once. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
    private val listeners = ArrayList<() -> Unit>()

    /** Calls [l] after any change; returns a function that stops it. */
    fun onChange(l: () -> Unit): () -> Unit { synchronized(listeners) { listeners += l }; return { synchronized(listeners) { listeners -= l } } }
    private fun changed() { synchronized(listeners) { listeners.toList() }.forEach { runCatching { it() } } }

    private fun bool(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun setBool(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply(); changed() }
    private fun int(k: String, d: Int) = sp.getInt(k, d)
    private fun setInt(k: String, v: Int) { sp.edit().putInt(k, v).apply(); changed() }
    private fun str(k: String, d: String?) = sp.getString(k, d)
    private fun setStr(k: String, v: String?) { sp.edit().putString(k, v).apply(); changed() }

    // ---------------------------------------------------------------- the bubble
    var bubble: Boolean get() = bool("bubble", true); set(v) = setBool("bubble", v)
    /** 0 = left edge, 1 = right edge. */
    var bubbleSide: Int get() = int("bubble_side", 1); set(v) = setInt("bubble_side", v)
    /** Where on the edge, as a share of the screen height. */
    var bubbleY: Float get() = sp.getFloat("bubble_y", 0.40f); set(v) { sp.edit().putFloat("bubble_y", v.coerceIn(0.08f, 0.92f)).apply() }
    /** 0 small, 1 medium, 2 large. */
    var bubbleSize: Int get() = int("bubble_size", 1); set(v) = setInt("bubble_size", v)
    /** How much of the bubble shows while it rests: 0 peek (tucked into the edge), 1 dot, 2 full. */
    var bubbleRest: Int get() = int("bubble_rest", 0); set(v) = setInt("bubble_rest", v)

    // ---------------------------------------------------------------- talking
    /** Hold Volume Up to talk, let go when you're done. */
    var holdVolume: Boolean get() = bool("hold_volume", true); set(v) = setBool("hold_volume", v)
    /** How long you have to be quiet before Jarvis stops listening (seconds). */
    var pauseSeconds: Int get() = int("pause_s", 3); set(v) = setInt("pause_s", v)
    /** "auto" (earbuds mic when the phone is locked, dark or in your pocket), "always" or "never". */
    var earbudsMic: String get() = str("earbuds_mic", "auto") ?: "auto"; set(v) = setStr("earbuds_mic", v)
    /** How long words take to show up after they were spoken, as learned on this phone (milliseconds). */
    var lag: Long get() = sp.getLong("lag", 200); set(v) { if (v != lag) sp.edit().putLong("lag", v).apply() }
    var language: String get() = str("lang", "en-IN") ?: "en-IN"; set(v) = setStr("lang", v)
    var keepReady: Boolean get() = bool("keep_ready", true); set(v) = setBool("keep_ready", v)

    // ---------------------------------------------------------------- doing things
    var messagingApp: String get() = str("msg_app", "whatsapp") ?: "whatsapp"; set(v) = setStr("msg_app", v)
    var musicApp: String? get() = str("music_app", null); set(v) = setStr("music_app", v)
    /** Messages, songs and switches happen behind a still picture of your screen, then you're back where you were. */
    var background: Boolean get() = bool("background", true); set(v) = setBool("background", v)
    /** The aurora glow around the screen's edge while Jarvis listens and works. */
    var aura: Boolean get() = bool("aura", true); set(v) = setBool("aura", v)

    /** A pause is the only confirmation: what you said goes out as soon as you've finished saying it. */
    fun execSettings() = ExecSettings(
        confirmSeconds = 0,
        messagingApp = messagingApp,
        musicApp = musicApp,
    )

    // ---------------------------------------------------------------- history
    fun history(): List<HistoryItem> = runCatching {
        val a = JSONArray(sp.getString("history", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            HistoryItem(o.getString("h"), o.getBoolean("ok"), o.getString("t"), o.optString("d").takeIf { it.isNotEmpty() }, o.getLong("at"))
        }
    }.getOrDefault(emptyList())

    fun addHistory(item: HistoryItem) {
        val list = (listOf(item) + history()).take(40)
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("h", it.heard).put("ok", it.ok).put("t", it.text).put("d", it.detail ?: "").put("at", it.at)) }
        sp.edit().putString("history", a.toString()).apply()
        changed()
    }

    fun clearHistory() { sp.edit().remove("history").apply(); changed() }
}
