package ai.nexus.core.memory

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Reads as much as it can of a saved file that no longer decodes in one go: a field that changed type
 * between versions, an option that was renamed, one damaged entry. Without this, one bad entry would
 * make the whole file load as empty, and the next save would overwrite everything.
 *
 * Every field of the stored classes has a default, so each top-level field is tried on its own, and a
 * field that fails is narrowed down: each entry of a list, or each key of an object (a map, or a nested
 * settings class), is tried separately. What decodes is kept; what doesn't is dropped and counted.
 */
object Salvage {
    data class Result<T>(val value: T, val dropped: Int)

    /** Null only when the text isn't a JSON object at all (or nothing at all can be read from it). */
    fun <T> decode(json: Json, ser: KSerializer<T>, text: String): Result<T>? {
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        var dropped = 0
        val kept = LinkedHashMap<String, JsonElement>()
        for ((key, value) in root) {
            if (fits(json, ser, key, value)) { kept[key] = value; continue }
            when (value) {
                is JsonArray -> {
                    val good = value.filter { fits(json, ser, key, JsonArray(listOf(it))) }
                    dropped += value.size - good.size
                    // An empty list is left out, so the field keeps its default (e.g. the built-in modes).
                    if (good.isNotEmpty()) kept[key] = JsonArray(good)
                }
                is JsonObject -> {
                    val good = value.entries.filter { (k, v) -> fits(json, ser, key, JsonObject(mapOf(k to v))) }
                    dropped += value.size - good.size
                    if (good.isNotEmpty()) kept[key] = JsonObject(good.associate { it.key to it.value })
                }
                else -> dropped++
            }
        }
        val value = runCatching { json.decodeFromJsonElement(ser, JsonObject(kept)) }.getOrNull() ?: return null
        return Result(value, dropped)
    }

    private fun <T> fits(json: Json, ser: KSerializer<T>, key: String, value: JsonElement): Boolean =
        runCatching { json.decodeFromJsonElement(ser, JsonObject(mapOf(key to value))) }.isSuccess
}
