package casa.mignon.shield

import casa.mignon.shield.core.Config
import casa.mignon.shield.core.Engine
import casa.mignon.shield.core.RemotePause
import casa.mignon.shield.core.RemotePause.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Beacon's PAUSE broadcast (docs/shield-intent.md): Control.pause turns the decision into State.
class RemotePauseTest {
    @Test fun pausesForTheMinutesGiven() {
        assertEquals(Result.Paused(1000 + 30 * 60_000L, 30), RemotePause.decide(strictOn = false, enabled = true, minutes = 30, now = 1000))
        assertEquals(Result.Paused(240 * 60_000L, 240), RemotePause.decide(false, true, 240, 0))
    }

    @Test fun strictModeRefusesLikeTurnOff() {
        assertEquals(Result.Strict, RemotePause.decide(strictOn = true, enabled = true, minutes = 5, now = 0))
    }

    @Test fun shieldOffStaysOffAndBadMinutesAreIgnored() {
        assertEquals(Result.Off, RemotePause.decide(false, enabled = false, minutes = 5, now = 0))
        assertEquals(Result.Invalid, RemotePause.decide(false, true, 0, 0))
        assertEquals(Result.Invalid, RemotePause.decide(false, true, 241, 0))
        assertEquals(Result.Invalid, RemotePause.decide(true, true, -3, 0))
    }

    @Test fun theEngineBlocksAgainWhenThePauseEnds() {
        val e = Engine(Fx.rules, TestClock(), "Shield").also { it.config = Config() }
        val until = (RemotePause.decide(false, true, 10, 0) as Result.Paused).until
        e.pausedUntil = until
        val ig = "com.instagram.android"
        assertTrue(e.evaluate(ig, { listOf(Fx.igReelsTabEs()) }, until - 1).none { it is casa.mignon.shield.core.Effect.Leave })
        assertTrue(e.evaluate(ig, { listOf(Fx.igReelsTabEs()) }, until + 1).any { it is casa.mignon.shield.core.Effect.Leave })
    }
}
