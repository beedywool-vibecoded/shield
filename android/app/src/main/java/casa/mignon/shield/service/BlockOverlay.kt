package casa.mignon.shield.service

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import casa.mignon.shield.R
import casa.mignon.shield.Theme
import casa.mignon.shield.ui.Ease
import casa.mignon.shield.ui.KitFont
import casa.mignon.shield.ui.KitShape
import casa.mignon.shield.ui.MorphShapeView
import casa.mignon.shield.ui.Spring

/**
 * The block screen: about one second, full screen, over the app that was just sent back. Native views
 * in a TYPE_ACCESSIBILITY_OVERLAY window from the service (no SYSTEM_ALERT_WINDOW, no WebView), or an
 * application window over Shield itself for the preview (Settings → Block screen).
 *
 * The timeline, in the kit's roles and motion tokens (design.md §2, §4, §7):
 * - 0 ms: the screen fades in on --surface (defaultEffects spring, 230 ms);
 * - 200 ms: the kit's cookie (9 lobes) in --pc with Shield's glyph in --on-pc comes in from the right
 *   edge and slides to the middle like a back gesture (slowSpatial, 598 ms), morphing into the clover
 *   (4 lobes, one pointing back) and turning 40° to rest (defaultSpatial, 434 ms, its small overshoot
 *   included);
 * - 320 ms: "Shorts blocked" (30 sp, 500) and the app's name (15 sp, --on-sv) fade in and rise 8 dp
 *   (320 ms, emphasized decelerate: `.rise-in`);
 * - 800 ms: everything fades out (200 ms, standard) and the window goes.
 *
 * Views are made once and reused; the window exists only while it shows. One ValueAnimator drives
 * the whole timeline, hardware layers only while something fades, and a hard stop removes the window
 * even if the animator never ends. Touches are held only while it shows (a tap can't land on the app
 * underneath unseen). With animations removed (animator scale 0): the final picture, faded in and
 * out by hand, nothing moving.
 */
