package ai.nexus.core

import ai.nexus.core.exec.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/** Several apps opened one right after another: the one named last is the one in front, even if an earlier one pushes itself forward. */
class InFrontTest {
    private val chrome = "com.android.chrome"
    private val youtube = "com.google.android.youtube"
    private val maps = "com.google.android.apps.maps"

    /** Says [said] and then waits the way the runner does while nothing else is asked for. */
    private fun after(vararg said: String, script: FakePhone.() -> Unit): FakePhone {
        val p = FakePhone()
        p.openDelay = 300
        p.script()
        val x = talk(p, *said)
        var looks = 0
        while (true) { val ms = x.tend() ?: break; p.sleep(ms); check(++looks < 200) { "never stops looking: ${p.log}" } }
        p.sleep(5000)
        return p
    }

    private fun talk(p: FakePhone, vararg said: String): Executor {
        val r = Rig(p)
        r.x.begin()
        said.flatMap { r.commands(it) }.forEachIndexed { i, c -> r.x.run(i, c) }
        return r.x
    }

    private fun FakePhone.pushes(pkg: String, ms: Long) { whenOpened = { if (it == pkg) { whenOpened = {}; after(ms) { show(Ui.screen(pkg)) } } } }

    @Test fun `an app that shows another screen late does not cover the last one`() {
        for (ms in listOf(350L, 700L, 1500L, 2900L)) {
            val p = after("open chrome", "open youtube", "open maps") { pushes(chrome, ms) }
            assertEquals(maps, p.foreground(), "$ms ms: ${p.log}")
        }
        // Nothing gets in the way: nothing is opened twice.
        val p = after("open chrome", "open youtube", "open maps") {}
        assertEquals(listOf("open $chrome", "open $youtube", "open $maps"), p.log)
    }

    @Test fun `going home is meant too`() {
        val p = after("open chrome", "go home") { pushes(chrome, 1200) }
        assertEquals(Ui.LAUNCHER, p.foreground(), p.log.toString())
    }

    @Test fun `what the owner does by hand stays`() {
        // They go back to YouTube themselves.
        val p = object : FakePhone() { var touched = 0L; override fun touchedAt(): Long = touched }
        val x = talk(p, "open youtube", "open maps")
        assertEquals(100L, x.tend())
        p.sleep(500); p.touched = p.clock(); p.show(Ui.screen(youtube))
        assertEquals(null, x.tend())
        // Jarvis can't see touches: it keeps its hands off.
        val q = object : FakePhone() { override fun touchedAt(): Long? = null }
        assertEquals(null, talk(q, "open youtube", "open maps").tend())
        // An app of their own choice comes up.
        val w = after("open chrome", "open maps") { whenOpened = { if (it == maps) after(800) { show(Ui.screen("com.whatsapp")) } } }
        assertEquals("com.whatsapp", w.foreground(), w.log.toString())
    }

    @Test fun `a single app is left alone`() {
        val p = after("open chrome") { pushes(chrome, 500) }
        assertEquals(listOf("open $chrome"), p.log)
    }

    @Test fun `one that never comes is not tried forever`() {
        val p = after("open chrome", "open maps") { onOpen = { pkg -> if (pkg == maps) null else Ui.screen(pkg) }; whenOpened = { if (it == maps) after(350) { show(Ui.screen(chrome)) } } }
        assertEquals(4, p.count("open $maps"), p.log.toString())
    }
}
