package ai.nexus.app

import android.os.SystemClock
import android.system.Os
import ai.nexus.core.command.Directory
import ai.nexus.core.mind.Labels
import ai.nexus.core.mind.Live
import ai.nexus.core.mind.Meaning
import ai.nexus.core.mind.Mind
import ai.nexus.core.mind.OrtNet
import ai.nexus.core.mind.Pieces
import ai.nexus.core.mind.Scene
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
            // Asked twice, because it matters: the engine must not report anything to anyone.
            runCatching { Os.setenv("ORT_DISABLE_TELEMETRY", "1", true) }
            val vocab = app.assets.open("vocab.txt").bufferedReader().use { it.readLines() }
            val labels = Labels.parse(app.assets.open("labels.txt").bufferedReader().use { it.readText() })
            val m = Mind(OrtNet(model(), threads = 1), Pieces(vocab), labels)
            rehearse(m)
            mind = m
        } catch (e: Throwable) {
            problem = e.message?.take(160) ?: e.javaClass.simpleName
        } finally {
            loaded.countDown()
        }
    }

    /** Goes through a few sentences word by word without doing anything, so your first one doesn't pay for loading code and memory. */
    private fun rehearse(m: Mind) {
        for (s in listOf("open whatsapp and then open youtube and play some music", "message mom that i will be home by nine", "open claude and type how to make cake and then send it", "set an alarm for 7 and turn the volume up")) {
            val live = Live(m, meaning, Scene(null))
            val words = s.split(' ')
            for (i in words.indices) live.heard(words.take(i + 1).joinToString(" "), i * 300L)
            live.finish(words.size * 300L)
            live.view()
        }
    }

    /** The model, waiting for it when the app has only just started. Null when it can't run on this phone. */
    fun mind(): Mind? = mind ?: run { loaded.await(12, TimeUnit.SECONDS); mind }

    /** Wakes the processor's caches just before the first word arrives. */
    fun warm() { mind?.let { m -> runCatching { m.read("open whatsapp") } } }

    /** How long one reading takes on this phone, in milliseconds: the middle one of a few. */
    fun speed(): Double? {
        val m = mind() ?: return null
        // A sentence it has just read costs nothing, so each one is a little different.
        val times = (1..15).map { n -> val t = SystemClock.elapsedRealtimeNanos(); m.read("open claude and type how to make $n cakes and then send it and then open youtube"); SystemClock.elapsedRealtimeNanos() - t }.sorted()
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
