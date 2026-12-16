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
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import ai.nexus.app.listen.Session
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Source
import ai.nexus.app.listen.Stage
import ai.nexus.app.ui.AuroraPalette
import ai.nexus.app.ui.Glyph
import ai.nexus.app.ui.Theme
import ai.nexus.app.ui.Theme.chip
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.gone
import ai.nexus.app.ui.Theme.label
import ai.nexus.app.ui.Theme.text
import ai.nexus.core.command.Cat
import kotlin.math.PI
import kotlin.math.sin

/**
 * The island under the status bar: black glass with a rim of moving aurora light. While you speak it shows your words,
 * a voice ribbon, and what Jarvis is about to do; while it works, the plan and each step; then the result, with Undo and
 * a couple of natural next steps.
 */
class CardView(ctx: Context, private val session: Session) : FrameLayout(ctx) {
    private val palette = AuroraPalette()
    private val dot = StatusDot(ctx, palette)
    private val label = ctx.label()
    private val tag = ctx.text(11f, Theme.TEXT_FAINT, Theme.bold).apply { letterSpacing = 0.06f }
    private val title = ctx.text(17.5f, Theme.TEXT, Theme.bold).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
    private val ribbon = Ribbon(ctx, palette)
    private val previewIcon = Glyph(ctx, "spark", Theme.ACCENT)
    private val previewText = ctx.text(14f, Theme.ACCENT, Theme.bold).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
    private val preview = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = Theme.rounded(Theme.withAlpha(Theme.ACCENT, 26), ctx.dp(14).toFloat(), ctx.dp(1), Theme.withAlpha(Theme.ACCENT, 60))
        setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(12), ctx.dp(8))
        addView(previewIcon, LinearLayout.LayoutParams(ctx.dp(18), ctx.dp(18)).apply { marginEnd = ctx.dp(8) })
        addView(previewText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    private val detail = ctx.text(13.5f, Theme.TEXT_DIM).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
    private val heard = ctx.text(13f, Theme.TEXT_FAINT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
    private val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL }
    private val options = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val timer = Timer(ctx)
    private val shimmer = Shimmer(ctx, palette)
    private var shown: SessionState? = null

    private val radius = ctx.dp(28).toFloat()
    private val rimWidth = ctx.dp(1.4f).toFloat()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = rimWidth }
    private val box = RectF()
    private val spin = Matrix()
    private var angle = 0f
    private var lastFrame = 0L

    init {
        setWillNotDraw(false)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(18), ctx.dp(14), ctx.dp(18), ctx.dp(15))
        }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(dot, LinearLayout.LayoutParams(ctx.dp(18), ctx.dp(18)).apply { marginEnd = ctx.dp(8) })
        top.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(tag)
        col.addView(top)
        col.addView(title, Theme.lp(t = ctx.dp(9)))
        col.addView(ribbon, Theme.lp(h = ctx.dp(30), t = ctx.dp(8)))
        col.addView(preview, Theme.lp(t = ctx.dp(10)))
        col.addView(detail, Theme.lp(t = ctx.dp(6)))
        col.addView(heard, Theme.lp(t = ctx.dp(7)))
        col.addView(options, Theme.lp(t = ctx.dp(10)))
        col.addView(chips, Theme.lp(t = ctx.dp(12)))
        addView(col)
        addView(timer, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(3), Gravity.BOTTOM).apply { setMargins(ctx.dp(22), 0, ctx.dp(22), ctx.dp(2)) })
        addView(shimmer, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(2), Gravity.BOTTOM).apply { setMargins(ctx.dp(30), 0, ctx.dp(30), ctx.dp(1)) })
        elevation = ctx.dp(16).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        clipToOutline = true
        setOnClickListener {
            when (session.state.stage) {
                Stage.LISTENING -> session.toggle(Source.BUBBLE)
                Stage.RESULT -> session.dismiss()
                else -> {}
            }
        }
    }

    fun level(v: Float) = ribbon.level(v)

    // ---------------------------------------------------------------- arriving and leaving

    /** Drops in from under the status bar with a little spring. */
    fun enter() {
        animate().cancel()
        pivotX = width / 2f; pivotY = 0f
        alpha = 0f; scaleX = 0.9f; scaleY = 0.9f; translationY = -context.dp(12).toFloat()
        animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(340).setInterpolator(OvershootInterpolator(1.15f)).start()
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
        val col = when (s.stage) {
            Stage.RESULT -> if (s.ok) Theme.GOOD else Theme.BAD
            Stage.CONFIRM, Stage.CHOOSE -> Theme.WARN
            else -> Theme.ACCENT
        }
        dot.stage = s.stage; dot.ok = s.ok
        label.setTextColor(if (s.stage == Stage.RESULT || s.stage == Stage.CONFIRM || s.stage == Stage.CHOOSE) col else Theme.TEXT_DIM)
        label.text = when (s.stage) {
            Stage.LISTENING -> if (s.earbuds) "Listening · earbuds" else "Listening"
            Stage.WORKING -> "Working"
            Stage.CONFIRM -> "Going ahead in ${s.countdown}"
            Stage.CHOOSE -> "Which one?"
            Stage.RESULT -> if (s.ok) (if (s.answer) "Answer" else "Done") else "Couldn't do it"
            Stage.IDLE -> ""
        }
        tag.text = if (s.stage == Stage.WORKING && s.background) "IN THE BACKGROUND" else null
        tag.gone(tag.text.isNullOrBlank())
        ribbon.gone(s.stage != Stage.LISTENING)
        shimmer.gone(s.stage != Stage.WORKING)

        when (s.stage) {
            Stage.LISTENING -> {
                val words = s.heard.isNotBlank()
                title.text = if (words) s.heard else "Speak now"
                title.setTextColor(if (words) Theme.TEXT else Theme.TEXT_DIM)
                detail.text = if (words) null else if (s.handsFree) "Say it, then pause." else "Tap the bubble again when you're done."
                heard.text = null
            }
            Stage.WORKING -> {
                title.text = s.title; title.setTextColor(Theme.TEXT)
                detail.text = s.detail
                heard.text = if (s.heard.isNotBlank()) "“${s.heard}”" else null
            }
            else -> {
                title.text = s.title; title.setTextColor(Theme.TEXT)
                detail.text = s.detail
                heard.text = if (s.heard.isNotBlank() && s.stage == Stage.RESULT) "“${s.heard}”" else null
            }
        }
        detail.gone(detail.text.isNullOrBlank())
        heard.gone(heard.text.isNullOrBlank())

        // What Jarvis will do, read live from your words.
        val line = if (s.stage == Stage.LISTENING) s.preview else null
        if (line != null) {
            if (previewText.text?.toString() != line) {
                previewText.text = line
                preview.alpha = 0.35f; preview.translationY = context.dp(3).toFloat()
                preview.animate().alpha(1f).translationY(0f).setDuration(170).start()
            }
            previewIcon.kind = glyphFor(s.cat)
            previewIcon.invalidate()
        }
        preview.gone(line == null)

        // A new stage arrives with a soft rise.
        if (prev != null && prev.stage != s.stage) {
            title.alpha = 0.3f; title.translationY = context.dp(5).toFloat()
            title.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
        }

        // Choices.
        if (prev?.options != s.options || prev.stage != s.stage) {
            options.removeAllViews()
            if (s.stage == Stage.CHOOSE) s.options.forEachIndexed { i, o ->
                options.addView(context.chip(o, color = Theme.TEXT) { session.answerChoice(i) }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL },
                    Theme.lp(b = context.dp(6)))
            }
        }
        options.gone(s.stage != Stage.CHOOSE)

        // Buttons, and after a result a couple of natural next steps.
        if (prev?.stage != s.stage || prev.canUndo != s.canUndo || prev.followUps != s.followUps) {
            chips.removeAllViews()
            fun add(v: TextView) = chips.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(8) })
            when (s.stage) {
                Stage.LISTENING -> { add(context.chip("Cancel", color = Theme.TEXT_DIM) { session.cancel() }); add(context.chip("Done", filled = true) { session.toggle(Source.BUBBLE) }) }
                Stage.WORKING -> add(context.chip("Stop", color = Theme.TEXT_DIM) { session.cancel() })
                Stage.CONFIRM -> { add(context.chip("Cancel", color = Theme.BAD) { session.answerConfirm(false) }); add(context.chip("Do it now", filled = true, color = Theme.WARN) { session.answerConfirm(true) }) }
                Stage.CHOOSE -> add(context.chip("Cancel", color = Theme.TEXT_DIM) { session.answerChoice(null) })
                Stage.RESULT -> {
                    s.followUps.forEach { f -> add(context.chip(f.replaceFirstChar { it.uppercaseChar() }, color = Theme.TEXT) { session.runText(f, Source.BUBBLE) }) }
                    if (s.canUndo) add(context.chip("Undo", color = Theme.ACCENT) { session.undo() })
                }
                Stage.IDLE -> {}
            }
            // Next steps fade in one after another.
            if (s.stage == Stage.RESULT) for (i in 0 until chips.childCount) chips.getChildAt(i).apply {
                alpha = 0f; translationY = context.dp(6).toFloat()
                animate().alpha(1f).translationY(0f).setStartDelay(120L + 70L * i).setDuration(220).start()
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

    private fun glyphFor(c: Cat?): String = when (c) {
        Cat.APPS -> "grid"; Cat.SCREEN -> "cursor"; Cat.CALLS -> "phone"; Cat.MESSAGES -> "chat"; Cat.MEDIA -> "music"
        Cat.CAMERA -> "camera"; Cat.SETTINGS -> "toggle"; Cat.CLOCK -> "alarm"; Cat.MAPS -> "pin"; Cat.WEB -> "search"
        Cat.TOOLS -> "note"; Cat.INFO -> "info"; Cat.META, null -> "spark"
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

    /** A sliver of light sliding along the bottom edge while Jarvis works. */
    private class Shimmer(ctx: Context, private val palette: AuroraPalette) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val t = (SystemClock.uptimeMillis() % 1300) / 1300f
            val x = -w * 0.4f + w * 1.8f * t
            p.shader = LinearGradient(x - w * 0.35f, 0f, x + w * 0.35f, 0f, intArrayOf(0, palette.color(1, 230), palette.color(2, 255), palette.color(0, 230), 0), null, Shader.TileMode.CLAMP)
            c.drawRoundRect(0f, 0f, w, height.toFloat(), height / 2f, height / 2f, p)
            if (visibility == VISIBLE) postInvalidateOnAnimation()
        }
    }

    /** The countdown line before a message or call goes out. */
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
