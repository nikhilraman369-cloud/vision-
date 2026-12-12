package ai.nexus.app

import android.app.Application
import android.content.Context
import ai.nexus.app.listen.HeadsetVr
import ai.nexus.app.listen.Session
import ai.nexus.app.phone.AndroidPhone
import ai.nexus.app.phone.AndroidWorld
import ai.nexus.core.command.Brain
import ai.nexus.core.exec.Executor

/** Jarvis's parts, wired once: what it knows (world), understands (brain), can do (phone, executor) and the session. */
class JarvisApp : Application() {
    lateinit var prefs: Prefs; private set
    lateinit var haptics: Haptics; private set
    lateinit var world: AndroidWorld; private set
    lateinit var brain: Brain; private set
    lateinit var phone: AndroidPhone; private set
    lateinit var executor: Executor; private set
    lateinit var session: Session; private set
    lateinit var pocket: PocketGuard; private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        haptics = Haptics(this)
        world = AndroidWorld(this)
        brain = Brain(world)
        phone = AndroidPhone(this)
        executor = Executor(phone, brain, prefs.execSettings())
        session = Session(this)
        pocket = PocketGuard(this).also { it.start() }
        HeadsetVr.init(this)
        prefs.onChange { executor.settings = prefs.execSettings() }
        world.watch()
        // Read apps and contacts now, so the first command is instant.
        Thread({ runCatching { world.apps(); world.contacts(); brain.understand("open settings"); session.refreshBias(force = true) } }, "jarvis-warm").start()
    }

    companion object {
        fun get(c: Context): JarvisApp = c.applicationContext as JarvisApp
    }
}

/** A system service. They always exist on a phone; this keeps every call site non-null whatever the SDK's annotations say. */
inline fun <reified T : Any> Context.sys(): T =
    requireNotNull(getSystemService(T::class.java)) { "missing system service ${T::class.java.simpleName}" }
