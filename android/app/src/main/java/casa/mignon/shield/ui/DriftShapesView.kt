package casa.mignon.shield.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.TypedValue
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/**
 * The block screen's background: a few large kit shapes in soft container tones, far from the middle
 * (where the main shape and the words are), drifting and turning slowly. Driven by [time] (ms) and
 * [reveal] (0 to 1 per shape, staggered) from the block screen's one animator: nothing runs on its own.
 * One Path and one point array, reused for every shape and frame.
 */
class DriftShapesView(context: Context) : View(context) {
    /** A shape: kind, centre (fractions of the view), radius (dp, of the kit's 100-unit box), colour
     *  slot, opacity, turn speed (°/s), bob (dp) and its period (ms), and its start angle */
    private class Drift(
        val kind: KitShape, val fx: Float, val fy: Float, val sizeDp: Float, val slot: Int, val alpha: Float,
        val turnPerS: Float, val bobDp: Float, val periodMs: Float, val phase: Float, val startDeg: Float,
    )

    private val drifts = listOf(
        Drift(KitShape.COOKIE, 0.06f, 0.12f, 300f, 0, 0.55f, 5f, 10f, 7000f, 0f, 10f),
        Drift(KitShape.SUNNY, 0.96f, 0.30f, 170f, 1, 0.60f, -7f, 8f, 6200f, 1.3f, 0f),
        Drift(KitShape.FLOWER, 0.02f, 0.78f, 210f, 2, 0.50f, 6f, 9f, 8000f, 2.1f, 20f),
        Drift(KitShape.BURST, 0.92f, 0.95f, 320f, 1, 0.45f, -4f, 12f, 9000f, 0.7f, 5f),
    )

    /** ms since the screen started (drives the drift) */
    var time = 0f
        set(v) { field = v; invalidate() }
    /** Each shape's entrance, 0 to 1, from the animator (staggered there) */
    val reveal = FloatArray(drifts.size)
    val count get() = drifts.size

    private val colors = IntArray(3)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val pts = FloatArray(2 * KitShapes.STEPS)

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    /** Dark containers are deeper and stand out more on the dark surface: drawn at under half the opacity */
    private var dim = 1f

    /** The three tones: primary, secondary and tertiary containers of the kit's scheme, and the mode */
    fun setColors(pc: Int, secc: Int, tc: Int, dark: Boolean) {
        colors[0] = pc; colors[1] = secc; colors[2] = tc
        dim = if (dark) DARK_DIM else 1f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        for ((i, d) in drifts.withIndex()) {
            val r = reveal[i]
            if (r <= 0f) continue
            val t = time / 1000f
            val bob = sin(2 * PI * time / d.periodMs + d.phase).toFloat()
            val cx = width * d.fx + dp(d.bobDp) * 0.6f * sin(2 * PI * time / (d.periodMs * 1.3f) + d.phase).toFloat()
            val cy = height * d.fy + dp(d.bobDp) * bob
            // Comes in a little smaller and settles (the box's 100 units = sizeDp)
            val unit = dp(d.sizeDp) / 100f * (0.9f + 0.1f * r)
            KitShapes.morph(d.kind, d.kind, 0f, pts, cx = 0f, cy = 0f, r = 46f, turnDeg = d.startDeg + d.turnPerS * t)
            path.rewind()
            path.moveTo(cx + pts[0] * unit, cy + pts[1] * unit)
            var k = 2
            while (k < pts.size) {
                path.lineTo(cx + pts[k] * unit, cy + pts[k + 1] * unit)
                k += 2
            }
            path.close()
            paint.color = colors[d.slot]
            paint.alpha = (255 * d.alpha * dim * r).toInt()
            canvas.drawPath(path, paint)
        }
    }

    private companion object {
        /** On the phone, 55 % of a dark container stood out like a second subject; about 22 % stays behind */
        const val DARK_DIM = 0.4f
    }
}
