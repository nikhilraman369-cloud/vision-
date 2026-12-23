package ai.nexus.core.command

/**
 * A step as one line of text, kept until it is due ("stop the music in 30 minutes"), and back. It is what was understood
 * when it was said, so nothing has to be understood again.
 */
object Packed {
    private const val PART = "\u001e"
    private const val FIELD = "\u001f"

    /** What Jarvis may do later without anybody watching. Nobody is called or written to that way. */
    val alone = setOf(
        Act.PAUSE, Act.STOP, Act.RESUME, Act.PLAY, Act.LOCK, Act.TOGGLE, Act.RINGER, Act.VOLUME, Act.BRIGHTNESS, Act.MUTE, Act.UNMUTE,
        Act.CLOSE_APP, Act.CLOSE_ALL, Act.OPEN_APP, Act.HOME, Act.SCREENSHOT, Act.PHOTO, Act.SELFIE,
    )

    fun write(c: Command): String = (listOf(c.act.name) + c.fixed.map { (k, v) -> k + FIELD + v } +
        c.slots.map { (k, v) -> listOf(k, v.kind.name, v.app?.label ?: v.raw, v.key ?: "", v.keys.joinToString(","), v.num?.toString() ?: "").joinToString(FIELD) }).joinToString(PART)

    fun read(s: String): Command? = runCatching {
        val parts = s.split(PART)
        val fixed = LinkedHashMap<String, String>()
        val slots = LinkedHashMap<String, Value>()
        for (p in parts.drop(1)) {
            val f = p.split(FIELD)
            if (f.size == 2) { fixed[f[0]] = f[1]; continue }
            val kind = Kind.valueOf(f[1])
            slots[f[0]] = Value(kind, f[2], f[2].lowercase().split(' '), 1.0, key = f[3].ifEmpty { null }, keys = f[4].split(',').filter { it.isNotEmpty() },
                num = f[5].toDoubleOrNull(), app = if (kind == Kind.APP) AppInfo(f[2], f[3]) else null)
        }
        Command(Act.valueOf(parts[0]), slots, fixed).takeIf { it.act in alone }
    }.getOrNull()
}
