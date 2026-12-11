package ai.nexus.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * The living backdrop: deep space black, a faint perspective grid, drifting particles, scan line, vignette.
 * Drawn at 30 fps with nothing allocated per frame, and paused while the screen isn't showing it.
 */
class HudBackground(context: Context) : View(context) {
    private data class P(var x: Float, var y: Float, val s: Float, val v: Float, val tw: Float)
    private val parts = ArrayList<P>()
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1f }
    private val vignette = Paint()
    private val scan = Paint()
    private val scanMatrix = android.graphics.Matrix()
    private val start = System.nanoTime()
    private var lastT = 0f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w <= 0 || h <= 0) return
        parts.clear()
        repeat(70) { parts += P(Random.nextFloat() * w, Random.nextFloat() * h, 0.6f + Random.nextFloat() * 1.8f, 4f + Random.nextFloat() * 14f, Random.nextFloat() * 6f) }
        vignette.shader = RadialGradient(w / 2f, h * 0.38f, maxOf(w, h) * 0.85f, intArrayOf(0x00000000, 0x00000000, 0xE6000000.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        // The scan line's gradient is built once at y = 0 and moved down with a matrix.
        scan.shader = LinearGradient(0f, -60f, 0f, 2f, intArrayOf(0x0000E5FF, 0x1400E5FF, 0x3300E5FF), null, Shader.TileMode.CLAMP)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) invalidate()
    }

    override fun onDraw(c: Canvas) {
        val t = (System.nanoTime() - start) / 1e9f
        val dt = (t - lastT).coerceIn(0f, 0.1f); lastT = t
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xFF04060B.toInt())
        // Perspective grid on the lower half, slowly scrolling toward you.
        val horizon = h * 0.56f
        grid.color = 0x1A00E5FF
        for (i in -12..12) { val x = w / 2 + i * w / 10f; c.drawLine(w / 2 + i * w / 60f, horizon, x * 1.0f + (x - w / 2) * 1.6f, h, grid) }
        val off = (t * 0.25f) % 1f
        for (k in 0..14) {
            val f = ((k + off) / 15f)
            val y = horizon + (h - horizon) * f * f
            grid.color = Color.argb((10 + 40 * f).toInt(), 0, 229, 255)
            c.drawLine(0f, y, w, y, grid)
        }
        // Drifting particles that twinkle (moved by elapsed time, so the frame rate doesn't change their speed).
        for (p in parts) {
            p.y -= p.v * dt
            if (p.y < -4) { p.y = h + 4; p.x = Random.nextFloat() * w }
            val a = (120 + 100 * sin(t * 1.3f + p.tw)).toInt().coerceIn(30, 230)
            dot.color = Color.argb(a, 150, 230, 255)
            c.drawCircle(p.x, p.y, p.s, dot)
        }
        // A soft scan line sweeping down every few seconds.
        val sy = ((t * 0.18f) % 1f) * h
        scanMatrix.setTranslate(0f, sy); scan.shader?.setLocalMatrix(scanMatrix)
        c.drawRect(0f, sy - 60, w, sy + 2, scan)
        c.drawRect(0f, 0f, w, h, vignette)
        if (windowVisibility == VISIBLE) postInvalidateDelayed(33)
    }
}

/** HUD typography helpers. */
object Hud {
    val MONO: Typeface = Typeface.create("monospace", Typeface.NORMAL)
    val THIN: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    val LIGHT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    const val CYAN = 0xFF00E5FF.toInt()
    const val CYAN_DIM = 0x6600E5FF
    const val VIOLET = 0xFF8E7DFF.toInt()
    const val GLASS = 0x1AFFFFFF
    const val GLASS_EDGE = 0x3300E5FF
}
