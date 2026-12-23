package ai.nexus.core.mind

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.LongBuffer

/** Runs brain.onnx on the processor. One sentence takes a few milliseconds. */
class OrtNet(model: ByteBuffer, threads: Int = 2) : Net, AutoCloseable {
    // Its usage reports stay off, whatever the build of the engine.
    private val env = OrtEnvironment.getEnvironment().also { e -> runCatching { e.setTelemetry(false) } }
    private val session: OrtSession = OrtSession.SessionOptions().use { o ->
        o.setIntraOpNumThreads(threads)
        o.setInterOpNumThreads(1)
        o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        // Threads sleep between sentences instead of spinning: no battery cost while idle.
        o.addConfigEntry("session.intra_op.allow_spinning", "0")
        env.createSession(model, o)
    }

    override fun run(ids: IntArray, first: IntArray): Marks =
        tensor(ids).use { a ->
            tensor(first).use { b ->
                session.run(mapOf("ids" to a, "first" to b)).use { r ->
                    fun table(name: String): FloatArray {
                        val f = (r.get(name).get() as OnnxTensor).floatBuffer
                        return FloatArray(f.remaining()).also { f.get(it) }
                    }
                    Marks(table("seg"), table("slot"), table("intent"))
                }
            }
        }

    private fun tensor(v: IntArray): OnnxTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(v.size) { v[it].toLong() }), longArrayOf(1, v.size.toLong()))

    override fun close() = session.close()
}
