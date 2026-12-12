package ai.nexus.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import ai.nexus.app.listen.Session
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Stage
import ai.nexus.app.ui.Theme
import ai.nexus.app.ui.Theme.chip
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.gone
import ai.nexus.app.ui.Theme.label
import ai.nexus.app.ui.Theme.text
import kotlin.math.sin

/** The glass card under the status bar: your words as you speak, what Jarvis is doing, and the result. */
class CardView(ctx: Context, private val session: Session) : FrameLayout(ctx) {
    private val dot = Dot(ctx)
    private val label = ctx.label()
    private val bars = Bars(ctx)
    private val title = ctx.text(17f, Theme.TEXT, Theme.bold).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
    private val detail = ctx.text(13.5f, Theme.TEXT_DIM).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
    private val heard = ctx.text(13f, Theme.TEXT_FAINT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
    private val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
    private val options = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val timer = Timer(ctx)
    private var shown: SessionState? = null

    init {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(18), ctx.dp(14), ctx.dp(18), ctx.dp(14))
        }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(dot, LinearLayout.LayoutParams(ctx.dp(8), ctx.dp(8)).apply { marginEnd = ctx.dp(8) })
        top.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(bars, LinearLayout.LayoutParams(ctx.dp(34), ctx.dp(16)))
        box.addView(top)
        box.addView(title, Theme.lp(t = ctx.dp(9)))
        box.addView(detail, Theme.lp(t = ctx.dp(5)))
        box.addView(heard, Theme.lp(t = ctx.dp(7)))
        box.addView(options, Theme.lp(t = ctx.dp(10)))
        box.addView(chips, Theme.lp(t = ctx.dp(12)))
        addView(box)
        addView(timer, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(3), Gravity.BOTTOM).apply { setMargins(ctx.dp(20), 0, ctx.dp(20), ctx.dp(1)) })
        background = Theme.rounded(Theme.CARD_GLASS, ctx.dp(24).toFloat(), ctx.dp(1), 0x2E3DDCFF)
        elevation = ctx.dp(14).toFloat()
        clipToOutline = true
        setOnClickListener {
            when (session.state.stage) {
                Stage.LISTENING -> session.toggle(ai.nexus.app.listen.Source.BUBBLE)
                Stage.RESULT -> session.dismiss()
                else -> {}
            }
        }
    }

    fun level(v: Float) = bars.level(v)

    fun render(s: SessionState) {
        val prev = shown
        shown = s
        val col = when (s.stage) {
            Stage.RESULT -> if (s.ok) Theme.GOOD else Theme.BAD
            Stage.CONFIRM, Stage.CHOOSE -> Theme.WARN
            else -> Theme.ACCENT
        }
        dot.color = col
        dot.pulse = s.stage == Stage.LISTENING || s.stage == Stage.WORKING
        bars.gone(s.stage != Stage.LISTENING)
        label.setTextColor(if (s.stage == Stage.RESULT) col else Theme.TEXT_DIM)
        label.text = when (s.stage) {
            Stage.LISTENING -> if (s.earbuds) "Listening · earbuds" else "Listening"
            Stage.WORKING -> "Working"
            Stage.CONFIRM -> "Going ahead in ${s.countdown}"
            Stage.CHOOSE -> "Which one?"
            Stage.RESULT -> if (s.ok) (if (s.answer) "Answer" else "Done") else "Couldn't do it"
            Stage.IDLE -> ""
        }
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
                detail.text = null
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

        // Choices.
        if (prev?.options != s.options || prev.stage != s.stage) {
            options.removeAllViews()
            if (s.stage == Stage.CHOOSE) s.options.forEachIndexed { i, o ->
                options.addView(context.chip(o, color = Theme.TEXT) { session.answerChoice(i) }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL },
                    Theme.lp(b = context.dp(6)))
            }
        }
        options.gone(s.stage != Stage.CHOOSE)

        // Buttons.
        if (prev?.stage != s.stage || prev.canUndo != s.canUndo) {
            chips.removeAllViews()
            fun add(v: TextView) = chips.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(8) })
            when (s.stage) {
                Stage.LISTENING -> { add(context.chip("Cancel", color = Theme.TEXT_DIM) { session.cancel() }); add(context.chip("Done", filled = true) { session.toggle(ai.nexus.app.listen.Source.BUBBLE) }) }
                Stage.WORKING -> add(context.chip("Stop", color = Theme.TEXT_DIM) { session.cancel() })
                Stage.CONFIRM -> { add(context.chip("Cancel", color = Theme.BAD) { session.answerConfirm(false) }); add(context.chip("Do it now", filled = true) { session.answerConfirm(true) }) }
                Stage.CHOOSE -> add(context.chip("Cancel", color = Theme.TEXT_DIM) { session.answerChoice(null) })
                Stage.RESULT -> if (s.canUndo) add(context.chip("Undo", color = Theme.ACCENT) { session.undo() })
                Stage.IDLE -> {}
            }
        }
        chips.gone(chips.childCount == 0)
        timer.gone(s.stage != Stage.CONFIRM)
        if (s.stage == Stage.CONFIRM && s.countdownTotal > 0) {
            if (prev?.stage != Stage.CONFIRM) timer.reset()
            timer.set((s.countdown - 1f) / s.countdownTotal)
        }
    }

    /** A small status light. */
    private class Dot(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var color = Theme.ACCENT; set(v) { field = v; invalidate() }
        var pulse = false; set(v) { field = v; invalidate() }
        override fun onDraw(c: Canvas) {
            val t = (System.currentTimeMillis() % 1200) / 1200f
            p.color = color
            p.alpha = if (pulse) (140 + 115 * sin(t * 2 * Math.PI)).toInt().coerceIn(60, 255) else 255
            c.drawCircle(width / 2f, height / 2f, width / 2f, p)
            if (pulse) postInvalidateOnAnimation()
        }
    }

    /** Live voice level. */
    private class Bars(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.ACCENT; strokeCap = Paint.Cap.ROUND }
        private var target = 0f
        private var shown = 0f
        fun level(v: Float) { target = v }
        override fun onDraw(c: Canvas) {
            shown += (target - shown) * 0.3f
            val n = 5
            val gap = width / n.toFloat()
            p.strokeWidth = gap * 0.45f
            val t = System.currentTimeMillis() / 160.0
            for (i in 0 until n) {
                val wave = 0.4f + 0.6f * ((sin(t + i * 1.1) + 1) / 2).toFloat()
                val hh = (height / 2f) * (0.18f + 0.82f * shown * wave)
                val x = gap * (i + 0.5f)
                c.drawLine(x, height / 2f - hh, x, height / 2f + hh, p)
            }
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
