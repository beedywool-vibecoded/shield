package casa.mignon.shield

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import casa.mignon.shield.core.KeyToggle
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

    /**
     * A key tag tapped with Shield closed (KeyActivity): a paired key toggles strict mode
     * ([KeyToggle]). Turning it on also turns blocking on and ends a pause, like the Strict tab's button.
     */
    fun toggleWithKey(c: Context, uid: String, secret: ByteArray?): KeyToggle.Result {
        State.init(c)
        val mono = SystemClock.elapsedRealtime()
        val r = KeyToggle.decide(State.strict, uid, secret, adminActive(c), serviceEnabled(c), System.currentTimeMillis(), mono, State.lastKeyToggle)
        if (r is KeyToggle.Result.TurnedOff || r is KeyToggle.Result.TurnedOn) State.lastKeyToggle = mono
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
