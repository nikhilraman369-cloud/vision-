package ai.nexus.app.service

import ai.nexus.app.sys
import ai.nexus.app.trace
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import ai.nexus.app.JarvisApp
import ai.nexus.app.listen.Source
import ai.nexus.app.overlay.Overlay
import ai.nexus.core.exec.Global
import ai.nexus.core.screen.Bounds
import ai.nexus.core.screen.ScreenSnapshot
import ai.nexus.core.screen.UiNode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Jarvis's eyes and thumbs: reads what is on screen, taps, types, scrolls and swipes, presses Home/Back, and hosts the
 * floating bubble. Also watches Volume Up: hold it to talk. Nothing it sees is stored or sent anywhere.
 */
class JarvisAccessibility : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    lateinit var overlay: Overlay; private set

    // ---------------------------------------------------------------- lifecycle

    private val lines = listOf("JarvisEvents", "JarvisKeys").map { HandlerThread(it, Process.THREAD_PRIORITY_DISPLAY).apply { start() } }
    /** Where news from the screen arrives. Android may ask the app in front about it, and wait for that. */
    val events = Handler(lines[0].looper)
    /** Where keys arrive. Nothing here waits for anybody. */
    val keys = Handler(lines[1].looper)
    private var bound = false
    private var gone = false

    /**
     * Android brings this service everything one after the other, and waits only half a second for the answer to a key. On
     * the main thread a key would wait behind whatever Jarvis is drawing. Android asks for the thread to use while it
     * binds the service, and gets others; everybody else who asks gets the main thread.
     */
    override fun getMainExecutor(): Executor {
        if (bound || Throwable().stackTrace.none { it.methodName == "onBind" }) return super.getMainExecutor()
        bound = true
        return Executor { (if (Build.VERSION.SDK_INT >= 34 && Caller.bringsKey()) keys else events).post(it) }
    }

    /** What Android hands over looks all the same; only the method that is doing it tells a key from the rest. */
    private object Caller {
        private val walker = StackWalker.getInstance()
        fun bringsKey(): Boolean = walker.walk { frames -> frames.limit(8).anyMatch { it.methodName == "onKeyEvent" } }
    }

    override fun onServiceConnected() { main.post(::connected) }

    private fun connected() {
        if (gone) return
        launchers = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
        imes = runCatching { sys<InputMethodManager>().inputMethodList.map { it.packageName }.toSet() }.getOrDefault(emptySet())
        overlay = Overlay(this)
        instance = this
        overlay.start()
        JarvisService.ensure(this)
        JarvisApp.get(this).session.warm()
        // Volume Up is left alone in the camera. Finding out which app that is takes a moment, and a key can't wait.
        Thread { runCatching { JarvisApp.get(this).world.defaultApp("camera") } }.start()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() { teardown(); lines.forEach { it.quitSafely() }; super.onDestroy() }

    private fun teardown() {
        gone = true
        if (instance === this) instance = null
        if (::overlay.isInitialized) runCatching { overlay.stop() }
    }

    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::overlay.isInitialized) overlay.onConfig()
    }

    // ---------------------------------------------------------------- what's in front

    @Volatile private var lastPkg: String? = null
    private val recent = ArrayDeque<String>()
    @Volatile private var launchers: Set<String> = emptySet()
    @Volatile private var imes: Set<String> = emptySet()
    /** Which app a window belongs to, learned from its events: asking the window itself waits for the app behind it. */
    private val owners = ConcurrentHashMap<Int, String>()

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val ws = runCatching { windows }.getOrNull().orEmpty()
            // Jarvis's own card growing is no news.
            if (ws.firstOrNull { it.id == e.windowId }?.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return
            changed()
            if (::overlay.isInitialized) {
                val top = ws.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { w -> Rect().also { w.getBoundsInScreen(it) }.top }
                main.post { overlay.keyboard(top) }
            }
            return
        }
        val pkg = e.packageName?.toString() ?: return
        if (e.windowId >= 0) { if (owners.size > 300) owners.clear(); owners[e.windowId] = pkg }
        if (pkg == packageName) return
        changed()
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != SYSTEMUI && pkg !in imes) {
            lastPkg = pkg
            if (::overlay.isInitialized) main.post { overlay.arrived(pkg) }
            if (pkg !in launchers) synchronized(recent) {
                recent.remove(pkg); recent.addFirst(pkg)
                while (recent.size > 8) recent.removeLast()
            }
        }
    }

    // ---------------------------------------------------------------- waiting for the screen to change

    private val change = Object()
    private var changes = 0L
    private var noticed = 0L

    private fun changed() { dirty.set(true); synchronized(change) { changes++; change.notifyAll() } }

    /** Waits until anything on screen changes, at most [ms]. A change since the last call counts at once. */
    fun awaitChange(ms: Long): Boolean = synchronized(change) {
        val end = SystemClock.uptimeMillis() + ms
        while (changes == noticed) {
            val left = end - SystemClock.uptimeMillis()
            if (left <= 0) break
            try { change.wait(left) } catch (_: InterruptedException) { break }
        }
        (changes != noticed).also { noticed = changes }
    }

    fun isLauncher(pkg: String?) = pkg != null && (pkg in launchers || pkg.contains("launcher"))

    /**
     * The app window in front (Jarvis's own screens included, its bubble not). A window nobody has heard of yet is asked
     * whose it is, which takes as long as that app is busy, unless there's no time to [ask].
     */
    fun foreground(ask: Boolean = true): String? {
        val ws = runCatching { windows }.getOrNull().orEmpty().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val w = ws.firstOrNull { it.isActive || it.isFocused } ?: ws.firstOrNull() ?: return lastPkg
        return owners[w.id] ?: (if (ask) w.root else null)?.packageName?.toString()?.also { owners[w.id] = it } ?: lastPkg
    }

    fun previousApp(): String? {
        val fg = foreground()
        return synchronized(recent) { recent.firstOrNull { it != fg && it != packageName } }
    }

    private fun appWindow(includeOwn: Boolean): AccessibilityWindowInfo? {
        val ws = runCatching { windows }.getOrNull().orEmpty().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val usable = if (includeOwn) ws else ws.filter { w -> (owners[w.id] ?: w.root?.packageName?.toString()) != packageName }
        return usable.firstOrNull { it.isActive || it.isFocused } ?: usable.firstOrNull()
    }

    // ---------------------------------------------------------------- reading the screen

    private val dirty = AtomicBoolean(true)
    /** A node that should be there didn't answer: Android's own memory of the screen can't be trusted. */
    private val stale = AtomicBoolean(false)
    @Volatile private var cached: ScreenSnapshot? = null
    @Volatile private var cachedAt = 0L
    private val nextId = AtomicInteger(1)
    /** Live nodes behind the last few snapshots, so a node seen a moment ago can still be pressed. */
    private val live = object : LinkedHashMap<Int, AccessibilityNodeInfo>(4096, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, AccessibilityNodeInfo>?) = size > 12000
    }

    fun screenSize(): Point {
        val wm = sys<WindowManager>()
        return if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        else Point().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(it) }
    }

    /** What's on screen now, without Jarvis's own bubble and cards. */
    fun snapshot(): ScreenSnapshot? {
        val c = cached
        val news = dirty.getAndSet(false)
        val from = SystemClock.uptimeMillis()
        if (c != null && !news && from - cachedAt < 250) return c
        // Nobody reported a change and somebody is still looking for something: ask the app itself, not Android's memory of it.
        if ((stale.getAndSet(false) || !news) && Build.VERSION.SDK_INT >= 33) runCatching { clearCache() }
        val size = screenSize()
        val ws = runCatching { windows }.getOrNull().orEmpty()
        val keyboard = ws.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        // The notification shade / quick settings, when pulled down, is the screen.
        val shade = ws.firstOrNull { w ->
            w.type == AccessibilityWindowInfo.TYPE_SYSTEM && Rect().also { w.getBoundsInScreen(it) }.height() > size.y / 2 && w.root?.packageName == SYSTEMUI
        }
        val root = shade?.root ?: appWindow(includeOwn = false)?.root ?: rootInActiveWindow?.takeIf { it.packageName?.toString() != packageName }
        if (root == null) { trace { "no screen: " + ws.joinToString { w -> "${w.type} ${owners[w.id]}" } }; return null }
        val map = HashMap<Int, AccessibilityNodeInfo>(512)
        val budget = intArrayOf(3000)
        val tree = convert(root, 0, budget, map) ?: return null
        synchronized(live) { live.putAll(map) }
        val snap = ScreenSnapshot(root.packageName?.toString() ?: "", tree, null, size.x, size.y, keyboard)
        cached = snap
        cachedAt = SystemClock.uptimeMillis()
        trace { "read ${snap.packageName}: ${snap.nodes.size} nodes, ${snap.nodes.count { it.editable }} boxes, ${cachedAt - from} ms" + if (news) "" else ", unasked" }
        return snap
    }

    private fun convert(n: AccessibilityNodeInfo, depth: Int, budget: IntArray, map: MutableMap<Int, AccessibilityNodeInfo>): UiNode? {
        if (depth > 70 || budget[0] <= 0) return null
        if (depth > 0 && !n.isVisibleToUser && n.childCount == 0) return null
        budget[0]--
        val id = nextId.getAndIncrement()
        map[id] = n
        val r = Rect().also { n.getBoundsInScreen(it) }
        val kids = ArrayList<UiNode>(n.childCount)
        for (i in 0 until n.childCount) {
            val c = runCatching { n.getChild(i) }.getOrNull() ?: continue
            convert(c, depth + 1, budget, map)?.let { kids += it }
        }
        val pw = n.isPassword
        return UiNode(
            id = id,
            className = n.className?.toString() ?: "",
            text = if (pw) null else n.text?.toString(),
            contentDescription = n.contentDescription?.toString(),
            hintText = n.hintText?.toString(),
            viewId = n.viewIdResourceName,
            bounds = Bounds(r.left, r.top, r.right, r.bottom),
            clickable = n.isClickable,
            longClickable = n.isLongClickable,
            scrollable = n.isScrollable,
            editable = n.isEditable,
            checkable = n.isCheckable,
            checked = n.isChecked,
            selected = n.isSelected,
            focused = n.isFocused,
            enabled = n.isEnabled,
            visible = n.isVisibleToUser,
            password = pw,
            state = if (Build.VERSION.SDK_INT >= 30) n.stateDescription?.toString() else null,
            children = kids,
        )
    }

    private fun liveNode(node: UiNode): AccessibilityNodeInfo? = synchronized(live) { live[node.id] }?.takeIf { runCatching { it.refresh() }.getOrDefault(false) }

    private fun done(ok: Boolean): Boolean { if (ok) dirty.set(true); return ok }

    /** It didn't work: whatever was read before is old. */
    private fun refused(why: String): Boolean { trace { why }; stale.set(true); dirty.set(true); return false }

    // ---------------------------------------------------------------- acting on nodes

    fun click(node: UiNode): Boolean {
        var n = liveNode(node) ?: return refused("the button is gone")
        repeat(6) {
            if (n.isClickable && n.isEnabled && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return done(true)
            n = n.parent ?: return false
        }
        return false
    }

    fun longClick(node: UiNode): Boolean {
        var n = liveNode(node) ?: return false
        repeat(6) {
            if (n.isLongClickable && n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return done(true)
            n = n.parent ?: return false
        }
        return false
    }

    fun scroll(node: UiNode, forward: Boolean): Boolean {
        var n = liveNode(node) ?: return false
        repeat(4) {
            if (n.isScrollable) {
                val generic = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                if (n.performAction(generic)) return done(true)
                val specific = if (forward) AccessibilityAction.ACTION_SCROLL_DOWN else AccessibilityAction.ACTION_SCROLL_UP
                if (n.actionList.any { it.id == specific.id } && n.performAction(specific.id)) return done(true)
            }
            n = n.parent ?: return false
        }
        return false
    }

    fun setText(node: UiNode, text: String): Boolean {
        val n = liveNode(node) ?: return refused("the box is gone")
        if (n.isPassword) return false
        if (!n.isFocused) n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return refused("the box takes no text")
        // Cursor to the end, like a person would leave it.
        val sel = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, text.length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, text.length)
        }
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        return done(true)
    }

    /** The box as it is right now, asked from the app itself: Android's picture of the screen follows a little later. */
    fun fresh(node: UiNode): UiNode {
        val n = liveNode(node) ?: return node
        return if (n.isPassword) node.copy(text = null) else node.copy(text = n.text?.toString(), hintText = n.hintText?.toString())
    }

    fun textAction(node: UiNode, action: Int, selectAll: Boolean = false): Boolean {
        val n = liveNode(node) ?: return false
        if (n.isPassword) return false
        if (selectAll) {
            val len = n.text?.length ?: 0
            val sel = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
            }
            if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)) return false
            if (action == 0) return done(true)
        }
        return done(n.performAction(action))
    }

    /** The keyboard's Enter / Search / Send key, on Android 11+. */
    fun imeEnter(node: UiNode): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val n = liveNode(node) ?: return false
        // Only the box with the cursor has an Enter key.
        if (!n.isFocused) n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return done(n.performAction(AccessibilityAction.ACTION_IME_ENTER.id))
    }

    fun customAction(node: UiNode, label: String): Boolean {
        var n = liveNode(node) ?: return false
        repeat(4) {
            val a = n.actionList.firstOrNull { it.label?.toString()?.equals(label, true) == true }
                ?: n.actionList.firstOrNull { it.label?.toString()?.contains(label, true) == true }
            if (a != null && n.performAction(a.id)) return done(true)
            n = n.parent ?: return false
        }
        return false
    }

    fun setProgress(node: UiNode, fraction: Float): Boolean {
        val n = liveNode(node) ?: return false
        val info = n.rangeInfo ?: return false
        val value = info.min + (info.max - info.min) * fraction.coerceIn(0f, 1f)
        val args = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) }
        return done(n.performAction(AccessibilityAction.ACTION_SET_PROGRESS.id, args))
    }

    // ---------------------------------------------------------------- buttons

    fun global(g: Global): Boolean {
        val action = when (g) {
            Global.HOME -> GLOBAL_ACTION_HOME
            Global.BACK -> GLOBAL_ACTION_BACK
            Global.RECENTS -> GLOBAL_ACTION_RECENTS
            Global.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            Global.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            Global.DISMISS_SHADE -> if (Build.VERSION.SDK_INT >= 31) GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE else return false
            Global.LOCK -> GLOBAL_ACTION_LOCK_SCREEN
            Global.SCREENSHOT -> GLOBAL_ACTION_TAKE_SCREENSHOT
            Global.POWER_DIALOG -> GLOBAL_ACTION_POWER_DIALOG
            Global.SPLIT_SCREEN -> GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
        }
        if (g == Global.SCREENSHOT) overlay.hideFor(1500)
        if (g != Global.LOCK && g != Global.SCREENSHOT && g != Global.POWER_DIALOG) JarvisApp.get(this).session.leaving()
        return done(performGlobalAction(action))
    }

    // ---------------------------------------------------------------- gestures (never from the main thread)

    private fun gesture(vararg strokes: GestureDescription.StrokeDescription): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) return false
        val b = GestureDescription.Builder()
        strokes.forEach { b.addStroke(it) }
        val g = runCatching { b.build() }.getOrNull() ?: return false
        val latch = CountDownLatch(1)
        var ok = false
        val total = strokes.maxOf { it.startTime + it.duration }
        val starts = strokes.map { s -> FloatArray(2).also { android.graphics.PathMeasure(s.path, false).run { if (!getPosTan(0f, it, null)) { val b = android.graphics.RectF(); s.path.computeBounds(b, true); it[0] = b.left; it[1] = b.top } } } }
        return overlay.touchThrough(starts) {
            val sent = dispatchGesture(g, object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { ok = true; latch.countDown() }
                override fun onCancelled(d: GestureDescription?) { latch.countDown() }
            }, events)
            if (sent) latch.await(total + 2500, TimeUnit.MILLISECONDS)
            done(sent && ok)
        }
    }

    private fun point(x: Int, y: Int) = Path().apply { moveTo(x.toFloat().coerceAtLeast(0f), y.toFloat().coerceAtLeast(0f)) }
    private fun line(x1: Int, y1: Int, x2: Int, y2: Int) = Path().apply {
        moveTo(x1.toFloat().coerceAtLeast(0f), y1.toFloat().coerceAtLeast(0f)); lineTo(x2.toFloat().coerceAtLeast(0f), y2.toFloat().coerceAtLeast(0f))
    }

    fun tap(x: Int, y: Int) = gesture(GestureDescription.StrokeDescription(point(x, y), 0, 30))
    fun doubleTap(x: Int, y: Int) = gesture(
        GestureDescription.StrokeDescription(point(x, y), 0, 30),
        GestureDescription.StrokeDescription(point(x, y), 110, 30),
    )
    fun longTap(x: Int, y: Int) = gesture(GestureDescription.StrokeDescription(point(x, y), 0, ViewConfiguration.getLongPressTimeout() + 150L))
    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = gesture(GestureDescription.StrokeDescription(line(x1, y1, x2, y2), 0, ms.coerceIn(40, 3000)))

    fun pinch(zoomIn: Boolean): Boolean {
        val s = screenSize()
        val cx = s.x / 2; val cy = s.y / 2
        val near = s.x / 14; val far = s.x / 3
        val (a, b) = if (zoomIn) near to far else far to near
        return gesture(
            GestureDescription.StrokeDescription(line(cx - a, cy - a, cx - b, cy - b), 0, 420),
            GestureDescription.StrokeDescription(line(cx + a, cy + a, cx + b, cy + b), 0, 420),
        )
    }

    // ---------------------------------------------------------------- hold Volume Up = talk

    private var pressed = false
    private var talking = false
    private var downTime = 0L
    /** How long Volume Up was down the last time, in milliseconds. */
    @Volatile var lastPress = 0L; private set
    private val audio by lazy { sys<AudioManager>() }
    /** The thread the keys really come on. */
    private var here: Handler? = null
    private val startTalking = Runnable { talking = true; main.post { JarvisApp.get(this).session.press(Source.VOLUME) } }

    /**
     * Volume Up is a talk button while it is held: press, speak, let go. A short press turns the volume up as always.
     * During calls, ringing and in the camera (where it takes the photo) the key is left alone.
     *
     * When the answer takes too long, Android takes the key itself and turns the volume up until it hears that the key was
     * let go. So a late key is left to Android, and Android is always told when it was let go, whoever has the key.
     */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP) return false
        val here = here ?: Handler(Looper.myLooper()!!).also { here = it }
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (pressed && event.downTime == downTime) return true
            here.removeCallbacks(startTalking)
            pressed = false
            talking = false
            val app = JarvisApp.get(this)
            if (!app.prefs.holdVolume || audio.mode != AudioManager.MODE_NORMAL || foreground(ask = false).let { it != null && it == app.world.defaultApp("camera") }) return false
            if (SystemClock.uptimeMillis() - event.eventTime > ANSWER_MS) return false
            pressed = true
            downTime = event.downTime
            here.postAtTime(startTalking, event.eventTime + HOLD_MS)
            return true
        }
        lastPress = event.eventTime - event.downTime
        if (!pressed) return false
        pressed = false
        here.removeCallbacks(startTalking)
        val volume = !talking || lastPress < BRIEF_MS
        if (talking) { talking = false; main.post { JarvisApp.get(this).session.run { if (volume) cancel() else release() } } }
        if (volume) runCatching { audio.adjustSuggestedStreamVolume(AudioManager.ADJUST_RAISE, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI) }
        return false
    }

    /** The screen went off while the key was down, so [JarvisService] heard that it was let go. */
    fun letGo() {
        val here = here ?: return
        here.post {
            if (!pressed) return@post
            pressed = false
            here.removeCallbacks(startTalking)
            if (talking) { talking = false; main.post { JarvisApp.get(this).session.release() } }
        }
    }

    companion object {
        const val SYSTEMUI = "com.android.systemui"
        /** How long a press has to last to mean "talk". */
        const val HOLD_MS = 240L
        /** An answer that takes longer than this may reach Android too late. */
        const val ANSWER_MS = 400L
        /** Nobody says anything in less than this, so the volume was meant after all. */
        const val BRIEF_MS = 450L
        @Volatile var instance: JarvisAccessibility? = null; private set

        fun component(c: Context) = ComponentName(c, JarvisAccessibility::class.java)

        fun enabled(c: Context): Boolean {
            if (instance != null) return true
            val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = component(c)
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
