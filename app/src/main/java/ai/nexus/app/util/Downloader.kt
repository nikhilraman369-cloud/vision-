package ai.nexus.app.util

import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Resumable HTTP download that follows cross-host redirects.
 *
 * What can go wrong, and what happens:
 *  - the connection drops or the network switches → retried 3 times (2 s, 5 s, 10 s), resuming where it stopped
 *  - the server closes early without an error → the size is checked, so a half file is never "finished"
 *  - a Wi-Fi login page answers instead of the file (HTML) → refused, so it is never unpacked as a voice or brain
 *  - the phone is out of space → said before downloading, not halfway through
 *  - the server ignores resume requests → starts again from zero instead of corrupting the file
 */
object Downloader {
    class NotEnoughSpace(val neededMb: Long, val freeMb: Long) : IOException("Not enough space: needs about $neededMb MB free, the phone has $freeMb MB")

    /** Free space (bytes) where [dir] lives. */
    fun freeBytes(dir: File): Long = runCatching { StatFs(dir.apply { mkdirs() }.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)

    /** Throws [NotEnoughSpace] unless [bytes] (plus a 200 MB safety margin) fit in [dir]. */
    fun requireSpace(dir: File, bytes: Long) {
        val free = freeBytes(dir)
        val need = bytes + 200L * 1024 * 1024
        if (free < need) throw NotEnoughSpace(need / (1024 * 1024), free / (1024 * 1024))
    }

    fun download(url: String, target: File, isActive: () -> Boolean, minBytes: Long = 0, progress: (Int) -> Unit) {
        var attempt = 0
        while (true) {
            try {
                downloadOnce(url, target, isActive, minBytes, progress)
                return
            } catch (e: NotEnoughSpace) {
                throw e
            } catch (e: IOException) {
                if (!isActive() || ++attempt > 3) throw e
                Thread.sleep(longArrayOf(2000, 5000, 10_000)[attempt - 1])
            }
        }
    }

    private fun downloadOnce(url: String, target: File, isActive: () -> Boolean, minBytes: Long, progress: (Int) -> Unit) {
        val part = File(target.path + ".part")
        var u = URL(url)
        var conn: HttpURLConnection
        var hops = 0
        while (true) {
            conn = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 20_000; readTimeout = 60_000
                if (part.exists() && part.length() > 0) setRequestProperty("Range", "bytes=${part.length()}-")
            }
            val code = conn.responseCode
            if (code in 300..399 && hops++ < 8) { u = URL(u, conn.getHeaderField("Location")); conn.disconnect(); continue }
            if (code == 416) { conn.disconnect(); break } // already complete
            if (code !in 200..299) throw IOException("Download failed (HTTP $code)")
            if (conn.contentType?.startsWith("text/html", ignoreCase = true) == true)
                throw IOException("The network sent a web page instead of the file (a Wi-Fi login page?)")
            val resumed = code == 206
            val already = if (resumed) part.length() else 0L
            val total = already + conn.contentLengthLong.coerceAtLeast(0)
            if (total > 0 && minBytes > 0 && total < minBytes / 2) throw IOException("The file on the server looks wrong (only ${total / 1024} KB)")
            if (total > already) requireSpace(target.parentFile ?: target, (total - already) * 2)
            var done = already
            conn.inputStream.use { input ->
                FileOutputStream(part, resumed).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var last = -1
                    while (isActive()) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != last) { last = pct; progress(pct) }
                    }
                }
            }
            if (isActive() && total > 0 && done < total) throw IOException("The download stopped early (${done * 100 / total}%)")
            break
        }
        if (!isActive()) return
        if (minBytes > 0 && part.length() < minBytes / 2) { part.delete(); throw IOException("The downloaded file is too small; try again") }
        target.delete()
        if (!part.renameTo(target)) throw IOException("Couldn't save the download.")
    }
}
