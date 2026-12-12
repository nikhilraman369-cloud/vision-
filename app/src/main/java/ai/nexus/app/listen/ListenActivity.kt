package ai.nexus.app.listen

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import ai.nexus.app.JarvisApp
import ai.nexus.app.overlay.CardView
import ai.nexus.app.service.JarvisAccessibility
import ai.nexus.app.ui.Theme.dp
import java.lang.ref.WeakReference

/**
 * Talk to Jarvis from the assistant button, the earbuds' button, the Quick Settings tile, the home-screen shortcut or
 * the notification. A clear screen that holds the microphone while you speak; it closes before Jarvis acts.
 */
class ListenActivity : Activity() {
    private var stopWatching: (() -> Unit)? = null
    private var card: CardView? = null
    private var sawListening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        val session = JarvisApp.get(this).session
        // Without the accessibility overlay, show the card here.
        if (JarvisAccessibility.instance == null) {
            val root = FrameLayout(this)
            val c = CardView(this, session)
            card = c
            root.addView(c, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
                setMargins(dp(12), dp(40), dp(12), 0)
            })
            setContentView(root)
            session.observeLevel { v -> runOnUiThread { c.level(v) } }.also { lvl -> val prev = stopWatching; stopWatching = { prev?.invoke(); lvl() } }
        }
        val watch = session.observe { s ->
            card?.render(s)
            if (s.stage == Stage.LISTENING) sawListening = true
            // Leave as soon as listening is over, so Jarvis works on the app underneath.
            if (sawListening && s.stage != Stage.LISTENING && card == null) close()
            if (card != null && s.stage == Stage.IDLE && sawListening) close()
        }
        val prev = stopWatching
        stopWatching = { prev?.invoke(); watch() }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val session = JarvisApp.get(this).session
        if (i?.getBooleanExtra(EXTRA_RESUME, false) == true) { session.resumeFromForeground(); return }
        val src = when (i?.action) {
            Intent.ACTION_VOICE_COMMAND, "android.speech.action.VOICE_SEARCH_HANDS_FREE", "android.speech.action.WEB_SEARCH" -> Source.HEADSET
            Intent.ACTION_ASSIST -> Source.ASSIST
            else -> when (i?.getStringExtra(EXTRA_FROM)) { "tile" -> Source.TILE; "notification" -> Source.NOTIFICATION; else -> Source.SHORTCUT }
        }
        session.toggle(src)
        if (session.state.stage != Stage.LISTENING && card == null) close()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // A tap anywhere ends listening, unless the phone is in a pocket.
        val app = JarvisApp.get(this)
        if (event.action == MotionEvent.ACTION_UP && app.session.state.stage == Stage.LISTENING && !app.pocket.covered) app.session.toggle(Source.SHORTCUT)
        return true
    }

    @Deprecated("Back cancels")
    override fun onBackPressed() {
        JarvisApp.get(this).session.cancel()
        close()
    }

    private fun close() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        stopWatching?.invoke()
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESUME = "resume"
        const val EXTRA_FROM = "from"
        @Volatile private var current: WeakReference<ListenActivity>? = null

        /** Closes the listening screen if it is up (any thread). */
        fun close() {
            val a = current?.get() ?: return
            a.runOnUiThread { a.close() }
            Thread.sleep(250)
        }
    }
}
