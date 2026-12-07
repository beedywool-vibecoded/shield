package casa.mignon.shield

import casa.mignon.shield.core.DaySummary
import casa.mignon.shield.core.UEvent
import casa.mignon.shield.core.UType
import casa.mignon.shield.core.Usage
import casa.mignon.shield.core.UsageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

// The screen-time report (core/Usage.kt): fake usage events in, day summaries and week lines out.
class UsageTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val day = LocalDate.of(2026, 12, 2)
    private val launcher = "com.android.launcher"
    private val excluded = setOf(launcher, "com.android.systemui")
    private val min = 60_000L

    /** Epoch ms of a local time: day offset from [day], "HH:MM" */
    private fun at(hm: String, plusDays: Long = 0, d: LocalDate = day): Long {
        val (h, m) = hm.split(':').map { it.toInt() }
        return LocalDateTime.of(d.plusDays(plusDays), java.time.LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
    }
    private fun on(t: Long) = UEvent(t, UType.SCREEN_ON)
    private fun off(t: Long) = UEvent(t, UType.SCREEN_OFF)
    private fun res(t: Long, p: String) = UEvent(t, UType.RESUMED, p)
    private fun pau(t: Long, p: String) = UEvent(t, UType.PAUSED, p)

    private fun run(events: List<UEvent>, days: List<LocalDate> = listOf(day), from: Long = at("12:00", -1), now: Long = at("12:00", 2)) =
        Usage.summarize(events, from, now, days, zone, excluded)

    @Test fun countsAppsInFrontWhileTheScreenIsOnButNotTheLauncher() {
        val s = run(listOf(
            on(at("08:00")), res(at("08:00"), launcher), res(at("08:01"), "chat"), pau(at("08:11"), "chat"),
            res(at("08:11"), launcher), res(at("08:12"), "video"), pau(at("08:42"), "video"), off(at("08:43")),
        )).single()
        assertEquals(40 * min, s.totalMs)
        assertEquals(mapOf("chat" to 10 * min, "video" to 30 * min), s.apps)
        assertEquals(40 * min, s.hours[8])
    }

    @Test fun anAppMovingBetweenItsOwnScreensKeepsCounting() {
        // Instagram-like: the next screen resumes before the last one stops (seen on a Pixel, Android 17)
        val ig = "com.instagram.android"
        val s = run(listOf(
            on(at("09:00")),
            UEvent(at("09:00"), UType.RESUMED, ig, "Main"),
            UEvent(at("09:10"), UType.PAUSED, ig, "Main"),
            UEvent(at("09:10"), UType.RESUMED, ig, "Reel"),
            UEvent(at("09:11"), UType.STOPPED, ig, "Main"),
            UEvent(at("09:40"), UType.PAUSED, ig, "Reel"),
            off(at("09:41")),
        )).single()
        assertEquals(40 * min, s.apps[ig])
    }

    @Test fun theScreenGoingOffClosesAnAppThatNeverPaused() {
        val s = run(listOf(on(at("09:00")), res(at("09:00"), "maps"), off(at("09:20")), on(at("10:00")), off(at("10:05")))).single()
        assertEquals(20 * min, s.totalMs)
    }

    @Test fun anotherAppResumingClosesOneWithAMissingPause() {
        val s = run(listOf(on(at("09:00")), res(at("09:00"), "a"), res(at("09:05"), "b"), pau(at("09:15"), "b"), off(at("09:16")))).single()
        assertEquals(mapOf("a" to 5 * min, "b" to 10 * min), s.apps)
    }

    @Test fun sessionsAreSplitAtMidnightAndAtEachHour() {
        val days = listOf(day, day.plusDays(1))
        val s = run(listOf(on(at("23:30")), res(at("23:30"), "book"), pau(at("00:45", 1), "book"), off(at("00:45", 1))), days)
        assertEquals(30 * min, s[0].totalMs)
        assertEquals(30 * min, s[0].hours[23])
        assertEquals(45 * min, s[1].totalMs)
        assertEquals(45 * min, s[1].hours[0])
        // 09:50 to 11:10: three hours touched
        val h = run(listOf(on(at("09:50")), res(at("09:50"), "x"), pau(at("11:10"), "x"), off(at("11:10")))).single().hours
        assertEquals(listOf(10 * min, 60 * min, 10 * min), listOf(h[9], h[10], h[11]))
    }

    @Test fun aDstDayHas23Hours() {
        // Europe/Paris, 2026-03-29: 02:00 doesn't exist. 01:30 to 03:30 local is one real hour
        val d = LocalDate.of(2026, 3, 29)
        val events = listOf(on(at("01:30", d = d)), res(at("01:30", d = d), "x"), pau(at("03:30", d = d), "x"), off(at("03:30", d = d)))
        val s = Usage.summarize(events, at("12:00", -1, d), at("12:00", 1, d), listOf(d), zone, excluded).single()
        assertEquals(60 * min, s.totalMs)
        assertEquals(30 * min, s.hours[1])
        assertEquals(30 * min, s.hours[3])
    }

    @Test fun appsUnderAMinuteCountInTheTotalOnly() {
        val s = run(listOf(on(at("09:00")), res(at("09:00"), "tiny"), res(at("09:00").plus(30_000), "big"), pau(at("09:10"), "big"), off(at("09:10")))).single()
        assertEquals(10 * min, s.totalMs)
        assertEquals(setOf("big"), s.apps.keys)
    }

    @Test fun theAwakeSpanStartsAfterTheNight() {
        val s = run(listOf(
            // Late the night before and a check at 00:30: still the night
            on(at("23:00", -1)), off(at("23:40", -1)), on(at("00:30")), off(at("00:35")),
            on(at("07:30")), off(at("08:00")), on(at("12:00")), off(at("13:00")), on(at("22:00")), off(at("22:30")),
        )).single()
        assertEquals(at("07:30"), s.awakeFrom)
        assertEquals(at("22:30"), s.awakeTo)
        assertEquals(120 * min, s.onMs)
        assertEquals(15 * 60 * min - 120 * min, s.awakeMs - s.onMs)
    }

    @Test fun noNightMeansTheFirstScreenOn() {
        val s = run(listOf(on(at("13:00", -1)), on(at("10:00")), off(at("10:30")), on(at("11:00")), off(at("11:30")))).single()
        // The screen was on through midnight (on at 13:00 the day before, never off): the day starts at 00:00
        assertEquals(at("00:00"), s.awakeFrom)
        assertEquals(at("11:30"), s.awakeTo)
    }

    @Test fun anAppClosingFirstWasInFrontSinceTheStart() {
        // The window opens with the screen on and an app in front: its pause and the screen-off close them
        val from = at("08:00")
        val s = run(listOf(pau(at("08:30"), "news"), off(at("08:30"))), from = from).single()
        assertEquals(30 * min, s.totalMs)
        assertEquals(from, s.awakeFrom)
    }

    @Test fun todayEndsNow() {
        val now = at("10:00")
        val s = run(listOf(on(at("09:00")), res(at("09:00"), "x")), now = now).single()
        assertEquals(60 * min, s.totalMs)
        assertEquals(now, s.awakeTo)
    }

    @Test fun shutdownClosesEverything() {
        val s = run(listOf(on(at("09:00")), res(at("09:00"), "x"), UEvent(at("09:10"), UType.SHUTDOWN), on(at("09:30")), off(at("09:31")))).single()
        assertEquals(10 * min, s.totalMs)
    }

    @Test fun isoWeeksStartOnMonday() {
        assertEquals(LocalDate.of(2026, 11, 30), Usage.monday(LocalDate.of(2026, 12, 6)))
        assertEquals(LocalDate.of(2026, 12, 7), Usage.monday(LocalDate.of(2026, 12, 7)))
        assertEquals("2026-W49", Usage.weekKey(LocalDate.of(2026, 12, 6)))
        assertEquals("2026-W53", Usage.weekKey(LocalDate.of(2027, 1, 1)))
        assertEquals("2027-W01", Usage.weekKey(LocalDate.of(2027, 1, 4)))
    }

    private fun d(day: LocalDate, ms: Long) = DaySummary(day.toString(), ms, LongArray(24), emptyMap(), 0, 0, 0)

    @Test fun theWeekLineAveragesKeptDaysAndComparesToLastWeek() {
        val mon = LocalDate.of(2026, 11, 30)
        val days = mutableMapOf<String, DaySummary>()
        (0L until 7L).forEach { days[mon.plusDays(it).toString()] = d(mon.plusDays(it), (2 * 60 + 47) * min) }
        assertEquals("2 h 47 min a day", Usage.weekLine(days, mon))
        (0L until 3L).forEach { days[mon.minusDays(7 - it).toString()] = d(mon.minusDays(7 - it), (2 * 60 + 59) * min) }
        assertEquals("2 h 47 min a day, −12 min", Usage.weekLine(days, mon))
        assertNull(Usage.weekLine(days, mon.plusDays(7)))
        assertEquals("+1 h 5 min", Usage.delta(65 * min))
        assertEquals("same as last week", Usage.delta(20_000))
        assertEquals("2 h", Usage.duration(120 * min))
    }

    @Test fun theAlarmRingsOnMondayOrCatchesUpOnce() {
        val minute = 9 * 60
        val monday9 = at("09:00", d = LocalDate.of(2026, 12, 7))
        val sundayNight = LocalDateTime.of(2026, 12, 6, 22, 0).atZone(zone)
        assertEquals(monday9, Usage.nextAlarm(sundayNight, minute, "2026-W48", null))
        val mondayEarly = LocalDateTime.of(2026, 12, 7, 8, 0).atZone(zone)
        assertEquals(monday9, Usage.nextAlarm(mondayEarly, minute, "2026-W48", null))
        // Wednesday, last week never told: in a minute; told or opened: next Monday
        val wed = LocalDateTime.of(2026, 12, 9, 10, 0).atZone(zone)
        assertEquals(wed.toInstant().toEpochMilli() + 60_000, Usage.nextAlarm(wed, minute, "2026-W48", null))
        val next = at("09:00", d = LocalDate.of(2026, 12, 14))
        assertEquals(next, Usage.nextAlarm(wed, minute, "2026-W49", null))
        assertEquals(next, Usage.nextAlarm(wed, minute, null, "2026-W49"))
    }

    @Test fun theStoreKeepsTenWeeks() {
        val today = LocalDate.of(2026, 12, 7)
        val s = UsageStore(since = "2026-08-01")
        listOf(today.minusDays(71), today.minusDays(70), today.minusDays(1)).forEach { s.days[it.toString()] = d(it, min) }
        s.prune(today)
        assertEquals(listOf(today.minusDays(70).toString(), today.minusDays(1).toString()), s.days.keys.toList())
        assertEquals(today.minusDays(70).toString(), s.since)
        val back = UsageStore.parse(s.toJson().toString())
        assertEquals(s.days, back.days)
        assertEquals(s.since, back.since)
        assertEquals(0, UsageStore.parse("broken").days.size)
    }
}
