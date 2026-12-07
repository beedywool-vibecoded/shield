package casa.mignon.shield.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** The usage events Shield reads (UsageStatsManager.queryEvents), with no Android in sight. */
enum class UType { RESUMED, PAUSED, STOPPED, SCREEN_ON, SCREEN_OFF, SHUTDOWN }

/** `cls`: the activity's class (an app moving between its own screens resumes one before the last stops) */
data class UEvent(val t: Long, val type: UType, val pkg: String = "", val cls: String = "")

/**
 * One day's screen time, as Shield keeps it (Android drops its events after about a week).
 * `awakeFrom`..`awakeTo` is the day's awake span (see [Usage.summarize]); 0..0 when the screen
 * never came on. `onMs` is the screen-on time inside it, so screen off while awake = span - onMs.
 */
data class DaySummary(
    val day: String,
    val totalMs: Long,
    /** Screen time per local hour of the day (0..23) */
    val hours: LongArray,
    /** Screen time per app, only apps used at least [Usage.MIN_APP_MS] */
    val apps: Map<String, Long>,
    val awakeFrom: Long,
    val awakeTo: Long,
    val onMs: Long,
) {
    val awakeMs: Long get() = (awakeTo - awakeFrom).coerceAtLeast(0)

    fun toJson(): JSONObject = JSONObject()
        .put("t", totalMs)
        .put("h", JSONArray().also { a -> hours.forEach { a.put(it) } })
        .put("a", JSONObject().also { o -> apps.forEach { (k, v) -> o.put(k, v) } })
        .put("f", awakeFrom)
        .put("e", awakeTo)
        .put("on", onMs)

    override fun equals(other: Any?) = other is DaySummary && toJson().toString() == other.toJson().toString()
    override fun hashCode() = toJson().toString().hashCode()

    companion object {
        fun parse(day: String, o: JSONObject): DaySummary {
            val h = o.optJSONArray("h")
            val a = o.optJSONObject("a")
            return DaySummary(
                day,
                o.optLong("t"),
                LongArray(24) { h?.optLong(it) ?: 0 },
                a?.keys()?.asSequence()?.associateWith { a.optLong(it) } ?: emptyMap(),
                o.optLong("f"),
                o.optLong("e"),
                o.optLong("on"),
            )
        }
    }
}

/**
 * Screen time from usage events, the way Digital Wellbeing counts it:
 * - **Screen time** is the time an app is in front (RESUMED until PAUSED / STOPPED, another app's
 *   RESUMED, the screen going off or the phone shutting down) while the screen is interactive. The
 *   launchers and System UI ([excluded]) don't count, every other app does (Shield too).
 * - Spans are split at midnight and at each local hour (a DST day simply has 23 or 25 hours; a
 *   repeated hour adds into the same slot).
 * - **Awake span** of a day: from the end of the night to the last screen-off of the day. The night
 *   is the longest screen-off stretch of at least [NIGHT_MS] that ends between midnight and noon;
 *   with none (a short night, the phone on), the span starts at the day's first screen-on. A day's
 *   end is midnight (or now, for today). So a check at 00:30 before sleeping belongs to the night,
 *   not to the next day's awake time.
 */
object Usage {
    const val MIN_APP_MS = 60_000L
    const val NIGHT_MS = 3 * 3_600_000L
    private const val HOUR_MS = 3_600_000L

    private data class Span(val pkg: String, val a: Long, val b: Long)

    /**
     * Summaries of [days], from the events between [from] (the query's start: at least 12 h before
     * the first day, so the night before is known) and [now].
     */
    fun summarize(
        events: List<UEvent>,
        from: Long,
        now: Long,
        days: List<LocalDate>,
        zone: ZoneId,
        excluded: Set<String>,
    ): List<DaySummary> {
        val sorted = events.filter { it.t in from..now }.sortedBy { it.t }
        val (apps, screen) = spans(sorted, from, now, excluded)
        val counted = clip(apps, screen)
        return days.map { d -> day(d, counted, screen, from, now, zone) }
    }

