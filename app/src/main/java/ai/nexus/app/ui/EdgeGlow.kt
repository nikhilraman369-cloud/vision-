package ai.nexus.app.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.sin

/**
 * The listening look: a living light that runs around all four edges of the screen, over any app, and breathes
 * with your voice. Cyan = listening, violet = thinking, amber = speaking. Your words float in a glass pill at the
 * bottom. Touches pass straight through it.
 */
class EdgeGlow(private val context: Context) {
    enum class Mode { OFF, LISTENING, THINKING, SPEAKING }

    private val wm: WindowManager = context.getSystemService(WindowManager::class.java)!!
    private var root: FrameLayout? = null
    private var glow: GlowView? = null
    private var pill: TextView? = null
    private var mode = Mode.OFF

    fun show(m: Mode, text: String? = null) {
        if (m == Mode.OFF) { hide(); return }
        if (!Settings.canDrawOverlays(context)) return
        if (root == null) attach()
        mode = m
        glow?.mode = m
        val label = text?.takeIf { it.isNotBlank() } ?: when (m) { Mode.LISTENING -> "Listening…"; Mode.THINKING -> "On it…"; else -> null }
        pill?.let { p ->
            if (label == null) p.animate().alpha(0f).setDuration(200).start()
            else { if (p.text != label) p.text = label; p.animate().alpha(1f).translationY(0f).setDuration(220).start() }
        }
    }

    fun level(v: Float) { glow?.level = v }

    fun hide() {
        val r = root ?: return
        mode = Mode.OFF
        r.animate().alpha(0f).setDuration(260).withEndAction { runCatching { wm.removeView(r) }; if (root === r) { root = null; glow = null; pill = null } }.start()
    }

    private fun attach() {
        val dm = context.resources.displayMetrics
        val dp = dm.density
        val r = FrameLayout(context).apply { alpha = 0f }
        val g = GlowView(context)
        r.addView(g, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val p = TextView(context).apply {
            setTextColor(Color.WHITE); textSize = 16f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding((22 * dp).toInt(), (12 * dp).toInt(), (22 * dp).toInt(), (12 * dp).toInt())
            maxLines = 3; gravity = Gravity.CENTER; letterSpacing = 0.01f
            background = GradientDrawable().apply { cornerRadius = 28 * dp; setColor(0xCC0A0C14.toInt()); setStroke((1 * dp).toInt(), 0x6600E5FF) }
            alpha = 0f; translationY = 24 * dp
        }
        r.addView(p, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = (72 * dp).toInt(); leftMargin = (24 * dp).toInt(); rightMargin = (24 * dp).toInt()
        })
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply { if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        runCatching { wm.addView(r, lp) }.onFailure { return }
        r.animate().alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        root = r; glow = g; pill = p
    }

    private class GlowView(context: Context) : View(context) {
        var mode = Mode.LISTENING
        var level = 0f
            set(v) { field = field * 0.6f + v * 0.4f }
        private val start = System.nanoTime()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val rect = RectF()
        private val radius = context.resources.displayMetrics.density * 38

        init { setLayerType(LAYER_TYPE_HARDWARE, null) }

        private fun colors(): IntArray = when (mode) {
            Mode.LISTENING -> intArrayOf(0xFF00E5FF.toInt(), 0xFF2979FF.toInt(), 0xFF00FFC6.toInt(), 0xFF7C4DFF.toInt(), 0xFF00E5FF.toInt())
            Mode.THINKING -> intArrayOf(0xFFB388FF.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF4FD8.toInt(), 0xFF536DFE.toInt(), 0xFFB388FF.toInt())
            Mode.SPEAKING -> intArrayOf(0xFFFFB300.toInt(), 0xFFFF6D00.toInt(), 0xFFFFE082.toInt(), 0xFFFF3D00.toInt(), 0xFFFFB300.toInt())
            Mode.OFF -> intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT)
        }

        // Built once per colour scheme and size, rotated with a matrix: nothing is allocated while drawing.
        private var sweep: SweepGradient? = null
        private var sweepKey = ""
        private val rot = android.graphics.Matrix()
        private val dpx = context.resources.displayMetrics.density
        private val blur = BlurMaskFilter(dpx * 18, BlurMaskFilter.Blur.NORMAL)

        override fun onDraw(c: Canvas) {
            if (mode == Mode.OFF) return // hidden: no frames at all
            val t = (System.nanoTime() - start) / 1e9f
            val w = width.toFloat(); val h = height.toFloat()
            val speed = when (mode) { Mode.THINKING -> 220f; Mode.SPEAKING -> 120f; else -> 80f }
            val pulse = when (mode) {
                Mode.LISTENING -> 0.5f + 0.5f * sin(t * 3f) * 0.3f + level * 1.6f
                Mode.THINKING -> 0.7f + 0.3f * sin(t * 8f)
                Mode.SPEAKING -> 0.6f + 0.4f * sin(t * 6f) + level
                Mode.OFF -> 0f
            }.coerceIn(0.2f, 2.2f)
            val key = "$mode/${width}x$height"
            val sw = sweep?.takeIf { sweepKey == key } ?: SweepGradient(w / 2, h / 2, colors(), null).also { sweep = it; sweepKey = key }
            rot.setRotate((t * speed) % 360f, w / 2, h / 2); sw.setLocalMatrix(rot)
            // Wide soft halo + thin bright core.
            val dp = dpx
            soft.shader = sw; soft.strokeWidth = dp * (10f + 14f * pulse); soft.alpha = (110 * pulse.coerceAtMost(1.2f)).toInt().coerceIn(40, 170)
            soft.maskFilter = blur
            rect.set(0f, 0f, w, h)
            c.drawRoundRect(rect, radius, radius, soft)
            paint.shader = sw; paint.strokeWidth = dp * (2.5f + 2.5f * pulse); paint.alpha = 255
            rect.set(dp, dp, w - dp, h - dp)
            c.drawRoundRect(rect, radius, radius, paint)
            postInvalidateDelayed(16) // ~60 fps, not the screen's 120: same look, half the work
        }
    }
}
