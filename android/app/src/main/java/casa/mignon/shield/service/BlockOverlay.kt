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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import casa.mignon.shield.R
import casa.mignon.shield.Theme
import casa.mignon.shield.ui.DriftShapesView
import casa.mignon.shield.ui.Ease
import casa.mignon.shield.ui.KitFont
import casa.mignon.shield.ui.KitShape
import casa.mignon.shield.ui.MorphShapeView
import casa.mignon.shield.ui.Spring

/**
 * The block screen: about two and a half seconds, full screen, over the app that was just sent back.
 * Native views in a TYPE_ACCESSIBILITY_OVERLAY window from the service (no SYSTEM_ALERT_WINDOW, no
 * WebView), or an application window over Shield itself for the preview (Settings → Block screen).
 * Its colours are read at each show, in the phone's mode at that moment (Theme.of).
 *
 * The timeline, in the kit's roles and motion tokens (design.md §2, §4, §7):
 * - 0 ms: the screen fades in on --surface (slowEffects, 326 ms);
 * - from 120 ms: a few large kit shapes in soft container tones appear around the edges, one after the
 *   other, and drift and turn slowly behind everything ([DriftShapesView]);
 * - 220 ms: the kit's cookie (9 lobes) in --pc with Shield's glyph in --on-pc comes in from the right
 *   edge and slides to the middle like a back gesture (slowSpatial, 598 ms); 60 ms later it starts
 *   morphing into the clover (4 lobes, one pointing back) and turning 40° to rest, on the same spring;
 * - 520 ms: "Shorts blocked" (30 sp, 500), then at 600 ms the app's name (15 sp, --on-sv), fade in and
 *   rise 8 dp (320 ms, emphasized decelerate: `.rise-in`);
 * - held until 2250 ms (about 1.4 s once everything is in), then everything fades out and shrinks to
 *   0.96 (350 ms, standard, like a dialog closing) and the window goes. A tap fades it out early.
 *
 * Views are made once and reused; the window exists only while it shows. One ValueAnimator drives
 * everything (the background shapes included), hardware layers only while the whole screen fades,
 * and a hard stop removes the window even if the animator never ends. Touches are held only while it
 * shows (a tap can't land on the app underneath unseen). With animations removed (animator scale 0):
 * the final picture, nothing moving, faded in and out by hand, held as long.
 */
