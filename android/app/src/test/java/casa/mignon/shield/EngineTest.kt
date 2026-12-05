package casa.mignon.shield

import casa.mignon.shield.core.AppRule
import casa.mignon.shield.core.Clock
import casa.mignon.shield.core.Config
import casa.mignon.shield.core.Effect
import casa.mignon.shield.core.Engine
import casa.mignon.shield.core.Event
import casa.mignon.shield.core.EventType
import casa.mignon.shield.core.Friction
import casa.mignon.shield.core.Schedule
import casa.mignon.shield.detect.Node
import casa.mignon.shield.detect.Act
import casa.mignon.shield.detect.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A clock the test moves: Wednesday 2026-12-02, at `minute` of the day. */
class TestClock(var t: Long = 0, var minute: Int = 10 * 60) : Clock {
    override fun now() = t
    override fun day(t: Long) = "2026-12-02"
    override fun minuteOfWeek(t: Long) = 2 * 1440 + minute
}

class EngineTest {
    private val IG = "com.instagram.android"
    private val clock = TestClock()
    private fun engine(c: Config = Config()) = Engine(Fx.rules, clock, "Shield").also { it.config = c }
    private fun roots(n: Node) = { listOf(n) }
    private fun leaves(fx: List<Effect>) = fx.filterIsInstance<Effect.Leave>()

    @Test fun blocksAndCountsTheBlock() {
        val e = engine()
        val fx = e.evaluate(IG, roots(Fx.igReelsTab()), 1000)
        assertEquals(1, leaves(fx).size)
        assertEquals(Platform.INSTAGRAM, leaves(fx)[0].platform)
        assertTrue(fx.any { it is Effect.Check })
        assertEquals(1, e.stats.peek("2026-12-02", Platform.INSTAGRAM).blocks)
    }

    @Test fun onlyTheFeedLetsAReelOpenedOnPurposePlay() {
        val e = engine()
        assertTrue(leaves(e.evaluate(IG, roots(Fx.igSearchReel()), 1000)).isEmpty())
        assertEquals(0, e.stats.peek("2026-12-02", Platform.INSTAGRAM).blocks)
        // The Reels tab is still blocked
        assertEquals(1, leaves(e.evaluate(IG, roots(Fx.igReelsTabEs()), 3000)).size)
    }

    @Test fun blockEverythingLeavesAReelOpenedOnPurpose() {
        val c = Config().let { it.copy(apps = it.apps + (Platform.INSTAGRAM to AppRule(on = true, all = true))) }
        val fx = engine(c).evaluate(IG, roots(Fx.igSearchReel()), 1000)
        assertEquals(Act.Back, leaves(fx).single().act)
    }

    @Test fun blockEverythingLeavesAChatVideoOnTikTok() {
        val tt = "com.zhiliaoapp.musically"
        assertTrue(leaves(engine().evaluate(tt, roots(Fx.ttDmVideo()), 1000)).isEmpty())
        val c = Config().let { it.copy(apps = it.apps + (Platform.TIKTOK to AppRule(on = true, all = true))) }
        assertEquals(1, leaves(engine(c).evaluate(tt, roots(Fx.ttDmVideo()), 1000)).size)
    }

    @Test fun noBlockWhenTheAppIsSwitchedOffOrShieldIsOff() {
        val off = Config().let { it.copy(apps = it.apps + (Platform.INSTAGRAM to AppRule(on = false))) }
        assertTrue(leaves(engine(off).evaluate(IG, roots(Fx.igReelsTab()), 1000)).isEmpty())
        assertTrue(leaves(engine(Config(enabled = false)).evaluate(IG, roots(Fx.igReelsTab()), 1000)).isEmpty())
    }

    @Test fun theTreeIsNotReadWhenNothingIsWatched() {
        val e = engine(Config(enabled = false))
        var read = false
        e.evaluate(IG, { read = true; emptyList() }, 1000)
        assertFalse(read)
        assertFalse(e.note(Event(EventType.CONTENT, IG), 1000).evaluate)
    }

    @Test fun debounceAfterAnAction() {
        val e = engine()
        assertEquals(1, leaves(e.evaluate(IG, roots(Fx.igReelsTab()), 1000)).size)
        // Back is still animating: no second Back
        val again = e.evaluate(IG, roots(Fx.igReelsTab()), 1300)
        assertTrue(leaves(again).isEmpty())
        assertTrue(again.single() is Effect.Check)
        // A tab switch waits 1.2 s before the next one
        assertEquals(1, leaves(e.evaluate(IG, roots(Fx.igReelsTab()), 2300)).size)
    }

    @Test fun dailyAllowanceCountsFromEventTimesThenBlocks() {
        val c = Config().let { it.copy(apps = it.apps + (Platform.INSTAGRAM to AppRule(on = true, minutes = 1))) }
        val e = engine(c)
        var t = 1000L
        // Watching reels: one check every 10 s (events), 50 s in all
        repeat(6) {
            val fx = e.evaluate(IG, roots(Fx.igReelsTab()), t)
            assertTrue(leaves(fx).isEmpty())
            // One re-check when the allowance runs out, in case nothing moves
            assertTrue(fx.single() is Effect.Check)
            t += 10_000
        }
        assertEquals(50_000L, e.stats.peek("2026-12-02", Platform.INSTAGRAM).shortMs)
        // 60 s reached: blocking starts
        assertEquals(1, leaves(e.evaluate(IG, roots(Fx.igReelsTab()), t)).size)
    }

