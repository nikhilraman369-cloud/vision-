package ai.nexus.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import kotlin.random.Random

/**
 * A line that types example commands one after another, as if someone were trying them out: Try “turn on wifi”.
 * Every phrase comes from the phrasebook, so each one really works. It only runs while it's on screen.
 */
class Typewriter(ctx: Context) : TextView(ctx) {
    var phrases: List<String> = emptyList()
        set(v) { field = v; i = 0; shown = 0; mode = TYPING; render() }
    /** The phrase being typed now. */
    val current: String? get() = phrases.getOrNull(i)

    private var i = 0
    private var shown = 0
    private var mode = TYPING
    private var beat = 0
    private var running = false
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            step()
            postDelayed(this, delay())
        }
    }

    init {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Theme.regular
        includeFontPadding = false
        isSingleLine = true
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.START
    }

    fun start() {
        if (running || phrases.isEmpty()) return
        running = true
        removeCallbacks(tick)
        postDelayed(tick, 500)
    }

    fun stop() { running = false; removeCallbacks(tick) }

    private fun step() {
        val p = current ?: return
        when (mode) {
            TYPING -> if (++shown >= p.length) { shown = p.length; mode = HOLDING; beat = 0 }
            HOLDING -> if (++beat >= 7) mode = ERASING
            else -> { shown = (shown - 3).coerceAtLeast(0); if (shown == 0) { mode = TYPING; i = (i + 1) % phrases.size } }
        }
        render()
    }

    /** Typing has a little human unevenness; erasing is quick. */
    private fun delay(): Long = when (mode) { TYPING -> 34L + Random.nextLong(0, 48); HOLDING -> 320L; else -> 20L }

    private fun render() {
        val p = current ?: run { text = ""; return }
        val sb = SpannableStringBuilder()
        fun add(s: String, color: Int) { val st = sb.length; sb.append(s); sb.setSpan(ForegroundColorSpan(color), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        add("Try  ", Theme.TEXT_FAINT)
        add("“" + p.take(shown) + (if (mode == HOLDING) "”" else ""), Theme.TEXT_DIM)
        // The caret blinks while the phrase rests; a clear caret still takes its space, so nothing shifts.
        add("|", if (mode == HOLDING && beat % 2 == 1) 0 else Theme.ACCENT)
        text = sb
    }

    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }

    private companion object { const val TYPING = 0; const val HOLDING = 1; const val ERASING = 2 }
}

/**
 * The last seven days as thin bars: today in the accent, the days before in a quiet gray, a day letter under each.
 * Touch and slide along it to read any day ([onRead] gets the day, or null when let go); the content description
 * carries every value for screen readers.
 */
class WeekBars(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    var values: IntArray = IntArray(7); set(v) { field = v; invalidate() }
    var letters: List<String> = List(7) { "" }; set(v) { field = v; invalidate() }
    var onRead: ((Int?) -> Unit)? = null
    private var focus: Int? = null

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 10f * d; typeface = Theme.bold }
    private val box = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val base = h - 16f * d
        val top = 3f * d
        val col = w / 7f
        val bw = minOf(8f * d, col - 4f * d)
        val r = minOf(4f * d, bw / 2f)
        val max = maxOf(values.maxOrNull() ?: 0, 1)
        // A hairline baseline gives empty days their place.
        bar.color = Theme.LINE
        c.drawRect(0f, base, w, base + d, bar)
        for (k in 0 until 7) {
            val cx = col * k + col / 2f
            val v = values.getOrElse(k) { 0 }
            if (v > 0) {
                val hh = maxOf((base - top) * v / max, 2f * d)
                bar.color = when { focus == k -> Theme.TEXT; k == 6 -> Theme.ACCENT; else -> QUIET }
                // Rounded at the value's end, square on the baseline.
                box.set(cx - bw / 2f, base - hh, cx + bw / 2f, base)
                c.drawRoundRect(box, r, r, bar)
                c.drawRect(cx - bw / 2f, base - minOf(r, hh), cx + bw / 2f, base, bar)
            }
            txt.color = if (focus == k || (focus == null && k == 6)) Theme.TEXT else Theme.TEXT_FAINT
            c.drawText(letters.getOrElse(k) { "" }, cx, h - 3f * d, txt)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val k = (e.x / (width / 7f)).toInt().coerceIn(0, 6)
                if (k != focus) { focus = k; onRead?.invoke(k); invalidate() }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                focus = null; onRead?.invoke(null); invalidate()
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    private companion object {
        /** The de-emphasis gray for the other days: quiet, but still 3:1 against the tile. */
        const val QUIET = 0xFF646468.toInt()
    }
}

/** The timeline's spine: a hairline through your recent commands with a glowing dot on each (green done, red not). */
class Rail(ctx: Context, private val first: Boolean, private val last: Boolean, private val color: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val x = width / 2f
        val y = 21f * d
        val r = 3.5f * d
        val half = 0.75f * d
        p.color = 0x26FFFFFF
        if (!first) c.drawRect(x - half, 0f, x + half, y - r - 4f * d, p)
        if (!last) c.drawRect(x - half, y + r + 4f * d, x + half, height.toFloat(), p)
        p.color = Theme.withAlpha(color, 44); c.drawCircle(x, y, r * 2.1f, p)
        p.color = color; c.drawCircle(x, y, r, p)
    }
}
