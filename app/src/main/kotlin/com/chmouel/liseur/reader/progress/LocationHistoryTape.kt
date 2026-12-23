package com.chmouel.liseur.reader.progress

import android.util.Log
import org.json.JSONArray
import org.readium.r2.shared.publication.Locator

/**
 * Bounded per-book navigation tape (`MAX_ENTRIES = 20`) supporting
 * time-unbounded `Text <-> Reference` ping-pong and backward jump history.
 *
 * Pure Kotlin state machine with zero Android runtime requirements for JVM tests.
 */
data class LocationHistoryTape(
    val entries: List<String> = emptyList(),
    val cursorIndex: Int = -1,
    val alternateIndex: Int = -1,
) {
    val hasHistory: Boolean
        get() = cursorIndex in entries.indices && alternateIndex in entries.indices && cursorIndex != alternateIndex

    val hasStepBack: Boolean
        get() = cursorIndex > 0 && cursorIndex in entries.indices

    fun currentEntry(): String? = entries.getOrNull(cursorIndex)

    fun alternateEntry(): String? = entries.getOrNull(alternateIndex)

    /**
     * Records a navigation jump from [origin] to [destination].
     *
     * Truncates any stale forward entries beyond [cursorIndex], appends [origin]
     * (unless equivalent to the active entry) and [destination], positions
     * `cursorIndex` on [destination] and `alternateIndex` on the origin slot,
     * and front-trims oldest entries beyond [MAX_ENTRIES] while keeping both
     * active indices aligned. No-op when `samePlace(origin, destination)` holds.
     */
    fun recordJump(
        originJson: String,
        origin: Locator,
        destinationJson: String,
        destination: Locator,
        samePlace: (Locator, Locator) -> Boolean,
    ): LocationHistoryTape {
        if (samePlace(origin, destination)) return this
        val prefix = if (cursorIndex in entries.indices) {
            entries.subList(0, cursorIndex + 1).toMutableList()
        } else {
            mutableListOf()
        }
        val appendOrigin = prefix.isEmpty() ||
            run {
                val tail = parseLocator(prefix.last())
                tail == null || !samePlace(tail, origin)
            }
        if (appendOrigin) {
            prefix.add(originJson)
        }
        prefix.add(destinationJson)
        val rawCursor = prefix.lastIndex
        val rawAlternate = if (rawCursor >= 1) rawCursor - 1 else -1
        val excess = (prefix.size - MAX_ENTRIES).coerceAtLeast(0)
        val trimmed = if (excess > 0) prefix.drop(excess) else prefix
        val nextCursor = rawCursor - excess
        val nextAlternate = if (rawAlternate >= excess) rawAlternate - excess else -1
        return LocationHistoryTape(
            entries = trimmed,
            cursorIndex = nextCursor,
            alternateIndex = nextAlternate,
        )
    }

    /**
     * Toggles between the active [cursorIndex] and [alternateIndex] pair.
     *
     * Captures [currentHereJson] at `entries[cursorIndex]` so turning pages inside
     * a reference or main-text section preserves the departure page on ping-pong,
     * unless [currentHere] is already on the same location as the partner slot
     * (preventing manual paging to the partner from collapsing both endpoints).
     */
    fun pingPong(
        currentHereJson: String,
        currentHere: Locator,
        samePlace: (Locator, Locator) -> Boolean,
    ): Pair<LocationHistoryTape, String>? {
        if (cursorIndex !in entries.indices || alternateIndex !in entries.indices || cursorIndex == alternateIndex) {
            return null
        }
        val targetJson = entries[alternateIndex]
        val targetLocator = parseLocator(targetJson)
        val mutable = entries.toMutableList()
        if (targetLocator == null || !samePlace(currentHere, targetLocator)) {
            mutable[cursorIndex] = currentHereJson
        }
        val updated = copy(
            entries = mutable,
            cursorIndex = alternateIndex,
            alternateIndex = cursorIndex,
        )
        return updated to targetJson
    }

    /**
     * Steps one entry backward toward older anchors (`cursorIndex - 1`), capturing
     * [currentHereJson] at the outgoing slot and making it the ping-pong partner.
     * Returns `null` when `cursorIndex <= 0`.
     */
    fun stepBack(currentHereJson: String): Pair<LocationHistoryTape, String>? {
        if (cursorIndex <= 0 || cursorIndex !in entries.indices) return null
        val targetIndex = cursorIndex - 1
        val targetJson = entries[targetIndex]
        val mutable = entries.toMutableList()
        mutable[cursorIndex] = currentHereJson
        val updated = copy(
            entries = mutable,
            cursorIndex = targetIndex,
            alternateIndex = cursorIndex,
        )
        return updated to targetJson
    }

    fun encodeJson(): String {
        val array = JSONArray()
        for (entry in entries) {
            array.put(entry)
        }
        return array.toString()
    }

    companion object {
        private const val TAG = "LocationHistoryTape"
        const val MAX_ENTRIES = 20
        val Empty = LocationHistoryTape()

        fun decodeJson(
            raw: String?,
            cursorIndex: Int,
            alternateIndex: Int,
            onWarn: (String, Throwable?) -> Unit = { msg, err ->
                runCatching { if (err != null) Log.w(TAG, msg, err) else Log.w(TAG, msg) }
            },
        ): LocationHistoryTape {
            if (raw.isNullOrBlank()) return Empty
            val parsed = try {
                val json = JSONArray(raw)
                val list = ArrayList<String>(json.length())
                for (i in 0 until json.length()) {
                    val item = json.optString(i, "")
                    if (item.isBlank() || parseLocator(item) == null) {
                        onWarn("Corrupt locator entry at index $i in history_entries_json; resetting tape", null)
                        return Empty
                    }
                    list.add(item)
                }
                list
            } catch (t: Exception) {
                onWarn("Malformed history_entries_json; resetting tape", t)
                return Empty
            }
            if (parsed.isEmpty()) return Empty
            val bounded = if (parsed.size > MAX_ENTRIES) parsed.takeLast(MAX_ENTRIES) else parsed
            if (cursorIndex !in bounded.indices) {
                onWarn("Out-of-range cursor_index=$cursorIndex for size=${bounded.size}; resetting tape", null)
                return Empty
            }
            val validAlt = if (alternateIndex in bounded.indices && alternateIndex != cursorIndex) {
                alternateIndex
            } else {
                -1
            }
            return LocationHistoryTape(
                entries = bounded,
                cursorIndex = cursorIndex,
                alternateIndex = validAlt,
            )
        }

        internal fun parseLocator(json: String): Locator? = try {
            Locator.fromJSON(org.json.JSONObject(json))
        } catch (_: Exception) {
            null
        }
    }
}
