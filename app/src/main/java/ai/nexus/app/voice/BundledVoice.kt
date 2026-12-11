package ai.nexus.app.voice

import android.content.Context
import java.io.File

/**
 * Jarvis's built-in voice, shipped inside the app (assets/jarvis-voice, put there by the build):
 * the voice model and its letters-to-sounds list are read straight from the app; only the small
 * pronunciation data (1.3 MB, needed as real files by the speech library) is copied out once per install.
 */
object BundledVoice {
    const val DIR = "jarvis-voice"
    const val MODEL = "$DIR/model.onnx"
    const val TOKENS = "$DIR/tokens.txt"
    private const val ESPEAK = "$DIR/espeak-ng-data"

    @Volatile private var presentCache: Boolean? = null

    /** True when this build carries the voice (checked once; opening a missing asset would crash the speech library). */
    fun present(ctx: Context): Boolean = presentCache ?: runCatching {
        ctx.assets.open(MODEL).use { it.read() >= 0 } && ctx.assets.open(TOKENS).use { it.read() >= 0 } &&
            ctx.assets.list(ESPEAK).orEmpty().contains("phontab")
    }.getOrDefault(false).also { presentCache = it }

    /**
     * The pronunciation data as real files. Copied into a temporary folder and renamed when complete, so an
     * interrupted copy is never used; refreshed whenever the app is updated.
     */
    fun espeakDir(ctx: Context): File {
        val base = File(ctx.filesDir, DIR)
        val dest = File(base, "espeak-ng-data")
        val stamp = File(base, "installed")
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString() }.getOrDefault("0")
        if (dest.isDirectory && File(dest, "phontab").length() > 0 && runCatching { stamp.readText() }.getOrNull() == version) return dest
        base.mkdirs()
        val tmp = File(base, "espeak-ng-data.tmp").apply { deleteRecursively() }
        copyAssetDir(ctx, ESPEAK, tmp)
        if (File(tmp, "phontab").length() <= 0) { tmp.deleteRecursively(); error("Jarvis's pronunciation data is missing from this build") }
        dest.deleteRecursively()
        if (!tmp.renameTo(dest)) { tmp.copyRecursively(dest, overwrite = true); tmp.deleteRecursively() }
        stamp.writeText(version)
        return dest
    }

    private fun copyAssetDir(ctx: Context, path: String, to: File) {
        val children = ctx.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            // A file (asset folders always have children).
            to.parentFile?.mkdirs()
            ctx.assets.open(path).use { input -> to.outputStream().use { input.copyTo(it) } }
            return
        }
        to.mkdirs()
        for (c in children) copyAssetDir(ctx, "$path/$c", File(to, c))
    }
}
