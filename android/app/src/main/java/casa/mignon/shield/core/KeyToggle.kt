package casa.mignon.shield.core

/**
 * A key tag tapped with Shield closed (KeyActivity): a paired key toggles strict mode.
 * - Strict on: off (the emergency unlock, if asked, goes with it).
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
    }

    fun decide(s: Strict, uid: String, secret: ByteArray?, adminActive: Boolean, serviceOn: Boolean, now: Long): Result {
        val key = Keys.match(s.keys, uid, secret) ?: return Result.Unknown
        if (s.on) return Result.TurnedOff(s.copy(on = false, since = 0, emergencyAt = 0, fails = 0, waitUntil = 0), key)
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
