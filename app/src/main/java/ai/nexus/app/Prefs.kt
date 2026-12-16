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

    // ---------------------------------------------------------------- triggers
    var volumeCombo: Boolean get() = bool("volume_combo", true); set(v) = setBool("volume_combo", v)
    /** Volume up-down-up with the screen off while music plays (phone in the pocket). */
    var pocketCombo: Boolean get() = bool("pocket_combo", true); set(v) = setBool("pocket_combo", v)
    var keepReady: Boolean get() = bool("keep_ready", true); set(v) = setBool("keep_ready", v)

    // ---------------------------------------------------------------- doing things
    var confirmSeconds: Int get() = int("confirm_s", 3); set(v) = setInt("confirm_s", v)
    var messagingApp: String get() = str("msg_app", "whatsapp") ?: "whatsapp"; set(v) = setStr("msg_app", v)
    var musicApp: String? get() = str("music_app", null); set(v) = setStr("music_app", v)
    var returnAfterSend: Boolean get() = bool("return_after", true); set(v) = setBool("return_after", v)
    /** Sends, songs and switches happen behind a still picture of your screen, then you're back where you were. */
    var background: Boolean get() = bool("background", true); set(v) = setBool("background", v)
    /** The aurora glow around the screen's edge while Jarvis listens and works. */
    var aura: Boolean get() = bool("aura", true); set(v) = setBool("aura", v)

    // ---------------------------------------------------------------- listening
    /** "auto" (earbuds mic when the phone is locked, dark or in your pocket), "always" or "never". */
    var earbudsMic: String get() = str("earbuds_mic", "auto") ?: "auto"; set(v) = setStr("earbuds_mic", v)
    var language: String get() = str("lang", "en-IN") ?: "en-IN"; set(v) = setStr("lang", v)
    /** Seconds of silence after which listening stops by itself (you normally tap to stop). */
    var silenceStop: Int get() = int("silence_stop", 8); set(v) = setInt("silence_stop", v)

    var welcomed: Boolean get() = bool("welcomed", false); set(v) = setBool("welcomed", v)

    fun execSettings() = ExecSettings(
        confirmSeconds = confirmSeconds,
        messagingApp = messagingApp,
        musicApp = musicApp,
        returnAfterSend = returnAfterSend,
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
        seedCounts()
        val list = (listOf(item) + history()).take(40)
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("h", it.heard).put("ok", it.ok).put("t", it.text).put("d", it.detail ?: "").put("at", it.at)) }
        val today = day(item.at)
        val days = days().toMutableMap()
        days[today] = (days[today] ?: 0) + 1
        sp.edit().putString("history", a.toString())
            .putString("days", daysJson(days.filterKeys { it > today - 400 }))
            .putInt("total", sp.getInt("total", 0) + 1)
            .putInt("total_ok", sp.getInt("total_ok", 0) + (if (item.ok) 1 else 0))
            .apply()
        changed()
    }

    /** Forgets the words. The counts below stay: they hold no words, only how many. */
    fun clearHistory() { sp.edit().remove("history").apply(); changed() }

    // ---------------------------------------------------------------- counts (numbers only, for the home screen)
    /** How many commands you gave each day of the last 400 (local day number → count). */
    fun days(): Map<Long, Int> {
        seedCounts()
        return runCatching {
            val o = JSONObject(sp.getString("days", "{}") ?: "{}")
            o.keys().asSequence().associate { it.toLong() to o.getInt(it) }
        }.getOrDefault(emptyMap())
    }

    /** Every command since counting began, and how many of them went through. */
    val total: Int get() { seedCounts(); return sp.getInt("total", 0) }
    val totalOk: Int get() { seedCounts(); return sp.getInt("total_ok", 0) }

    /** The local calendar day of a moment, as a day number. */
    fun day(at: Long): Long = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()

    private fun daysJson(m: Map<Long, Int>): String { val o = JSONObject(); m.forEach { (k, v) -> o.put(k.toString(), v) }; return o.toString() }

    /** The first time after an update, start the counts from what's already in the history. */
    private fun seedCounts() {
        if (sp.contains("days")) return
        val h = history()
        val m = HashMap<Long, Int>()
        h.forEach { val d = day(it.at); m[d] = (m[d] ?: 0) + 1 }
        sp.edit().putString("days", daysJson(m)).putInt("total", h.size).putInt("total_ok", h.count { it.ok }).apply()
    }
}
