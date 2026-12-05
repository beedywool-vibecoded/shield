package casa.mignon.shield.core

import casa.mignon.shield.detect.Platform

/** What applies to one app right now. */
sealed class Blocking {
    /** Not blocking: Shield off, the app's switch off, paused, or outside the schedule */
    data object Off : Blocking()
    /** Short videos still allowed today: this much is left */
    data class Allowance(val leftMs: Long) : Blocking()
    data object On : Blocking()
}

object Policy {
    /**
     * @param minuteOfWeek local time, 0 = Monday 00:00
     * @param usedMs short-video time already counted today for this app
     */
    fun blocking(c: Config, p: Platform, now: Long, minuteOfWeek: Int, pausedUntil: Long, usedMs: Long): Blocking {
        val rule = c.rule(p)
        if (!c.enabled || !rule.on) return Blocking.Off
        if (now < pausedUntil) return Blocking.Off
        if (!c.schedule.covers(minuteOfWeek)) return Blocking.Off
        val left = rule.minutes * 60_000L - usedMs
        return if (left > 0) Blocking.Allowance(left) else Blocking.On
    }

    /**
     * In strict mode a change may only make Shield stricter. Returns null when `next` is at least as
     * strict as `cur`, else what it would loosen, said for people.
     */
    fun loosens(cur: Config, next: Config): String? {
        if (cur.enabled && !next.enabled) return "Strict mode is on: Shield stays on."
        for (p in Platform.entries) {
            val a = cur.rule(p)
            val b = next.rule(p)
            if (a.on && !b.on) return "Strict mode is on: ${p.label} stays blocked."
            if (a.on && b.minutes > a.minutes) return "Strict mode is on: ${p.label}'s daily time can only go down."
            if (a.on && p.opens && a.all && !b.all) return "Strict mode is on: ${p.label} keeps blocking every video."
        }
        if (!scheduleWithin(cur.schedule, next.schedule)) return "Strict mode is on: the schedule can only get longer."
        if (!next.friction.apps.containsAll(cur.friction.apps)) return "Strict mode is on: the wait screen stays on."
        if (cur.friction.apps.isNotEmpty() && next.friction.seconds < cur.friction.seconds) return "Strict mode is on: the wait can only get longer."
        return Modes.loosens(cur, next)
    }

    /** Every minute of the week `a` blocks, `b` blocks too. */
    fun scheduleWithin(a: Schedule, b: Schedule): Boolean {
        if (b.always) return true
        for (m in 0 until 7 * 1440) if (a.covers(m) && !b.covers(m)) return false
        return true
    }
}
