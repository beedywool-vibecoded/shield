package casa.mignon.shield

import casa.mignon.shield.core.AppRule
import casa.mignon.shield.core.Config
import casa.mignon.shield.core.Friction
import casa.mignon.shield.core.KeyTag
import casa.mignon.shield.core.Keys
import casa.mignon.shield.core.Pin
import casa.mignon.shield.core.Policy
import casa.mignon.shield.core.Schedule
import casa.mignon.shield.core.Strict
import casa.mignon.shield.detect.Platform
import casa.mignon.shield.nfc.KeyRecord
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictTest {
    private fun withApp(c: Config, p: Platform, r: AppRule) = c.copy(apps = c.apps + (p to r))

    @Test fun onlyStricterChangesPass() {
        val cur = withApp(Config(), Platform.INSTAGRAM, AppRule(true, 10))
        assertNull(Policy.loosens(cur, withApp(cur, Platform.INSTAGRAM, AppRule(true, 5))))
        assertNotNull(Policy.loosens(cur, withApp(cur, Platform.INSTAGRAM, AppRule(true, 15))))
        assertNotNull(Policy.loosens(cur, withApp(cur, Platform.INSTAGRAM, AppRule(false, 10))))
        assertNotNull(Policy.loosens(cur, cur.copy(enabled = false)))
        // An app that was off may be switched on, with any allowance
        val off = withApp(cur, Platform.TIKTOK, AppRule(false, 0))
        assertNull(Policy.loosens(off, withApp(off, Platform.TIKTOK, AppRule(true, 30))))
    }

    @Test fun blockEverythingMayBeTurnedOnNotOff() {
        val feed = withApp(Config(), Platform.INSTAGRAM, AppRule(true, 0, all = false))
        val all = withApp(Config(), Platform.INSTAGRAM, AppRule(true, 0, all = true))
        assertNull(Policy.loosens(feed, all))
        assertNotNull(Policy.loosens(all, feed))
        // YouTube always blocks everything: the flag means nothing there
        val yt = withApp(Config(), Platform.YOUTUBE, AppRule(true, 0, all = true))
        assertNull(Policy.loosens(yt, withApp(yt, Platform.YOUTUBE, AppRule(true, 0, all = false))))
    }

    @Test fun scheduleMayOnlyGrow() {
        val evenings = Schedule(always = false, from = 18 * 60, to = 23 * 60, days = setOf(1, 2, 3, 4, 5))
        val cur = Config(schedule = evenings)
        assertNull(Policy.loosens(cur, Config(schedule = Schedule(always = true))))
        assertNull(Policy.loosens(cur, Config(schedule = evenings.copy(from = 17 * 60))))
        assertNull(Policy.loosens(cur, Config(schedule = evenings.copy(days = (1..7).toSet()))))
        assertNotNull(Policy.loosens(cur, Config(schedule = evenings.copy(to = 22 * 60))))
        assertNotNull(Policy.loosens(cur, Config(schedule = evenings.copy(days = setOf(1)))))
        assertNotNull(Policy.loosens(Config(schedule = Schedule(always = true)), cur))
    }

    @Test fun scheduleRunsPastMidnight() {
        val night = Schedule(always = false, from = 22 * 60, to = 7 * 60, days = setOf(5)) // Friday night
        assertTrue(night.covers(4 * 1440 + 23 * 60)) // Friday 23:00
        assertTrue(night.covers(5 * 1440 + 6 * 60)) // Saturday 06:00
        assertFalse(night.covers(5 * 1440 + 8 * 60)) // Saturday 08:00
        assertFalse(night.covers(3 * 1440 + 23 * 60)) // Thursday 23:00
        assertTrue(night.covers(4 * 1440 + 22 * 60))
    }

    @Test fun waitScreenStays() {
        val cur = Config(friction = Friction(setOf("instagram"), 10))
        assertNull(Policy.loosens(cur, Config(friction = Friction(setOf("instagram", "tiktok"), 20))))
        assertNotNull(Policy.loosens(cur, Config(friction = Friction(emptySet(), 10))))
        assertNotNull(Policy.loosens(cur, Config(friction = Friction(setOf("instagram"), 5))))
    }

    @Test fun emergencyUnlockOpensAfter24Hours() {
        val s = Strict(on = true, since = 0).requestEmergency(1000)
        assertEquals(1000 + Strict.EMERGENCY_MS, s.emergencyAt)
        assertTrue(s.settle(1000 + Strict.EMERGENCY_MS - 1, 0).on)
        assertFalse(s.settle(1000 + Strict.EMERGENCY_MS, 0).on)
        // Asking twice doesn't push it back; cancelling keeps strict on
        assertEquals(s.emergencyAt, s.requestEmergency(50_000).emergencyAt)
        assertTrue(s.cancelEmergency().settle(Long.MAX_VALUE, 0).on)
        // Outside strict mode there is nothing to unlock
        assertEquals(0, Strict().requestEmergency(1000).emergencyAt)
    }

    @Test fun keyNeedsTheUidAndTheSecret() {
        val secret = Keys.newSecret()
        val key = KeyTag("04:A2:3B:91", "Desk", Keys.hash("04:A2:3B:91", secret), 0)
        val keys = listOf(KeyTag("04:00:00:01", "Other", Keys.hash("04:00:00:01", Keys.newSecret()), 0), key)
        assertEquals(key, Keys.match(keys, "04a23b91", secret))
        assertNull(Keys.match(keys, "04:A2:3B:92", secret)) // a copy of the secret on another tag
        assertNull(Keys.match(keys, "04:A2:3B:91", Keys.newSecret()))
        assertNull(Keys.match(keys, "04:A2:3B:91", null))
        assertNull(Keys.match(keys, "04:A2:3B:91", secret.copyOf(8)))
    }

    @Test fun keyRecordRoundTrip() {
        val secret = Keys.newSecret()
        assertArrayEquals(secret, KeyRecord.secretOf(KeyRecord.message(secret)))
        assertNull(KeyRecord.secretOf(null))
        assertNull(KeyRecord.secretOf(byteArrayOf(1, 2, 3)))
    }

    @Test fun pinAndItsWait() {
        val rec = Pin.make("2468", iterations = 1000)
        assertTrue(Pin.verify("2468", rec))
        assertFalse(Pin.verify("2469", rec))
        assertFalse(Pin.verify("12", rec))
        var s = Strict(pin = rec)
        repeat(4) { s = Pin.afterFailure(s, 0) }
        assertEquals(0, s.waitUntil)
        s = Pin.afterFailure(s, 1000)
        assertEquals(31_000, s.waitUntil)
        repeat(5) { s = Pin.afterFailure(s, 2000) }
        assertEquals(62_000, s.waitUntil)
    }

    @Test fun strictSurvivesSaving() {
        val s = Strict(on = true, since = 5, pin = Pin.make("1234", 1000), keys = listOf(KeyTag("04:01", "A", "ab", 9)), emergencyAt = 77)
        assertEquals(s, Strict.parse(s.toJson().toString()))
    }

    @Test fun configRoundTripAndSafeDefaults() {
        val c = Config(
            enabled = true,
            apps = Platform.entries.associateWith { AppRule(it != Platform.SNAPCHAT, if (it == Platform.YOUTUBE) 15 else 0, all = it == Platform.TIKTOK) },
            schedule = Schedule(false, 600, 1200, setOf(1, 3)),
            friction = Friction(setOf("tiktok"), 20),
        )
        assertEquals(c, Config.parse(c.toJson().toString()))
        val odd = Config.parse(JSONObject("""{"apps":{"instagram":{"on":true,"minutes":9999}},"friction":{"apps":["nope"],"seconds":7}}"""))
        assertEquals(Config.MAX_MINUTES, odd.rule(Platform.INSTAGRAM).minutes)
        // Older settings (0.1.0) have no "all": only the feed is blocked
        assertEquals(false, odd.rule(Platform.INSTAGRAM).all)
        assertTrue(odd.friction.apps.isEmpty())
        assertEquals(10, odd.friction.seconds)
        assertEquals(Config(), Config.parse("not json"))
    }
}
