package ai.nexus.core.mind

/**
 * Tells a voice from the room by loudness alone. Android gives a level about twenty times a second; the quiet and loud
 * ends are learned while listening, so it works in a silent bedroom and on a street.
 */
class Loudness {
    private var floor = Float.NaN
    private var peak = Float.NaN
    private var spoke = false

    /** Since when the voice has been silent; null while it is speaking, or when the two can't be told apart. */
    var quietSince: Long? = null
        private set

    /** The voice can be told from the room, and it is speaking right now. */
    val speaking: Boolean get() = spoke && quietSince == null

    /** A voice was heard at all. */
    val heard: Boolean get() = spoke

    fun level(db: Float, now: Long) {
        if (floor.isNaN()) { floor = db; peak = db; return }
        // Both ends jump out quickly and creep back slowly.
        floor += (db - floor) * if (db < floor) 0.4f else 0.004f
        peak += (db - peak) * if (db > peak) 0.5f else 0.006f
        val range = peak - floor
        if (range < 2.5f) return
        if (db > floor + range * 0.35f) { spoke = true; quietSince = null }
        else if (spoke && quietSince == null) quietSince = now
    }

    fun reset() { floor = Float.NaN; peak = Float.NaN; spoke = false; quietSince = null }
}
