package ai.nexus.core.mind

import ai.nexus.core.FakePhone
import ai.nexus.core.FakeWorld
import ai.nexus.core.Rig
import ai.nexus.core.command.Act
import ai.nexus.core.command.Command
import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals

/** From the sentence to what the phone is told, for everything that lives in the clock. It is half past two on a Saturday. */
class ClockTest {
    private fun told(said: String, wordMs: Long = 330, undo: Boolean = false): String {
        val p = FakePhone(FakeWorld())
        val x = Rig(p).x
        x.begin()
        for (f in Bench.say(said, wordMs = wordMs).fired) x.run(f.id, f.command)
        x.idle()
        if (undo) x.begin()
        if (undo) x.run(99, Command(Act.UNDO, emptyMap(), emptyMap(), "undo", 1.0))
        return (p.starts.map { s ->
            fun extra(name: String) = s.extras["android.intent.extra.alarm.$name"]
            val time = if (extra("HOUR") != null) " %02d:%02d".format(extra("HOUR"), extra("MINUTES")) else extra("LENGTH")?.let { " $it s" } ?: ""
            s.action.orEmpty().substringAfterLast('.') + time + (extra("DAYS")?.let { " $it" } ?: "")
        } + p.log.filter { it.startsWith("remind") || it.startsWith("forget") }).joinToString(" | ")
    }

    private fun parts(s: String) = s.split(" | ").toSet()

    @Test fun `what the clock is told`() {
        assumeTrue(Bench.ready)
        val want = """
            set an alarm for 6 and 7 am => SET_ALARM 06:00 | SET_ALARM 07:00
            set an alarm for 6 am and an alarm for 7 am => SET_ALARM 06:00 | SET_ALARM 07:00
            wake me up at 6 30 on weekdays => SET_ALARM 06:30 [2, 3, 4, 5, 6]
            wake me up at 9 on weekends => SET_ALARM 09:00 [7, 1]
            set timers for 5 and 10 minutes => SET_TIMER 300 s | SET_TIMER 600 s
            remind me to take medicine at 8 am and 8 pm => remind Take medicine @ 2026-12-13T08:00 | remind Take medicine @ 2026-12-12T20:00
            remind me to take medicine every day at 8 am => remind Take medicine @ 2026-12-13T08:00 on 1234567
            every monday at 9 remind me to submit the report => remind Submit the report @ 2026-12-14T09:00 on 1
            remind me to drink water every 2 hours => remind Drink water @ 2026-12-12T16:30 every 7200
        """.trimIndent().lines().map { l -> l.split(" => ") }
        assertEquals(want.joinToString("\n") { it[1] }, want.joinToString("\n") { told(it[0]) })
    }

    /** Said so slowly that the alarm at seven is set before the "30" comes: it makes room for the right one. */
    @Test fun `a corrected alarm takes the place of the first`() {
        assumeTrue(Bench.ready)
        assertEquals("SET_ALARM 19:00 | DISMISS_ALARM 19:00 | SET_ALARM 19:30", told("set an alarm for 7 30", wordMs = 1500))
        // "7", then "7 am", then one more that leaves the first alone.
        assertEquals("SET_ALARM 19:00 | DISMISS_ALARM 19:00 | SET_ALARM 07:00 | SET_ALARM 08:00", told("set an alarm for 7 am and 8 am", wordMs = 1500))
    }

    @Test fun `undo takes back all of it`() {
        assumeTrue(Bench.ready)
        assertEquals(parts("SET_ALARM 06:00 | SET_ALARM 07:00 | DISMISS_ALARM 06:00 | DISMISS_ALARM 07:00"), parts(told("set an alarm for 6 am and an alarm for 7 am", undo = true)))
        assertEquals("remind Take medicine @ 2026-12-13T08:00 | remind Take medicine @ 2026-12-12T20:00 | forget Take medicine @ 2026-12-13T08:00 | forget Take medicine @ 2026-12-12T20:00", told("remind me to take medicine at 8 am and 8 pm", undo = true))
    }
}
