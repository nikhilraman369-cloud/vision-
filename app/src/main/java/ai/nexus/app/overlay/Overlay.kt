package ai.nexus.app.overlay

import ai.nexus.app.sys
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
 * The bubble, the card and the tap numbers, drawn above every app and the lock screen (accessibility overlay).
 * During Jarvis's own taps and swipes they let touches through.
 */
class Overlay(private val service: JarvisAccessibility) {
    private val main = Handler(Looper.getMainLooper())
    private val app = JarvisApp.get(service)
    private val wm = service.sys<WindowManager>()
    private val d = service.resources.displayMetrics.density

    private val bubble = BubbleView(service)
    private val card = CardView(service, app.session)
    private val numbers = NumbersView(service)
    private var bubbleAdded = false
    private var cardAdded = false
    private var numbersAdded = false
    private var through = 0
    private var keyboardTop: Int? = null
    private val unsubscribe = ArrayList<() -> Unit>()

    private val bubbleLp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
    private val cardLp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        windowAnimations = android.R.style.Animation_Toast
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
        unsubscribe += app.session.observe { render(it) }
        unsubscribe += app.session.observeLevel { v -> main.post { bubble.level(v); card.level(v) } }
        unsubscribe += app.prefs.onChange { main.post { refreshBubble() } }
        unsubscribe += app.pocket.observe { main.post { refreshTouch() } }
        bubble.setOnTouchListener(Drag())
        bubble.onMorphEnd = { grown -> if (!grown) { sizeBubble(); refreshBubble() } }
        refreshBubble()
    }

    fun stop() {
        unsubscribe.forEach { it() }; unsubscribe.clear()
        listOf(bubble to bubbleAdded, card to cardAdded, numbers to numbersAdded).forEach { (v, added) -> if (added) runCatching { wm.removeViewImmediate(v) } }
        bubbleAdded = false; cardAdded = false; numbersAdded = false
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
        if (s.stage == Stage.IDLE) { hideCard(); return }
        card.render(s)
        showCard()
    }

    private fun showCard() {
        val w = (service.resources.displayMetrics.widthPixels - 24 * d).toInt().coerceAtMost((520 * d).toInt())
        cardLp.width = w
        cardLp.y = statusBar() + (6 * d).toInt()
        applyTouch(cardLp)
        if (!cardAdded) { runCatching { wm.addView(card, cardLp); cardAdded = true } }
        else runCatching { wm.updateViewLayout(card, cardLp) }
    }

    private fun hideCard() {
        if (cardAdded) runCatching { wm.removeView(card) }
        cardAdded = false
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
        val views = listOf(bubble, card, numbers)
        onMain { views.forEach { it.alpha = 0f } }
        main.postDelayed({ views.forEach { it.animate().alpha(1f).setDuration(160).start() } }, ms)
        if (Looper.myLooper() != Looper.getMainLooper()) Thread.sleep(90)
    }

    // ---------------------------------------------------------------- working in the background

    private var cover: android.widget.ImageView? = null
    private var coverBuffer: android.hardware.HardwareBuffer? = null

    /**
     * Freezes what you see: takes a picture of the screen and lays it over everything, so Jarvis can open WhatsApp,
     * flip a Quick Settings tile or start a song underneath without anything moving in front of you. The card and the
     * bubble stay on top. Touches pass through the picture. Call off the main thread; returns once the cover is up.
     */
    fun coverScreen(): Boolean {
        if (Build.VERSION.SDK_INT < 30 || Looper.myLooper() == Looper.getMainLooper()) return false
        val shot = CountDownLatch(1)
        var bitmap: android.graphics.Bitmap? = null
        runCatching {
            service.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, { r -> r.run() }, object : android.accessibilityservice.AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                    coverBuffer = result.hardwareBuffer
                    bitmap = android.graphics.Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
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
                val size = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds else android.graphics.Rect(0, 0, service.resources.displayMetrics.widthPixels, service.resources.displayMetrics.heightPixels)
                val lp = params(size.width(), size.height()).apply {
                    gravity = Gravity.TOP or Gravity.START
                    flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
                }
                wm.addView(v, lp)
                cover = v
                // Keep the card and the bubble above the picture.
                if (cardAdded) { wm.removeViewImmediate(card); wm.addView(card, cardLp) }
                if (bubbleAdded) { wm.removeViewImmediate(bubble); wm.addView(bubble, bubbleLp) }
                ok = true
            }
        }
        if (!ok) releaseCover()
        Thread.sleep(60)
        return ok
    }

    /** Lifts the cover with a short fade, showing the app you were in again. */
    fun uncoverScreen() {
        onMain {
            val v = cover ?: return@onMain
            cover = null
            v.animate().alpha(0f).setDuration(220).withEndAction {
                runCatching { wm.removeViewImmediate(v) }
                releaseCover()
            }.start()
        }
    }

    private fun releaseCover() {
        runCatching { coverBuffer?.close() }
        coverBuffer = null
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
