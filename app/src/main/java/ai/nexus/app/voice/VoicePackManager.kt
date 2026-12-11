package ai.nexus.app.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import ai.nexus.app.util.Downloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File

/**
 * Jarvis's voices (free, on the phone, sherpa-onnx).
 *
 *  - "jarvis": built into the app (Piper "Alan", British male). Instant and offline from the first launch.
 *    If a build ever ships without it, the same voice is downloaded once (64 MB) instead.
 *  - "jarvis-natural" / "emma": one optional 132 MB download (Kokoro), more human but slower on a phone.
 */
class VoicePackManager(private val context: Context, private val scope: CoroutineScope) {
    data class Pack(
        val id: String, val title: String, val blurb: String, val sizeMb: Int, val url: String, val kind: String,
        val speaker: Int = 0, val folder: String = id, val lexicon: String? = null, val lang: String? = null,
        /** JarvisFx profile name. */
        val profile: String = "instant",
        /** The files that must be there for the pack to work (checked after unpacking, and before loading). */
        val required: List<String> = emptyList(),
        val bundled: Boolean = false,
    )

    sealed interface State {
        data object Idle : State
        data class Downloading(val id: String, val percent: Int) : State
        data class Unpacking(val id: String) : State
        data class Error(val message: String) : State
    }

    private val root = File(context.filesDir, "voices").apply { mkdirs() }
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private var job: Job? = null

    fun pack(id: String) = PACKS.firstOrNull { it.id == id }
    fun dir(id: String) = File(root, pack(id)?.folder ?: id)

    /** The pack's own folder (the archive unpacks into a sub-folder; this finds it). */
    fun home(id: String): File? {
        val base = dir(id)
        if (!base.isDirectory) return null
        val p = pack(id) ?: return null
        val marker = p.required.firstOrNull() ?: return null
        return base.walkTopDown().maxDepth(3).firstOrNull { it.isFile && it.name == marker.substringAfterLast('/') }?.parentFile
    }

    /** Downloaded and complete (every required file present and not empty). */
    fun installed(id: String): Boolean {
        val p = pack(id) ?: return false
        val h = home(id) ?: return false
        return p.required.all { File(h, it).let { f -> f.exists() && (f.isDirectory || f.length() > 0) } }
    }

    /** Ready to load: built in, or downloaded. */
    fun available(id: String): Boolean = (pack(id)?.bundled == true && BundledVoice.present(context)) || installed(id)

    fun busy(): Boolean = job?.isActive == true

    fun onWifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun online(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun download(id: String, wifiOnly: Boolean, onDone: () -> Unit = {}) {
        if (job?.isActive == true) return
        val p = pack(id) ?: return
        if (!online()) { _state.value = State.Error("No internet connection right now."); return }
        if (wifiOnly && !onWifi()) { _state.value = State.Error("Connect to Wi-Fi (or turn off Wi-Fi-only downloads)."); return }
        job = scope.launch(Dispatchers.IO) {
            val archive = File(root, "${p.folder}.tar.bz2")
            try {
                // Archive + unpacked copy at the same time: about 2.5× the download.
                Downloader.requireSpace(root, p.sizeMb * 1024L * 1024 * 5 / 2)
                _state.value = State.Downloading(id, 0)
                Downloader.download(p.url, archive, { isActive }, minBytes = p.sizeMb * 1024L * 1024 * 8 / 10) { _state.value = State.Downloading(id, it) }
                if (!isActive) return@launch
                _state.value = State.Unpacking(id)
                // Unpack next to the final folder, then swap: a half-unpacked pack never looks installed.
                val dest = dir(id)
                val tmp = File(root, "${p.folder}.unpacking").apply { deleteRecursively(); mkdirs() }
                try {
                    TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered(1 shl 16))).use { tar ->
                        var e = tar.nextEntry
                        while (e != null) {
                            val f = File(tmp, e.name)
                            if (!f.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) throw SecurityException("Bad archive entry")
                            if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { tar.copyTo(it) } }
                            e = tar.nextEntry
                        }
                    }
                } catch (e: Exception) {
                    tmp.deleteRecursively(); archive.delete() // a broken archive must not be reused
                    throw IllegalStateException("The download was damaged (${e.message ?: e.javaClass.simpleName}); please try again")
                }
                dest.deleteRecursively()
                if (!tmp.renameTo(dest)) { tmp.copyRecursively(dest, overwrite = true); tmp.deleteRecursively() }
                archive.delete()
                if (installed(id)) { _state.value = State.Idle; onDone() }
                else { dest.deleteRecursively(); _state.value = State.Error("That voice download is incomplete. Please try again.") }
            } catch (e: Downloader.NotEnoughSpace) {
                _state.value = State.Error("Not enough storage: free about ${e.neededMb - e.freeMb} MB and try again.")
            } catch (e: Exception) {
                _state.value = State.Error((e.message ?: "Download failed") + ". It continues where it stopped if you try again.")
            }
        }
    }

    fun cancel() { job?.cancel(); _state.value = State.Idle }

    fun delete(id: String) { dir(id).deleteRecursively() }

    /** Voice downloads from older versions that nothing uses any more: folder → size in bytes. */
    fun leftovers(): Map<File, Long> {
        // The built-in voice's download copy is only needed by builds that came without it.
        val keep = PACKS.filterNot { it.bundled && BundledVoice.present(context) }.map { it.folder }.toSet()
        return root.listFiles().orEmpty().filter { it.name !in keep }.associateWith { f -> f.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    }

    fun deleteLeftovers(): Long = leftovers().entries.sumOf { (f, size) -> if (f.deleteRecursively()) size else 0L }

    companion object {
        const val JARVIS = "jarvis"
        const val NATURAL = "jarvis-natural"
        const val EMMA = "emma"
        private const val BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models"
        private const val KOKORO = "kokoro-int8-multi-lang-v1_0"
        private val KOKORO_FILES = listOf("model.int8.onnx", "voices.bin", "tokens.txt", "lexicon-gb-en.txt", "espeak-ng-data/phontab")

        val PACKS = listOf(
            Pack(JARVIS, "Jarvis", "Built in · instant · works offline", 64, "$BASE/vits-piper-en_GB-alan-medium.tar.bz2", "vits",
                folder = "piper-en_GB-alan-medium", profile = "instant", bundled = true,
                required = listOf("en_GB-alan-medium.onnx", "tokens.txt", "espeak-ng-data/phontab")),
            // Speaker ids in Kokoro v1.0 (checked by pitch): 26 = bm_george (British male), 21 = bf_emma (British female).
            Pack(NATURAL, "Jarvis Natural", "More human · 132 MB download · a little slower to start", 132, "$BASE/$KOKORO.tar.bz2", "kokoro",
                speaker = 26, folder = KOKORO, lexicon = "lexicon-gb-en.txt", lang = "en", profile = "natural", required = KOKORO_FILES),
            Pack(EMMA, "Emma", "British female · same download as Jarvis Natural", 132, "$BASE/$KOKORO.tar.bz2", "kokoro",
                speaker = 21, folder = KOKORO, lexicon = "lexicon-gb-en.txt", lang = "en", profile = "female", required = KOKORO_FILES),
        )
    }
}
