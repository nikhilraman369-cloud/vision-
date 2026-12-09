package ai.nexus.core.voice

import kotlin.math.sqrt

/**
 * Knock to talk: two sharp taps on the back of the phone. Reads the accelerometer (m/s², ~100–200 Hz),
 * removes gravity, and looks for two clean spikes 120–650 ms apart with stillness before and after.
 * Walking, shaking or picking the phone up don't count.
 */
class KnockDetector(sensitivity: Float = 1f) {
    private val spike = 2.6f / sensitivity.coerceIn(0.4f, 2.5f)
    private var gx = 0f; private var gy = 0f; private var gz = 0f
    private var primed = 0
    private var lastSpikeAt = -10_000L
    private var firstKnockAt = -10_000L
    private var knocks = 0
    private var calmSince = 0L
    private var lastT = 0L
    private var pendingFireAt = -1L

    /** Feed one sample; true = a double knock just completed. */
    fun onSample(x: Float, y: Float, z: Float, t: Long): Boolean {
        if (primed < 20) { gx = x; gy = y; gz = z; primed++; lastT = t; calmSince = t; return false }
        gx += (x - gx) * 0.08f; gy += (y - gy) * 0.08f; gz += (z - gz) * 0.08f
        val hx = x - gx; val hy = y - gy; val hz = z - gz
        val m = sqrt(hx * hx + hy * hy + hz * hz)
        lastT = t
        // A candidate is waiting for quiet after the second knock.
        if (pendingFireAt > 0) {
            if (m > spike * 0.8f && t - lastSpikeAt > 90) { pendingFireAt = -1; knocks = 0; calmSince = t; return false }   // a third hit: shaking, not knocking
            if (t >= pendingFireAt) { pendingFireAt = -1; knocks = 0; return true }
            return false
        }
        if (m < spike * 0.35f) {
            if (knocks == 0 && t - calmSince > 3000) calmSince = t - 3000
        } else if (m < spike) {
            // Moving, not a knock: the phone isn't still.
            if (knocks == 0) calmSince = t
        }
        if (m >= spike && t - lastSpikeAt > 90) {
            lastSpikeAt = t
            val stillBefore = t - calmSince >= 250
            when {
                knocks == 0 && stillBefore -> { knocks = 1; firstKnockAt = t }
                knocks == 1 && t - firstKnockAt in 120..650 -> { knocks = 2; pendingFireAt = t + 280 }
                else -> { knocks = 0; calmSince = t }
            }
        }
        if (knocks == 1 && t - firstKnockAt > 650) knocks = 0
        return false
    }
}

/**
 * Wave to control: the proximity sensor sees a hand pass over the top of the phone.
 * A quick wave (near for 60–700 ms) = next track; holding the hand there for a second = play/pause.
 * Long "near" (a pocket, a face on a call) is ignored.
 */
class WaveDetector {
    enum class Action { NEXT, PLAY_PAUSE }

    private var nearAt = -1L
    private var heldFired = false
    private var lastAction = -10_000L

    fun onProximity(near: Boolean, t: Long): Action? {
        if (near) { if (nearAt < 0) { nearAt = t; heldFired = false }; return null }
        val start = nearAt
        nearAt = -1
        if (start < 0 || heldFired) return null
        val d = t - start
        if (d in 60..700 && t - lastAction > 900) { lastAction = t; return Action.NEXT }
        return null
    }

    /** Call regularly (e.g. every 100 ms) to detect a hold. */
    fun tick(t: Long): Action? {
        if (nearAt < 0 || heldFired) return null
        val d = t - nearAt
        if (d in 1000..2500 && t - lastAction > 900) { heldFired = true; lastAction = t; return Action.PLAY_PAUSE }
        if (d > 2500) heldFired = true      // a pocket or a face: not a gesture
        return null
    }
}

/**
 * Conversation awareness: lowers music when other people talk (or a sudden loud sound), and brings it back
 * when it's quiet again or only you are talking.
 */
class DuckController(private val restoreAfterMs: Long = 1500, private val minSpeechMs: Long = 300) {
    enum class Action { DUCK, RESTORE }
    /** null = not known yet; true = it's the owner's voice; false = someone else. */
    private var ducked = false
    private var otherSince = -1L
    private var lastOther = -1L
    private var loudUntil = -1L

    val isDucked: Boolean get() = ducked

    /**
     * Feed every ~100 ms. [speech] = voice activity right now; [isOwner] = verdict for the current speech
     * (null = no verdict / no enrolled voice, treated as someone else); [loud] = a sudden loud non-speech sound.
     */
    fun update(t: Long, speech: Boolean, isOwner: Boolean?, loud: Boolean): Action? {
        val other = speech && isOwner != true
        if (other) { if (otherSince < 0) otherSince = t; lastOther = t } else otherSince = -1
        if (loud) loudUntil = t + 2000
        val wantDuck = (other && t - otherSince >= minSpeechMs) || t < loudUntil || (ducked && lastOther >= 0 && t - lastOther < restoreAfterMs)
        if (wantDuck && !ducked) { ducked = true; return Action.DUCK }
        if (!wantDuck && ducked) { ducked = false; return Action.RESTORE }
        return null
    }

    fun reset(): Action? { otherSince = -1; lastOther = -1; loudUntil = -1; return if (ducked) { ducked = false; Action.RESTORE } else null }
}

/** Cosine similarity of two voice embeddings. */
fun cosine(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var d = 0.0; var na = 0.0; var nb = 0.0
    for (i in a.indices) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
    return if (na == 0.0 || nb == 0.0) 0f else (d / (sqrt(na) * sqrt(nb))).toFloat()
}
