package ai.nexus.app.util

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import ai.nexus.app.NexusApp
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A backup file that survives uninstalling Jarvis (needed when an update can't install over the old app, or on
 * a new phone). Saved to Downloads/Jarvis; restored from a file you pick. The app's own files are encrypted with
 * a key that is deleted with the app, so this plain file is the only way to carry memory across.
 *
 * What's in it: memory (facts, people, preferences, settings), tasks, skills, modes, study and habits.
 * Left out: the action log and message summaries (logs, and the most private part).
 */
object Backup {
    private const val DIR = "Jarvis"
    private const val PREF_LAST = "last_backup_ms"

    fun text(app: NexusApp): String {
        val life = JSONObject(app.life.store.export()).apply { remove("notifications"); remove("diagnostics") }
        return JSONObject().put("jarvisBackup", 1).put("savedAt", System.currentTimeMillis())
            .put("memory", JSONObject(app.memory.exportJson())).put("life", life).toString()
    }

    fun lastBackupMs(app: NexusApp): Long = app.getSharedPreferences("nexus", 0).getLong(PREF_LAST, 0)

    /** Saves a backup file to Downloads/Jarvis. Returns where it went, for the user. */
    fun save(app: NexusApp): String {
        if (Build.VERSION.SDK_INT < 29) throw IOException("saving a file needs Android 10 or newer; use \"Share as text\" instead")
        val name = "jarvis-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
        val bytes = text(app).toByteArray(Charsets.UTF_8)
        Downloader.requireSpace(app.filesDir, bytes.size.toLong())
        val r = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("couldn't create the file")
        try {
            (r.openOutputStream(uri) ?: throw IOException("couldn't write the file")).use { it.write(bytes) }
            values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
            r.update(uri, values, null, null)
        } catch (e: Exception) {
            runCatching { r.delete(uri, null, null) }
            throw e
        }
        app.getSharedPreferences("nexus", 0).edit().putLong(PREF_LAST, System.currentTimeMillis()).apply()
        return "Downloads/$DIR/$name"
    }

    /** Restores from a file the user picked: a backup file, or text exported from an older version and saved. */
    fun restore(app: NexusApp, uri: Uri): String {
        val text = (app.contentResolver.openInputStream(uri) ?: throw IOException("couldn't open that file")).use { inp ->
            val bytes = inp.readBytes()
            if (bytes.size > 20_000_000) throw IOException("that file is far too big to be a Jarvis backup")
            bytes.toString(Charsets.UTF_8)
        }
        return restoreText(app, text)
    }

    /** Also used for pasted text. Anything around the JSON (a note's title, a shared message) is ignored. */
    fun restoreText(app: NexusApp, text: String): String {
        val start = text.indexOf('{'); val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalArgumentException("That isn't a Jarvis backup.")
        val o = runCatching { JSONObject(text.substring(start, end + 1)) }.getOrElse { throw IllegalArgumentException("That backup is damaged or cut short.") }
        val mem = o.optJSONObject("memory"); val life = o.optJSONObject("life")
        if (mem == null && life == null) throw IllegalArgumentException("That isn't a Jarvis backup.")
        val memories = mem?.let { app.memory.importJson(it.toString()) } ?: 0
        val tasks = life?.let { app.life.store.import(it.toString()) } ?: 0
        // Settings came from the backup: keep Jarvis's own voice (an older backup may name a voice that's gone).
        val ids = ai.nexus.app.voice.VoicePackManager.PACKS.map { it.id }
        app.memory.updateSettings { it.copy(voiceEngine = "neural", voicePack = if (it.voicePack in ids) it.voicePack else ai.nexus.app.voice.VoicePackManager.JARVIS) }
        app.applySettings()
        app.loadVoice()
        runCatching { ai.nexus.app.life.ReminderScheduler.scheduleAll(app) }
        return "Restored $memories memor${if (memories == 1) "y" else "ies"} and $tasks task${if (tasks == 1) "" else "s"}."
    }
}
