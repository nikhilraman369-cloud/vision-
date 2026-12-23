package ai.nexus.app.listen

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import ai.nexus.app.JarvisApp
import ai.nexus.app.overlay.CardView
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.ui.Theme.dp
import java.lang.ref.WeakReference

/**
 * An invisible screen for the two cases where Android wants to see one: the earbuds' button (and the power button on the
 * lock screen) starts a screen, and some phones only give the microphone to an app that shows one. It leaves the moment a
 * step needs what is under it.
 */
class ListenActivity : Activity() {
    private val watching = ArrayList<() -> Unit>()
    private var card: CardView? = null
    private var heardFrom = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        val session = JarvisApp.get(this).session
        // Without phone control there is no floating card, so it is shown here.
        if (JarvisAccessibility.instance == null) {
            val c = CardView(this, session)
            card = c
            setContentView(FrameLayout(this).apply {
                addView(c, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply { setMargins(dp(12), dp(40), dp(12), 0) })
            })
            watching += session.observeLevel { v -> runOnUiThread { c.level(v) } }
        }
        watching += session.observe { s ->
            card?.render(s)
            if (s.listening) heardFrom = true
            if (heardFrom && !s.listening && (card == null || s.stage == Stage.IDLE)) close()
        }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val session = JarvisApp.get(this).session
        if (i?.getBooleanExtra(EXTRA_RESUME, false) == true) { session.resumeFromForeground(); return }
        session.toggle(when (i?.action) { Intent.ACTION_ASSIST, POWER -> Source.POWER; else -> Source.HEADSET })
    }

    /** A tap anywhere means "that's all", unless the phone is in a pocket. */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val app = JarvisApp.get(this)
        if (event.action == MotionEvent.ACTION_UP && !app.pocket.covered) { if (app.session.state.listening) app.session.toggle(app.session.source); close() }
        return true
    }

    @Deprecated("Back cancels")
    override fun onBackPressed() {
        JarvisApp.get(this).session.cancel()
        close()
    }

    private fun close() {
        if (isFinishing || card != null && JarvisApp.get(this).session.state.stage != Stage.IDLE) return
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        watching.forEach { it() }
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESUME = "resume"
        const val POWER = "ai.nexus.app.POWER"
        @Volatile private var current: WeakReference<ListenActivity>? = null

        /** Closes this screen if it is up; with [wait], returns once what is under it is in front (worker thread). */
        fun leave(wait: Boolean) {
            val a = current?.get() ?: return
            if (a.card != null) return
            a.runOnUiThread { a.close() }
            if (!wait) return
            val phone = JarvisApp.get(a).phone
            val end = SystemClock.uptimeMillis() + 500
            while (phone.foreground() == a.packageName && SystemClock.uptimeMillis() < end) phone.awaitChange(50)
        }
    }
}
