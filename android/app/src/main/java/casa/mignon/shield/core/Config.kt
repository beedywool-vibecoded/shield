package casa.mignon.shield.core

import casa.mignon.shield.detect.Platform
import org.json.JSONArray
import org.json.JSONObject

// What the person chose, as the web side sends it (web/src/lib/config.ts is the same shape: a
// contract). The native side keeps it and enforces it; the web side only shows and edits it.

data class AppRule(
    /** Block this app's short videos */
    val on: Boolean = true,
    /** Minutes of short videos allowed each day before blocking starts (0: none) */
    val minutes: Int = 0,
    /**
     * Block every short video, even one opened on purpose (from a chat, a link, a search, a profile).
     * False: only the feed and the swipe to the next video ([Platform.opens] apps; the others always
     * block everything).
     */
    val all: Boolean = false,
)

/**
 * When blocking applies: always, or from `from` to `to` (minutes of the day; `to` before `from`
 * runs past midnight) on `days` (1 = Monday … 7 = Sunday, the day the window starts).
 */
data class Schedule(val always: Boolean = true, val from: Int = 9 * 60, val to: Int = 18 * 60, val days: Set<Int> = (1..7).toSet()) {
    /** Is minute `m` of the week (0 = Monday 00:00) inside the schedule? */
    fun covers(m: Int): Boolean {
        if (always) return true
        if (days.isEmpty() || from == to) return false
        val day = m / 1440 + 1
        val min = m % 1440
        if (from < to) return day in days && min >= from && min < to
        // Past midnight: the evening part belongs to today, the morning part to yesterday
        val yesterday = if (day == 1) 7 else day - 1
        return (day in days && min >= from) || (yesterday in days && min < to)
    }
}

data class Friction(
    /** Apps (platform keys) that show the wait screen before opening */
    val apps: Set<String> = emptySet(),
    val seconds: Int = 10,
)

data class Config(
    /** The main switch */
    val enabled: Boolean = true,
    val apps: Map<Platform, AppRule> = Platform.entries.associateWith { AppRule() },
    val schedule: Schedule = Schedule(),
    val friction: Friction = Friction(),
) {
    fun rule(p: Platform): AppRule = apps[p] ?: AppRule(on = false)

    fun toJson(): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("apps", JSONObject().also { o ->
            Platform.entries.forEach { p -> o.put(p.key, JSONObject().put("on", rule(p).on).put("minutes", rule(p).minutes).put("all", rule(p).all)) }
        })
        .put("schedule", JSONObject()
            .put("always", schedule.always)
            .put("from", schedule.from)
            .put("to", schedule.to)
            .put("days", JSONArray(schedule.days.sorted())))
        .put("friction", JSONObject().put("apps", JSONArray(friction.apps.sorted())).put("seconds", friction.seconds))

    companion object {
        val FRICTION_SECONDS = listOf(5, 10, 20, 30)
        const val MAX_MINUTES = 240

        /** Reads what the web side (or a backup) sent; unknown or broken values fall back to safe ones. */
        fun parse(o: JSONObject): Config {
            val apps = o.optJSONObject("apps") ?: JSONObject()
            val s = o.optJSONObject("schedule") ?: JSONObject()
            val f = o.optJSONObject("friction") ?: JSONObject()
            val days = s.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it in 1..7 }.toSet() } ?: (1..7).toSet()
            val fa = f.optJSONArray("apps")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { Platform.of(it) != null }.toSet() } ?: emptySet()
            return Config(
                enabled = o.optBoolean("enabled", true),
                apps = Platform.entries.associateWith { p ->
                    val a = apps.optJSONObject(p.key)
                    if (a == null) AppRule() else AppRule(a.optBoolean("on", true), a.optInt("minutes", 0).coerceIn(0, MAX_MINUTES), a.optBoolean("all", false))
                },
                schedule = Schedule(
                    always = s.optBoolean("always", true),
                    from = s.optInt("from", 9 * 60).coerceIn(0, 1439),
                    to = s.optInt("to", 18 * 60).coerceIn(0, 1439),
                    days = days,
                ),
                friction = Friction(fa, f.optInt("seconds", 10).let { sec -> FRICTION_SECONDS.firstOrNull { it >= sec } ?: 30 }),
            )
        }

        fun parse(text: String?): Config = try { if (text.isNullOrBlank()) Config() else parse(JSONObject(text)) } catch (e: Exception) { Config() }
    }
}
