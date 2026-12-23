package ai.nexus.core.exec

import ai.nexus.core.command.Act
import ai.nexus.core.command.Command
import ai.nexus.core.mind.Order

/**
 * Carries out orders on a thread of its own while the owner keeps talking: one after another, in the order they were
 * said, each the moment the one before it lets go. [begin] when they start talking, [take] what they say, [end] when
 * they stop. Whenever nothing is waiting, the executor puts the owner back where they were.
 */
class Runner(private val x: Executor, private val out: Out, prepare: () -> Unit = {}) {

    /** What happened, called on the runner's thread. */
    interface Out {
        /** Its words are still coming; it is only being got ready. */
        fun preparing(id: Int, command: Command) {}
        fun started(id: Int, command: Command)
        fun finished(id: Int, command: Command, outcome: Outcome)
        /** Nothing is waiting, and the owner is back in the app they were in if a step had left it. */
        fun rested() {}
        /** Everything that was asked for is done, and nobody is talking. */
        fun done()
    }

    private sealed interface Job {
        data object Begin : Job
        data object End : Job
        class Do(val order: Order) : Job
    }

    private val lock = Object()
    private val queue = ArrayDeque<Pair<Int, Job>>()
    /** Goes up with every [cancel]: jobs of an earlier round are over. */
    private var round = 0
    @Volatile private var running: Int? = null

    /** The step that is running now was called off. */
    val cancelled: Boolean get() { val r = running ?: return false; return synchronized(lock) { r != round } }

    /** Nothing is running or waiting. */
    val free: Boolean get() = synchronized(lock) { running == null && queue.isEmpty() }

    init {
        x.waiting = { synchronized(lock) { queue.isNotEmpty() } }
        Thread({ prepare(); loop() }, "jarvis-run").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
    }

    fun begin() = put(Job.Begin)

    fun end() = put(Job.End)

    fun take(orders: List<Order>) = orders.forEach { put(Job.Do(it)) }

    /** Forgets what is waiting and stops what is running. */
    fun cancel() = synchronized(lock) { round++; queue.clear(); lock.notifyAll() }

    private fun put(j: Job) = synchronized(lock) {
        // Only the newest version of a step counts: the longer one says everything the shorter one did.
        if (j is Job.Do && j.order !is Order.Drop) queue.removeAll { (_, q) -> q is Job.Do && q.order is Order.Draft && q.order.id == j.order.id }
        queue.addLast(round to j)
        lock.notifyAll()
    }

    private fun loop() {
        while (true) {
            val job = next()
            runCatching { work(job) }
        }
    }

    /** The next job. Until there is one, the apps that were just opened are looked after; a job never waits for that. */
    private fun next(): Job {
        while (true) {
            synchronized(lock) {
                queue.removeFirstOrNull()?.let { (r, j) -> running = r; return j }
                running = null
            }
            val pause = runCatching { x.tend() }.getOrNull()
            synchronized(lock) { if (queue.isEmpty()) lock.wait(pause ?: 0) }
        }
    }

    private fun work(job: Job) {
        when (job) {
            Job.Begin -> x.begin()
            Job.End -> { out.done(); rest() }
            is Job.Do -> when (val o = job.order) {
                is Order.Draft -> { out.preparing(o.id, o.command); x.draft(o.id, o.command) }
                is Order.Drop -> { x.drop(o.id); rest() }
                is Order.Run -> {
                    // Unless there is something to take back, there is nothing to do and nothing to show.
                    if (o.command.act == Act.CANCEL && o.command.key("step") == null) return
                    out.started(o.id, o.command)
                    val r = x.run(o.id, o.command)
                    out.finished(o.id, o.command, if (cancelled) Outcome.fail("Stopped") else r)
                    rest()
                }
            }
        }
    }

    private fun rest() {
        if (synchronized(lock) { queue.isNotEmpty() }) return
        x.idle()
        out.rested()
    }
}
