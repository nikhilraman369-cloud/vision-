package ai.nexus.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import ai.nexus.app.listen.Progress
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.StepView
import ai.nexus.app.ui.Theme.dp
import ai.nexus.app.ui.Theme.gone
import ai.nexus.app.ui.Theme.text
import ai.nexus.core.command.Cat

fun glyphFor(c: Cat): String = when (c) {
    Cat.APPS -> "grid"; Cat.SCREEN -> "cursor"; Cat.CALLS -> "phone"; Cat.MESSAGES -> "chat"; Cat.MEDIA -> "music"
    Cat.CAMERA -> "camera"; Cat.SETTINGS -> "toggle"; Cat.CLOCK -> "alarm"; Cat.MAPS -> "pin"; Cat.WEB -> "search"
    Cat.TOOLS -> "note"; Cat.INFO -> "info"; Cat.META -> "spark"
}

private fun lightOf(p: Progress): Int = when (p) {
    Progress.HEARD -> Theme.TEXT
    Progress.READY, Progress.RUNNING -> Theme.AURORA_B
    Progress.DONE -> Theme.GOOD
    Progress.FAILED -> Theme.BAD
    Progress.OFF -> Theme.TEXT_FAINT
}

/** What you said, each step's words lit by how far that step is; the end of it when it is long. */
fun litWords(s: SessionState, most: Int = 120): CharSequence {
    val all = s.heard
    val cut = if (all.length <= most) 0 else (all.indexOf(' ', all.length - most) + 1).coerceAtLeast(0)
    val out = SpannableStringBuilder()
    if (cut > 0) out.append("… ")
    val shift = out.length - cut
    out.append(all, cut, all.length)
    for (v in s.steps) {
        val a = (v.start + shift).coerceIn(0, out.length)
        val b = (v.end + shift).coerceIn(a, out.length)
        if (a == b) continue
        out.setSpan(ForegroundColorSpan(lightOf(v.progress)), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (v.progress == Progress.OFF) out.setSpan(StrikethroughSpan(), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return out
}

/** One line per step: what it is, and a mark that turns from a ring into a check. The rows are reused, so showing one more word costs nothing. */
class StepsView(ctx: Context, private val most: Int = 5) : LinearLayout(ctx) {
    private class Row(ctx: Context) : LinearLayout(ctx) {
        val icon = Glyph(ctx, "spark", Theme.TEXT_DIM)
        val title = ctx.text(14.5f, Theme.TEXT, Theme.bold).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        val note = ctx.text(13f, Theme.TEXT_DIM).apply { maxLines = 8; ellipsize = TextUtils.TruncateAt.END }
        val mark = Mark(ctx)
        init {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ctx.dp(5), 0, ctx.dp(5))
            addView(icon, LayoutParams(ctx.dp(17), ctx.dp(17)).apply { marginEnd = ctx.dp(10) })
            addView(LinearLayout(ctx).apply { orientation = VERTICAL; addView(title); addView(note, Theme.lp(t = ctx.dp(3))) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(mark, LayoutParams(ctx.dp(18), ctx.dp(18)).apply { marginStart = ctx.dp(10) })
        }

        fun show(v: StepView) {
            val c = lightOf(v.progress)
            if (title.text.toString() != v.title) title.text = v.title
            title.setTextColor(if (v.progress == Progress.OFF) Theme.TEXT_FAINT else Theme.TEXT)
            title.paintFlags = if (v.progress == Progress.OFF) title.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG else title.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            note.text = v.note
            // An answer is what you came for: it is the big line, the question the small one.
            val answer = v.note != null && v.progress == Progress.DONE
            note.textSize = if (answer) 18f else 13f
            title.textSize = if (answer) 13f else 14.5f
            note.setTextColor(if (v.progress == Progress.FAILED) Theme.BAD else if (answer) Theme.TEXT else Theme.TEXT_DIM)
            if (answer) title.setTextColor(Theme.TEXT_DIM)
            note.gone(v.note.isNullOrBlank())
            icon.kind = glyphFor(v.cat)
            icon.color = if (v.progress == Progress.HEARD) Theme.TEXT_DIM else c
            mark.progress = v.progress
        }
    }

    private val rows = ArrayList<Row>()

    init { orientation = VERTICAL }

    fun show(steps: List<StepView>) {
        val list = steps.takeLast(most)
        while (rows.size < list.size) rows += Row(context).also { addView(it, Theme.lp()) }
        rows.forEachIndexed { i, r -> r.gone(i >= list.size); if (i < list.size) r.show(list[i]) }
        gone(list.isEmpty())
    }
}

/** How far a step is: a faint ring, a turning arc, a check, a cross or a dash. */
private class Mark(ctx: Context) : View(ctx) {
    var progress = Progress.HEARD; set(v) { if (field != v) { field = v; invalidate() } }
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 2f * d }
    private val path = Path()
    private val box = RectF()

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = width * 0.36f
        p.color = lightOf(progress)
        when (progress) {
            Progress.HEARD, Progress.READY -> { p.alpha = 90; c.drawCircle(cx, cy, r, p) }
            Progress.RUNNING -> {
                p.alpha = 50; c.drawCircle(cx, cy, r, p)
                p.alpha = 255
                box.set(cx - r, cy - r, cx + r, cy + r)
                c.drawArc(box, (SystemClock.uptimeMillis() % 800) * 0.45f, 100f, false, p)
                postInvalidateOnAnimation()
            }
            Progress.DONE -> { path.reset(); path.moveTo(cx - r, cy); path.lineTo(cx - r * 0.25f, cy + r * 0.7f); path.lineTo(cx + r, cy - r * 0.65f); c.drawPath(path, p) }
            Progress.FAILED -> { val k = r * 0.75f; c.drawLine(cx - k, cy - k, cx + k, cy + k, p); c.drawLine(cx + k, cy - k, cx - k, cy + k, p) }
            Progress.OFF -> c.drawLine(cx - r * 0.7f, cy, cx + r * 0.7f, cy, p)
        }
    }
}
