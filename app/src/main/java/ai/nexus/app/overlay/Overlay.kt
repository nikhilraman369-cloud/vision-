package ai.nexus.app.overlay

import ai.nexus.app.sys
import ai.nexus.app.trace
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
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
 * The bubble, the card, the screen-edge glow and the tap numbers, drawn above every app and the lock screen
 * (accessibility overlay). Where they lie in the way of Jarvis's own taps and swipes they let touches through.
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
        flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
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
        // The picture goes in first and the glow second, so the bubble and the card always sit above them.
        aura.corner = screenCorner()
        sizeAura()
        runCatching { wm.addView(coverView, coverLp); coverAdded = true }
        runCatching { wm.addView(aura, auraLp); auraAdded = true }
        card.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) { touchedOutside(e.eventTime); true } else false }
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
        listOf(bubble to bubbleAdded, card to cardAdded, numbers to numbersAdded, aura to auraAdded, coverView to coverAdded).forEach { (v, added) -> if (added) runCatching { wm.removeViewImmediate(v) } }
        bubbleAdded = false; cardAdded = false; numbersAdded = false; auraAdded = false; coverAdded = false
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
        coverLp.width = b.width(); coverLp.height = b.height()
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
            sizeAura()
            if (auraAdded) runCatching { wm.updateViewLayout(aura, auraLp) }
            if (coverAdded) { lift(); runCatching { wm.updateViewLayout(coverView, coverLp) } }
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
                    bubbleTouched = SystemClock.uptimeMillis()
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
                        app.session.toggle(Source.TAP)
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
        applyTouch(bubbleLp); applyTouch(cardLp); applyTouch(coverLp)
        if (covered) runCatching { wm.updateViewLayout(coverView, coverLp) }
        if (bubbleAdded) runCatching { wm.updateViewLayout(bubble, bubbleLp) }
        if (cardAdded) runCatching { wm.updateViewLayout(card, cardLp) }
    }

    private var bubbleTouched = 0L
    /** When Jarvis last touched the screen itself: from, and until (not over yet: the end of time). */
    @Volatile private var gestureFrom = 0L
    @Volatile private var gestureTo = 0L

    /** You touched the app under Jarvis at [at]. Jarvis's own taps and the bubble don't count, however late the news of them comes. */
    private fun touchedOutside(at: Long) {
        main.postDelayed({
            trace { "a touch at $at; the bubble's $bubbleTouched, Jarvis's own $gestureFrom to $gestureTo" }
            if (at - bubbleTouched > 400 && (at < gestureFrom - 50 || at > gestureTo + 150)) { elsewhere = at; app.session.touchedElsewhere(at) }
        }, 40)
    }

    @Volatile private var elsewhere = 0L

    /** When you last touched something other than Jarvis; null while the card isn't there, because only the card notices. */
    fun touchedAt(): Long? = if (cardAdded) elsewhere else null

    /** Whether one of Jarvis's own windows lies over a point. */
    private fun inTheWay(p: FloatArray): Boolean {
        if (covered) return true
        val pad = 4 * d
        val w = service.resources.displayMetrics.widthPixels
        if (bubbleAdded) {
            val l = if (app.prefs.bubbleSide == 1) w - bubbleLp.width else 0
            if (p[0] >= l - pad && p[0] <= l + bubbleLp.width + pad && p[1] >= bubbleLp.y - pad && p[1] <= bubbleLp.y + bubbleLp.height + pad) return true
        }
        return cardAdded && p[1] >= cardLp.y - pad && p[1] <= cardLp.y + card.height + pad
    }

    /** Runs a gesture (off the main thread) that begins at [starts]. Only if Jarvis's own windows lie there do they have to give way first. */
    fun <T> touchThrough(starts: List<FloatArray>, block: () -> T): T {
        gestureFrom = SystemClock.uptimeMillis()
        gestureTo = Long.MAX_VALUE - 1000
        try {
            if (starts.none { inTheWay(it) }) return block()
            onMain { through++; refreshTouch() }
            Thread.sleep(34)
            try { return block() } finally { onMain { through--; refreshTouch() } }
        } finally { gestureTo = SystemClock.uptimeMillis() }
    }

    /** Hides everything for a moment, so it isn't in a screenshot. Waits two frames when called off the main thread. */
    fun hideFor(ms: Long) {
        val views = listOf(bubble, card, numbers, aura)
        onMain { views.forEach { it.animate().cancel(); it.alpha = 0f } }
        main.postDelayed({ views.forEach { it.animate().alpha(1f).setDuration(160).start() } }, ms)
        if (Looper.myLooper() != Looper.getMainLooper()) Thread.sleep(50)
    }

    // ---------------------------------------------------------------- out of sight

    /** A still picture of your screen that lies over everything while a step works in another app. It swallows your touches. */
    private val coverView = android.widget.ImageView(service).apply { scaleType = android.widget.ImageView.ScaleType.FIT_XY; visibility = View.GONE; isClickable = true }
    private val coverLp = params(1, 1).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }
    private var coverAdded = false
    private var picture: android.graphics.Bitmap? = null
    private var pictureOf: String? = null
    /** Asked for (any thread), and actually up (main thread). */
    @Volatile private var covering = false
    @Volatile private var covered = false
    /** The picture goes as soon as an app other than this one is in front. */
    private var leavingFrom: String? = null
    private var lifting = false
    private val liftNow = Runnable { lift() }

    /** Takes a picture of the screen the moment you start talking, in case a step needs to work out of sight. Costs no waiting. */
    fun readyCover() {
        if (Build.VERSION.SDK_INT < 30 || covered || !coverAdded) return
        picture = null
        if (!service.sys<PowerManager>().isInteractive || service.sys<KeyguardManager>().isKeyguardLocked) return
        val front = service.foreground() ?: return
        if (front == service.packageName) return
        runCatching {
            service.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, service.mainExecutor, object : android.accessibilityservice.AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                    // The bitmap keeps its own reference to the buffer, so ours can be closed right away.
                    if (!covered) { picture = runCatching { android.graphics.Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) }.getOrNull(); pictureOf = front }
                    runCatching { result.hardwareBuffer.close() }
                }
                override fun onFailure(errorCode: Int) {}
            })
        }
    }

    /** Puts the picture up. Another app takes longer to appear than this, so nothing is seen moving and nothing waits. */
    fun cover() {
        covering = true
        main.postAtFrontOfQueue {
            main.removeCallbacks(liftNow)
            lifting = false
            val pic = picture
            if (!covered && (pic == null || pictureOf != service.foreground())) { covering = false; return@postAtFrontOfQueue }
            coverView.animate().cancel()
            coverView.alpha = 1f
            if (!covered) {
                covered = true
                coverView.setImageBitmap(pic)
                coverView.visibility = View.VISIBLE
            }
            // Whatever happens, the phone is never frozen for long.
            main.postDelayed(liftNow, 15_000)
        }
    }

    /** Takes the picture away as soon as the app you belong in is back in front. */
    fun uncover() {
        if (!covering) return
        covering = false
        val front = service.foreground()
        main.post {
            if (!covered || lifting) return@post
            lifting = true
            leavingFrom = front
            main.removeCallbacks(liftNow)
            main.postDelayed(liftNow, if (front == pictureOf) 30 else 700)
        }
    }

    /** The talk is over; the picture isn't needed any more. */
    fun forgetPicture() { main.post { if (!covered) picture = null } }

    /** [pkg] came to the front (main thread). */
    fun arrived(pkg: String) {
        if (!lifting || pkg == leavingFrom) return
        lifting = false
        main.removeCallbacks(liftNow)
        main.postDelayed(liftNow, 70)
    }

    private fun lift() {
        main.removeCallbacks(liftNow)
        lifting = false
        covering = false
        if (!covered) return
        coverView.animate().alpha(0f).setDuration(110).withEndAction { covered = false; coverView.visibility = View.GONE; coverView.setImageDrawable(null) }.start()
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