    @Test fun gapsAreCappedSoAnIdlePhoneDoesntEatTheAllowance() {
        val e = engine(Config().let { it.copy(apps = it.apps + (Platform.INSTAGRAM to AppRule(on = true, minutes = 30))) })
        e.evaluate(IG, roots(Fx.igReelsTab()), 0)
        e.evaluate(IG, roots(Fx.igReelsTab()), 3_600_000) // an hour later (screen was off)
        assertEquals(30_000L, e.stats.peek("2026-12-02", Platform.INSTAGRAM).shortMs)
    }

    @Test fun leavingTheReelsStopsTheCount() {
        val e = engine(Config().let { it.copy(apps = it.apps + (Platform.INSTAGRAM to AppRule(on = true, minutes = 30))) })
        e.evaluate(IG, roots(Fx.igReelsTab()), 0)
        e.evaluate(IG, roots(Fx.igFeed()), 4000)
        e.evaluate(IG, roots(Fx.igFeed()), 20_000)
        assertEquals(4000L, e.stats.peek("2026-12-02", Platform.INSTAGRAM).shortMs)
    }

    @Test fun scheduleOutsideItsHoursDoesntBlock() {
        val e = engine(Config(schedule = Schedule(always = false, from = 18 * 60, to = 23 * 60, days = setOf(3))))
        clock.minute = 10 * 60
        assertTrue(leaves(e.evaluate(IG, roots(Fx.igReelsTab()), 1000)).isEmpty())
        clock.minute = 19 * 60
        assertEquals(1, leaves(e.evaluate(IG, roots(Fx.igReelsTab()), 5000)).size)
    }

    @Test fun pauseLetsEverythingThrough() {
        val e = engine()
        e.pausedUntil = 300_000
        assertTrue(leaves(e.evaluate(IG, roots(Fx.igReelsTab()), 1000)).isEmpty())
        assertEquals(1, leaves(e.evaluate(IG, roots(Fx.igReelsTab()), 300_001)).size)
    }

    @Test fun waitScreenOnOpeningThenAPass() {
        val e = engine(Config(friction = Friction(setOf("instagram"), 10)))
        e.launchers = setOf("com.google.android.apps.nexuslauncher")
        e.note(Event(EventType.WINDOW_STATE, "com.google.android.apps.nexuslauncher"), 0)
        val n = e.note(Event(EventType.WINDOW_STATE, IG), 1000)
        assertTrue(n.effects.single() is Effect.Friction)
        // "Open Instagram" on the wait screen: the app opens without it
        e.grantPass(IG, 12_000)
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 12_500).effects.isEmpty())
        // A dialog inside Instagram is not an opening
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 60_000).effects.isEmpty())
        assertEquals(2, e.stats.peek("2026-12-02", Platform.INSTAGRAM).opens)
    }

    @Test fun anAppLeftKeepsSendingEventsYetItsNextOpeningWaits() {
        val home = "com.google.android.apps.nexuslauncher"
        val e = engine(Config(friction = Friction(setOf("instagram"), 10)))
        e.launchers = setOf(home)
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 1000).effects.single() is Effect.Friction)
        e.grantPass(IG, 12_000)
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 12_500).effects.isEmpty())
        // Home, then Instagram's window still sends a few updates from behind
        e.note(Event(EventType.WINDOW_STATE, home), 20_000)
        e.note(Event(EventType.CONTENT, IG), 20_200)
        e.note(Event(EventType.SCROLLED, IG), 20_300)
        // Opened again a minute later: the pass is over, it waits
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 80_000).effects.single() is Effect.Friction)
    }

    @Test fun oneWaitScreenWhenTheAppsWindowSettlesBehindIt() {
        val e = engine(Config(friction = Friction(setOf("instagram"), 10)))
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 1000).effects.single() is Effect.Friction)
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 1600).effects.isEmpty())
    }

    @Test fun backToTheAppThroughRecentsAfterTheWaitScreenWaitsAgain() {
        val e = engine(Config(friction = Friction(setOf("instagram"), 10)))
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 1000).effects.single() is Effect.Friction)
        // The wait screen is Shield's own (not listened to); Instagram comes back without a pass
        assertTrue(e.note(Event(EventType.WINDOW_STATE, IG), 3000).effects.single() is Effect.Friction)
    }

    @Test fun packagesFollowTheConfig() {
        val e = engine(Config().let { it.copy(apps = it.apps + (Platform.TIKTOK to AppRule(on = false))) })
        assertFalse("com.zhiliaoapp.musically" in e.packages())
        assertFalse("com.android.settings" in e.packages())
        e.strictOn = true
        assertTrue("com.android.settings" in e.packages())
        assertTrue(engine(Config(enabled = false)).packages().isEmpty())
        val w = engine(Config(friction = Friction(setOf("youtube"))))
        w.launchers = setOf("launcher.pkg")
        assertTrue("launcher.pkg" in w.packages())
        assertFalse("launcher.pkg" in engine().also { it.launchers = setOf("launcher.pkg") }.packages())
    }

    @Test fun strictGuardOnlyWhileStrict() {
        val e = engine()
        assertTrue(e.evaluate("com.android.settings", roots(Fx.settingsAppInfo("Shield")), 1000).isEmpty())
        e.strictOn = true
        val fx = e.evaluate("com.android.settings", roots(Fx.settingsAppInfo("Shield")), 2000)
        val leave = leaves(fx).single()
        assertEquals(null, leave.platform)
    }

    @Test fun walkingAppsAreThrottledMore() {
        val e = engine()
        assertTrue(e.throttleFor("com.zhiliaoapp.musically") > e.throttleFor(IG))
    }
}
