package casa.mignon.shield

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import casa.mignon.shield.core.Keys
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

    /** A tag with this UID and secret turns strict mode off when it is a paired key. */
    fun unlockWithKey(c: Context, uid: String, secret: ByteArray?): Boolean {
        State.init(c)
        val s = State.strict
        if (Keys.match(s.keys, uid, secret) == null) return false
        if (s.on) State.setStrict(s.copy(on = false, since = 0, emergencyAt = 0, fails = 0, waitUntil = 0))
        return true
    }

    fun serviceEnabled(c: Context): Boolean {
        val me = ComponentName(c, ShieldService::class.java)
        val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}
