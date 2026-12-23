package ai.nexus.core

import ai.nexus.core.command.Brain
import ai.nexus.core.command.Command
import ai.nexus.core.command.Directory
import ai.nexus.core.exec.Executor
import ai.nexus.core.exec.Outcome
import ai.nexus.core.exec.Runner
import ai.nexus.core.mind.Order
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Orders are carried out in order on a thread of their own, and can be called off at any moment. */
class RunnerTest {
    private class Notes : Runner.Out {
        val lines = LinkedBlockingQueue<String>()
        override fun started(id: Int, command: Command) { lines += "start $id ${command.act}" }
        override fun finished(id: Int, command: Command, outcome: Outcome) { lines += "end $id ${if (outcome.ok) "ok" else outcome.text}" }
        override fun done() { lines += "done" }
        fun next(): String? = lines.poll(3, TimeUnit.SECONDS)
    }

    private fun command(phone: FakePhone, said: String): Command = Brain(phone.world).understand(said).commands.single()

    @Test fun `steps run in the order they were said and then everything is done`() {
        val p = FakePhone()
        val n = Notes()
        val r = Runner(Executor(p, p.world, Directory(p.world)), n)
        r.begin()
        r.take(listOf(Order.Run(1, command(p, "open whatsapp"))))
        r.take(listOf(Order.Run(2, command(p, "open youtube"))))
        r.end()
        assertEquals(listOf("start 1 OPEN_APP", "end 1 ok", "start 2 OPEN_APP", "end 2 ok", "done"), List(5) { n.next() })
        assertEquals(listOf("open com.whatsapp", "open com.google.android.youtube"), p.log)
    }

    @Test fun `calling off stops the running step and forgets the rest`() {
        val inside = CountDownLatch(1)
        val go = CountDownLatch(1)
        val p = object : FakePhone() {
            override fun openApp(pkg: String): Boolean { inside.countDown(); go.await(3, TimeUnit.SECONDS); return super.openApp(pkg) }
        }
        val n = Notes()
        val r = Runner(Executor(p, p.world, Directory(p.world)), n)
        r.begin()
        r.take(listOf(Order.Run(1, command(p, "open whatsapp")), Order.Run(2, command(p, "open youtube"))))
        assertTrue(inside.await(3, TimeUnit.SECONDS))
        r.cancel()
        assertTrue(r.cancelled)
        go.countDown()
        assertEquals(listOf("start 1 OPEN_APP", "end 1 Stopped"), List(2) { n.next() })
        // The next command starts fresh.
        r.begin(); r.take(listOf(Order.Run(1, command(p, "go home")))); r.end()
        assertEquals(listOf("start 1 HOME", "end 1 ok", "done"), List(3) { n.next() })
        assertNull(n.lines.poll(100, TimeUnit.MILLISECONDS))
        assertEquals(listOf("open com.whatsapp", "global HOME"), p.log)
    }
}
