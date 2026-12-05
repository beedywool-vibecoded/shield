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

/**
 * A mode: whole apps (package names) blocked from opening while it is on. On by hand or by a Beacon
 * tag (`on`), or during its `schedule` (null: none; `always` is false there). Only while Shield is on
 * and not paused ([Modes.active]).
 */
data class Mode(
    val id: String,
    val name: String,
    /** One of [Config.MODE_ICONS] (a web icon name) */
    val icon: String = Config.MODE_ICONS.first(),
    val apps: Set<String> = emptySet(),
    val on: Boolean = false,
    val schedule: Schedule? = null,
)

data class Config(
    /** The main switch */
    val enabled: Boolean = true,
    val apps: Map<Platform, AppRule> = Platform.entries.associateWith { AppRule() },
    val schedule: Schedule = Schedule(),
    val friction: Friction = Friction(),
    val modes: List<Mode> = emptyList(),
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
        .put("modes", JSONArray().also { a ->
            modes.forEach { m ->
                a.put(JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("icon", m.icon)
                    .put("apps", JSONArray(m.apps.sorted()))
                    .put("on", m.on)
                    .put("schedule", m.schedule?.let { JSONObject().put("from", it.from).put("to", it.to).put("days", JSONArray(it.days.sorted())) } ?: JSONObject.NULL))
            }
        })

    companion object {
        val FRICTION_SECONDS = listOf(5, 10, 20, 30)
        const val MAX_MINUTES = 240
        /** The icons a mode may take (web/src/lib/config.ts MODE_ICONS, names in web/src/icons.ts) */
        val MODE_ICONS = listOf("focus", "work", "sleep", "school", "book", "sport", "family", "drive")
        const val MAX_MODES = 20
        const val MAX_MODE_APPS = 300
        const val MAX_NAME = 30
        private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

        private fun days(a: JSONArray?): Set<Int> =
            a?.let { (0 until it.length()).map { i -> it.optInt(i) }.filter { d -> d in 1..7 }.toSet() } ?: (1..7).toSet()

        /** One mode from JSON, or null when it has no id or name. Apps Shield never blocks are dropped. */
        fun parseMode(o: JSONObject): Mode? {
            val id = o.optString("id").trim().take(40)
            val name = o.optString("name").trim().take(MAX_NAME)
            if (id.isEmpty() || name.isEmpty()) return null
            val a = o.optJSONArray("apps")
            val apps = (0 until (a?.length() ?: 0)).map { a!!.optString(it).trim() }
                .filter { PACKAGE.matches(it) && !Modes.neverBlocked(it) }.take(MAX_MODE_APPS).toSet()
            val s = o.optJSONObject("schedule")
            return Mode(
                id = id,
                name = name,
                icon = o.optString("icon").takeIf { it in MODE_ICONS } ?: MODE_ICONS.first(),
                apps = apps,
                on = o.optBoolean("on", false),
                schedule = s?.let {
                    Schedule(always = false, from = it.optInt("from", 9 * 60).coerceIn(0, 1439), to = it.optInt("to", 18 * 60).coerceIn(0, 1439), days = days(it.optJSONArray("days")))
                },
            )
        }

        /** Reads what the web side (or a backup) sent; unknown or broken values fall back to safe ones. */
        fun parse(o: JSONObject): Config {
            val apps = o.optJSONObject("apps") ?: JSONObject()
            val s = o.optJSONObject("schedule") ?: JSONObject()
            val f = o.optJSONObject("friction") ?: JSONObject()
            val days = days(s.optJSONArray("days"))
            // Configs from before modes have none
            val ma = o.optJSONArray("modes") ?: JSONArray()
            val modes = (0 until ma.length()).mapNotNull { ma.optJSONObject(it)?.let(::parseMode) }
                .distinctBy { it.id }.take(MAX_MODES)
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
                modes = modes,
            )
        }

        fun parse(text: String?): Config = try { if (text.isNullOrBlank()) Config() else parse(JSONObject(text)) } catch (e: Exception) { Config() }
    }
}
