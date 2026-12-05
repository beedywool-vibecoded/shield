package casa.mignon.shield

import casa.mignon.shield.core.Config
import casa.mignon.shield.core.Effect
import casa.mignon.shield.core.Engine
import casa.mignon.shield.core.Event
import casa.mignon.shield.core.EventType
import casa.mignon.shield.core.Mode
import casa.mignon.shield.core.Modes
import casa.mignon.shield.core.Policy
import casa.mignon.shield.core.Schedule
import casa.mignon.shield.core.Stats
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModesTest {
    private val GAME = "com.example.game"
    private val MAIL = "com.example.mail"
    private val IG = "com.instagram.android"
    private val clock = TestClock() // Wednesday 10:00
    private val day = "2026-12-02"

    private fun mode(id: String = "work", on: Boolean = true, apps: Set<String> = setOf(GAME), schedule: Schedule? = null) =
        Mode(id = id, name = id.replaceFirstChar { it.uppercase() }, icon = "work", apps = apps, on = on, schedule = schedule)

    private fun engine(vararg modes: Mode, enabled: Boolean = true) =
        Engine(Fx.rules, clock, "Shield").also { it.config = Config(enabled = enabled, modes = modes.toList()) }

    private fun open(e: Engine, pkg: String, t: Long = 1000) = e.note(Event(EventType.WINDOW_STATE, pkg), t)
    private fun blocks(e: Engine, pkg: String, t: Long = 1000) = open(e, pkg, t).effects.filterIsInstance<Effect.BlockApp>()

    /** Minute of the week: day 1 = Monday */
    private fun at(day: Int, hour: Int, minute: Int = 0) = (day - 1) * 1440 + hour * 60 + minute

    // ---- When a mode is on ----

    @Test fun aModeOnByHandBlocksItsAppsAndGoesHome() {
        val e = engine(mode())
        val fx = blocks(e, GAME)
        assertEquals(1, fx.size)
        assertEquals("Work", fx[0].mode.name)
        assertFalse(open(e, GAME).evaluate)
        assertTrue(blocks(e, MAIL).isEmpty())
    }

    @Test fun aModeOffWithoutScheduleBlocksNothing() {
        assertTrue(blocks(engine(mode(on = false)), GAME).isEmpty())
    }

    @Test fun modesActOnlyWhileShieldIsOnAndNotPaused() {
        assertTrue(blocks(engine(mode(), enabled = false), GAME).isEmpty())
        val e = engine(mode())
        e.pausedUntil = 5000
        assertTrue(blocks(e, GAME, 1000).isEmpty())
        // The pause ended (compared with the event's time, no alarm)
        assertEquals(1, blocks(e, GAME, 6000).size)
    }

    @Test fun aScheduleIsCheckedAtEventTimeIncludingOvernight() {
        val c = Config()
        // 22:00 to 07:00, starting on Wednesdays
        val night = mode(on = false, schedule = Schedule(always = false, from = 22 * 60, to = 7 * 60, days = setOf(3)))
        assertFalse(Modes.active(c, night, 0, at(3, 21, 59), 0))
        assertTrue(Modes.active(c, night, 0, at(3, 22), 0))
        assertTrue(Modes.active(c, night, 0, at(4, 6, 59), 0)) // Thursday morning belongs to Wednesday
        assertFalse(Modes.active(c, night, 0, at(4, 7), 0))
        assertFalse(Modes.active(c, night, 0, at(4, 22), 0)) // Thursday isn't a day of it
        // Daytime, weekdays
        val work = mode(on = false, schedule = Schedule(always = false, from = 9 * 60, to = 17 * 60, days = (1..5).toSet()))
        assertTrue(Modes.active(c, work, 0, at(1, 9), 0))
        assertFalse(Modes.active(c, work, 0, at(6, 10), 0))
        // In the engine: Wednesday 10:00 is inside the work hours
        assertEquals(1, blocks(engine(work), GAME).size)
        clock.minute = 18 * 60
        assertTrue(blocks(engine(work), GAME).isEmpty())
    }

    @Test fun severalModesAtOnce() {
        val e = engine(mode("work", on = false, apps = setOf(GAME)), mode("sleep", on = true, apps = setOf(GAME, MAIL)))
        assertEquals("Sleep", blocks(e, GAME).single().mode.name)
        assertEquals("Sleep", blocks(e, MAIL).single().mode.name)
    }

    @Test fun everyWindowOfABlockedAppIsLeftButCountedOnce() {
        val e = engine(mode())
        assertEquals(1, blocks(e, GAME, 1000).size)
        // Its other events do nothing, no tree read
        val content = e.note(Event(EventType.CONTENT, GAME), 1100)
        assertTrue(content.effects.isEmpty())
        assertFalse(content.evaluate)
        // Back again a moment later: blocked again (no pass), one block in the stats
        assertEquals(1, blocks(e, GAME, 1500).size)
        assertEquals(1, e.stats.modeBlocks(day)["work"])
        assertEquals(1, blocks(e, GAME, 10_000).size)
        assertEquals(2, e.stats.modeBlocks(day)["work"])
    }

    @Test fun aWatchedAppInAModeIsBlockedWholeWithoutReadingTheScreen() {
        val e = engine(mode(apps = setOf(IG)))
        assertEquals(1, blocks(e, IG).size)
        var read = false
        assertTrue(e.evaluate(IG, { read = true; emptyList() }, 5000).isEmpty())
        assertFalse(read)
    }

    // ---- Never blocked ----

    @Test fun shieldSettingsPhoneAndBeaconAreNeverBlocked() {
        val json = JSONObject(Config(modes = listOf(mode(apps = setOf(GAME)))).toJson().toString())
        val apps = json.getJSONArray("modes").getJSONObject(0).getJSONArray("apps")
        for (pkg in listOf("casa.mignon.shield", "casa.mignon.beacon", "com.android.settings", "com.android.systemui", "com.google.android.dialer", "com.android.packageinstaller")) apps.put(pkg)
        val parsed = Config.parse(json)
        assertEquals(setOf(GAME), parsed.modes.single().apps)
    }

    @Test fun launchersAndTheDefaultDialerAreIgnored() {
        val e = engine(mode(apps = setOf(GAME, "com.example.launcher", "com.example.dialer")))
        e.launchers = setOf("com.example.launcher")
        e.excluded = setOf("com.example.dialer")
        assertTrue(blocks(e, "com.example.launcher").isEmpty())
        assertTrue(blocks(e, "com.example.dialer").isEmpty())
        assertFalse("com.example.dialer" in e.packages())
        assertFalse("com.example.launcher" in e.packages())
        assertTrue(GAME in e.packages())
    }

    // ---- What the service listens to ----

    @Test fun listensToModesOnOrScheduledOnly() {
        val sched = Schedule(always = false, from = 22 * 60, to = 7 * 60, days = setOf(1))
        val e = engine(mode("a", on = true, apps = setOf(GAME)), mode("b", on = false, apps = setOf(MAIL), schedule = sched), mode("c", on = false, apps = setOf("com.example.off")))
        val p = e.packages()
        assertTrue(GAME in p)
        assertTrue(MAIL in p)
        assertFalse("com.example.off" in p)
        // Shield off: nothing from modes
        val off = engine(mode(), enabled = false)
        off.config = off.config.copy(apps = emptyMap())
        assertTrue(off.packages().isEmpty())
    }

    // ---- Strict mode: only tighter ----

    @Test fun strictModeLetsModesTightenOnly() {
        val sched = Schedule(always = false, from = 22 * 60, to = 7 * 60, days = setOf(1, 2))
        val cur = Config(modes = listOf(mode(on = true, apps = setOf(GAME, MAIL), schedule = sched)))
        fun with(f: (Mode) -> Mode) = cur.copy(modes = cur.modes.map(f))
        // Tighter: more apps, a longer schedule, a new mode, a new name
        assertNull(Policy.loosens(cur, with { it.copy(apps = it.apps + IG) }))
        assertNull(Policy.loosens(cur, with { it.copy(schedule = sched.copy(days = setOf(1, 2, 3))) }))
        assertNull(Policy.loosens(cur, cur.copy(modes = cur.modes + mode("sleep"))))
        assertNull(Policy.loosens(cur, with { it.copy(name = "Office") }))
        val off = cur.copy(modes = listOf(mode("x", on = false)))
        assertNull(Policy.loosens(off, off.copy(modes = listOf(mode("x", on = true)))))
        // Looser: refused, said for people
        assertTrue(Policy.loosens(cur, with { it.copy(on = false) })!!.contains("stays on"))
        assertTrue(Policy.loosens(cur, with { it.copy(apps = setOf(GAME)) })!!.contains("can't leave"))
        assertTrue(Policy.loosens(cur, cur.copy(modes = emptyList()))!!.contains("can't be deleted"))
        assertTrue(Policy.loosens(cur, with { it.copy(schedule = null) })!!.contains("schedule"))
        assertTrue(Policy.loosens(cur, with { it.copy(schedule = sched.copy(to = 6 * 60)) })!!.contains("longer"))
    }

    // ---- Beacon's MODE broadcast ----

    @Test fun beaconTurnsModesOnAndOffButNotOffInStrictMode() {
        val c = Config(modes = listOf(mode("work", on = false), mode("sleep", on = true)))
        val on = Modes.switch(c, true, "work", "on") as Modes.Switch.Done
        assertTrue(on.config.modes.first { it.id == "work" }.on)
        // By name, case ignored
        val toggled = Modes.switch(c, false, "SLEEP", "toggle") as Modes.Switch.Done
        assertFalse(toggled.on)
        assertFalse(toggled.config.modes.first { it.id == "sleep" }.on)
        assertTrue(Modes.switch(c, true, "sleep", "off") is Modes.Switch.Strict)
        assertTrue(Modes.switch(c, true, "sleep", "toggle") is Modes.Switch.Strict)
        // Already off: nothing to refuse
        assertTrue(Modes.switch(c, true, "work", "off") is Modes.Switch.Done)
        assertEquals(Modes.Switch.Unknown, Modes.switch(c, false, "gym", "on"))
        assertEquals(Modes.Switch.Invalid, Modes.switch(c, false, "work", "maybe"))
        assertEquals(Modes.Switch.Invalid, Modes.switch(c, false, null, "on"))
    }

    // ---- The JSON contract ----

    @Test fun modesSurviveTheJsonAndOldConfigsHaveNone() {
        val sched = Schedule(always = false, from = 22 * 60, to = 7 * 60, days = setOf(1, 5))
        val c = Config(modes = listOf(mode(on = true, schedule = sched), mode("sleep", on = false)))
        assertEquals(c, Config.parse(c.toJson().toString()))
        val old = """{"enabled":true,"schedule":{"always":true}}"""
        assertTrue(Config.parse(old).modes.isEmpty())
        // Broken modes are dropped, unknown icons fall back
        val broken = """{"modes":[{"id":"","name":"x"},{"id":"a","name":"A","icon":"rocket","apps":["not a package"]}]}"""
        val m = Config.parse(broken).modes.single()
        assertEquals("focus", m.icon)
        assertTrue(m.apps.isEmpty())
    }

    @Test fun modeBlocksAreKeptInTheStats() {
        val s = Stats()
        s.blockMode(day, "work")
        s.blockMode(day, "work")
        val back = Stats.parse(s.toJson().toString())
        assertEquals(2, back.modeBlocks(day)["work"])
        assertNotNull(back.toJson().getJSONObject(day).optJSONObject("modes"))
    }
}
