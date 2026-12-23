package ai.nexus.app

import android.app.Application
import android.content.Context
import android.util.Log
import android.os.Process
import ai.nexus.app.listen.HeadsetVr
import ai.nexus.app.listen.Session
import ai.nexus.app.phone.AndroidPhone
import ai.nexus.app.phone.AndroidWorld
import ai.nexus.core.command.Directory
import ai.nexus.core.exec.Executor
import ai.nexus.core.exec.Runner

/** Jarvis's parts, wired once: what it knows (world), understands (the model), can do (phone, executor) and the session. */
class JarvisApp : Application() {
    lateinit var prefs: Prefs; private set
    lateinit var haptics: Haptics; private set
    lateinit var world: AndroidWorld; private set
    lateinit var understanding: Understanding; private set
    lateinit var phone: AndroidPhone; private set
    lateinit var executor: Executor; private set
    lateinit var session: Session; private set
    lateinit var runner: Runner; private set
    lateinit var pocket: PocketGuard; private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        haptics = Haptics(this)
        world = AndroidWorld(this)
        val directory = Directory(world)
        understanding = Understanding(this, directory)
        phone = AndroidPhone(this)
        executor = Executor(phone, world, directory, prefs.execSettings())
        session = Session(this)
        runner = Runner(executor, session) { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
        pocket = PocketGuard(this).also { it.start() }
        HeadsetVr.init(this)
        prefs.onChange { executor.settings = prefs.execSettings() }
        world.watch()
        // The model, the apps and the contacts are read now, so the first command finds everything ready.
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY); understanding.load() }, "jarvis-load").start()
        Thread({ runCatching { world.apps(); directory.findApp(listOf("settings")); phone.learnApps(); world.contacts(); directory.findContacts(listOf("mom")); session.refreshNames(force = true) } }, "jarvis-warm").start()
    }

    companion object {
        fun get(c: Context): JarvisApp = c.applicationContext as JarvisApp
    }
}

/** A system service. They always exist on a phone; this keeps every call site non-null whatever the SDK's annotations say. */
/** For the emulator test only: says what is going on when `setprop log.tag.JarvisTrace DEBUG` was run over adb. Silent otherwise. */
inline fun trace(what: () -> String) { if (Log.isLoggable("JarvisTrace", Log.DEBUG)) Log.d("JarvisTrace", what()) }

inline fun <reified T : Any> Context.sys(): T =
    requireNotNull(getSystemService(T::class.java)) { "missing system service ${T::class.java.simpleName}" }
