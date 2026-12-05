package casa.mignon.shield.core

/**
 * Modes block whole apps from opening (Config.modes). Decided on the package alone, from window-state
 * events: no tree is read. A schedule is compared with the event's time when the app opens, never by
 * an alarm.
 */
object Modes {
    /**
     * Apps Shield never blocks, whatever a mode lists: Shield, Beacon, Settings, the system UI, the
     * phone and emergency apps, the installers and permission screens. Launchers and the phone's
     * default dialer are added at runtime ([Engine.excluded]): their names differ per phone.
     */
    val NEVER: Set<String> = setOf(
        "casa.mignon.shield",
        "casa.mignon.beacon",
        "android",
        "com.android.settings",
        "com.android.systemui",
        "com.android.phone",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.incallui",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.samsung.android.emergency",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
    )

    fun neverBlocked(pkg: String, excluded: Set<String> = emptySet()) = pkg in NEVER || pkg in excluded

    /** Is this mode on now? Only while Shield is on and not paused: by hand (or a tag), or its schedule. */
    fun active(c: Config, m: Mode, now: Long, minuteOfWeek: Int, pausedUntil: Long): Boolean {
        if (!c.enabled || now < pausedUntil) return false
        return m.on || m.schedule?.covers(minuteOfWeek) == true
    }

    /** The first mode on now that lists this app, or null: the app may open. */
    fun blocking(c: Config, pkg: String, now: Long, minuteOfWeek: Int, pausedUntil: Long, excluded: Set<String> = emptySet()): Mode? {
        if (c.modes.isEmpty() || neverBlocked(pkg, excluded)) return null
        return c.modes.firstOrNull { pkg in it.apps && active(c, it, now, minuteOfWeek, pausedUntil) }
    }

    /**
     * The apps the service must hear about: those of modes on by hand and of modes with a schedule
     * (so a schedule that started is noticed when the app opens). None while Shield is off.
     */
    fun watched(c: Config, excluded: Set<String> = emptySet()): Set<String> {
        if (!c.enabled) return emptySet()
        val out = linkedSetOf<String>()
        for (m in c.modes) if (m.on || m.schedule != null) m.apps.filterTo(out) { !neverBlocked(it, excluded) }
        return out
    }

    /**
     * In strict mode modes may only tighten: null when `next` keeps every mode of `cur` at least as
     * strict, else what it would loosen, said for people. A schedule ending by itself is not a change.
     */
    fun loosens(cur: Config, next: Config): String? {
        for (a in cur.modes) {
            val b = next.modes.firstOrNull { it.id == a.id } ?: return "Strict mode is on: ${a.name} can't be deleted."
            if (a.on && !b.on) return "Strict mode is on: ${a.name} stays on."
            if (!b.apps.containsAll(a.apps)) return "Strict mode is on: apps can't leave ${a.name}."
            val s = a.schedule ?: continue
            val t = b.schedule ?: return "Strict mode is on: ${a.name}'s schedule stays."
            if (!Policy.scheduleWithin(s, t)) return "Strict mode is on: ${a.name}'s schedule can only get longer."
        }
        return null
    }

    /** Beacon's MODE broadcast: what to do with the mode it names. */
    sealed class Switch {
        /** Changed, or already so: `config` is the one to keep (the same when nothing changed) */
        data class Done(val config: Config, val mode: Mode, val on: Boolean) : Switch()
        /** Strict mode refuses turning it off */
        data class Strict(val mode: Mode) : Switch()
        data object Unknown : Switch()
        data object Invalid : Switch()
    }

    /** Finds the mode by id, else by name (case ignored). */
    fun find(c: Config, ref: String): Mode? {
        val r = ref.trim()
        if (r.isEmpty()) return null
        return c.modes.firstOrNull { it.id == r } ?: c.modes.firstOrNull { it.name.equals(r, ignoreCase = true) }
    }

    /**
     * `state`: "on", "off" or "toggle" (flips the mode's own switch). "On" always works; "off" (or a
     * toggle to off) is refused in strict mode, like turning Shield off.
     */
    fun switch(c: Config, strictOn: Boolean, ref: String?, state: String?): Switch {
        val m = find(c, ref ?: return Switch.Invalid) ?: return Switch.Unknown
        val on = when (state?.trim()?.lowercase()) {
            "on", "true" -> true
            "off", "false" -> false
            "toggle" -> !m.on
            else -> return Switch.Invalid
        }
        if (!on && m.on && strictOn) return Switch.Strict(m)
        if (on == m.on) return Switch.Done(c, m, on)
        val next = m.copy(on = on)
        return Switch.Done(c.copy(modes = c.modes.map { if (it.id == m.id) next else it }), next, on)
    }
}