class BlockOverlay(private val context: Context, private val windowType: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
    /**
     * What a screen shows besides its words: the shape it morphs from and to, the glyph in it, when
     * it starts going (ms) and, with animations removed, how long the still picture stays.
     */
    data class Look(val from: KitShape, val to: KitShape, val glyph: Int, val fadeOutAt: Long, val stillMs: Long) {
        companion object {
            /** A feed blocked: cookie into clover (a lobe pointing back), Shield's glyph, about 2.6 s */
            val BLOCK = Look(KitShape.COOKIE, KitShape.CLOVER, R.drawable.ic_shield_glyph, 2250L, 2400L)
        }
    }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private lateinit var drift: DriftShapesView
    private lateinit var col: LinearLayout
    private lateinit var shape: MorphShapeView
    private lateinit var title: TextView
    private lateinit var line: TextView
    private var attached = false
    private var timeline: ValueAnimator? = null
    private var fade: Fade? = null
    /** Logical ms of the timeline now, and when a tap asked it to go (-1: not asked) */
    private var now = 0f
    private var dismissAt = -1f
    private val stop = Runnable { remove() }
    /** True while the window is up */
    val showing get() = attached
    private var look = Look.BLOCK
    private var shownGlyph = 0
    /** Called once the window is gone (KeyActivity finishes then) */
    private var onGone: (() -> Unit)? = null

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics)

    private fun build(): FrameLayout {
        root?.let { return it }
        drift = DriftShapesView(context)
        shape = MorphShapeView(context)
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
        // The shape's 100-unit box is 168 dp (the view adds room for the clover's lobes)
        val side = (dp(168f) * MorphShapeView.BOX / 100f).toInt()
        col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            // Words that wrap ("This tag isn't one of your keys.") keep the screen's 24 dp margins
            setPadding(dp(24f).toInt(), 0, dp(24f).toInt(), 0)
            addView(shape, LinearLayout.LayoutParams(side, side))
            addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(24f).toInt() })
            addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f).toInt() })
        }
        val r = FrameLayout(context).apply {
            clipChildren = false
            if (DRIFT) addView(drift, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            // Held while it shows (a tap mustn't reach the app underneath unseen); a tap sends it away
            setOnClickListener { dismiss() }
            setOnTouchListener { v, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) v.performClick()
                true
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root = r
        return r
    }

    /**
     * Shows the screen: "Shorts blocked" over "YouTube" (or a key tag's "Strict mode on" over its
     * name, with its [Look]). Shown again while it runs: the words change. [gone] runs once the window
     * has gone (at once if it couldn't be shown).
     */
    fun show(text: String, appName: String, look: Look = Look.BLOCK, gone: (() -> Unit)? = null) {
        val r = build()
        title.text = text
        line.text = appName
        if (attached) {
            if (gone != null) onGone = gone
            return
        }
        this.look = look
        onGone = gone
        shape.from = look.from
        shape.to = look.to
        if (shownGlyph != look.glyph) {
            shape.glyph = context.getDrawable(look.glyph)?.mutate()
            shownGlyph = look.glyph
        }
        // The phone's mode and the seed's palette now, not when the service started
        val t = Theme.of(context)
        r.setBackgroundColor(t.surface)
        shape.setColors(t.pc, t.onPc)
        drift.setColors(t.pc, t.secc, t.tc, t.dark)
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
            // Over the status and navigation bars too: since Android 11 a window fits inside the system
            // bars unless told otherwise (FLAG_LAYOUT_NO_LIMITS is ignored), and the band above it
            // showed the app behind (often black) instead of the screen's surface
            if (Build.VERSION.SDK_INT >= 30) {
                fitInsetsTypes = 0
                fitInsetsSides = 0
            }
            setTitle("Shield")
        }
        // First frame: nothing visible yet, so adding the window never flashes
        r.alpha = 0f
        dismissAt = -1f
        now = 0f
        try {
            wm.addView(r, lp)
        } catch (e: Exception) {
            onGone = null
            gone?.invoke()
            return
        }
        attached = true
        if (Theme.reducedMotion(context)) still() else play()
    }

    /** A tap: fade out now (once), from wherever the timeline is */
    private fun dismiss() {
        if (!attached || dismissAt >= 0f) return
        fade?.let { it.leave(); return }
        if (now < look.fadeOutAt) dismissAt = now
    }

    /** The whole timeline on one animator, in logical milliseconds (the animator scale applies) */
    private fun play() {
        val width = context.resources.displayMetrics.widthPixels.toFloat()
        val startX = width / 2 + shape.layoutParams.width / 2f
        val rise = dp(8f)
        shape.translationX = startX
        shape.progress = 0f
        shape.turn = TURN
        title.alpha = 0f
        line.alpha = 0f
        drift.reveal.fill(0f)
        drift.time = 0f
        col.scaleX = 1f
        col.scaleY = 1f
        val fadeIn = Spring.SLOW_EFFECTS
        val fadeInI = fadeIn.interpolator
        val slide = Spring.SLOW_SPATIAL
        val slideI = slide.interpolator
        val r = root ?: return
        r.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        var rootLayer = true
        val total = look.fadeOutAt + FADE_OUT_MS
        val fadeOutAt = look.fadeOutAt.toFloat()
        timeline = ValueAnimator.ofFloat(0f, total.toFloat()).apply {
            duration = total
            interpolator = null // linear: each part has its own curve below
            addUpdateListener { a ->
                val ms = a.animatedValue as Float
                now = ms
                fun part(start: Float, length: Float) = ((ms - start) / length).coerceIn(0f, 1f)
                // Going: at the set time, or earlier after a tap
                val goAt = if (dismissAt >= 0f) dismissAt else fadeOutAt
                if (ms >= goAt + FADE_OUT_MS) return@addUpdateListener remove()
                val going = ms >= goAt
                val out = if (going) Ease.STANDARD.getInterpolation(part(goAt, FADE_OUT_MS.toFloat())) else 0f
                val inA = fadeInI.getInterpolation(part(0f, fadeIn.durationMs.toFloat()))
                r.alpha = inA * (1f - out)
                val shrink = 1f - 0.04f * out
                col.scaleX = shrink
                col.scaleY = shrink
                // The background shapes: one after the other, then drifting
                if (DRIFT) {
                    for (i in 0 until drift.count) drift.reveal[i] = Ease.DECEL.getInterpolation(part(DRIFT_AT + i * DRIFT_STAGGER, DRIFT_IN_MS))
                    drift.time = ms
                }
                val s = slideI.getInterpolation(part(SHAPE_AT.toFloat(), slide.durationMs.toFloat()))
                shape.translationX = startX * (1f - s)
                val m = slideI.getInterpolation(part((SHAPE_AT + MORPH_DELAY).toFloat(), slide.durationMs.toFloat()))
                shape.progress = m
                shape.turn = TURN * (1f - m)
                val ta = Ease.DECEL.getInterpolation(part(TITLE_AT, TEXT_MS))
                title.alpha = ta
                title.translationY = rise * (1f - ta)
                val la = Ease.DECEL.getInterpolation(part(LINE_AT, TEXT_MS))
                line.alpha = la
                line.translationY = rise * (1f - la)
                // A hardware layer only while the whole screen fades
                val wantRoot = ms < fadeIn.durationMs || going
                if (wantRoot != rootLayer) { rootLayer = wantRoot; r.setLayerType(if (wantRoot) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, null) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = remove()
            })
            start()
        }
        val scale = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceAtLeast(0f)
        main.postDelayed(stop, (total * scale).toLong() + STOP_SLACK_MS)
    }

    /** Animations removed: the final picture, a fade in and out driven by frames (animators would jump) */
    private fun still() {
        shape.translationX = 0f
        shape.progress = 1f
        shape.turn = 0f
        title.alpha = 1f
        title.translationY = 0f
        line.alpha = 1f
        line.translationY = 0f
        col.scaleX = 1f
        col.scaleY = 1f
        drift.reveal.fill(1f)
        drift.time = 0f
        val r = root ?: return
        fade = Fade(r, look.stillMs).also { it.start() }
        main.postDelayed(stop, look.stillMs + STOP_SLACK_MS)
    }

    /** Alpha up, held, down, then gone: [stillMs] in all; [leave] goes to the fade out at once */
    private inner class Fade(private val v: View, stillMs: Long) : Choreographer.FrameCallback {
        private var start = 0L
        private var done = false
        /** When the fade out starts, in ms from the start */
        private var outAt = (stillMs - STILL_FADE_MS).toFloat()
        private var ms = 0f
        fun start() {
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            Choreographer.getInstance().postFrameCallback(this)
        }
        fun leave() {
            if (ms >= outAt) return
            outAt = ms
            Choreographer.getInstance().removeFrameCallback(this)
            Choreographer.getInstance().postFrameCallback(this)
        }
        fun cancel() {
            done = true
            Choreographer.getInstance().removeFrameCallback(this)
        }
        override fun doFrame(frameTimeNanos: Long) {
            if (done) return
            if (start == 0L) start = frameTimeNanos
            ms = (frameTimeNanos - start) / 1_000_000f
            val up = (ms / STILL_FADE_MS).coerceAtMost(1f)
            val down = ((ms - outAt) / STILL_FADE_MS).coerceIn(0f, 1f)
            v.alpha = up * (1f - down)
            if (ms >= outAt + STILL_FADE_MS) return remove()
            // Frames only while something fades: during the hold, wait for the fade out (or a tap)
            if (ms >= STILL_FADE_MS && ms < outAt) {
                Choreographer.getInstance().postFrameCallbackDelayed(this, (outAt - ms).toLong())
            } else {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    /** Takes the window away (end of the timeline, a tap, the hard stop, or the service stopping); views stay for next time */
    fun remove() {
        main.removeCallbacks(stop)
        timeline?.let { it.removeAllListeners(); it.removeAllUpdateListeners(); it.cancel() }
        timeline = null
        fade?.cancel()
        fade = null
        val r = root ?: return
        r.setLayerType(View.LAYER_TYPE_NONE, null)
        if (attached) {
            attached = false
            runCatching { wm.removeViewImmediate(r) }
            onGone?.let { onGone = null; it() }
        }
    }

    companion object {
        /** The background shapes (owner's experiment, 0.1.2) */
        const val DRIFT = true
        /** The timeline, in ms */
        private const val SHAPE_AT = 220L
        private const val MORPH_DELAY = 60L
        private const val TITLE_AT = 520f
        private const val LINE_AT = 600f
        private const val TEXT_MS = 320f
        private const val DRIFT_AT = 120f
        private const val DRIFT_STAGGER = 110f
        private const val DRIFT_IN_MS = 700f
        private const val FADE_OUT_MS = 350L
        /** The shape's turn as it comes in, in degrees (to 0: a clover lobe pointing back, left) */
        private const val TURN = 40f
        /** Animations removed: the still picture's fades */
        private const val STILL_FADE_MS = 200L
        /** The hard stop's margin past the timeline */
        private const val STOP_SLACK_MS = 400L
    }
}
