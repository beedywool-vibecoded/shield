package casa.mignon.shield

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import casa.mignon.shield.core.KeyToggle
import casa.mignon.shield.core.Keys
import casa.mignon.shield.core.Modes
import casa.mignon.shield.core.ZoneClock
import org.json.JSONArray
import org.json.JSONObject
import casa.mignon.shield.core.RemotePause
import casa.mignon.shield.service.ShieldService

/** The actions more than one entry point needs (the UI's plugin, Beacon's broadcast, a key tag tapped anywhere). */
object Control {
    /** Beacon's "turn on" always works; "turn off" only outside strict mode. Returns what to tell the person. */
    fun setEnabled(c: Context, on: Boolean): String {
        State.init(c)
        if (on) {
            State.setConfig(State.config.copy(enabled = true))
            if (State.pausedUntil > 0) State.setPaused(0)
            return c.getString(R.string.shield_on)
        }
        if (State.strict.on) return c.getString(R.string.strict_refuses_off)
        State.setConfig(State.config.copy(enabled = false))
        // Off cancels a pause: it must not come back on by itself
        if (State.pausedUntil > 0) State.setPaused(0)
        return c.getString(R.string.shield_off)
    }

    /**
     * Beacon's pause: Shield off for `minutes`, then on again by itself (the Home page's pause
     * countdown shows it). Returns what to tell the person, or null when there is nothing to say
     * (Shield is already off, or the minutes are missing).
     */
    fun pause(c: Context, minutes: Int): String? {
        State.init(c)
        return when (val r = RemotePause.decide(State.strict.on, State.config.enabled, minutes, System.currentTimeMillis())) {
            is RemotePause.Result.Paused -> {
                State.setPaused(r.until)
                c.getString(R.string.paused_for, r.minutes)
            }
            RemotePause.Result.Strict -> c.getString(R.string.strict_no_pause)
            RemotePause.Result.Off, RemotePause.Result.Invalid -> null
        }
    }

    /**
     * Beacon's MODE: turns a mode on, off or flips it ([Modes.switch]). "On" always works; "off" is
     * refused in strict mode. Returns what to tell the person in a toast, or null when the broadcast is broken or the mode's screen
     * showed ([ModeScreen]).
     */
    fun mode(c: Context, ref: String?, state: String?): String? {
        State.init(c)
        return when (val r = Modes.switch(State.config, State.strict.on, ref, state)) {
            is Modes.Switch.Done -> {
                if (r.config != State.config) State.setConfig(r.config)
                // Its full screen when the service runs (always, once Shield is set up), else a toast
                if (ModeScreen.show(r.mode.name, r.on, r.mode.icon, r.mode.apps.size)) null
                else c.getString(if (r.on) R.string.mode_on else R.string.mode_off, r.mode.name)
            }
            is Modes.Switch.Strict -> c.getString(R.string.strict_mode_stays, r.mode.name)
            Modes.Switch.Unknown -> c.getString(R.string.mode_unknown, ref.orEmpty().trim().take(30))
            Modes.Switch.Invalid -> null
        }
    }

    /** Beacon's LIST_MODES answer: every mode, for its picker (docs/shield-intent.md) */
    fun modesJson(c: Context): String {
        State.init(c)
        val cfg = State.config
        val clock = ZoneClock()
        val now = System.currentTimeMillis()
        val a = JSONArray()
        for (m in cfg.modes) {
            a.put(JSONObject()
                .put("id", m.id)
                .put("name", m.name)
                .put("icon", m.icon)
                .put("on", m.on)
                .put("active", Modes.active(cfg, m, now, clock.minuteOfWeek(now), State.pausedUntil)))
        }
        return a.toString()
    }

    /** A tag with this UID and secret turns strict mode off when it is a paired key. */
    enum class Unlock { DONE, NOT_A_KEY, LOCKED }

    /** A timer or the schedule's window (Strict.locked) keeps strict mode on: the key changes nothing. */
    fun unlockWithKey(c: Context, uid: String, secret: ByteArray?): Unlock {
        State.init(c)
        val s = State.strict
        if (Keys.match(s.keys, uid, secret) == null) return Unlock.NOT_A_KEY
        val now = System.currentTimeMillis()
        if (s.locked(now, ZoneClock().minuteOfWeek(now))) return Unlock.LOCKED
        if (s.on) State.setStrict(s.copy(on = false, since = 0, emergencyAt = 0, fails = 0, waitUntil = 0, auto = false))
        return Unlock.DONE
    }

    /** "Locked until 22:00" (or "until Tue 22:00" past today), for a key tag refused by a timer or schedule */
    fun lockedLine(): String {
        val now = System.currentTimeMillis()
        val end = State.strict.lockedUntil(now, ZoneClock().minuteOfWeek(now))
        val z = java.time.Instant.ofEpochMilli(end).atZone(java.time.ZoneId.systemDefault())
        val today = java.time.LocalDate.now()
        val time = "%02d:%02d".format(z.hour, z.minute)
        return if (z.toLocalDate() == today) "Locked until $time"
        else "Locked until " + z.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH) + " $time"
    }

    /**
     * A key tag tapped with Shield closed (KeyActivity): a paired key toggles strict mode
     * ([KeyToggle]). Turning it on also turns blocking on and ends a pause, like the Strict tab's button.
     */
    fun toggleWithKey(c: Context, uid: String, secret: ByteArray?): KeyToggle.Result {
        State.init(c)
        val mono = SystemClock.elapsedRealtime()
        val now = System.currentTimeMillis()
        val r = KeyToggle.decide(State.strict, uid, secret, adminActive(c), serviceEnabled(c), now, mono, State.lastKeyToggle, ZoneClock().minuteOfWeek(now))
        if (r is KeyToggle.Result.TurnedOff || r is KeyToggle.Result.TurnedOn || r is KeyToggle.Result.Locked) State.lastKeyToggle = mono
        when (r) {
            is KeyToggle.Result.TurnedOff -> State.setStrict(r.strict)
            is KeyToggle.Result.TurnedOn -> {
                if (!State.config.enabled) State.setConfig(State.config.copy(enabled = true))
                if (State.pausedUntil > 0) State.setPaused(0)
                State.setStrict(r.strict)
                State.pinSessionUntil = 0
            }
            else -> {}
        }
        return r
    }

    /** Uninstall protection (the device admin). Strict mode turning off leaves it on: only Settings removes it. */
    fun adminActive(c: Context): Boolean =
        c.getSystemService(DevicePolicyManager::class.java).isAdminActive(ComponentName(c, AdminReceiver::class.java))

    fun serviceEnabled(c: Context): Boolean {
        val me = ComponentName(c, ShieldService::class.java)
        val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}
