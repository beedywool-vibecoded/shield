package casa.mignon.shield.core

/**
 * Beacon's "Shield: pause" (docs/shield-intent.md, PAUSE): off for 1 to 240 minutes, then on again by
 * itself. The end is a time kept with the pause (the engine compares it when something happens), so
 * nothing runs or waits in between: no alarm. A new pause replaces the running one.
 */
object RemotePause {
    const val MAX_MINUTES = 240

    sealed class Result {
        /** Paused until this time (ms) */
        data class Paused(val until: Long, val minutes: Int) : Result()
        /** Strict mode refuses it, like "turn off" */
        data object Strict : Result()
        /** Shield is off: nothing to pause, and it must not come on later */
        data object Off : Result()
        /** No minutes, or out of range */
        data object Invalid : Result()
    }

    fun decide(strictOn: Boolean, enabled: Boolean, minutes: Int, now: Long): Result = when {
        minutes !in 1..MAX_MINUTES -> Result.Invalid
        strictOn -> Result.Strict
        !enabled -> Result.Off
        else -> Result.Paused(now + minutes * 60_000L, minutes)
    }
}
