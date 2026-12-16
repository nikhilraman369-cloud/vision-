package ai.nexus.app.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import ai.nexus.app.listen.Stage
import ai.nexus.app.ui.AuroraOrb
import ai.nexus.app.ui.Theme
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The floating bubble. At rest it is a slim glowing handle tucked into the screen edge (or a dot, or a small orb);
 * tapped, it grows into the living aurora orb (on Android 13+; a drawn orb elsewhere) that swells with your voice,
 * swirls while working, turns amber when it needs you and green or red with the result.
 */
class BubbleView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density

    var side = 1; set(v) { field = v; invalidate() }
    /** 0 peek, 1 dot, 2 orb. */
    var rest = 0; set(v) { field = v; invalidate() }
    var scale = 1f; set(v) { field = v; invalidate() }

    var stage: Stage = Stage.IDLE
        set(v) {
            val was = field
            field = v
            if ((was == Stage.IDLE) != (v == Stage.IDLE)) morph(if (v == Stage.IDLE) 0f else 1f)
            if (v != Stage.IDLE) { if (!spin.isStarted) spin.start() } else if (grow == 0f) spin.cancel()
            invalidate()
        }
    var ok = true; set(v) { field = v; invalidate() }
    /** Confirm countdown left, 0..1. */
    var countdown = 0f; set(v) { field = v; invalidate() }

    private var level = 0f
    private var shownLevel = 0f
    fun level(v: Float) { level = v }

    /** 0 = resting shape, 1 = full orb. */
    var grow = 0f; private set
    var onMorphEnd: ((Boolean) -> Unit)? = null
    private var morphAnim: ValueAnimator? = null

    private fun morph(to: Float) {
        morphAnim?.cancel()
        morphAnim = ValueAnimator.ofFloat(grow, to).apply {
            duration = if (to > grow) 260 else 200
            interpolator = if (to > grow) OvershootInterpolator(1.6f) else LinearInterpolator()
            addUpdateListener { grow = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (to == 0f) spin.cancel(); onMorphEnd?.invoke(to > 0f) }
            })
            start()
        }
    }

    private var phase = 0f
    private val spin = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; shownLevel += (level - shownLevel) * 0.25f; invalidate() }
    }

    private val aurora = AuroraOrb()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val arc = RectF()
    private val path = Path()

    private fun color(): Int = when (stage) {
        Stage.RESULT -> if (ok) Theme.GOOD else Theme.BAD
        Stage.CONFIRM, Stage.CHOOSE -> Theme.WARN
        else -> Theme.ACCENT
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val edgeX = if (side == 1) w else 0f
        val cy = h / 2
        val col = color()
        if (grow < 0.02f) { drawRest(c, w, h, edgeX, cy, col); return }

        val r = 26f * d * scale * (0.35f + 0.65f * grow)
        val inset = 16f * d * scale
        val cx = if (side == 1) w - inset - r * grow.coerceAtMost(1f) else inset + r * grow.coerceAtMost(1f)
        if (drawAurora(c, w, h, cx, cy, r)) return
        val t = phase * 2 * Math.PI.toFloat()

        // Halo that breathes with your voice.
        val lv = if (stage == Stage.LISTENING) shownLevel else 0.15f + 0.1f * sin(t)
        val halo = r * (1.18f + 0.42f * lv)
        fill.shader = RadialGradient(cx, cy, halo, intArrayOf(Theme.withAlpha(col, (90 * grow).toInt()), Theme.withAlpha(col, 0)), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, halo, fill)

        // Body.
        fill.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.35f, r * 1.4f, intArrayOf(0xFF1E2A3A.toInt(), 0xFF0B0F16.toInt()), null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null

        ring.strokeWidth = 2.4f * d * scale
        arc.set(cx - r, cy - r, cx + r, cy + r)
        when (stage) {
            Stage.WORKING -> {
                ring.color = Theme.withAlpha(col, 60); c.drawCircle(cx, cy, r, ring)
                ring.shader = SweepGradient(cx, cy, intArrayOf(Theme.withAlpha(col, 0), col), floatArrayOf(0f, 1f)).also {
                    val m = android.graphics.Matrix(); m.setRotate(phase * 360f * 1.6f, cx, cy); it.setLocalMatrix(m)
                }
                c.drawArc(arc, phase * 360f * 1.6f - 120f, 120f, false, ring); ring.shader = null
            }
            Stage.CONFIRM -> {
                ring.color = Theme.withAlpha(col, 60); c.drawCircle(cx, cy, r, ring)
                ring.color = col; c.drawArc(arc, -90f, 360f * countdown, false, ring)
            }
            else -> { ring.color = col; ring.alpha = (255 * grow.coerceIn(0f, 1f)).toInt(); c.drawCircle(cx, cy, r, ring) }
        }

        // Inside: voice bars, a pulsing core, or the result mark.
        glyph.color = col
        glyph.strokeWidth = 2.6f * d * scale
        when (stage) {
            Stage.LISTENING -> {
                val bars = 4
                val gap = r * 0.28f
                for (i in 0 until bars) {
                    val x = cx + (i - (bars - 1) / 2f) * gap
                    val wave = 0.35f + 0.65f * ((sin(t * 2 + i * 1.3f) + 1) / 2)
                    val hh = r * (0.16f + 0.5f * shownLevel * wave + 0.06f * wave)
                    c.drawLine(x, cy - hh, x, cy + hh, glyph)
                }
            }
            Stage.RESULT -> {
                path.reset()
                if (ok) { path.moveTo(cx - r * 0.36f, cy + r * 0.02f); path.lineTo(cx - r * 0.08f, cy + r * 0.3f); path.lineTo(cx + r * 0.4f, cy - r * 0.28f) }
                else { path.moveTo(cx - r * 0.28f, cy - r * 0.28f); path.lineTo(cx + r * 0.28f, cy + r * 0.28f); path.moveTo(cx + r * 0.28f, cy - r * 0.28f); path.lineTo(cx - r * 0.28f, cy + r * 0.28f) }
                c.drawPath(path, glyph)
            }
            else -> {
                fill.color = col
                val pr = r * (0.16f + 0.05f * sin(t * 2))
                c.drawCircle(cx, cy, pr, fill)
                fill.color = Theme.withAlpha(col, 70)
                for (i in 0 until 3) {
                    val a = t + i * 2.094f
                    c.drawCircle(cx + cos(a) * r * 0.5f, cy + sin(a) * r * 0.5f, r * 0.07f, fill)
                }
            }
        }
    }

    /** The GPU aurora orb with the countdown ring and the result mark in white on top; false where it can't run. */
    private fun drawAurora(c: Canvas, w: Float, h: Float, cx: Float, cy: Float, r: Float): Boolean {
        val s = r / 0.265f
        // The halo fades out before any window edge that isn't the screen's own edge.
        val room = minOf(cy, h - cy, if (side == 1) cx else w - cx)
        val lv = if (stage == Stage.LISTENING) shownLevel else 0f
        if (!aurora.draw(c, cx - s / 2, cy - s / 2, s, s, stage, ok, lv, (room / s).coerceIn(0.36f, 0.5f))) return false
        when (stage) {
            Stage.CONFIRM -> {
                val rr = r * 1.17f
                ring.shader = null; ring.strokeWidth = 2.4f * d * scale
                arc.set(cx - rr, cy - rr, cx + rr, cy + rr)
                ring.color = Theme.withAlpha(Color.WHITE, 56); c.drawCircle(cx, cy, rr, ring)
                ring.color = Color.WHITE; c.drawArc(arc, -90f, 360f * countdown, false, ring)
            }
            Stage.RESULT -> {
                glyph.color = Color.WHITE; glyph.strokeWidth = 2.8f * d * scale
                path.reset()
                if (ok) { path.moveTo(cx - r * 0.36f, cy + r * 0.02f); path.lineTo(cx - r * 0.08f, cy + r * 0.3f); path.lineTo(cx + r * 0.4f, cy - r * 0.28f) }
                else { path.moveTo(cx - r * 0.28f, cy - r * 0.28f); path.lineTo(cx + r * 0.28f, cy + r * 0.28f); path.moveTo(cx + r * 0.28f, cy - r * 0.28f); path.lineTo(cx - r * 0.28f, cy + r * 0.28f) }
                c.drawPath(path, glyph)
            }
            else -> {}
        }
        return true
    }

    private fun drawRest(c: Canvas, w: Float, h: Float, edgeX: Float, cy: Float, col: Int) {
        fill.shader = null
        when (rest) {
            0 -> { // A slim handle glued to the edge.
                val pw = 5f * d * scale
                val ph = min(h * 0.78f, 46f * d * scale)
                val left = if (side == 1) edgeX - pw - 2f * d else edgeX + 2f * d
                fill.color = Theme.withAlpha(col, 46)
                c.drawRoundRect(RectF(left - 3 * d, cy - ph / 2 - 3 * d, left + pw + 3 * d, cy + ph / 2 + 3 * d), pw * 2, pw * 2, fill)
                fill.color = Theme.withAlpha(col, 175)
                c.drawRoundRect(RectF(left, cy - ph / 2, left + pw, cy + ph / 2), pw, pw, fill)
            }
            1 -> { // A small dot.
                val r = 7f * d * scale
                val cx = if (side == 1) w - r - 9f * d else r + 9f * d
                fill.color = Theme.withAlpha(col, 50); c.drawCircle(cx, cy, r * 1.7f, fill)
                fill.color = Theme.withAlpha(col, 210); c.drawCircle(cx, cy, r, fill)
            }
            else -> { // A small orb.
                val r = 19f * d * scale
                val cx = if (side == 1) w - r - 6f * d else r + 6f * d
                fill.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.35f, r * 1.4f, intArrayOf(0xFF1E2A3A.toInt(), 0xFF0B0F16.toInt()), null, Shader.TileMode.CLAMP)
                c.drawCircle(cx, cy, r, fill); fill.shader = null
                ring.shader = null; ring.strokeWidth = 2f * d; ring.color = Theme.withAlpha(col, 200); c.drawCircle(cx, cy, r, ring)
                fill.color = col; c.drawCircle(cx, cy, r * 0.2f, fill)
            }
        }
    }

    override fun onDetachedFromWindow() { spin.cancel(); morphAnim?.cancel(); super.onDetachedFromWindow() }
}
