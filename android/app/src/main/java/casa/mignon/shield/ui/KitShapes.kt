package casa.mignon.shield.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The kit's M3 Expressive shapes (@beedywool/kit web/lib/shapes.ts, drawn by M3Shape): the same
 * polar formula and numbers, so a native shape is the kit's to the decimal. In a 100-unit box, a
 * shape is `steps` points at radius `r * (1 + depth * cos(lobes * t))` around (cx, cy).
 *
 * A morph between two of them keeps each point's angle and blends the two radii: every frame is
 * still one closed, star-shaped curve (no twist, no self-crossing), and both ends are the kit's
 * exact shapes. This is why Shield doesn't need androidx.graphics.shapes: the kit's shapes are
 * polar curves, not rounded polygons, and the blend is a dozen lines.
 */
enum class KitShape(val lobes: Int, val depth: Double) {
    COOKIE(9, 0.07),
    CLOVER(4, 0.17),
    SUNNY(8, 0.1),
    FLOWER(6, 0.13),
    BURST(12, 0.05),
    GEM(5, 0.11);

    /** shapes.ts: radius at angle t, as a factor of r */
    fun factor(t: Double): Double = 1 + depth * cos(lobes * t)
}

object KitShapes {
    /** shapePath's default: 96 points around */
    const val STEPS = 96

    /**
     * Fills `out` (x0, y0, x1, y1, …: 2 × steps floats) with the morph from `a` to `b` at `p`
     * (0 = a, 1 = b; a spring's small overshoot past 1 just carries the blend on a little), turned by
     * `turnDeg` degrees around the centre. No allocation: called every frame.
     */
    fun morph(
        a: KitShape, b: KitShape, p: Float, out: FloatArray,
        cx: Float = 50f, cy: Float = 50f, r: Float = 46f, turnDeg: Float = 0f, steps: Int = STEPS,
    ) {
        val turn = turnDeg * PI / 180
        for (i in 0 until steps) {
            val t = 2 * PI * i / steps
            val f = a.factor(t) + (b.factor(t) - a.factor(t)) * p
            val rr = r * f
            out[2 * i] = (cx + rr * cos(t + turn)).toFloat()
            out[2 * i + 1] = (cy + rr * sin(t + turn)).toFloat()
        }
    }

    /** One shape, as shapes.ts's shapePath computes it */
    fun points(kind: KitShape, cx: Float = 50f, cy: Float = 50f, r: Float = 46f, steps: Int = STEPS): FloatArray =
        FloatArray(2 * steps).also { morph(kind, kind, 0f, it, cx, cy, r, 0f, steps) }
}
