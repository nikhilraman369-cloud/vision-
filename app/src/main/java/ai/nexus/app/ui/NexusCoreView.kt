package ai.nexus.app.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * NEXUS's living core: a glowing sphere with orbiting rings.
 *  IDLE      slow breathing, rings drifting
 *  LISTENING ripples expanding outward, cyan
 *  THINKING  rings spinning fast, violet sweep
 *  SPEAKING  a liquid waveform around the sphere, warm
 * Animated every frame on the GPU-backed canvas; costs nothing when off screen.
 */
class NexusCoreView(context: Context) : View(context) {
    enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

    var mode: Mode = Mode.IDLE
        set(v) { if (field != v) { field = v; modeChangedAt = now() } }
    /** 0..1 voice level, if known (speaking/hearing). */
    var level: Float = 0f

    private var modeChangedAt = now()
    private val start = now()
    private fun now() = System.nanoTime() / 1_000_000L

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sphere = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val wave = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f; strokeCap = Paint.Cap.ROUND }
    private val hudText = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.MONOSPACE; letterSpacing = 0.35f }
    private val textPath = Path()
    /** Words orbiting the core. */
    var ringText: String = "HEY JARVIS  ·  ONLINE  ·  ALL SYSTEMS NOMINAL  ·  "

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    private fun palette(): IntArray = when (mode) {
        Mode.IDLE -> intArrayOf(0xFF6C5CE7.toInt(), 0xFF00D2FF.toInt())
        Mode.LISTENING -> intArrayOf(0xFF00E5FF.toInt(), 0xFF00FFA3.toInt())
        Mode.THINKING -> intArrayOf(0xFFB06BFF.toInt(), 0xFF6C5CE7.toInt())
        Mode.SPEAKING -> intArrayOf(0xFFFF7A59.toInt(), 0xFFFFC75F.toInt())
    }

    override fun onDraw(c: Canvas) {
        val t = (now() - start) / 1000f
        val w = width.toFloat(); val h = height.toFloat()
        if (w < 8f || h < 8f) { postInvalidateOnAnimation(); return }   // not laid out yet: gradients need a real size
        val cx = w / 2; val cy = h / 2
        val base = min(w, h) * 0.22f
        val (a, b) = palette().let { it[0] to it[1] }
        val breathe = when (mode) {
            Mode.IDLE -> 1f + 0.04f * sin(t * 1.6f)
            Mode.LISTENING -> 1f + 0.06f * sin(t * 4f) + level * 0.15f
            Mode.THINKING -> 1f + 0.03f * sin(t * 6f)
            Mode.SPEAKING -> 1f + 0.05f * sin(t * 7f) + level * 0.12f
        }
        val r = base * breathe

        // Outer glow
        glow.shader = RadialGradient(cx, cy, r * 3.2f, intArrayOf(withAlpha(a, 110), withAlpha(b, 40), Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 3.2f, glow)

        // HUD: a rotating tick dial, segmented arcs and orbiting text.
        val dialR = min(w, h) * 0.46f
        c.save(); c.rotate((t * (if (mode == Mode.THINKING) 40f else 8f)) % 360f, cx, cy)
        for (i in 0 until 72) {
            val ang = (i * 5f) * (PI.toFloat() / 180f)
            val long = i % 6 == 0
            val r1 = dialR - (if (long) 12f else 6f); val r2 = dialR
            tick.color = withAlpha(if (long) b else a, if (long) 170 else 70)
            c.drawLine(cx + r1 * cos(ang), cy + r1 * sin(ang), cx + r2 * cos(ang), cy + r2 * sin(ang), tick)
        }
        c.restore()
        ring.shader = null; ring.strokeWidth = 3f
        for (k in 0 until 3) {
            ring.color = withAlpha(if (k == 1) b else a, 150)
            val rr = dialR * (0.86f - k * 0.06f)
            oval.set(cx - rr, cy - rr, cx + rr, cy + rr)
            val startA = (t * (30f + k * 25f) * (if (k % 2 == 0) 1 else -1) + k * 90f) % 360f
            c.drawArc(oval, startA, 50f + 20f * sin(t * 0.7f + k), false, ring)
            c.drawArc(oval, startA + 180f, 25f, false, ring)
        }
        hudText.textSize = min(w, h) * 0.034f
        hudText.color = withAlpha(b, 190)
        textPath.reset(); textPath.addCircle(cx, cy, dialR * 0.94f, Path.Direction.CW)
        c.save(); c.rotate((-t * 10f) % 360f, cx, cy)
        c.drawTextOnPath(ringText, textPath, 0f, 0f, hudText)
        c.restore()

        // Listening ripples
        if (mode == Mode.LISTENING) {
            for (i in 0 until 3) {
                val p = ((t * 0.7f + i / 3f) % 1f)
                ring.strokeWidth = 3f * (1 - p) + 1f
                ring.shader = null; ring.color = withAlpha(a, (200 * (1 - p)).toInt())
                c.drawCircle(cx, cy, r * (1.1f + p * 1.9f), ring)
            }
        }

        // Orbit rings (tilted ellipses)
        val spin = when (mode) { Mode.THINKING -> 3.2f; Mode.SPEAKING -> 1.2f; Mode.LISTENING -> 0.9f; Mode.IDLE -> 0.35f }
        for (i in 0 until 3) {
            c.save()
            c.rotate((t * 40f * spin * (if (i % 2 == 0) 1 else -1) + i * 60f) % 360f, cx, cy)
            val rx = r * (1.55f + i * 0.28f); val ry = rx * (0.32f + 0.08f * i)
            oval.set(cx - rx, cy - ry, cx + rx, cy + ry)
            ring.shader = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, withAlpha(b, 220), withAlpha(a, 255), Color.TRANSPARENT), null)
            ring.strokeWidth = if (mode == Mode.THINKING) 4.5f else 2.5f
            c.drawOval(oval, ring)
            // a satellite on each ring
            val ang = (t * (1.2f + i * 0.5f) * spin) % (2 * PI.toFloat())
            dot.color = withAlpha(Color.WHITE, 230)
            dot.maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
            c.drawCircle(cx + rx * cos(ang), cy + ry * sin(ang), 5f, dot)
            c.restore()
        }

        // Speaking waveform halo
        if (mode == Mode.SPEAKING) {
            path.reset()
            val n = 120
            for (k in 0..n) {
                val ang = 2 * PI.toFloat() * k / n
                val amp = r * (0.10f + 0.10f * level) * (sin(ang * 6 + t * 9) * 0.6f + sin(ang * 11 - t * 6) * 0.4f)
                val rr = r * 1.22f + amp
                val x = cx + rr * cos(ang); val y = cy + rr * sin(ang)
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            wave.shader = SweepGradient(cx, cy, intArrayOf(a, b, a), null)
            c.drawPath(path, wave)
        }

        // The sphere: glassy gradient with a moving highlight
        sphere.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 1.6f, intArrayOf(Color.WHITE, b, a, darker(a)), floatArrayOf(0f, 0.18f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, sphere)
        val hx = cx + r * 0.35f * cos(t * 0.8f); val hy = cy - r * 0.25f + r * 0.1f * sin(t * 1.1f)
        dot.maskFilter = BlurMaskFilter(r * 0.25f, BlurMaskFilter.Blur.NORMAL)
        dot.color = withAlpha(Color.WHITE, 90)
        c.drawCircle(hx, hy, r * 0.28f, dot)
        // Inner swirl
        ring.shader = LinearGradient(cx - r, cy, cx + r, cy, withAlpha(Color.WHITE, 0), withAlpha(Color.WHITE, 120), Shader.TileMode.MIRROR)
        ring.strokeWidth = 2f
        c.save(); c.rotate(t * 50f * spin, cx, cy)
        oval.set(cx - r * 0.7f, cy - r * 0.25f, cx + r * 0.7f, cy + r * 0.25f); c.drawArc(oval, 0f, 250f, false, ring)
        c.restore()

        postInvalidateOnAnimation()
    }

    private fun withAlpha(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
    private fun darker(c: Int) = Color.rgb(max(0, Color.red(c) / 3), max(0, Color.green(c) / 3), max(0, Color.blue(c) / 3))
}