    /** App spans (excluded apps left out) and screen-on spans, in time order. */
    private fun spans(events: List<UEvent>, from: Long, now: Long, excluded: Set<String>): Pair<List<Span>, List<Span>> {
        val apps = mutableListOf<Span>()
        val screen = mutableListOf<Span>()
        val hasScreen = events.any { it.type == UType.SCREEN_ON || it.type == UType.SCREEN_OFF }
        var on: Boolean? = null
        var onAt = from
        var fg: String? = null
        var fgAt = from
        // The front app's activities still resumed: it leaves when the last one pauses or stops
        val live = mutableSetOf<String>()
        var seenApp = false

        fun closeApp(t: Long) {
            val p = fg ?: return
            if (p !in excluded && t > fgAt) apps += Span(p, fgAt, t)
            fg = null
            live.clear()
        }
        fun screenOff(t: Long) {
            // Off with no on seen: the screen was on when the window opened
            if (on != false && t > onAt) screen += Span("", if (on == true) onAt else from, t)
            on = false
            closeApp(t)
        }

        for (e in events) {
            when (e.type) {
                UType.RESUMED -> {
                    seenApp = true
                    if (fg != e.pkg) { closeApp(e.t); fg = e.pkg; fgAt = e.t }
                    live += e.cls
                    // An app in front means the screen is on, whatever was (not) said before
                    if (on == null) { on = true; onAt = e.t }
                }
                UType.PAUSED, UType.STOPPED -> {
                    // The first app event closing an app nobody saw open: it was in front since the start
                    if (!seenApp && fg == null && e.pkg !in excluded && e.t > from) apps += Span(e.pkg, from, e.t)
                    seenApp = true
                    if (fg == e.pkg) {
                        live -= e.cls
                        if (live.isEmpty()) closeApp(e.t)
                    }
                }
                UType.SCREEN_ON -> if (on != true) { on = true; onAt = e.t }
                UType.SCREEN_OFF -> screenOff(e.t)
                UType.SHUTDOWN -> { screenOff(e.t); on = false }
            }
        }
        closeApp(now)
        if (on == true && now > onAt) screen += Span("", onAt, now)
        // Android 8 has no screen events: the screen was on while an app was in front
        return apps to if (hasScreen) screen else apps.map { it.copy(pkg = "") }
    }

    /** The app spans, cut to the screen-on spans (an app in front with the screen off doesn't count). */
    private fun clip(apps: List<Span>, screen: List<Span>): List<Span> {
        val out = mutableListOf<Span>()
        for (s in apps) for (w in screen) {
            if (w.b <= s.a) continue
            if (w.a >= s.b) break
            val a = maxOf(s.a, w.a)
            val b = minOf(s.b, w.b)
            if (b > a) out += Span(s.pkg, a, b)
        }
        return out
    }

    private fun day(d: LocalDate, apps: List<Span>, screen: List<Span>, from: Long, now: Long, zone: ZoneId): DaySummary {
        val ds = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val de = minOf(d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)
        val hours = LongArray(24)
        val perApp = mutableMapOf<String, Long>()
        var total = 0L
        for (s in apps) {
            var a = maxOf(s.a, ds)
            val b = minOf(s.b, de)
            while (a < b) {
                val z = Instant.ofEpochMilli(a).atZone(zone)
                val next = z.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val end = minOf(b, next)
                hours[z.hour] += end - a
                perApp[s.pkg] = (perApp[s.pkg] ?: 0) + (end - a)
                total += end - a
                a = end
            }
        }
        val kept = perApp.filterValues { it >= MIN_APP_MS }

        // The awake span: the night's end (or the first screen-on), to the last screen-off
        val inDay = screen.filter { it.b > ds && it.a < de }
        if (inDay.isEmpty()) return DaySummary(d.toString(), total, hours, kept, 0, 0, 0)
        val noon = ds + 12 * HOUR_MS
        var night: Pair<Long, Long>? = null
        var prevEnd = from
        for (s in screen) {
            if (s.a > de) break
            val len = s.a - prevEnd
            if (s.a in ds..noon && len >= NIGHT_MS && (night == null || len > night.second - night.first)) night = prevEnd to s.a
            prevEnd = s.b
        }
        val awakeFrom = night?.second ?: maxOf(inDay.first().a, ds)
        val awakeTo = minOf(inDay.last().b, de)
        val onMs = inDay.sumOf { (minOf(it.b, awakeTo) - maxOf(it.a, awakeFrom)).coerceAtLeast(0) }
        return DaySummary(d.toString(), total, hours, kept, awakeFrom, awakeTo, onMs)
    }

    // ---- Weeks (ISO: Monday first) ----

    fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** "2026-W49" */
    fun weekKey(d: LocalDate): String =
        "%d-W%02d".format(d.get(IsoFields.WEEK_BASED_YEAR), d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    /** The week's daily average: kept days only (a week Shield saw half of averages those days). */
    fun dailyAverage(days: Map<String, DaySummary>, monday: LocalDate): Long? {
        val kept = (0L until 7L).mapNotNull { days[monday.plusDays(it).toString()] }
        return if (kept.isEmpty()) null else kept.sumOf { it.totalMs } / kept.size
    }

    /** "2 h 47 min", "45 min", "0 min" */
    fun duration(ms: Long): String {
        val m = (ms + 30_000) / 60_000
        return when {
            m < 60 -> "$m min"
            m % 60 == 0L -> "${m / 60} h"
            else -> "${m / 60} h ${m % 60} min"
        }
    }

    /** "−12 min", "+1 h 5 min", "same as last week" (a true minus sign) */
    fun delta(ms: Long): String {
        val m = (abs(ms) + 30_000) / 60_000
        if (m == 0L) return "same as last week"
        return (if (ms < 0) "−" else "+") + duration(abs(ms))
    }

    /** The Monday notification's line: "2 h 47 min a day, −12 min" (no change without last week). */
    fun weekLine(days: Map<String, DaySummary>, monday: LocalDate): String? {
        val avg = dailyAverage(days, monday) ?: return null
        val prev = dailyAverage(days, monday.minusDays(7))
        return "${duration(avg)} a day" + (prev?.let { ", ${delta(avg - it)}" } ?: "")
    }

    /**
     * When the weekly alarm should ring: this Monday at [minute] if still ahead; else, when last
     * week was neither notified nor opened (the phone was off at that time, Shield was updated), in a
     * minute; else next Monday.
     */
    fun nextAlarm(now: ZonedDateTime, minute: Int, notifiedWeek: String?, seenWeek: String?): Long {
        val mon = monday(now.toLocalDate())
        val at = mon.atStartOfDay(now.zone).plusMinutes(minute.toLong())
        val last = weekKey(mon.minusDays(7))
        return when {
            now.isBefore(at) -> at.toInstant().toEpochMilli()
            notifiedWeek != last && seenWeek != last -> now.toInstant().toEpochMilli() + 60_000
            else -> mon.plusDays(7).atStartOfDay(now.zone).plusMinutes(minute.toLong()).toInstant().toEpochMilli()
        }
    }
}

/**
 * Shield's own copy of the day summaries: `{ "v": 2, "since": "2026-11-28", "days": { day: {…} } }`.
 * Only finished days are kept (a finished day never changes); today is computed each time. `since`
 * is the first day Android still had events for: earlier days are unknown, not empty.
 */
class UsageStore(val days: MutableMap<String, DaySummary> = sortedMapOf(), var since: String? = null) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", VERSION)
        .put("since", since ?: JSONObject.NULL)
        .put("days", JSONObject().also { o -> days.forEach { (k, v) -> o.put(k, v.toJson()) } })

    /** Keeps the newest [KEEP_DAYS] days before [today]. */
    fun prune(today: LocalDate) {
        val oldest = today.minusDays(KEEP_DAYS.toLong()).toString()
        days.keys.filter { it < oldest }.forEach { days.remove(it) }
        if (since != null && since!! < oldest) since = oldest
    }

    companion object {
        /** About 10 weeks: the report's 4 weeks, each with the 4 weeks before it for the weekday averages */
        const val KEEP_DAYS = 70
        /** Bumped when the way days are counted changes: an older file is dropped and read again (2: per-activity pairing) */
        const val VERSION = 2

        fun parse(text: String?): UsageStore = try {
            val o = JSONObject(text ?: "{}")
            val d = (if (o.optInt("v") == VERSION) o.optJSONObject("days") else null) ?: JSONObject()
            UsageStore(
                d.keys().asSequence().associateWithTo(sortedMapOf()) { DaySummary.parse(it, d.getJSONObject(it)) },
                o.optString("since").takeIf { it.isNotEmpty() && it != "null" && o.optInt("v") == VERSION },
            )
        } catch (e: Exception) {
            UsageStore()
        }
    }
}

/**
 * The report's settings (State, key "report"): on, the Monday notification's time (minute of the
 * day), the last week whose report was opened (Home's "Last week" card hides) and the last week the
 * notification told (the alarm doesn't catch up on it).
 */
data class ReportSettings(
    val on: Boolean = false,
    val minute: Int = 9 * 60,
    val seenWeek: String? = null,
    val notifiedWeek: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("on", on)
        .put("minute", minute)
        .put("seenWeek", seenWeek ?: JSONObject.NULL)
        .put("notifiedWeek", notifiedWeek ?: JSONObject.NULL)

    companion object {
        fun parse(text: String?): ReportSettings = try {
            val o = JSONObject(text ?: "{}")
            fun str(k: String) = o.optString(k).takeIf { it.isNotEmpty() && it != "null" }
            ReportSettings(o.optBoolean("on"), o.optInt("minute", 9 * 60).coerceIn(0, 1439), str("seenWeek"), str("notifiedWeek"))
        } catch (e: Exception) {
            ReportSettings()
        }
    }
}
