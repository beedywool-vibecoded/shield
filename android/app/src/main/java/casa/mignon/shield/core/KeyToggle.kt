package casa.mignon.shield.core

/**
 * A key tag tapped with Shield closed (KeyActivity): a paired key toggles strict mode.
 * - Strict on: off (the emergency unlock, if asked, goes with it), unless a timer or the schedule's
 *   window holds it ([Strict.locked]): then nothing changes and the screen says until when.
 * - Strict off: on, when it can hold: a PIN (asked before any change), uninstall protection (the
 *   device admin) and the accessibility service. Otherwise nothing changes and Shield opens on its
 *   Strict tab saying what's missing. Turning on also turns blocking on and ends a pause.
 * Pure: the caller reads the phone (admin, service) and writes State.
 */
object KeyToggle {
    enum class Missing { PIN, ADMIN, SERVICE }

    sealed class Result {
        /** Not one of the paired keys: nothing changes */
        data object Unknown : Result()
        data class TurnedOff(val strict: Strict, val key: KeyTag) : Result()
        data class TurnedOn(val strict: Strict, val key: KeyTag) : Result()
        data class NotReady(val missing: Missing) : Result()
        /** A timer or the schedule holds strict mode on: nothing changes */
        data class Locked(val key: KeyTag) : Result()
        /** Within [DEBOUNCE_MS] of the last toggle: the same tap seen again (Android re-reads a tag
         *  still near the phone, ~140 ms apart), dropped without a word */
        data object Repeat : Result()
    }

    /** After a toggle, every key tag dispatch is ignored this long */
    const val DEBOUNCE_MS = 3000L

    /**
     * `mono` and `lastToggle`: elapsedRealtime ms (lastToggle 0: never). A lastToggle after `mono`
     * is from before a reboot: no longer counts.
     */
    fun decide(
        s: Strict, uid: String, secret: ByteArray?, adminActive: Boolean, serviceOn: Boolean, now: Long,
        mono: Long = 0, lastToggle: Long = 0, minuteOfWeek: Int = -1,
    ): Result {
        if (lastToggle > 0 && lastToggle <= mono && mono - lastToggle < DEBOUNCE_MS) return Result.Repeat
        val key = Keys.match(s.keys, uid, secret) ?: return Result.Unknown
        if (s.locked(now, minuteOfWeek)) return Result.Locked(key)
        if (s.on) return Result.TurnedOff(s.copy(on = false, since = 0, emergencyAt = 0, fails = 0, waitUntil = 0, auto = false), key)
        val missing = when {
            s.pin == null -> Missing.PIN
            !adminActive -> Missing.ADMIN
            !serviceOn -> Missing.SERVICE
            else -> null
        }
        if (missing != null) return Result.NotReady(missing)
        return Result.TurnedOn(s.copy(on = true, since = now, emergencyAt = 0), key)
    }
}
