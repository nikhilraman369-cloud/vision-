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

    // ------------------------------------------------------------ the living orb (Android 13+, drawn on the GPU)

    private val aurora: Any? = if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { android.graphics.RuntimeShader(AURORA) }.getOrNull() else null
    private val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val now = FloatArray(9)
    private var work = 0f
    private var clock = 0f
    private var lastFrame = 0L

    private fun target(): IntArray = when (stage) {
        Stage.RESULT -> if (ok) intArrayOf(Theme.AURORA_C, 0xFF2FD6A0.toInt(), Theme.AURORA_B) else intArrayOf(0xFFFF5C78.toInt(), 0xFFB3364F.toInt(), 0xFF8F7BFF.toInt())
        Stage.CONFIRM, Stage.CHOOSE -> intArrayOf(0xFFFFC452.toInt(), 0xFFFF8A4C.toInt(), 0xFFFF5C9A.toInt())
        else -> intArrayOf(Theme.AURORA_A, Theme.AURORA_B, Theme.AURORA_C)
    }

    /** Draws the aurora orb; false when this phone can't, so the classic orb is drawn instead. */
    private fun drawAurora(c: Canvas): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated) return false
        val sh = aurora as? android.graphics.RuntimeShader ?: return false
        return runCatching {
            val ms = android.os.SystemClock.uptimeMillis()
            val dt = if (lastFrame == 0L) 0.016f else ((ms - lastFrame) / 1000f).coerceIn(0f, 0.05f)
            lastFrame = ms
            val goal = target()
            for (k in 0 until 3) {
                val g = goal[k]
                val rgb = floatArrayOf(android.graphics.Color.red(g) / 255f, android.graphics.Color.green(g) / 255f, android.graphics.Color.blue(g) / 255f)
                for (j in 0 until 3) { val i = k * 3 + j; now[i] = if (now[i] == 0f && clock == 0f) rgb[j] else now[i] + (rgb[j] - now[i]) * 0.08f }
            }
            val wantWork = if (stage == Stage.WORKING) 1f else 0f
            work += (wantWork - work) * 0.06f
            val lv = when (stage) { Stage.LISTENING -> shown; Stage.WORKING -> 0.25f; else -> 0f }
            clock += dt * (1f + 2.2f * work + 1.5f * lv)
            sh.setFloatUniform("uRes", width.toFloat(), height.toFloat())
            sh.setFloatUniform("uTime", clock)
            sh.setFloatUniform("uLevel", lv.coerceIn(0f, 1f))
            sh.setFloatUniform("uWork", work)
            sh.setFloatUniform("uA", now[0], now[1], now[2])
            sh.setFloatUniform("uB", now[3], now[4], now[5])
            sh.setFloatUniform("uC", now[6], now[7], now[8])
            auroraPaint.shader = sh
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), auroraPaint)
            // A check or a cross floats over the orb when it's done.
            if (stage == Stage.RESULT) {
                val cx = width / 2f; val cy = height / 2f; val r = min(width, height) * 0.27f
                ring.shader = null; ring.color = 0xF2FFFFFF.toInt(); ring.strokeWidth = 4.5f * d
                path.reset()
                if (ok) { path.moveTo(cx - r * 0.34f, cy + r * 0.02f); path.lineTo(cx - r * 0.08f, cy + r * 0.28f); path.lineTo(cx + r * 0.38f, cy - r * 0.26f) }
                else { path.moveTo(cx - r * 0.24f, cy - r * 0.24f); path.lineTo(cx + r * 0.24f, cy + r * 0.24f); path.moveTo(cx + r * 0.24f, cy - r * 0.24f); path.lineTo(cx - r * 0.24f, cy + r * 0.24f) }
                c.drawPath(path, ring)
            }
            true
        }.getOrDefault(false)
    }

    override fun onDraw(c: Canvas) {
        if (drawAurora(c)) return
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

/**
 * The orb, as a GPU shader: a sphere of slowly flowing aurora light with a soft halo. It breathes at rest, its edge
 * ripples with your voice, and it swirls faster while working. Colours are mixed in by the view per stage.
 */
private const val AURORA = """
uniform float2 uRes;
uniform float uTime;
uniform float uLevel;
uniform float uWork;
uniform float3 uA;
uniform float3 uB;
uniform float3 uC;

half4 main(float2 p) {
    float s = min(uRes.x, uRes.y);
    float2 uv = (p - 0.5 * uRes) / s;
    float r = length(uv);
    float ang = atan(uv.y, uv.x);
    float t = uTime;
    float R = 0.265 + 0.010 * sin(t * 1.4) + 0.05 * uLevel;
    float wob = sin(ang * 3.0 + t * 1.3) * 0.55 + sin(ang * 5.0 - t * 2.1) * 0.30 + sin(ang * 9.0 + t * 3.3) * 0.15;
    float edge = R + wob * (0.005 + 0.040 * uLevel + 0.006 * uWork);
    float body = smoothstep(edge + 0.005, edge - 0.005, r);
    float2 q = uv * 4.2;
    float flow = sin(q.x + t * 0.7 + sin(q.y * 1.3 - t * 0.9) * 1.6) + sin(q.y * 1.1 - t * 0.6 + sin(q.x * 1.7 + t * 0.8) * 1.4);
    flow = clamp(flow * 0.25 + 0.5, 0.0, 1.0);
    float swirl = sin(ang * 2.0 + r * 10.0 - t * (1.0 + 4.0 * uWork)) * 0.5 + 0.5;
    float3 col = mix(uA, uB, flow);
    col = mix(col, uC, swirl * 0.45);
    float depth = clamp(1.0 - r / max(edge, 0.001), 0.0, 1.0);
    float rim = smoothstep(0.82, 1.0, 1.0 - depth);
    float3 inner = col * (0.30 + 0.70 * pow(depth, 0.55)) + col * rim * 0.65;
    float spec = smoothstep(0.15, 0.0, length(uv - float2(-0.085, -0.10)));
    inner += float3(1.0, 1.0, 1.0) * spec * 0.30;
    float d = max(r - edge, 0.0);
    float glow = exp(-d * (15.0 - 6.0 * uLevel)) * (0.40 + 0.45 * uLevel + 0.15 * uWork);
    float3 halo = mix(uA, uB, 0.5 + 0.5 * sin(ang + t * 0.8)) * glow;
    float3 c = inner * body + halo * (1.0 - body);
    float a = clamp(body + glow * (1.0 - body), 0.0, 1.0);
    return half4(half3(c), half(a));
}
"""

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

/** Line icons drawn on a 24-unit grid, so they stay crisp at any size and match the tab bar. */
class Glyph(ctx: Context, var kind: String, color: Int = Theme.TEXT) : View(ctx) {
    var color = color; set(v) { field = v; invalidate() }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val p = Path()

    override fun onDraw(c: Canvas) {
        val pad = minOf(paddingLeft, paddingTop).toFloat()
        val s = (min(width, height) - 2 * pad) / 24f
        c.save()
        c.translate((width - 24 * s) / 2f, (height - 24 * s) / 2f)
        c.scale(s, s)
        stroke.color = color; fill.color = color
        stroke.strokeWidth = 1.75f
        icon(c)
        c.restore()
    }

    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) = c.drawLine(x1, y1, x2, y2, stroke)
    private fun circle(c: Canvas, x: Float, y: Float, r: Float, filled: Boolean = false) = c.drawCircle(x, y, r, if (filled) fill else stroke)
    private fun rrect(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float) = c.drawRoundRect(RectF(l, t, r, b), rad, rad, stroke)
    private fun path(c: Canvas, filled: Boolean = false, build: Path.() -> Unit) { p.reset(); p.build(); c.drawPath(p, if (filled) fill else stroke) }

    private fun icon(c: Canvas) {
        when (kind) {
            "mic" -> {
                rrect(c, 9f, 3f, 15f, 14.5f, 3f)
                c.drawArc(RectF(5.5f, 5f, 18.5f, 18f), 0f, 180f, false, stroke)
                line(c, 12f, 18f, 12f, 21f); line(c, 9f, 21f, 15f, 21f)
            }
            "cursor" -> path(c) { moveTo(7f, 3.5f); lineTo(7f, 18.5f); lineTo(10.6f, 15f); lineTo(13.2f, 20.5f); lineTo(15.6f, 19.4f); lineTo(13.1f, 14f); lineTo(18f, 14f); close() }
            "phone" -> path(c) {
                moveTo(6.5f, 3.5f); lineTo(9.2f, 3.5f); lineTo(10.6f, 8f); lineTo(8.6f, 9.6f)
                cubicTo(9.7f, 12f, 12f, 14.3f, 14.4f, 15.4f); lineTo(16f, 13.4f); lineTo(20.5f, 14.8f); lineTo(20.5f, 17.5f)
                cubicTo(20.5f, 18.6f, 19.6f, 19.5f, 18.5f, 19.5f); cubicTo(10.8f, 19.5f, 4.5f, 13.2f, 4.5f, 5.5f); cubicTo(4.5f, 4.4f, 5.4f, 3.5f, 6.5f, 3.5f); close()
            }
            "bell" -> {
                path(c) { moveTo(6f, 16.5f); lineTo(6f, 10.5f); cubicTo(6f, 7.2f, 8.7f, 4.5f, 12f, 4.5f); cubicTo(15.3f, 4.5f, 18f, 7.2f, 18f, 10.5f); lineTo(18f, 16.5f); lineTo(19.5f, 18f); lineTo(4.5f, 18f); close() }
                path(c) { moveTo(10f, 20.5f); cubicTo(10.6f, 21.6f, 13.4f, 21.6f, 14f, 20.5f) }
                line(c, 12f, 2.5f, 12f, 4.5f)
            }
            "battery" -> { rrect(c, 2.5f, 7f, 19f, 17f, 2.5f); line(c, 21.2f, 10.5f, 21.2f, 13.5f); c.drawRoundRect(RectF(5f, 9.5f, 12.5f, 14.5f), 1f, 1f, fill) }
            "bolt" -> path(c) { moveTo(13.5f, 2.5f); lineTo(5.5f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21.5f); lineTo(18.5f, 10f); lineTo(12.5f, 10f); close() }
            "sun" -> {
                circle(c, 12f, 12f, 4f)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    line(c, (12 + cos(a) * 7).toFloat(), (12 + sin(a) * 7).toFloat(), (12 + cos(a) * 9.3).toFloat(), (12 + sin(a) * 9.3).toFloat())
                }
            }
            "moon" -> {
                val outer = Path().apply { addCircle(11.5f, 12.5f, 8.2f, Path.Direction.CW) }
                val bite = Path().apply { addCircle(16.8f, 7.8f, 6.8f, Path.Direction.CW) }
                outer.op(bite, Path.Op.DIFFERENCE)
                c.drawPath(outer, stroke)
            }
            "pin" -> {
                path(c) { moveTo(12f, 21f); cubicTo(12f, 21f, 5f, 14.5f, 5f, 9.5f); arcTo(RectF(5f, 2.5f, 19f, 16.5f), 180f, 180f, false); cubicTo(19f, 14.5f, 12f, 21f, 12f, 21f); close() }
                circle(c, 12f, 9.5f, 2.6f)
            }
            "earbuds" -> {
                circle(c, 7.5f, 8f, 3.4f); line(c, 5.6f, 10.8f, 5.6f, 19.5f)
                circle(c, 16.5f, 8f, 3.4f); line(c, 18.4f, 10.8f, 18.4f, 19.5f)
            }
            "grid" -> { rrect(c, 4f, 4f, 10.5f, 10.5f, 2f); rrect(c, 13.5f, 4f, 20f, 10.5f, 2f); rrect(c, 4f, 13.5f, 10.5f, 20f, 2f); rrect(c, 13.5f, 13.5f, 20f, 20f, 2f) }
            "chat" -> path(c) {
                moveTo(7.5f, 4.5f); lineTo(16.5f, 4.5f); cubicTo(18.7f, 4.5f, 20.5f, 6.3f, 20.5f, 8.5f); lineTo(20.5f, 12.5f)
                cubicTo(20.5f, 14.7f, 18.7f, 16.5f, 16.5f, 16.5f); lineTo(11.5f, 16.5f); lineTo(7f, 20.5f); lineTo(7f, 16.5f)
                cubicTo(5f, 16.2f, 3.5f, 14.5f, 3.5f, 12.5f); lineTo(3.5f, 8.5f); cubicTo(3.5f, 6.3f, 5.3f, 4.5f, 7.5f, 4.5f); close()
            }
            "music" -> {
                circle(c, 7.5f, 17.5f, 2.6f); circle(c, 16.5f, 15.5f, 2.6f)
                path(c) { moveTo(10.1f, 17.5f); lineTo(10.1f, 6f); lineTo(19.1f, 3.8f); lineTo(19.1f, 15.5f) }
                line(c, 10.1f, 9.5f, 19.1f, 7.3f)
            }
            "camera" -> {
                path(c) {
                    moveTo(5.5f, 7f); lineTo(8.3f, 7f); lineTo(9.8f, 4.5f); lineTo(14.2f, 4.5f); lineTo(15.7f, 7f); lineTo(18.5f, 7f)
                    cubicTo(19.9f, 7f, 21f, 8.1f, 21f, 9.5f); lineTo(21f, 17.5f); cubicTo(21f, 18.9f, 19.9f, 20f, 18.5f, 20f); lineTo(5.5f, 20f)
                    cubicTo(4.1f, 20f, 3f, 18.9f, 3f, 17.5f); lineTo(3f, 9.5f); cubicTo(3f, 8.1f, 4.1f, 7f, 5.5f, 7f); close()
                }
                circle(c, 12f, 13.3f, 3.6f)
            }
            "toggle" -> { rrect(c, 2.5f, 6.5f, 21.5f, 17.5f, 5.5f); circle(c, 16f, 12f, 3.2f, filled = true) }
            "alarm" -> {
                circle(c, 12f, 13f, 7.5f); line(c, 12f, 13f, 12f, 9f); line(c, 12f, 13f, 14.8f, 14.6f)
                line(c, 3.8f, 6.2f, 6.6f, 3.6f); line(c, 20.2f, 6.2f, 17.4f, 3.6f)
            }
            "timer" -> { circle(c, 12f, 13f, 8f); line(c, 12f, 13f, 12f, 8.5f); line(c, 10f, 2.8f, 14f, 2.8f); line(c, 18.2f, 6.6f, 19.6f, 5.2f) }
            "search" -> { circle(c, 10.5f, 10.5f, 6.3f); line(c, 15.2f, 15.2f, 20.3f, 20.3f) }
            "note" -> { rrect(c, 5f, 3.5f, 19f, 20.5f, 2.5f); line(c, 8.5f, 8.5f, 15.5f, 8.5f); line(c, 8.5f, 12f, 15.5f, 12f); line(c, 8.5f, 15.5f, 12.5f, 15.5f) }
            "info" -> { circle(c, 12f, 12f, 8.8f); line(c, 12f, 11f, 12f, 16.5f); circle(c, 12f, 7.7f, 1.15f, filled = true) }
            "spark" -> path(c, filled = true) {
                moveTo(12f, 3f); cubicTo(12.7f, 8.4f, 15.6f, 11.3f, 21f, 12f); cubicTo(15.6f, 12.7f, 12.7f, 15.6f, 12f, 21f)
                cubicTo(11.3f, 15.6f, 8.4f, 12.7f, 3f, 12f); cubicTo(8.4f, 11.3f, 11.3f, 8.4f, 12f, 3f); close()
            }
            "bubble" -> { circle(c, 12f, 12f, 8.3f); circle(c, 12f, 12f, 2.6f, filled = true) }
            "keys" -> {
                rrect(c, 6.5f, 2.5f, 15.5f, 21.5f, 2.5f)
                stroke.strokeWidth = 2.6f; line(c, 18.6f, 6f, 18.6f, 9.5f); line(c, 18.6f, 12f, 18.6f, 15.5f); stroke.strokeWidth = 1.75f
            }
            "pocket" -> {
                path(c) { moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 12f); cubicTo(19f, 16.4f, 15.9f, 20f, 12f, 20f); cubicTo(8.1f, 20f, 5f, 16.4f, 5f, 12f); close() }
                path(c) { moveTo(5f, 8f); cubicTo(8f, 9.6f, 16f, 9.6f, 19f, 8f) }
            }
            "send" -> { path(c) { moveTo(3.5f, 11.2f); lineTo(20.5f, 3.5f); lineTo(14.5f, 20.5f); lineTo(11.3f, 12.7f); close() }; line(c, 11.3f, 12.7f, 20.5f, 3.5f) }
            "wave" -> { for ((i, h) in floatArrayOf(3f, 6.5f, 9f, 6.5f, 3f).withIndex()) line(c, 5f + i * 3.5f, 12f - h, 5f + i * 3.5f, 12f + h) }
            "shield" -> {
                path(c) { moveTo(12f, 3f); lineTo(19.5f, 5.8f); lineTo(19.5f, 11.5f); cubicTo(19.5f, 16f, 16.4f, 19.3f, 12f, 21f); cubicTo(7.6f, 19.3f, 4.5f, 16f, 4.5f, 11.5f); lineTo(4.5f, 5.8f); close() }
                path(c) { moveTo(8.8f, 12f); lineTo(11.1f, 14.3f); lineTo(15.4f, 9.8f) }
            }
            "globe" -> {
                circle(c, 12f, 12f, 8.8f); c.drawOval(RectF(8.2f, 3.2f, 15.8f, 20.8f), stroke)
                line(c, 3.4f, 12f, 20.6f, 12f)
            }
            "trash" -> {
                line(c, 4.5f, 6.8f, 19.5f, 6.8f); path(c) { moveTo(9f, 6.8f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 6.8f) }
                path(c) { moveTo(6.5f, 6.8f); lineTo(7.6f, 20.5f); lineTo(16.4f, 20.5f); lineTo(17.5f, 6.8f) }
            }
            "return" -> { path(c) { moveTo(9f, 6.5f); lineTo(4.5f, 11f); lineTo(9f, 15.5f) }; path(c) { moveTo(4.5f, 11f); lineTo(14.5f, 11f); cubicTo(17.5f, 11f, 19.5f, 13.2f, 19.5f, 16f); lineTo(19.5f, 19f) } }
            "calendar" -> { rrect(c, 4f, 5.5f, 20f, 20.5f, 2.5f); line(c, 4f, 10f, 20f, 10f); line(c, 8.5f, 3.5f, 8.5f, 7f); line(c, 15.5f, 3.5f, 15.5f, 7f) }
            "shortcut" -> { rrect(c, 4f, 4f, 20f, 20f, 4.5f); path(c) { moveTo(9.5f, 14.5f); lineTo(14.5f, 9.5f) }; path(c) { moveTo(10.5f, 9.5f); lineTo(14.5f, 9.5f); lineTo(14.5f, 13.5f) } }
            "tile" -> { rrect(c, 3f, 3f, 11f, 11f, 2.5f); rrect(c, 13f, 3f, 21f, 11f, 2.5f); rrect(c, 3f, 13f, 11f, 21f, 2.5f); c.drawRoundRect(RectF(13f, 13f, 21f, 21f), 2.5f, 2.5f, fill) }
            "book" -> {
                path(c) { moveTo(12f, 6.5f); cubicTo(10f, 5f, 7f, 4.5f, 3.5f, 5f); lineTo(3.5f, 18.5f); cubicTo(7f, 18f, 10f, 18.5f, 12f, 20f); cubicTo(14f, 18.5f, 17f, 18f, 20.5f, 18.5f); lineTo(20.5f, 5f); cubicTo(17f, 4.5f, 14f, 5f, 12f, 6.5f); close() }
                line(c, 12f, 6.5f, 12f, 20f)
            }
            "chevron" -> path(c) { moveTo(9f, 5.5f); lineTo(15.5f, 12f); lineTo(9f, 18.5f) }
            "check" -> path(c) { moveTo(5f, 12.5f); lineTo(9.8f, 17.2f); lineTo(19f, 7.2f) }
            "size" -> { circle(c, 8f, 15f, 3.5f); circle(c, 15.5f, 9.5f, 5.5f) }
            "side" -> { rrect(c, 6.5f, 2.5f, 17.5f, 21.5f, 2.5f); stroke.strokeWidth = 3f; line(c, 17.5f, 9f, 17.5f, 15f); stroke.strokeWidth = 1.75f }
            else -> circle(c, 12f, 12f, 8f)
        }
    }
}
