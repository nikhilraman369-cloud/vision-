package ai.nexus.core.exec

import ai.nexus.core.screen.UiNode

/**
 * The phone, remembering what was just set in motion. Opening an app or pressing a button never waits; the next step that
 * needs the screen waits for exactly what is still on its way, and a step that doesn't need it goes straight ahead.
 */
class Motion(private val phone: Phone) : Phone by phone {
    /** An app on its way to the front. [pkg] is null for a link, where Android picks the app. */
    class Coming(val pkg: String?, val from: String?)

    var coming: Coming? = null
        private set

    /** Something on this screen was pressed or swiped, and it may still be changing. */
    var stirred = false
        private set

    /** When the screen last had a reason to change. */
    var movedAt = Long.MIN_VALUE / 2
        private set

    /** When the last app that was opened came to the front. */
    var arrivedAt = Long.MIN_VALUE / 2
        private set

    /** Go back to where the user was once nothing else is waiting. */
    var returning = false

    /** What was brought to the front, and when. [pkg] is null for the home screen. */
    class Opened(val pkg: String?, val at: Long)

    /** Everything that was opened since the owner began to talk, oldest first. Empty once a press may have led anywhere else. */
    val opened = ArrayList<Opened>()

    /** What was coming is here (or never came). */
    fun landed(arrived: Boolean) {
        if (arrived) { movedAt = phone.clock(); arrivedAt = movedAt }
        coming = null
        stirred = false
    }

    private fun going(pkg: String?, start: () -> Boolean): Boolean {
        val from = coming?.let { it.pkg ?: it.from } ?: phone.foreground()
        phone.awaitChange(0) // whatever changed before this is old news
        if (!start()) return false
        returning = false
        if (pkg == null) opened.clear() else opened += Opened(pkg, phone.clock())
        // An app that is already in front stays as it is; nothing will come.
        if (pkg != null && pkg == from && coming == null && !stirred) return true
        coming = Coming(pkg, from)
        movedAt = phone.clock()
        return true
    }

    private fun touching(touch: () -> Boolean): Boolean {
        phone.awaitChange(0)
        if (!touch()) return false
        stirred = true
        movedAt = phone.clock()
        return true
    }

    override fun openApp(pkg: String): Boolean = going(pkg) { phone.openApp(pkg) }

    override fun start(spec: IntentSpec): Boolean {
        if (spec.unseen) return phone.start(spec)
        val same = spec.target != null && spec.target == phone.foreground()
        return going(spec.target) { phone.start(spec) }.also { if (it && same) stirred = true }
    }

    override fun global(action: Global): Boolean {
        if (action == Global.SCREENSHOT || action == Global.LOCK) return phone.global(action)
        if (action == Global.HOME) { coming = null; returning = false; opened += Opened(null, phone.clock()) } else opened.clear()
        return touching { phone.global(action) }
    }

    override fun click(node: UiNode): Boolean { opened.clear(); return touching { phone.click(node) } }
    override fun longClick(node: UiNode) = touching { phone.longClick(node) }
    override fun tap(x: Int, y: Int): Boolean { opened.clear(); return touching { phone.tap(x, y) } }
    override fun doubleTap(x: Int, y: Int) = touching { phone.doubleTap(x, y) }
    override fun longTap(x: Int, y: Int) = touching { phone.longTap(x, y) }
    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = touching { phone.swipe(x1, y1, x2, y2, ms) }
    override fun scroll(node: UiNode, forward: Boolean) = touching { phone.scroll(node, forward) }
    override fun customAction(node: UiNode, label: String) = touching { phone.customAction(node, label) }
    override fun openNotice(notice: Notice): Boolean = going(notice.pkg) { phone.openNotice(notice) }
}
