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
class Stats(private val days: MutableMap<String, MutableMap<Platform, Counts>> = sortedMapOf()) {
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
    fun toJson(): JSONObject {
        val o = JSONObject()
        for ((day, apps) in days) {
            val d = JSONObject()
            for ((p, c) in apps) d.put(p.key, JSONObject().put("b", c.blocks).put("ms", c.shortMs).put("o", c.opens))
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
        val keys = days.keys.sorted()
        if (keys.size > KEEP_DAYS) keys.take(keys.size - KEEP_DAYS).forEach { days.remove(it) }
    }

    companion object {
        const val KEEP_DAYS = 35

        fun parse(text: String?): Stats {
            val map = sortedMapOf<String, MutableMap<Platform, Counts>>()
            try {
                val o = JSONObject(text ?: "{}")
                for (day in o.keys()) {
                    val d = o.getJSONObject(day)
                    val apps = mutableMapOf<Platform, Counts>()
                    for (k in d.keys()) {
                        val p = Platform.of(k) ?: continue
                        val c = d.getJSONObject(k)
                        apps[p] = Counts(c.optInt("b"), c.optLong("ms"), c.optInt("o"))
                    }
                    map[day] = apps
                }
            } catch (e: Exception) {
                // Broken counters start again empty rather than stopping the service
            }
            return Stats(map)
        }
    }
}
