package ai.nexus.app.overlay

import ai.nexus.app.sys
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import ai.nexus.app.JarvisApp
import ai.nexus.app.listen.SessionState
import ai.nexus.app.listen.Source
import ai.nexus.app.listen.Stage
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.ui.MainActivity
import ai.nexus.app.ui.Theme
import ai.nexus.core.screen.Bounds
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * The screen-edge glow, the bubble, the card and the tap numbers, drawn above every app and the lock screen
 * (accessibility overlay). During Jarvis's own taps and swipes they let touches through; the glow never takes touches.
 */
class Overlay(private val service: JarvisAccessibility) {
    private val main = Handler(Looper.getMainLooper())
    private val app = JarvisApp.get(service)
    private val wm = service.sys<WindowManager>()
    private val d = service.resources.displayMetrics.density

    private val bubble = BubbleView(service)
    private val card = CardView(service, app.session)
    private val numbers = NumbersView(service)
    private val aura = AuraView(service)
    private var auraAdded = false
    private var bubbleAdded = false
    private var cardAdded = false
    private var numbersAdded = false
    private var through = 0
    private var keyboardTop: Int? = null
    private val unsubscribe = ArrayList<() -> Unit>()

    private val bubbleLp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
    private val cardLp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    }
    /** Edge to edge, over the status and navigation bars too. */
    private val auraLp = params(1, 1).apply {
        gravity = Gravity.TOP or Gravity.START
        flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }
    private val numbersLp = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT).apply {
        gravity = Gravity.TOP or Gravity.START
        flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    // ---------------------------------------------------------------- lifecycle

    fun start() {
        // The glow goes in first, so the bubble and the card always sit above it.
        aura.corner = screenCorner()
        sizeAura()
        runCatching { wm.addView(aura, auraLp); auraAdded = true }
        unsubscribe += app.session.observe { render(it) }
        unsubscribe += app.session.observeLevel { v -> main.post { bubble.level(v); card.level(v); aura.level(v) } }
        unsubscribe += app.prefs.onChange { main.post { refreshBubble() } }
        unsubscribe += app.pocket.observe { main.post { refreshTouch() } }
        bubble.setOnTouchListener(Drag())
        bubble.onMorphEnd = { grown -> if (!grown) { sizeBubble(); refreshBubble() } }
        refreshBubble()
    }

    fun stop() {
        unsubscribe.forEach { it() }; unsubscribe.clear()
        listOf(bubble to bubbleAdded, card to cardAdded, numbers to numbersAdded, aura to auraAdded).forEach { (v, added) -> if (added) runCatching { wm.removeViewImmediate(v) } }
        bubbleAdded = false; cardAdded = false; numbersAdded = false; auraAdded = false
    }

    // ---------------------------------------------------------------- what the session shows

    private var stage = Stage.IDLE

    private fun render(s: SessionState) {
        val wasIdle = stage == Stage.IDLE
        stage = s.stage
        bubble.ok = s.ok
        bubble.countdown = if (s.stage == Stage.CONFIRM && s.countdownTotal > 0) s.countdown.toFloat() / s.countdownTotal else 0f
        if (wasIdle && s.stage != Stage.IDLE) sizeBubble()
        bubble.stage = s.stage
        refreshBubble()
        aura.ok = s.ok
        aura.stage = if (app.prefs.aura) s.stage else Stage.IDLE
        // Jarvis's own screen shows the same thing, so the card waits until you leave it (or Jarvis steps aside).
        if (s.stage == Stage.IDLE || app.session.screenInFront) { hideCard(); return }
        card.render(s)
        showCard()
    }

    private fun showCard() {
        val w = (service.resources.displayMetrics.widthPixels - 24 * d).toInt().coerceAtMost((520 * d).toInt())
        cardLp.width = w
        cardLp.y = statusBar() + (6 * d).toInt()
        applyTouch(cardLp)
        if (!cardAdded) {
            runCatching { wm.addView(card, cardLp); cardAdded = true }
            if (cardAdded) card.enter()
        } else {
            if (cardLeaving) { cardLeaving = false; card.enter() }
            runCatching { wm.updateViewLayout(card, cardLp) }
        }
    }

    private var cardLeaving = false

    /** The card lifts away, then its window goes. */
    private fun hideCard() {
        if (!cardAdded || cardLeaving) return
        cardLeaving = true
        card.exit {
            if (!cardLeaving) return@exit
            cardLeaving = false
            if (cardAdded) runCatching { wm.removeView(card) }
            cardAdded = false
        }
    }

    /** The display's corner radius, so the glow follows the glass. */
    private fun screenCorner(): Float = runCatching {
        if (Build.VERSION.SDK_INT >= 31) service.sys<android.hardware.display.DisplayManager>().getDisplay(android.view.Display.DEFAULT_DISPLAY)
            ?.getRoundedCorner(android.view.RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() else null
    }.getOrNull()?.takeIf { it > 0f } ?: (36 * d)

    private fun screenBounds(): android.graphics.Rect = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds
        else android.graphics.Rect(0, 0, service.resources.displayMetrics.widthPixels, service.resources.displayMetrics.heightPixels)

    private fun sizeAura() {
        val b = screenBounds()
        auraLp.width = b.width(); auraLp.height = b.height()
    }

    private fun statusBar(): Int {
        val id = service.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) service.resources.getDimensionPixelSize(id) else (24 * d).toInt()
    }

    // ---------------------------------------------------------------- the bubble

    private fun sizeScale() = when (app.prefs.bubbleSize) { 0 -> 0.85f; 2 -> 1.2f; else -> 1f }

    /** Window size: small while resting so it never covers the app; roomy while working. */
    private fun sizeBubble() {
        val k = sizeScale()
        val active = stage != Stage.IDLE || bubble.grow > 0.02f
        val (w, h) = if (active) (96 * d * k) to (96 * d * k) else when (app.prefs.bubbleRest) {
            0 -> (22 * d * k) to (66 * d * k)
            1 -> (36 * d * k) to (40 * d * k)
            else -> (52 * d * k) to (52 * d * k)
        }
        bubbleLp.width = w.toInt(); bubbleLp.height = h.toInt()
        place()
        if (bubbleAdded) runCatching { wm.updateViewLayout(bubble, bubbleLp) }
    }

    private fun place() {
        val side = app.prefs.bubbleSide
        bubbleLp.gravity = Gravity.TOP or (if (side == 1) Gravity.END else Gravity.START)
        if (!dragging) bubbleLp.x = 0
        val screenH = service.resources.displayMetrics.heightPixels
        var y = (app.prefs.bubbleY * screenH - bubbleLp.height / 2f).toInt()
        keyboardTop?.let { kt -> if (y + bubbleLp.height > kt) y = kt - bubbleLp.height - (8 * d).toInt() }
        bubbleLp.y = y.coerceIn(statusBar(), (screenH - bubbleLp.height).coerceAtLeast(statusBar()))
        bubble.side = side
    }

    private fun refreshBubble() {
        bubble.rest = app.prefs.bubbleRest
        bubble.scale = sizeScale()
        val want = app.prefs.bubble || stage != Stage.IDLE
        if (want && !bubbleAdded) {
            sizeBubble(); applyTouch(bubbleLp)
            runCatching { wm.addView(bubble, bubbleLp); bubbleAdded = true }
        } else if (!want && bubbleAdded && bubble.grow < 0.02f) {
            runCatching { wm.removeView(bubble) }; bubbleAdded = false
        } else if (bubbleAdded && !dragging) {
            sizeBubble()
        }
    }

    /** The screen turned or changed size: put the bubble and the card back in place. */
    fun onConfig() {
        main.post {
            if (bubbleAdded && !dragging) sizeBubble()
            if (cardAdded) showCard()
            if (auraAdded) { sizeAura(); runCatching { wm.updateViewLayout(aura, auraLp) } }
        }
    }

    /** The keyboard's top edge (or null), so the bubble moves above it. */
    fun keyboard(top: Int?) {
        if (top == keyboardTop) return
        keyboardTop = top
        main.post { if (bubbleAdded && !dragging) { place(); runCatching { wm.updateViewLayout(bubble, bubbleLp) } } }
    }

    private var dragging = false

    private inner class Drag : View.OnTouchListener {
        private var downX = 0f; private var downY = 0f; private var startY = 0; private var moved = false; private var held = false
        private val slop = ViewConfiguration.get(service).scaledTouchSlop
        private val longPress = Runnable { if (!moved) { held = true; dragging = false; openApp() } }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startY = bubbleLp.y; moved = false; held = false
                    main.postDelayed(longPress, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && !held && (abs(dx) > slop * 1.5f || abs(dy) > slop * 1.5f)) { moved = true; dragging = true; main.removeCallbacks(longPress) }
                    if (moved) {
                        bubbleLp.y = (startY + dy).toInt()
                        bubbleLp.x = (if (app.prefs.bubbleSide == 1) -dx else dx).toInt().coerceAtLeast(0)
                        runCatching { wm.updateViewLayout(bubble, bubbleLp) }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    if (moved) {
                        val w = service.resources.displayMetrics.widthPixels
                        val h = service.resources.displayMetrics.heightPixels
                        dragging = false
                        app.prefs.bubbleSide = if (e.rawX < w / 2f) 0 else 1
                        app.prefs.bubbleY = (bubbleLp.y + bubbleLp.height / 2f) / h
                        bubbleLp.x = 0
                        sizeBubble()
                    } else if (e.actionMasked == MotionEvent.ACTION_UP && !held) {
                        v.performClick()
                        app.session.toggle(Source.BUBBLE)
                    }
                }
            }
            return true
        }
    }

    private fun openApp() {
        runCatching { service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        app.haptics.tick()
    }

    // ---------------------------------------------------------------- touches go through during Jarvis's gestures

    private fun applyTouch(lp: WindowManager.LayoutParams) {
        // In a pocket (lit lock screen, sensor covered) touches fall through too, so fabric can't press anything.
        lp.flags = if (through > 0 || app.pocket.covered) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
    }

    private fun refreshTouch() {
        applyTouch(bubbleLp); applyTouch(cardLp)
        if (bubbleAdded) runCatching { wm.updateViewLayout(bubble, bubbleLp) }
        if (cardAdded) runCatching { wm.updateViewLayout(card, cardLp) }
    }

    /** Runs [block] (off the main thread) while the bubble and card ignore touches. */
    fun <T> touchThrough(block: () -> T): T {
        onMain { through++; refreshTouch() }
        Thread.sleep(40)
        try { return block() } finally { onMain { through--; refreshTouch() } }
    }

    /** Hides everything for a moment (screenshots, locking). Waits until it is gone when called off the main thread. */
    fun hideFor(ms: Long) {
        val views = listOf(bubble, card, numbers, aura)
        onMain { views.forEach { it.alpha = 0f } }
        main.postDelayed({ views.forEach { it.animate().alpha(1f).setDuration(160).start() } }, ms)
        if (Looper.myLooper() != Looper.getMainLooper()) Thread.sleep(90)
    }

    // ---------------------------------------------------------------- working in the background

    private var cover: android.widget.ImageView? = null
    private var coverAnim: ValueAnimator? = null
    private var coverLevel = 0f

    private fun own(): List<View> = listOf(aura, card, bubble, numbers)

    /**
     * Freezes what you see: takes a picture of the screen and lays it over everything, so Jarvis can open WhatsApp,
     * flip a Quick Settings tile or start a song underneath without anything moving in front of you. The picture then
     * softly blurs and dims while the glow flows around it, so it reads as "Jarvis is on it", and the card and bubble stay
     * on top. Touches pass through. Call off the main thread; returns once the cover is up.
     */
    fun coverScreen(): Boolean {
        if (Build.VERSION.SDK_INT < 30 || Looper.myLooper() == Looper.getMainLooper()) return false
        // Jarvis's own glow, card and bubble step out of the picture for an instant.
        onMain { own().forEach { it.animate().cancel(); it.alpha = 0f } }
        Thread.sleep(48)
        val shot = CountDownLatch(1)
        var bitmap: android.graphics.Bitmap? = null
        runCatching {
            service.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, { r -> r.run() }, object : android.accessibilityservice.AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                    // The bitmap keeps its own reference to the buffer, so ours can be closed right away.
                    bitmap = runCatching { android.graphics.Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) }.getOrNull()
                    runCatching { result.hardwareBuffer.close() }
                    shot.countDown()
                }
                override fun onFailure(errorCode: Int) { shot.countDown() }
            })
        }.onFailure { shot.countDown() }
        shot.await(700, TimeUnit.MILLISECONDS)
        val pic = bitmap
        var ok = false
        onMain {
            runCatching {
                val v = android.widget.ImageView(service).apply {
                    scaleType = android.widget.ImageView.ScaleType.FIT_XY
                    // A private screen (banking, DRM) can't be pictured: a calm black veil stands in for it.
                    if (pic != null) setImageBitmap(pic) else setBackgroundColor(0xF2000000.toInt())
                }
                val size = screenBounds()
                val lp = params(size.width(), size.height()).apply {
                    gravity = Gravity.TOP or Gravity.START
                    flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
                }
                wm.addView(v, lp)
                cover = v
                coverLevel = 0f
                // Keep the glow, the card and the bubble above the picture.
                if (auraAdded) { wm.removeViewImmediate(aura); wm.addView(aura, auraLp); aura.invalidate() }
                if (cardAdded) { wm.removeViewImmediate(card); wm.addView(card, cardLp) }
                if (bubbleAdded) { wm.removeViewImmediate(bubble); wm.addView(bubble, bubbleLp) }
                ok = true
                if (pic != null) settle(v, 1f, 460L)
            }
            own().forEach { it.animate().alpha(1f).setDuration(150).start() }
        }
        Thread.sleep(60)
        return ok
    }

    /** Clears the blur, then lifts the picture, showing the app you were in again. */
    fun uncoverScreen() {
        onMain {
            val v = cover ?: return@onMain
            cover = null
            settle(v, 0f, 230L) {
                v.animate().alpha(0f).setDuration(130).withEndAction { runCatching { wm.removeViewImmediate(v) } }.start()
            }
        }
    }

    /** Eases the picture's blur and dim toward [to]: 0 is clear, 1 is settled. */
    private fun settle(v: android.widget.ImageView, to: Float, ms: Long, then: (() -> Unit)? = null) {
        coverAnim?.cancel()
        var cancelled = false
        coverAnim = ValueAnimator.ofFloat(coverLevel, to).apply {
            duration = ms
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { coverLevel = it.animatedValue as Float; look(v, coverLevel) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: Animator) { cancelled = true }
                override fun onAnimationEnd(a: Animator) { if (!cancelled) then?.invoke() }
            })
            start()
        }
    }

    private fun look(v: android.widget.ImageView, f: Float) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                if (f < 0.01f) { v.setRenderEffect(null); return@runCatching }
                val r = (0.5f + 18f * f) * d
                val k = 1f - 0.30f * f
                val dim = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, 0f, 0f, k, 0f, 0f, 0f, 0f, 0f, k, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
                v.setRenderEffect(android.graphics.RenderEffect.createChainEffect(
                    android.graphics.RenderEffect.createColorFilterEffect(dim),
                    android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP)))
            } else {
                v.foreground = android.graphics.drawable.ColorDrawable(android.graphics.Color.argb((84 * f).toInt(), 0, 0, 0))
            }
        }
    }

    private fun onMain(f: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) { f(); return }
        val latch = CountDownLatch(1)
        main.post { try { f() } finally { latch.countDown() } }
        latch.await(800, TimeUnit.MILLISECONDS)
    }

    // ---------------------------------------------------------------- numbers for "tap 4"

    private val hideNumbersLater = Runnable { hideNumbers() }

    fun showNumbers(bounds: List<Bounds>) { main.post {
        numbers.items = bounds
        if (!numbersAdded) runCatching { wm.addView(numbers, numbersLp); numbersAdded = true } else numbers.invalidate()
        main.removeCallbacks(hideNumbersLater)
        main.postDelayed(hideNumbersLater, 30_000)
    } }

    fun hideNumbers() { main.post {
        main.removeCallbacks(hideNumbersLater)
        if (numbersAdded) runCatching { wm.removeView(numbers) }
        numbersAdded = false
    } }

    /** Numbered badges over everything that can be tapped. */
    private class NumbersView(ctx: android.content.Context) : View(ctx) {
        var items: List<Bounds> = emptyList(); set(v) { field = v; invalidate() }
        private val d = ctx.resources.displayMetrics.density
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.ACCENT }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC00131A.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f * ctx.resources.displayMetrics.density }
        private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x669A8CFF; style = Paint.Style.STROKE; strokeWidth = 1.2f * ctx.resources.displayMetrics.density }
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.ON_ACCENT; textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f, ctx.resources.displayMetrics); typeface = Theme.bold; textAlign = Paint.Align.CENTER }
        private val loc = IntArray(2)

        override fun onDraw(c: Canvas) {
            getLocationOnScreen(loc)
            items.forEachIndexed { i, b ->
                val l = b.left - loc[0].toFloat(); val t = b.top - loc[1].toFloat()
                c.drawRoundRect(RectF(l, t, b.right - loc[0].toFloat(), b.bottom - loc[1].toFloat()), 8 * d, 8 * d, box)
                val label = (i + 1).toString()
                val w = maxOf(22 * d, txt.measureText(label) + 12 * d)
                val h = 20 * d
                val cx = (l + 4 * d + w / 2).coerceAtLeast(w / 2)
                val cy = (t + 4 * d + h / 2).coerceAtLeast(h / 2)
                val r = RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
                c.drawRoundRect(r, h / 2, h / 2, fill)
                c.drawRoundRect(r, h / 2, h / 2, edge)
                c.drawText(label, cx, cy + txt.textSize * 0.36f, txt)
            }
        }
    }
}
