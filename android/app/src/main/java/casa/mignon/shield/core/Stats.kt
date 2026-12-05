package casa.mignon.shield.core

import casa.mignon.shield.detect.Platform
import org.json.JSONObject

/** One app's counters for one day. */
data class Counts(var blocks: Int = 0, var shortMs: Long = 0, var opens: Int = 0)

/**
 * Daily counters per app: blocks, short-video time, opens. Kept for [KEEP_DAYS] days in one JSON
 * object `{ "2026-12-05": { "instagram": { "b": 3, "ms": 120000, "o": 7 } } }` that the web side's
 * Stats page reads (web/src/lib/stats.ts).
 */
class Stats(
    private val days: MutableMap<String, MutableMap<Platform, Counts>> = sortedMapOf(),
    /** Blocks per mode id and day, kept beside the apps under the day's "modes" key */
    private val modeDays: MutableMap<String, MutableMap<String, Int>> = sortedMapOf(),
) {
    var dirty = false
        private set

    @Synchronized
    fun of(day: String, p: Platform): Counts = days.getOrPut(day) { mutableMapOf() }.getOrPut(p) { Counts() }

    @Synchronized
    fun peek(day: String, p: Platform): Counts = days[day]?.get(p) ?: Counts()

    @Synchronized
    fun block(day: String, p: Platform) { of(day, p).blocks++; dirty = true }
    @Synchronized
    fun open(day: String, p: Platform) { of(day, p).opens++; dirty = true }
    @Synchronized
    fun addShort(day: String, p: Platform, ms: Long) {
        if (ms <= 0) return
        of(day, p).shortMs += ms
        dirty = true
    }

    @Synchronized
    fun blockMode(day: String, id: String) {
        val m = modeDays.getOrPut(day) { mutableMapOf() }
        m[id] = (m[id] ?: 0) + 1
        dirty = true
    }

    @Synchronized
    fun modeBlocks(day: String): Map<String, Int> = modeDays[day]?.toMap() ?: emptyMap()

    @Synchronized
    fun toJson(): JSONObject {
        val o = JSONObject()
        for (day in (days.keys + modeDays.keys).toSortedSet()) {
            val d = JSONObject()
            days[day]?.forEach { (p, c) -> d.put(p.key, JSONObject().put("b", c.blocks).put("ms", c.shortMs).put("o", c.opens)) }
            modeDays[day]?.takeIf { it.isNotEmpty() }?.let { m -> d.put(MODES, JSONObject().also { j -> m.forEach { (k, v) -> j.put(k, v) } }) }
            o.put(day, d)
        }
        return o
    }

    /** Saved: nothing new to write until the next change. */
    @Synchronized
    fun clean() { dirty = false }

    /** Drops days older than the newest KEEP_DAYS (day keys sort as dates). */
    @Synchronized
    fun prune() {
        val keys = (days.keys + modeDays.keys).toSortedSet().toList()
        if (keys.size > KEEP_DAYS) keys.take(keys.size - KEEP_DAYS).forEach { days.remove(it); modeDays.remove(it) }
    }

    companion object {
        const val KEEP_DAYS = 35
        const val MODES = "modes"

        fun parse(text: String?): Stats {
            val map = sortedMapOf<String, MutableMap<Platform, Counts>>()
            val modes = sortedMapOf<String, MutableMap<String, Int>>()
            try {
                val o = JSONObject(text ?: "{}")
                for (day in o.keys()) {
                    val d = o.getJSONObject(day)
                    val apps = mutableMapOf<Platform, Counts>()
                    for (k in d.keys()) {
                        if (k == MODES) {
                            val m = d.getJSONObject(k)
                            modes[day] = m.keys().asSequence().associateWith { m.optInt(it) }.toMutableMap()
                            continue
                        }
                        val p = Platform.of(k) ?: continue
                        val c = d.getJSONObject(k)
                        apps[p] = Counts(c.optInt("b"), c.optLong("ms"), c.optInt("o"))
                    }
                    map[day] = apps
                }
            } catch (e: Exception) {
                // Broken counters start again empty rather than stopping the service
            }
            return Stats(map, modes)
        }
    }
}
