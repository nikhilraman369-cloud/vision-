package ai.nexus.app.overlay

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Build
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import ai.nexus.app.listen.Session
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Stage
import ai.nexus.app.ui.AuroraPalette
import ai.nexus.app.ui.Glyph
import ai.nexus.app.ui.StepsView
import ai.nexus.app.ui.Theme
import ai.nexus.app.ui.Theme.chip
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.gone
import ai.nexus.app.ui.Theme.text
import ai.nexus.app.ui.litWords
import kotlin.math.PI
import kotlin.math.sin

/**
 * The island under the status bar: black glass with a rim of moving aurora light. It shows your words as you say them,
 * each step lighting up as it runs, and what came of it. Tap it when you're done talking; the cross stops everything.
 */
class CardView(ctx: Context, private val session: Session) : FrameLayout(ctx) {
    private val palette = AuroraPalette()
    private val dot = StatusDot(ctx, palette)
    private val words = ctx.text(17f, Theme.TEXT, Theme.bold)
    private val stop = Glyph(ctx, "close", Theme.TEXT_DIM).apply {
        val pad = ctx.dp(8); setPadding(pad, pad, pad, pad)
        contentDescription = "Stop"
        setOnClickListener { session.cancel() }
    }
    private val steps = StepsView(ctx)
    private val title = ctx.text(16.5f, Theme.TEXT, Theme.bold).apply { maxLines = 5; ellipsize = TextUtils.TruncateAt.END }
    private val detail = ctx.text(14f, Theme.TEXT_DIM).apply { maxLines = 8; ellipsize = TextUtils.TruncateAt.END }
    private val options = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL }
    private val ribbon = Ribbon(ctx, palette)
    private val timer = Timer(ctx)
    private var shown: SessionState? = null

    private val radius = ctx.dp(26).toFloat()
    private val rimWidth = ctx.dp(1.4f).toFloat()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = rimWidth }
    private val box = RectF()
    private val spin = Matrix()
    private var angle = 0f
    private var lastFrame = 0L

    init {
        setWillNotDraw(false)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(8), ctx.dp(12)) }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(dot, LinearLayout.LayoutParams(ctx.dp(18), ctx.dp(18)).apply { marginEnd = ctx.dp(10) })
        top.addView(words, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { topMargin = ctx.dp(6); bottomMargin = ctx.dp(6) })
        top.addView(stop, LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(38)))
        col.addView(top)
        fun row(v: View, t: Int) = col.addView(v, Theme.lp(t = ctx.dp(t), r = ctx.dp(8)))
        row(steps, 2)
        row(title, 6)
        row(detail, 5)
        row(options, 10)
        row(chips, 10)
        col.addView(ribbon, Theme.lp(h = ctx.dp(22), t = ctx.dp(4), r = ctx.dp(8)))
        addView(col)
        addView(timer, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(3), Gravity.BOTTOM).apply { setMargins(ctx.dp(22), 0, ctx.dp(22), ctx.dp(2)) })
        elevation = ctx.dp(16).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        clipToOutline = true
        setOnClickListener { if (session.state.stage == Stage.RESULT) session.dismiss() else if (session.state.listening) session.toggle(session.source) }
    }

    fun level(v: Float) = ribbon.level(v)

    // ---------------------------------------------------------------- arriving and leaving

    /** Drops in from under the status bar with a little spring. */
    fun enter() {
        animate().cancel()
        pivotX = width / 2f; pivotY = 0f
        alpha = 0f; scaleX = 0.9f; scaleY = 0.9f; translationY = -context.dp(12).toFloat()
        animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
    }

    /** Lifts away; [then] runs once it is gone. */
    fun exit(then: () -> Unit) {
        animate().cancel()
        pivotX = width / 2f; pivotY = 0f
        animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).translationY(-context.dp(8).toFloat()).setDuration(180)
            .setInterpolator(DecelerateInterpolator()).withEndAction(then).start()
    }

    // ---------------------------------------------------------------- what it shows

    fun render(s: SessionState) {
        val prev = shown
        shown = s
        dot.stage = s.stage; dot.ok = s.ok
        val asking = s.stage == Stage.CONFIRM || s.stage == Stage.CHOOSE
        if (s.heard.isNotBlank()) { words.text = litWords(s); words.setTextColor(Theme.TEXT) }
        else { words.text = if (s.stage == Stage.RESULT) s.title else if (s.earbuds) "Listening through your earbuds" else "Listening"; words.setTextColor(if (s.stage == Stage.RESULT) Theme.TEXT else Theme.TEXT_DIM) }
        steps.show(s.steps)
        // A question, or a result the steps don't already tell.
        val told = s.steps.any { it.note != null }
        title.text = when {
            asking -> s.title
            s.stage == Stage.RESULT && s.heard.isNotBlank() && !told && (!s.ok || s.answer || s.steps.isEmpty()) -> s.title
            else -> null
        }
        title.setTextColor(if (s.stage == Stage.RESULT && !s.ok) Theme.BAD else Theme.TEXT)
        title.gone(title.text.isNullOrBlank())
        detail.text = if (asking || s.stage == Stage.RESULT && (!told || !s.answer)) s.detail else null
        detail.gone(detail.text.isNullOrBlank())
        stop.gone(s.stage == Stage.RESULT)
        ribbon.gone(!s.listening)

        if (prev?.options != s.options || prev.stage != s.stage) {
            options.removeAllViews()
            if (s.stage == Stage.CHOOSE) s.options.forEachIndexed { i, o ->
                options.addView(context.chip(o, color = Theme.TEXT) { session.answerChoice(i) }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }, Theme.lp(b = context.dp(6)))
            }
        }
        options.gone(s.stage != Stage.CHOOSE)

        if (prev?.stage != s.stage || prev.canUndo != s.canUndo) {
            chips.removeAllViews()
            fun add(v: TextView) = chips.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(8) })
            when (s.stage) {
                Stage.CONFIRM -> { add(context.chip("No", color = Theme.BAD) { session.answerConfirm(false) }); add(context.chip("Do it now", filled = true, color = Theme.WARN) { session.answerConfirm(true) }) }
                Stage.CHOOSE -> add(context.chip("None of these", color = Theme.TEXT_DIM) { session.answerChoice(null) })
                Stage.RESULT -> if (s.canUndo) add(context.chip("Undo", color = Theme.ACCENT) { session.undo() })
                else -> {}
            }
        }
        chips.gone(chips.childCount == 0)
        timer.gone(s.stage != Stage.CONFIRM)
        if (s.stage == Stage.CONFIRM && s.countdownTotal > 0) {
            if (prev?.stage != Stage.CONFIRM) timer.reset()
            timer.set((s.countdown - 1f) / s.countdownTotal)
        }
        invalidate()
    }

    // ---------------------------------------------------------------- the glass and its rim of light

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        fill.shader = LinearGradient(0f, 0f, 0f, h, 0xF70B0B10.toInt(), 0xF7030305.toInt(), Shader.TileMode.CLAMP)
        box.set(0f, 0f, w, h)
        c.drawRoundRect(box, radius, radius, fill)
        // A faint aurora haze from the top-left corner.
        fill.shader = RadialGradient(w * 0.12f, 0f, w * 0.7f, palette.color(0, 34), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRoundRect(box, radius, radius, fill)
        fill.shader = null
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val s = shown ?: return
        val ms = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.016f else ((ms - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = ms
        palette.step(s.stage, s.ok, 0.1f)
        val moving = s.stage == Stage.LISTENING || s.stage == Stage.WORKING || s.stage == Stage.CONFIRM
        angle += dt * when (s.stage) { Stage.WORKING -> 220f; Stage.LISTENING -> 70f; Stage.CONFIRM -> 40f; else -> 0f }
        val w = width.toFloat(); val h = height.toFloat()
        val a = palette.color(0); val b = palette.color(1); val cc = palette.color(2)
        val dimA = Theme.withAlpha(a, 60)
        val sweep = SweepGradient(w / 2, h / 2, intArrayOf(a, dimA, b, Theme.withAlpha(cc, 40), cc, dimA, a), null)
        spin.setRotate(angle, w / 2, h / 2)
        sweep.setLocalMatrix(spin)
        rim.shader = sweep
        rim.alpha = if (moving || s.stage == Stage.RESULT) 255 else 150
        box.set(rimWidth / 2, rimWidth / 2, w - rimWidth / 2, h - rimWidth / 2)
        c.drawRoundRect(box, radius - rimWidth / 2, radius - rimWidth / 2, rim)
        if (moving || palette.settling()) postInvalidateOnAnimation()
    }

    // ---------------------------------------------------------------- small parts

    /** A small light: pulses while listening or working, settles into green or red. */
    private class StatusDot(ctx: Context, private val palette: AuroraPalette) : View(ctx) {
        var stage = Stage.IDLE; set(v) { field = v; invalidate() }
        var ok = true; set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xFF050507.toInt() }
        private val path = Path()
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = width * 0.30f
            val t = (SystemClock.uptimeMillis() % 1400) / 1400f
            val live = stage == Stage.LISTENING || stage == Stage.WORKING
            val col = when (stage) { Stage.RESULT -> if (ok) Theme.GOOD else Theme.BAD; Stage.CONFIRM, Stage.CHOOSE -> Theme.WARN; else -> palette.color(0) }
            if (live) {
                p.shader = RadialGradient(cx, cy, width / 2f, Theme.withAlpha(col, (120 * (1 - t)).toInt()), 0, Shader.TileMode.CLAMP)
                c.drawCircle(cx, cy, r + (width / 2f - r) * t, p)
                p.shader = null
            }
            p.color = col
            c.drawCircle(cx, cy, r, p)
            if (stage == Stage.RESULT) {
                mark.strokeWidth = r * 0.34f
                path.reset()
                if (ok) { path.moveTo(cx - r * 0.45f, cy + r * 0.02f); path.lineTo(cx - r * 0.1f, cy + r * 0.36f); path.lineTo(cx + r * 0.5f, cy - r * 0.34f) }
                else { path.moveTo(cx - r * 0.36f, cy - r * 0.36f); path.lineTo(cx + r * 0.36f, cy + r * 0.36f); path.moveTo(cx + r * 0.36f, cy - r * 0.36f); path.lineTo(cx - r * 0.36f, cy + r * 0.36f) }
                c.drawPath(path, mark)
            }
            if (live) postInvalidateOnAnimation()
        }
    }

    /** Your voice as three ribbons of aurora light, tapering at both ends. */
    private class Ribbon(ctx: Context, private val palette: AuroraPalette) : View(ctx) {
        private var target = 0f
        private var shown = 0f
        private var phase = 0f
        private val path = Path()
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = ctx.resources.displayMetrics.density * 2.2f
            if (Build.VERSION.SDK_INT >= 29) blendMode = BlendMode.PLUS
        }
        fun level(v: Float) { target = v }
        override fun onDraw(c: Canvas) {
            shown += (target - shown) * 0.25f
            phase += 0.10f + 0.28f * shown
            val w = width.toFloat(); val mid = height / 2f
            val n = 72
            for (k in 0 until 3) {
                path.reset()
                val amp = height * 0.44f * (0.08f + 0.92f * shown) * (1f - k * 0.24f)
                val freq = 1.5f + k * 0.6f
                for (i in 0..n) {
                    val f = i / n.toFloat()
                    val env = sin(PI * f).toFloat()
                    val y = mid + amp * env * env * sin((freq * 2 * PI * f + phase * (1f + k * 0.35f) + k * 1.4f)).toFloat()
                    if (i == 0) path.moveTo(0f, y) else path.lineTo(w * f, y)
                }
                p.color = palette.color(k, 230 - k * 45)
                c.drawPath(path, p)
            }
            if (visibility == VISIBLE) postInvalidateOnAnimation()
        }
    }

    /** The countdown line before something that can't be taken back. */
    private class Timer(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.WARN }
        private var from = 1f
        private var to = 1f
        private var startAt = 0L
        fun reset() { from = 1f; to = 1f; startAt = 0L }
        fun set(fraction: Float) { from = current(); to = fraction.coerceIn(0f, 1f); startAt = System.currentTimeMillis(); invalidate() }
        private fun current(): Float {
            val k = ((System.currentTimeMillis() - startAt) / 1000f).coerceIn(0f, 1f)
            return from + (to - from) * k
        }
        override fun onDraw(c: Canvas) {
            val f = current()
            val r = height / 2f
            c.drawRoundRect(RectF(0f, 0f, width * f, height.toFloat()), r, r, p)
            if (f != to) postInvalidateOnAnimation()
        }
    }
}
