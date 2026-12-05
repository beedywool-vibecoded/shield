package casa.mignon.shield

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import casa.mignon.shield.detect.Platform
import casa.mignon.shield.service.ShieldService
import casa.mignon.shield.ui.DriftShapesView
import casa.mignon.shield.ui.Ease
import casa.mignon.shield.ui.KitFont
import casa.mignon.shield.ui.KitShape
import casa.mignon.shield.ui.MorphShapeView

/**
 * The wait screen before a chosen app opens, in the block screen's look: the kit's shapes drifting
 * behind, and in the middle a shape that breathes (in for 4 s: it grows and morphs from cookie into
 * flower; out for 4 s: back), turning slowly, the breathing figure in it. The title follows the
 * breath ("Breathe in", "Breathe out"), the line counts down, then "Open <app>" (with the app's own
 * icon) or "Not now". Native and light (no WebView); one animator, only while it is on screen:
 * leaving it closes it, and the app's next opening shows it again. Animations removed: a still
 * picture, the countdown only.
 */
class FrictionActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private var left = 10
    private var pkg = ""
    private var label = ""
    private var anim: ValueAnimator? = null
    private var inhaling = true
    private var started = 0L
    private lateinit var t: Theme
    private lateinit var drift: DriftShapesView
    private lateinit var shape: MorphShapeView
    private lateinit var col: LinearLayout
    private lateinit var title: TextView
    private lateinit var line: TextView
    private lateinit var open: Button

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private val tick = object : Runnable {
        override fun run() {
            left--
            show()
            if (left > 0) main.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        State.init(this)
        pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val p = Platform.of(intent.getStringExtra(EXTRA_PLATFORM).orEmpty())
        if (pkg.isEmpty() || p == null) return finish()
        label = p.label
        left = State.config.friction.seconds
        t = Theme.of(this)
        window.setBackgroundDrawable(ColorDrawable(t.surface))
        @Suppress("DEPRECATION")
        window.statusBarColor = t.surface
        @Suppress("DEPRECATION")
        window.navigationBarColor = t.surface

        drift = DriftShapesView(this).apply { setColors(t.pc, t.secc, t.tc, t.dark) }
        shape = MorphShapeView(this).apply {
            from = KitShape.COOKIE
            to = KitShape.FLOWER
            glyph = getDrawable(R.drawable.ic_breath_glyph)?.mutate()
            setColors(t.pc, t.onPc)
        }
        title = TextView(this).apply {
            text = getString(R.string.friction_in)
            setTextColor(t.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = KitFont.of(context, 500)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        line = TextView(this).apply {
            setTextColor(t.onSv)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = KitFont.of(context, 400)
            gravity = Gravity.CENTER
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        }
        open = pill(getString(R.string.friction_open, label), appIcon(), filled = true).apply { setOnClickListener { openApp() } }
        val later = pill(getString(R.string.friction_later), glyph(R.drawable.ic_home_glyph, t.primary), filled = false)
            .apply { setOnClickListener { goHome() } }

        // The shape's 100-unit box is 168 dp, as on the block screen (the view adds room for the lobes)
        val side = (dp(168f) * MorphShapeView.BOX / 100f).toInt()
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            setPadding(dp(24f).toInt(), 0, dp(24f).toInt(), 0)
            addView(shape, LinearLayout.LayoutParams(side, side))
            addView(title, wrap(24f))
            addView(line, wrap(8f))
            addView(open, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f).toInt()).apply { topMargin = dp(32f).toInt() })
            addView(later, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f).toInt()).apply { topMargin = dp(8f).toInt() })
        }
        setContentView(FrameLayout(this).apply {
            clipChildren = false
            addView(drift, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        })
        show()
        // Back (button or gesture) is "Not now"
        onBackPressedDispatcher.addCallback(this) { goHome() }
    }

    private fun wrap(top: Float) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { topMargin = dp(top).toInt() }

    /** A kit button: 48 dp tall, full pill, an 18 dp icon 8 dp before the words */
    private fun pill(text: String, icon: Drawable?, filled: Boolean) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextColor(if (filled) t.onPrimary else t.primary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = KitFont.of(context, 500)
        background = if (filled) GradientDrawable().apply { cornerRadius = dp(24f); setColor(t.primary) } else null
        stateListAnimator = null
        val s = dp(18f).toInt()
        icon?.setBounds(0, 0, s, s)
        setCompoundDrawables(icon, null, null, null)
        compoundDrawablePadding = dp(8f).toInt()
        setPadding(dp(if (filled) 20f else 16f).toInt(), 0, dp(24f).toInt(), 0)
    }

    private fun glyph(res: Int, color: Int) = getDrawable(res)?.mutate()?.apply { setTint(color) }

    /** The app's own icon on "Open <app>": the friendliest way to say which app opens */
    private fun appIcon(): Drawable? = try {
        packageManager.getApplicationIcon(pkg)
    } catch (e: Exception) {
        glyph(R.drawable.ic_open_glyph, t.onPrimary)
    }

    private fun show() {
        val done = left <= 0
        line.text = if (done) getString(R.string.friction_ready, label) else getString(R.string.friction_left, label, left)
        open.isEnabled = done
        open.alpha = if (done) 1f else 0.38f
    }

    override fun onResume() {
        super.onResume()
        if (left > 0) {
            main.removeCallbacks(tick)
            main.postDelayed(tick, 1000)
        }
        if (Theme.reducedMotion(this)) still() else play()
    }

    /** Animations removed: everything in place, the shape half-breathed */
    private fun still() {
        drift.reveal.fill(1f)
        drift.time = 0f
        shape.progress = 0.5f
        col.alpha = 1f
    }

    /**
     * One animator for everything, in ms since the screen showed: the content arrives (fade and a
     * small rise, the drifting shapes one after another), then the breath loops (8 s) while the
     * drift moves on. Runs only while the screen is on screen (onPause stops it).
     */
    private fun play() {
        anim?.cancel()
        if (started == 0L) started = android.os.SystemClock.uptimeMillis()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BREATH_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { frame(android.os.SystemClock.uptimeMillis() - started) }
            start()
        }
    }

    private fun frame(ms: Long) {
        val m = ms.toFloat()
        val arrive = Ease.DECEL.getInterpolation((m / ARRIVE_MS).coerceIn(0f, 1f))
        col.alpha = arrive
        col.translationY = (1f - arrive) * dp(24f)
        for (i in 0 until drift.count) drift.reveal[i] = Ease.DECEL.getInterpolation(((m - 120f * i) / 900f).coerceIn(0f, 1f))
        drift.time = m
        // In for the first half of each cycle, out for the second, on the standard curve
        val phase = (ms % BREATH_MS).toFloat() / BREATH_MS
        val nowIn = phase < 0.5f
        val b = if (nowIn) Ease.STANDARD.getInterpolation(phase * 2f) else 1f - Ease.STANDARD.getInterpolation((phase - 0.5f) * 2f)
        shape.progress = b
        val sc = 0.8f + 0.2f * b
        shape.scaleX = sc
        shape.scaleY = sc
        shape.turn = m / 1000f * TURN_PER_S
        if (nowIn != inhaling) {
            inhaling = nowIn
            title.animate().cancel()
            title.animate().alpha(0f).setDuration(150).withEndAction {
                title.text = getString(if (nowIn) R.string.friction_in else R.string.friction_out)
                title.animate().alpha(1f).setDuration(250).setInterpolator(Ease.DECEL).start()
            }.start()
        }
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(tick)
        anim?.cancel()
    }

    override fun onStop() {
        super.onStop()
        // Left for something else: the next opening of the app starts the wait again
        if (!isFinishing) finish()
    }

    private fun openApp() {
        if (left > 0) return
        ShieldService.grantPass(pkg)
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        finish()
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun goHome() {
        finish()
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    companion object {
        const val EXTRA_PACKAGE = "casa.mignon.shield.extra.PACKAGE"
        const val EXTRA_PLATFORM = "casa.mignon.shield.extra.PLATFORM"
        /** One breath: 4 s in, 4 s out */
        private const val BREATH_MS = 8000L
        private const val ARRIVE_MS = 500f
        /** The shape turns slowly while it breathes (the figure in it stays upright) */
        private const val TURN_PER_S = 9f
    }
}
