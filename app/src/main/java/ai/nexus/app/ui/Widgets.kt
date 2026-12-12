package ai.nexus.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import ai.nexus.app.listen.Stage
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.text
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** The big orb on the home screen: breathes while waiting, follows your voice, spins while working. */
class HeroOrb(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    var stage = Stage.IDLE; set(v) { field = v; invalidate() }
    var ok = true; set(v) { field = v; invalidate() }
    private var level = 0f
    private var shown = 0f
    fun level(v: Float) { level = v }

    private var phase = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 6000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; shown += (level - shown) * 0.22f; invalidate() }
    }
    private var press = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val box = RectF()

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start(); return true }
            MotionEvent.ACTION_UP -> { animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(DecelerateInterpolator()).start(); performClick(); return true }
            MotionEvent.ACTION_CANCEL -> { animate().scaleX(1f).scaleY(1f).setDuration(180).start(); return true }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun color() = when (stage) {
        Stage.RESULT -> if (ok) Theme.GOOD else Theme.BAD
        Stage.CONFIRM, Stage.CHOOSE -> Theme.WARN
        else -> Theme.ACCENT
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = min(width, height) * 0.30f
        val col = color()
        val t = phase * 2 * Math.PI.toFloat()
        val breathe = (sin(t * 3) + 1) / 2
        val lv = when (stage) { Stage.LISTENING -> shown; Stage.WORKING -> 0.35f; else -> 0.12f * breathe }

        // Glow.
        val glow = r * (1.45f + 0.55f * lv)
        fill.shader = RadialGradient(cx, cy, glow, intArrayOf(Theme.withAlpha(col, 110), Theme.withAlpha(col, 26), Theme.withAlpha(col, 0)), floatArrayOf(0.45f, 0.75f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, glow, fill)

        // Two slow orbit rings.
        ring.shader = null
        ring.strokeWidth = 1.2f * d
        for (k in 0 until 2) {
            val rr = r * (1.22f + 0.16f * k)
            box.set(cx - rr, cy - rr, cx + rr, cy + rr)
            ring.color = Theme.withAlpha(col, 70 - 25 * k)
            val start = (if (k == 0) phase else -phase) * 360f * (if (stage == Stage.WORKING) 4f else 1f)
            c.drawArc(box, start, 110f, false, ring)
            c.drawArc(box, start + 180f, 70f, false, ring)
        }

        // Body.
        fill.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 1.5f, intArrayOf(0xFF233247.toInt(), 0xFF0E141E.toInt(), 0xFF080B10.toInt()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null

        ring.strokeWidth = 2.6f * d
        box.set(cx - r, cy - r, cx + r, cy + r)
        if (stage == Stage.WORKING) {
            ring.color = Theme.withAlpha(col, 50); c.drawCircle(cx, cy, r, ring)
            ring.shader = SweepGradient(cx, cy, intArrayOf(Theme.withAlpha(col, 0), col), floatArrayOf(0f, 1f)).also {
                val m = android.graphics.Matrix(); m.setRotate(phase * 360f * 5f, cx, cy); it.setLocalMatrix(m)
            }
            c.drawArc(box, phase * 360f * 5f - 140f, 140f, false, ring); ring.shader = null
        } else { ring.color = Theme.withAlpha(col, 220); c.drawCircle(cx, cy, r, ring) }

        // Inside.
        ring.color = col
        ring.strokeWidth = 4f * d
        when (stage) {
            Stage.LISTENING -> {
                val n = 5; val gap = r * 0.24f
                for (i in 0 until n) {
                    val x = cx + (i - (n - 1) / 2f) * gap
                    val wave = 0.35f + 0.65f * ((sin(t * 9 + i * 1.2f) + 1) / 2)
                    val hh = r * (0.1f + 0.5f * shown * wave + 0.05f * wave)
                    c.drawLine(x, cy - hh, x, cy + hh, ring)
                }
            }
            Stage.RESULT -> {
                path.reset()
                if (ok) { path.moveTo(cx - r * 0.34f, cy + r * 0.02f); path.lineTo(cx - r * 0.08f, cy + r * 0.28f); path.lineTo(cx + r * 0.38f, cy - r * 0.26f) }
                else { path.moveTo(cx - r * 0.26f, cy - r * 0.26f); path.lineTo(cx + r * 0.26f, cy + r * 0.26f); path.moveTo(cx + r * 0.26f, cy - r * 0.26f); path.lineTo(cx - r * 0.26f, cy + r * 0.26f) }
                c.drawPath(path, ring)
            }
            else -> {
                fill.color = col
                c.drawCircle(cx, cy, r * (0.12f + 0.03f * breathe), fill)
                fill.color = Theme.withAlpha(col, 90)
                for (i in 0 until 3) {
                    val a = t * 2 + i * 2.094f
                    c.drawCircle(cx + cos(a) * r * 0.48f, cy + sin(a) * r * 0.48f, r * 0.045f, fill)
                }
            }
        }
    }
}

/** A smooth on/off switch. */
class Toggle(ctx: Context, initial: Boolean, private val onChange: (Boolean) -> Unit) : View(ctx) {
    var checked = initial; private set
    private var pos = if (initial) 1f else 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    init {
        isClickable = true
        setOnClickListener { set(!checked, true) }
        contentDescription = "Switch"
    }

    fun set(v: Boolean, notify: Boolean = false) {
        if (v == checked) return
        checked = v
        ValueAnimator.ofFloat(pos, if (v) 1f else 0f).apply {
            duration = 170; interpolator = DecelerateInterpolator()
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }
        }.start()
        if (notify) onChange(v)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((48 * d).toInt(), (30 * d).toInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = h / 2
        p.color = blend(0xFF2A3140.toInt(), Theme.ACCENT, pos)
        c.drawRoundRect(RectF(0f, 0f, w, h), r, r, p)
        val knob = r - 3.5f * d
        val x = r + (w - 2 * r) * pos
        p.color = 0x33000000
        c.drawCircle(x, r + 1.2f * d, knob, p)
        p.color = if (pos > 0.5f) 0xFF00131A.toInt() else 0xFFE8EDF5.toInt()
        c.drawCircle(x, r, knob, p)
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        val ir = (a shr 16 and 0xFF) + (((b shr 16 and 0xFF) - (a shr 16 and 0xFF)) * f).toInt()
        val ig = (a shr 8 and 0xFF) + (((b shr 8 and 0xFF) - (a shr 8 and 0xFF)) * f).toInt()
        val ib = (a and 0xFF) + (((b and 0xFF) - (a and 0xFF)) * f).toInt()
        return (0xFF shl 24) or (ir shl 16) or (ig shl 8) or ib
    }
}

/** A row of options, one picked. */
class Segmented(ctx: Context, private val options: List<String>, selected: Int, private val onPick: (Int) -> Unit) : LinearLayout(ctx) {
    private val views = ArrayList<TextView>()
    var selected = selected; private set

    init {
        orientation = HORIZONTAL
        background = Theme.rounded(0x10FFFFFF, ctx.dp(14).toFloat())
        setPadding(ctx.dp(3), ctx.dp(3), ctx.dp(3), ctx.dp(3))
        options.forEachIndexed { i, o ->
            val tv = ctx.text(13.5f, Theme.TEXT_DIM, Theme.bold, o).apply {
                gravity = Gravity.CENTER
                setPadding(ctx.dp(8), ctx.dp(9), ctx.dp(8), ctx.dp(9))
                maxLines = 1
                isClickable = true
                setOnClickListener { pick(i) }
            }
            views += tv
            addView(tv, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        paint()
    }

    private fun pick(i: Int) { if (i == selected) return; selected = i; paint(); onPick(i) }

    private fun paint() = views.forEachIndexed { i, v ->
        val on = i == selected
        v.setTextColor(if (on) Theme.ON_ACCENT else Theme.TEXT_DIM)
        v.background = if (on) Theme.rounded(Theme.ACCENT, context.dp(11).toFloat()) else null
    }
}

/** Simple line icons for the tab bar. */
class NavIcon(ctx: Context, private val kind: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    var active = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        p.color = if (active) Theme.ACCENT else Theme.TEXT_FAINT
        p.strokeWidth = 2f * d
        when (kind) {
            0 -> { // orb
                c.drawCircle(cx, cy, s * 0.34f, p)
                p.style = Paint.Style.FILL; c.drawCircle(cx, cy, s * 0.1f, p); p.style = Paint.Style.STROKE
            }
            1 -> { // list
                for (i in -1..1) {
                    val y = cy + i * s * 0.26f
                    c.drawLine(cx - s * 0.34f, y, cx - s * 0.26f, y, p)
                    c.drawLine(cx - s * 0.12f, y, cx + s * 0.36f, y, p)
                }
            }
            else -> { // sliders
                val xs = floatArrayOf(-0.26f, 0f, 0.26f)
                val knobs = floatArrayOf(0.12f, -0.16f, 0.06f)
                for (i in 0..2) {
                    val x = cx + xs[i] * s
                    c.drawLine(x, cy - s * 0.36f, x, cy + s * 0.36f, p)
                    p.style = Paint.Style.FILL
                    c.drawCircle(x, cy + knobs[i] * s, s * 0.08f, p)
                    p.style = Paint.Style.STROKE
                }
            }
        }
    }
}