class BlockOverlay(private val context: Context, private val windowType: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private lateinit var shape: MorphShapeView
    private lateinit var texts: LinearLayout
    private lateinit var title: TextView
    private lateinit var line: TextView
    private var attached = false
    private var timeline: ValueAnimator? = null
    private var fade: Fade? = null
    private val stop = Runnable { remove() }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics)

    private fun build(): FrameLayout {
        root?.let { return it }
        shape = MorphShapeView(context).apply {
            from = KitShape.COOKIE
            to = KitShape.CLOVER
            glyph = context.getDrawable(R.drawable.ic_shield_glyph)?.mutate()
        }
        title = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = KitFont.of(context, 500)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        line = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = KitFont.of(context, 400)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f).toInt() })
        }
        // The shape's 100-unit box is 168 dp (the view adds room for the clover's lobes)
        val side = (dp(168f) * MorphShapeView.BOX / 100f).toInt()
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            addView(shape, LinearLayout.LayoutParams(side, side))
            addView(texts, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(24f).toInt() })
        }
        val r = FrameLayout(context).apply {
            clipChildren = false
            addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            // Held while it shows: a tap mustn't reach the app underneath unseen
            setOnTouchListener { _, _ -> true }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root = r
        return r
    }

    /** Shows the block screen: "Shorts blocked" over "YouTube". Shown again while it runs: the words change. */
    fun show(text: String, appName: String) {
        val r = build()
        title.text = text
        line.text = appName
        if (attached) return
        val t = Theme.of(context)
        r.setBackgroundColor(t.surface)
        shape.setColors(t.pc, t.onPc)
        title.setTextColor(t.onSurface)
        line.setTextColor(t.onSv)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            setTitle("Shield")
        }
        // First frame: nothing visible yet, so adding the window never flashes
        r.alpha = 0f
        try {
            wm.addView(r, lp)
        } catch (e: Exception) {
            return
        }
        attached = true
        if (Theme.reducedMotion(context)) still() else play()
    }

    /** The whole timeline on one animator, in logical milliseconds (the animator scale applies) */
    private fun play() {
        val width = context.resources.displayMetrics.widthPixels.toFloat()
        val startX = width / 2 + shape.layoutParams.width / 2f
        val rise = dp(8f)
        shape.translationX = startX
        shape.progress = 0f
        shape.turn = TURN
        texts.alpha = 0f
        texts.translationY = rise
        val slide = Spring.SLOW_SPATIAL
        val morph = Spring.DEFAULT_SPATIAL
        val fadeIn = Spring.DEFAULT_EFFECTS
        val slideI = slide.interpolator
        val morphI = morph.interpolator
        val fadeInI = fadeIn.interpolator
        val r = root ?: return
        r.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        var rootLayer = true
        var textLayer = false
        timeline = ValueAnimator.ofFloat(0f, TOTAL_MS.toFloat()).apply {
            duration = TOTAL_MS
            interpolator = null // linear: each part has its own curve below
            addUpdateListener { a ->
                val ms = a.animatedValue as Float
                fun part(start: Long, length: Long) = ((ms - start) / length).coerceIn(0f, 1f)
                val fadingOut = ms >= FADE_OUT_AT
                r.alpha = if (fadingOut) 1f - Ease.STANDARD.getInterpolation(part(FADE_OUT_AT, TOTAL_MS - FADE_OUT_AT))
                else fadeInI.getInterpolation(part(0, fadeIn.durationMs))
                val s = slideI.getInterpolation(part(SHAPE_AT, slide.durationMs))
                shape.translationX = startX * (1f - s)
                val m = morphI.getInterpolation(part(SHAPE_AT, morph.durationMs))
                shape.progress = m
                shape.turn = TURN * (1f - m)
                val tx = Ease.DECEL.getInterpolation(part(TEXT_AT, TEXT_MS))
                texts.alpha = tx
                texts.translationY = rise * (1f - tx)
                // Hardware layers only while a whole layer fades
                val wantRoot = ms < fadeIn.durationMs || fadingOut
                if (wantRoot != rootLayer) { rootLayer = wantRoot; r.setLayerType(if (wantRoot) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, null) }
                val wantText = !wantRoot && ms in TEXT_AT.toFloat()..(TEXT_AT + TEXT_MS).toFloat()
                if (wantText != textLayer) { textLayer = wantText; texts.setLayerType(if (wantText) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, null) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = remove()
            })
            start()
        }
        val scale = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceAtLeast(0f)
        main.postDelayed(stop, (TOTAL_MS * scale).toLong() + STOP_SLACK_MS)
    }

    /** Animations removed: the final picture, a fade in and out driven by frames (animators would jump) */
    private fun still() {
        shape.translationX = 0f
        shape.progress = 1f
        shape.turn = 0f
        texts.alpha = 1f
        texts.translationY = 0f
        val r = root ?: return
        fade = Fade(r).also { it.start() }
        main.postDelayed(stop, STILL_MS + STOP_SLACK_MS)
    }

    /** Alpha up for 150 ms, held, down for 150 ms, then gone: STILL_MS in all */
    private inner class Fade(private val v: View) : Choreographer.FrameCallback {
        private var start = 0L
        private var done = false
        fun start() {
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            Choreographer.getInstance().postFrameCallback(this)
        }
        fun cancel() {
            done = true
            Choreographer.getInstance().removeFrameCallback(this)
        }
        override fun doFrame(frameTimeNanos: Long) {
            if (done) return
            if (start == 0L) start = frameTimeNanos
            val ms = (frameTimeNanos - start) / 1_000_000f
            v.alpha = when {
                ms < STILL_FADE_MS -> ms / STILL_FADE_MS
                ms < STILL_MS - STILL_FADE_MS -> 1f
                else -> ((STILL_MS - ms) / STILL_FADE_MS).coerceAtLeast(0f)
            }
            if (ms >= STILL_MS) return remove()
            // Only the fades need frames: during the hold, wait for the fade out
            if (ms >= STILL_FADE_MS && ms < STILL_MS - STILL_FADE_MS) {
                Choreographer.getInstance().postFrameCallbackDelayed(this, (STILL_MS - STILL_FADE_MS - ms).toLong())
            } else {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    /** Takes the window away (end of the timeline, the hard stop, or the service stopping); views stay for next time */
    fun remove() {
        main.removeCallbacks(stop)
        timeline?.let { it.removeAllListeners(); it.removeAllUpdateListeners(); it.cancel() }
        timeline = null
        fade?.cancel()
        fade = null
        val r = root ?: return
        r.setLayerType(View.LAYER_TYPE_NONE, null)
        texts.setLayerType(View.LAYER_TYPE_NONE, null)
        if (attached) {
            attached = false
            runCatching { wm.removeViewImmediate(r) }
        }
    }

    companion object {
        /** The timeline, in ms */
        const val TOTAL_MS = 1000L
        private const val SHAPE_AT = 200L
        private const val TEXT_AT = 320L
        private const val TEXT_MS = 320L
        private const val FADE_OUT_AT = 800L
        /** The shape's turn as it comes in, in degrees (to 0: a clover lobe pointing back, left) */
        private const val TURN = 40f
        /** Animations removed: shown this long, with 150 ms fades */
        private const val STILL_MS = 900L
        private const val STILL_FADE_MS = 150f
        /** The hard stop's margin past the timeline */
        private const val STOP_SLACK_MS = 400L
    }
}
