package ai.nexus.app

import android.os.SystemClock
import ai.nexus.core.command.Directory
import ai.nexus.core.mind.Labels
import ai.nexus.core.mind.Meaning
import ai.nexus.core.mind.Mind
import ai.nexus.core.mind.OrtNet
import ai.nexus.core.mind.Pieces
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The language model that turns what you say into steps. It ships inside the app, so it needs no internet and no key.
 * It is read straight from the APK and kept warm, so the first sentence is as fast as the tenth.
 */
class Understanding(private val app: JarvisApp, directory: Directory) {
    val meaning = Meaning(app.world, directory)

    private val loaded = CountDownLatch(1)
    @Volatile private var mind: Mind? = null

    /** Why the model can't run, when it can't. */
    @Volatile var problem: String? = null; private set

    /** Loads the model. Takes a moment; never on the main thread. */
    fun load() {
        try {
            val vocab = app.assets.open("vocab.txt").bufferedReader().use { it.readLines() }
            val labels = Labels.parse(app.assets.open("labels.txt").bufferedReader().use { it.readText() })
            val m = Mind(OrtNet(model(), threads = 1), Pieces(vocab), labels)
            // The first few runs set up memory; let nobody wait for that.
            for (s in listOf("open", "open whatsapp and then", "message mom that i will be home by nine and then open youtube and play some music")) m.read(s)
            mind = m
        } catch (e: Throwable) {
            problem = e.message?.take(160) ?: e.javaClass.simpleName
        } finally {
            loaded.countDown()
        }
    }

    /** The model, waiting for it when the app has only just started. Null when it can't run on this phone. */
    fun mind(): Mind? = mind ?: run { loaded.await(12, TimeUnit.SECONDS); mind }

    /** Wakes the processor's caches just before the first word arrives. */
    fun warm() { mind?.let { m -> runCatching { m.read("open whatsapp") } } }

    /** How long one reading takes on this phone, in milliseconds: the middle one of a few. */
    fun speed(): Double? {
        val m = mind() ?: return null
        val times = (0 until 9).map { val t = SystemClock.elapsedRealtimeNanos(); m.read("open claude and type how to make cake and then send it and then open youtube"); SystemClock.elapsedRealtimeNanos() - t }.sorted()
        return times[times.size / 2] / 1e6
    }

    /** The model as it lies in the APK (stored uncompressed), without copying it. */
    private fun model(): ByteBuffer = runCatching<ByteBuffer> {
        app.assets.openFd(MODEL).use { fd -> FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) } }
    }.getOrElse {
        val bytes = app.assets.open(MODEL).use { it.readBytes() }
        ByteBuffer.allocateDirect(bytes.size).apply { put(bytes); rewind() }
    }

    private companion object { const val MODEL = "brain.onnx" }
}
