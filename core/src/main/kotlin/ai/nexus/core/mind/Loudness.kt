package ai.nexus.core.mind

/**
 * How long a word takes to show up after it was spoken. That depends on the phone, the recogniser and the internet, so
 * it is learned from every sentence: words that still arrive when the voice is already silent show how far behind they are.
 */
class Lag(@Volatile var ms: Long = 200) {
    /** The latest word that came during the current silence, in milliseconds after it began. */
    private var last = 0L

    /** A new word came [after] milliseconds into a silence. */
    fun late(after: Long) {
        // That long after, it isn't an old word but a voice too soft to be noticed.
        if (after > MOST) return
        last = maxOf(last, after)
        ms = maxOf(ms, after)
    }

    /** A silence of [length] milliseconds is over. A short one is only the gap between two words and tells nothing. */
    fun over(length: Long) {
        if (length >= MOST && last < ms) ms -= (ms - last) / 4
        last = 0
    }

    private companion object { const val MOST = 900L }
}

/**
 * Tells a voice from the room by loudness alone. Android gives a level about twenty times a second; the quiet and loud
 * ends are learned while listening, so it works in a silent bedroom and on a street.
 */
class Loudness {
    private var floor = Float.NaN
    private var peak = Float.NaN
    private var spoke = false
    private var count = 0

    /** Since when the voice has been silent; null while it is speaking, or when the two can't be told apart. */
    var quietSince: Long? = null
        private set

    /** The voice can be told from the room, and it is speaking right now. */
    val speaking: Boolean get() = spoke && quietSince == null

    /** Whether a voice was heard at all; null while there was too little sound to tell. */
    val heard: Boolean? get() = if (spoke) true else if (count >= 8) false else null

    fun level(db: Float, now: Long) {
        count++
        if (floor.isNaN()) { floor = db; peak = db; return }
        // Both ends jump out quickly and creep back slowly.
        floor += (db - floor) * if (db < floor) 0.4f else 0.004f
        peak += (db - peak) * if (db > peak) 0.5f else 0.006f
        val range = peak - floor
        if (range < 2.5f) return
        if (db > floor + range * 0.35f) { spoke = true; quietSince = null }
        else if (spoke && quietSince == null) quietSince = now
    }

    fun reset() { floor = Float.NaN; peak = Float.NaN; spoke = false; count = 0; quietSince = null }
}
