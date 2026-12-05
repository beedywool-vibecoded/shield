package casa.mignon.shield

import casa.mignon.shield.core.KeyTag
import casa.mignon.shield.core.KeyToggle
import casa.mignon.shield.core.KeyToggle.Missing
import casa.mignon.shield.core.KeyToggle.Result
import casa.mignon.shield.core.Keys
import casa.mignon.shield.core.PinRecord
import casa.mignon.shield.core.Strict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// A key tag tapped with Shield closed (KeyActivity → Control.toggleWithKey): a paired key toggles strict mode.
class KeyToggleTest {
    private val uid = "04:A2:3B:91"
    private val secret = Keys.newSecret()
    private val key = KeyTag(uid, "Keyring", Keys.hash(uid, secret), 1)
    private val pin = PinRecord("00", "11", 1000)
    private val ready = Strict(pin = pin, keys = listOf(key))

    private fun tap(s: Strict, admin: Boolean = true, service: Boolean = true, sec: ByteArray? = secret, id: String = uid) =
        KeyToggle.decide(s, id, sec, admin, service, now = 5000)

    @Test fun offTurnsOnWhenReady() {
        val r = tap(ready) as Result.TurnedOn
        assertTrue(r.strict.on)
        assertEquals(5000L, r.strict.since)
        assertEquals("Keyring", r.key.name)
        assertEquals(ready.keys, r.strict.keys)
    }

    @Test fun onTurnsOffAndTakesTheEmergencyUnlockWithIt() {
        val on = ready.copy(on = true, since = 10, emergencyAt = 99_000, fails = 3, waitUntil = 7)
        val r = tap(on) as Result.TurnedOff
        assertFalse(r.strict.on)
        assertEquals(0L, r.strict.since)
        assertEquals(0L, r.strict.emergencyAt)
        assertEquals(0, r.strict.fails)
        assertEquals(pin, r.strict.pin)
        assertEquals(ready.keys, r.strict.keys)
    }

    @Test fun twoTapsComeBackToWhereTheyStarted() {
        val on = (tap(ready) as Result.TurnedOn).strict
        val off = (tap(on) as Result.TurnedOff).strict
        assertFalse(off.on)
        assertTrue((tap(off) as Result.TurnedOn).strict.on)
    }

    @Test fun turningOffNeedsNothingElse() {
        // No admin, no service: a key still turns strict mode off (never locked in)
        assertTrue(tap(ready.copy(on = true), admin = false, service = false) is Result.TurnedOff)
    }

    @Test fun turningOnSaysWhatIsMissingAndChangesNothing() {
        assertEquals(Result.NotReady(Missing.PIN), tap(ready.copy(pin = null)))
        assertEquals(Result.NotReady(Missing.ADMIN), tap(ready, admin = false))
        assertEquals(Result.NotReady(Missing.SERVICE), tap(ready, service = false))
        // The PIN first, then the admin
        assertEquals(Result.NotReady(Missing.PIN), tap(ready.copy(pin = null), admin = false, service = false))
    }

    @Test fun anUnpairedTagDoesNothing() {
        assertEquals(Result.Unknown, tap(ready, sec = Keys.newSecret()))
        assertEquals(Result.Unknown, tap(ready, id = "04:00:00:01"))
        assertEquals(Result.Unknown, tap(ready, sec = null))
        assertEquals(Result.Unknown, tap(ready.copy(on = true), sec = Keys.newSecret()))
        assertEquals(Result.Unknown, tap(Strict(), id = uid))
    }

    /** What Control.toggleWithKey does: decide, and remember the time of a toggle */
    private class Phone(var strict: Strict) {
        var last = 0L
        fun tap(at: Long, secret: ByteArray, uid: String): Result {
            val r = KeyToggle.decide(strict, uid, secret, adminActive = true, serviceOn = true, now = at, mono = at, lastToggle = last)
            when (r) {
                is Result.TurnedOn -> { strict = r.strict; last = at }
                is Result.TurnedOff -> { strict = r.strict; last = at }
                else -> {}
            }
            return r
        }
    }

    @Test fun oneTapSeenTwiceIsOneToggle() {
        // Live: one tap reached KeyActivity twice, 137 ms apart; it flipped on and straight back off
        val p = Phone(ready)
        assertTrue(p.tap(100_000, secret, uid) is Result.TurnedOn)
        assertEquals(Result.Repeat, p.tap(100_150, secret, uid))
        assertEquals(Result.Repeat, p.tap(102_900, secret, uid))
        assertTrue(p.strict.on)
    }

    @Test fun twoTapsFarEnoughApartAreTwoToggles() {
        val p = Phone(ready)
        assertTrue(p.tap(100_000, secret, uid) is Result.TurnedOn)
        assertTrue(p.tap(103_500, secret, uid) is Result.TurnedOff)
        assertFalse(p.strict.on)
    }

    @Test fun theWindowCoversEveryTagAndForgetsAReboot() {
        val p = Phone(ready)
        p.tap(100_000, secret, uid)
        // Any tag in the window, even an unknown one: silent
        assertEquals(Result.Repeat, p.tap(101_000, Keys.newSecret(), "04:00:00:01"))
        // After a reboot elapsedRealtime starts again below the stored time: it no longer counts
        assertTrue(p.tap(500, secret, uid) is Result.TurnedOff)
    }
}
