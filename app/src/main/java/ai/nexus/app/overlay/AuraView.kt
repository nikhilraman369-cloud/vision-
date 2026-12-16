package ai.nexus.app.overlay

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.Build
import android.os.SystemClock
import android.view.View
import ai.nexus.app.listen.Stage
import ai.nexus.app.ui.AuroraPalette
import ai.nexus.app.ui.EDGE_SHADER

/**
 * The screen-edge glow. Summon Jarvis and the whole display lights up along its rounded edge: a ribbon of aurora that
 * swells with your voice, flows faster while Jarvis works (also over the still picture of background work), breathes
 * amber when it needs you, then flashes green or red and fades away. Never touchable.
 */
class AuraView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density

    var stage: Stage = Stage.IDLE
        set(v) {
            val was = field
            field = v
            if (v == Stage.RESULT && was != Stage.RESULT) flash = 1f
            if (v != Stage.IDLE) { visibility = VISIBLE; postInvalidateOnAnimation() }
        }
    var ok = true
    /** The display's corner radius in pixels, so the ribbon hugs the glass. */
    var corner = 36f * d

    /** Called once the glow has fully faded, so the window can be hidden. */
    var onFaded: (() -> Unit)? = null

    private var level = 0f
    private var shownLevel = 0f
    fun level(v: Float) { level = v }

    private var glow = 0f
    private var flash = 0f
    private var speed = 1f
    private var clock = 0f
    private var last = 0L
    private val palette = AuroraPalette()

    private val shader: Any? = if (Build.VERSION.SDK_INT >= 33) runCatching { android.graphics.RuntimeShader(EDGE_SHADER) }.getOrNull() else null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloom = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()
    private val rot = Matrix()

    init {
        visibility = GONE
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun target(): Float = when (stage) {
        Stage.LISTENING -> 0.58f + 0.42f * shownLevel
        Stage.WORKING -> 0.78f
        Stage.CONFIRM, Stage.CHOOSE -> 0.62f + 0.12f * kotlin.math.sin(clock * 3.2f)
        Stage.RESULT -> flash
        Stage.IDLE -> 0f
    }

    override fun onDraw(c: Canvas) {
        val ms = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0.016f else ((ms - last) / 1000f).coerceIn(0f, 0.05f)
        last = ms
        shownLevel += (level - shownLevel) * 0.22f
        if (stage == Stage.RESULT) flash = (flash - dt / 1.25f).coerceAtLeast(0f)
        val goal = target()
        // Rises quickly, fades gently.
        glow += (goal - glow) * (if (goal > glow) 0.18f else 0.075f)
        val wantSpeed = when (stage) { Stage.WORKING -> 2.6f; Stage.LISTENING -> 1f + 0.8f * shownLevel; Stage.RESULT -> 1.6f; else -> 1f }
        speed += (wantSpeed - speed) * 0.05f
        clock += dt * speed
        palette.step(stage, ok, 0.09f)

        if (glow > 0.004f && !drawShader(c)) drawCanvas(c)

        if (goal > 0.004f || glow > 0.004f) postInvalidateOnAnimation()
        else { glow = 0f; last = 0L; post { if (glow == 0f && target() <= 0.004f) { visibility = GONE; onFaded?.invoke() } } }
    }

    /** Android 13+: the ribbon is shaded on the GPU, pixel by pixel, only in four thin strips along the edges. */
    private fun drawShader(c: Canvas): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated) return false
        val sh = shader as? android.graphics.RuntimeShader ?: return false
        return runCatching {
            val w = width.toFloat(); val h = height.toFloat()
            val width = 26f * d
            val p = palette.rgb
            sh.setFloatUniform("uRes", w, h)
            sh.setFloatUniform("uTime", clock)
            sh.setFloatUniform("uGlow", glow.coerceIn(0f, 1f))
            sh.setFloatUniform("uWidth", width)
            sh.setFloatUniform("uRadius", corner)
            sh.setFloatUniform("uLevel", if (stage == Stage.LISTENING) shownLevel.coerceIn(0f, 1f) else 0.15f)
            sh.setFloatUniform("uSpeed", 1f)
            sh.setFloatUniform("uA", p[0], p[1], p[2])
            sh.setFloatUniform("uB", p[3], p[4], p[5])
            sh.setFloatUniform("uC", p[6], p[7], p[8])
            paint.shader = sh
            val band = width * 3.4f + corner * 0.32f
            c.drawRect(0f, 0f, w, band, paint)
            c.drawRect(0f, h - band, w, h, paint)
            c.drawRect(0f, band, band, h - band, paint)
            c.drawRect(w - band, band, w, h - band, paint)
            true
        }.getOrDefault(false)
    }

    /** Older phones: a blurred, rotating gradient stroke plus a crisp line, close to the GPU look. */
    private fun drawCanvas(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val a = palette.color(0); val b = palette.color(1); val cc = palette.color(2)
        val sweep = SweepGradient(w / 2, h / 2, intArrayOf(a, b, cc, b, a), null)
        rot.setRotate(clock * 60f, w / 2, h / 2)
        sweep.setLocalMatrix(rot)
        val g = glow.coerceIn(0f, 1f)
        val lv = if (stage == Stage.LISTENING) shownLevel else 0.15f
        bloom.shader = sweep
        bloom.strokeWidth = (20f + 14f * lv) * d
        bloom.maskFilter = BlurMaskFilter((14f + 8f * lv) * d, BlurMaskFilter.Blur.NORMAL)
        bloom.alpha = (190 * g).toInt()
        box.set(0f, 0f, w, h)
        c.drawRoundRect(box, corner, corner, bloom)
        line.shader = sweep
        line.strokeWidth = 3.2f * d
        line.alpha = (255 * g).toInt()
        box.inset(1.2f * d, 1.2f * d)
        c.drawRoundRect(box, corner, corner, line)
    }
}
