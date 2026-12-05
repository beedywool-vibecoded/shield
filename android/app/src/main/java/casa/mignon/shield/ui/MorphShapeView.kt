package casa.mignon.shield.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.view.View

/**
 * A kit shape morphing into another ([KitShapes.morph]) with a glyph in its middle, like the kit's
 * AppMark (the cookie in --pc, the glyph in --on-pc at half its size). The shape fills the view as
 * M3Shape fills its 100-unit box (r = 46), with [BOX] units of room so lobes that reach past the
 * box (the clover's reach 103.8) are drawn, not clipped. One Path and one point array, reused every frame: no allocation while it animates.
 */
class MorphShapeView(context: Context) : View(context) {
    var from = KitShape.COOKIE
    var to = KitShape.CLOVER
    /** 0 = [from], 1 = [to] */
    var progress = 0f
        set(v) { field = v; invalidate() }
    /** Degrees, the shape only: the glyph stays upright */
    var turn = 0f
        set(v) { field = v; invalidate() }
    var glyph: Drawable? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val pts = FloatArray(2 * KitShapes.STEPS)

    fun setColors(shape: Int, ink: Int) {
        paint.color = shape
        glyph?.setTint(ink)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) / BOX
        if (s <= 0f) return
        KitShapes.morph(from, to, progress, pts, turnDeg = turn)
        path.rewind()
        val ox = (width - 100f * s) / 2
        val oy = (height - 100f * s) / 2
        path.moveTo(ox + pts[0] * s, oy + pts[1] * s)
        var i = 2
        while (i < pts.size) {
            path.lineTo(ox + pts[i] * s, oy + pts[i + 1] * s)
            i += 2
        }
        path.close()
        canvas.drawPath(path, paint)
        glyph?.let { g ->
            // AppMark: the glyph's box is half the mark
            val half = (25f * s).toInt()
            val cx = width / 2
            val cy = height / 2
            g.setBounds(cx - half, cy - half, cx + half, cy + half)
            g.draw(canvas)
        }
    }

    companion object {
        /** The view's side in shape units: the kit's 100-unit box plus room for the clover's lobes */
        const val BOX = 108f
    }
}
