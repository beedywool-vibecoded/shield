package casa.mignon.shield

import casa.mignon.shield.ui.KitShape
import casa.mignon.shield.ui.KitShapes
import casa.mignon.shield.ui.Spring
import org.junit.Assert.assertEquals
import org.junit.Test

// The block screen's shapes and springs are the kit's: reference values computed with the kit's own
// web/lib/shapes.ts (shapePath's points) and web/lib/motion.ts (spring(name).duration) in Node.
class KitShapesTest {
    private fun at(p: FloatArray, i: Int) = Pair(p[2 * i].toDouble(), p[2 * i + 1].toDouble())

    private fun same(want: Pair<Double, Double>, got: Pair<Double, Double>) {
        assertEquals(want.first, got.first, 1e-3)
        assertEquals(want.second, got.second, 1e-3)
    }

    @Test fun cookieAndCloverMatchShapesTs() {
        val cookie = KitShapes.points(KitShape.COOKIE)
        same(99.22 to 50.0, at(cookie, 0))
        same(90.5683 to 63.7711, at(cookie, 5))
        same(80.7441 to 85.0569, at(cookie, 13))
        same(5.6152 to 44.1566, at(cookie, 50))
        val clover = KitShapes.points(KitShape.CLOVER)
        same(103.82 to 50.0, at(clover, 0))
        same(95.4753 to 65.4368, at(clover, 5))
        same(75.3495 to 78.9056, at(clover, 13))
        same(-2.3208 to 43.1118, at(clover, 50))
    }

    @Test fun theMorphStartsAndEndsOnTheKitsShapes() {
        val out = FloatArray(2 * KitShapes.STEPS)
        KitShapes.morph(KitShape.COOKIE, KitShape.CLOVER, 0f, out)
        assertEquals(KitShapes.points(KitShape.COOKIE).toList(), out.toList())
        KitShapes.morph(KitShape.COOKIE, KitShape.CLOVER, 1f, out)
        val clover = KitShapes.points(KitShape.CLOVER)
        for (i in out.indices) assertEquals(clover[i], out[i], 1e-4f)
        // Halfway: the radius is the mean of both, at every angle (no twist)
        KitShapes.morph(KitShape.COOKIE, KitShape.CLOVER, 0.5f, out)
        val r = Math.hypot(out[0] - 50.0, out[1] - 50.0)
        assertEquals((49.22 + 53.82) / 2, r, 1e-3)
    }

    @Test fun springsSettleLikeMotionTs() {
        assertEquals(358L, Spring.FAST_SPATIAL.durationMs)
        assertEquals(434L, Spring.DEFAULT_SPATIAL.durationMs)
        assertEquals(598L, Spring.SLOW_SPATIAL.durationMs)
        assertEquals(148L, Spring.FAST_EFFECTS.durationMs)
        assertEquals(230L, Spring.DEFAULT_EFFECTS.durationMs)
        assertEquals(326L, Spring.SLOW_EFFECTS.durationMs)
        // Spatial springs overshoot a little (motion.ts: about 1.5 % for damping 0.8), effects never
        val peak = (0..598).maxOf { Spring.SLOW_SPATIAL.position(it / 1000.0) }
        assertEquals(1.0152, peak, 1e-3)
    }
}
