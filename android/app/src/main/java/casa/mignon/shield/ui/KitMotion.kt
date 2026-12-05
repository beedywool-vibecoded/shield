package casa.mignon.shield.ui

import android.animation.TimeInterpolator
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The kit's motion tokens (@beedywool/kit web/lib/motion.ts and design.md §7) for native views.
 * Springs (stiffness, damping ratio) from the M3 Expressive scheme, with the same settle time as the
 * kit (the last moment the spring is still 0.1 % away from its target): an Android animator runs
 * for [Spring.durationMs] with [Spring.interpolator], so it moves exactly like `animate(el, …, name)`.
 */
enum class Spring(val stiffness: Double, val damping: Double) {
    FAST_SPATIAL(800.0, 0.6),
    DEFAULT_SPATIAL(380.0, 0.8),
    SLOW_SPATIAL(200.0, 0.8),
    FAST_EFFECTS(3800.0, 1.0),
    DEFAULT_EFFECTS(1600.0, 1.0),
    SLOW_EFFECTS(800.0, 1.0);

    /** Position of a unit spring released from 0 towards 1 at `t` seconds (motion.ts `position`) */
    fun position(t: Double): Double {
        val w0 = sqrt(stiffness)
        if (damping < 1) {
            val wd = w0 * sqrt(1 - damping * damping)
            return 1 - exp(-damping * w0 * t) * (cos(wd * t) + (damping * w0 / wd) * sin(wd * t))
        }
        return 1 - exp(-w0 * t) * (1 + w0 * t)
    }

    /** motion.ts `spring(name).duration`, in ms */
    val durationMs: Long by lazy {
        var end = 0.05
        var t = 0.0
        while (t < 3) {
            if (kotlin.math.abs(1 - position(t)) > 0.001) end = t
            t += 0.002
        }
        Math.round(end * 1000)
    }

    val interpolator: TimeInterpolator
        get() {
            val seconds = durationMs / 1000.0
            return TimeInterpolator { f -> if (f >= 1f) 1f else position(f * seconds).toFloat() }
        }
}

/** design.md §7 curves (styles.css) */
object Ease {
    /** --ease, M3 standard */
    val STANDARD = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
    /** --ease-decel, M3 emphasized decelerate: things that arrive */
    val DECEL = android.view.animation.PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
}
