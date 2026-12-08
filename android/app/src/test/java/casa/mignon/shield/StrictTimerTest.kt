package casa.mignon.shield

import casa.mignon.shield.core.KeyTag
import casa.mignon.shield.core.KeyToggle
import casa.mignon.shield.core.Keys
import casa.mignon.shield.core.Schedule
import casa.mignon.shield.core.Strict
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Strict mode on a timer or a weekly schedule: on by itself, locked until its end, then off by itself.
class StrictTimerTest {
    private val h = 3600_000L
    private val uid = "04:A2:3B:91"
    private val secret = Keys.newSecret()
    private val key = KeyTag(uid, "Keyring", Keys.hash(uid, secret), 1)

    /** 22:00 to 07:00, Monday to Friday (past midnight) */
    private val nights = Schedule(always = false, from = 22 * 60, to = 7 * 60, days = (1..5).toSet())
    /** Minute of the week: day 1 = Monday */
    private fun mow(day: Int, hour: Int, minute: Int = 0) = (day - 1) * 1440 + hour * 60 + minute

    @Test fun aTimerTurnsOnLockedAndEndsByItself() {
        val s = Strict().withTimer(now = 1000, ms = 2 * h)
        assertTrue(s.on)
        assertTrue(s.auto)
        assertTrue(s.locked(1000 + h, 0))
        assertEquals(1000 + 2 * h, s.lockedUntil(1000 + h, 0))
        assertTrue(s.settle(1000 + 2 * h - 1, 0).on)
        val after = s.settle(1000 + 2 * h, 0)
        assertFalse(after.on)
        assertEquals(0L, after.until)
    }

    @Test fun aTimerOnlyGetsLonger() {
        val s = Strict().withTimer(0, 2 * h)
        assertEquals(2 * h, s.withTimer(h, 30 * 60_000L).until)
        assertEquals(4 * h, s.withTimer(h, 3 * h).until)
    }

    @Test fun aKeyTagCantEndATimer() {
        val s = Strict(keys = listOf(key)).withTimer(0, 2 * h)
        val r = KeyToggle.decide(s, uid, secret, adminActive = true, serviceOn = true, now = h, minuteOfWeek = 0)
        assertTrue(r is KeyToggle.Result.Locked)
        // After it: the key works again (the strict mode a key turned on stays a key's)
        val on = Strict(keys = listOf(key), on = true).withTimer(0, h)
        assertFalse(on.auto)
        assertTrue(on.settle(h, 0).on)
        assertTrue(KeyToggle.decide(on.settle(h, 0), uid, secret, true, true, now = h, minuteOfWeek = 0) is KeyToggle.Result.TurnedOff)
    }

    @Test fun theEmergencyUnlockEndsATimer() {
        val s = Strict().withTimer(0, 48 * h).requestEmergency(0)
        val after = s.settle(Strict.EMERGENCY_MS, 0)
        assertFalse(after.on)
        assertEquals(0L, after.until)
    }

    @Test fun aScheduleTurnsOnInItsWindowAndOffAfter() {
        val s = Strict(schedule = nights)
        assertFalse(s.settle(0, mow(1, 21, 59)).on)
        val on = s.settle(5, mow(1, 22))
        assertTrue(on.on)
        assertTrue(on.auto)
        // Past midnight: Tuesday 06:59 is still Monday's night
        assertTrue(on.settle(6, mow(2, 6, 59)).on)
        assertTrue(on.locked(6, mow(2, 6, 59)))
        assertFalse(on.settle(7, mow(2, 7)).on)
        // Saturday night: not a day of the schedule (Friday's night runs into Saturday morning)
        assertFalse(s.settle(0, mow(6, 23)).on)
        assertTrue(s.settle(0, mow(6, 6)).on)
    }

    @Test fun theWindowsEndIsWhenTheLockEnds() {
        val on = Strict(schedule = nights).settle(0, mow(1, 23))
        // Monday 23:00 → Tuesday 07:00: 8 hours
        assertEquals(8 * h, on.lockedUntil(0, mow(1, 23)))
    }

    @Test fun aKeysStrictModeStaysOnAfterTheWindow() {
        val s = Strict(on = true, since = 1, schedule = nights)
        val inWindow = s.settle(5, mow(1, 23))
        assertFalse(inWindow.auto)
        assertTrue(inWindow.settle(6, mow(2, 8)).on)
    }

    @Test fun theEmergencyUnlockSkipsTheRestOfTheWindow() {
        val on = Strict(schedule = nights).settle(0, mow(1, 22)).requestEmergency(0)
        val off = on.settle(Strict.EMERGENCY_MS, mow(1, 23))
        assertFalse(off.on)
        assertTrue(off.skipped)
        assertFalse(off.settle(Strict.EMERGENCY_MS + 1, mow(2, 6)).on)
        // The next night it comes back
        val next = off.settle(Strict.EMERGENCY_MS + 2, mow(2, 12))
        assertFalse(next.skipped)
        assertTrue(next.settle(Strict.EMERGENCY_MS + 3, mow(2, 22)).on)
    }

    @Test fun whileOnTheScheduleOnlyGetsLonger() {
        val on = Strict(on = true, schedule = nights)
        assertNotNull(on.scheduleChange(null))
        assertNotNull(on.scheduleChange(nights.copy(from = 23 * 60)))
        assertNull(on.scheduleChange(nights.copy(from = 21 * 60)))
        assertNull(on.scheduleChange(nights.copy(days = (1..7).toSet())))
        // Off: anything goes
        assertNull(Strict(schedule = nights).scheduleChange(null))
    }

    @Test fun timerAndScheduleAreKept() {
        val s = Strict(until = 123, schedule = nights, auto = true, skipped = true)
        val back = Strict.parse(s.toJson().toString())
        assertEquals(s, back)
        assertNull(Strict.parseSchedule(JSONObject("""{"from":600,"to":600,"days":[1]}""")))
        assertNull(Strict.parseSchedule(JSONObject("""{"from":600,"to":700,"days":[]}""")))
    }
}
