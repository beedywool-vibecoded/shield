package casa.mignon.shield

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import casa.mignon.shield.detect.Platform
import casa.mignon.shield.service.ShieldService

/**
 * The wait screen before a chosen app opens: a breathing circle, a countdown, then "Open <app>" or
 * "Not now". Native and light (no WebView), in the kit's roles and type scale. It runs only while
 * it is on screen: leaving it closes it, and the app's next opening shows it again.
 */
class FrictionActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private var left = 10
    private var pkg = ""
    private var label = ""
    private var breath: ValueAnimator? = null
    private lateinit var count: TextView
    private lateinit var line: TextView
    private lateinit var open: Button
    private lateinit var circle: View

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
        val t = Theme.of(this)
        window.setBackgroundDrawable(ColorDrawable(t.surface))
        @Suppress("DEPRECATION")
        window.statusBarColor = t.surface

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24f).toInt(), 0, dp(24f).toInt(), 0)
        }
        circle = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(t.pc) } }
        count = TextView(this).apply {
            setTextColor(t.onPc)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
        }
        val stage = FrameLayout(this).apply {
            addView(circle, FrameLayout.LayoutParams(dp(176f).toInt(), dp(176f).toInt(), Gravity.CENTER))
            addView(count, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        col.addView(stage, LinearLayout.LayoutParams(dp(208f).toInt(), dp(208f).toInt()))
        val title = TextView(this).apply {
            text = getString(R.string.friction_title)
            setTextColor(t.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }
        col.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(24f).toInt() })
        line = TextView(this).apply {
            setTextColor(t.onSv)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
        }
        col.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8f).toInt() })
        open = Button(this).apply {
            text = getString(R.string.friction_open, label)
            isAllCaps = false
            setTextColor(t.onPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = GradientDrawable().apply { cornerRadius = dp(24f); setColor(t.primary) }
            stateListAnimator = null
            setPadding(dp(24f).toInt(), 0, dp(24f).toInt(), 0)
            setOnClickListener { openApp() }
        }
        col.addView(open, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48f).toInt()).apply { topMargin = dp(32f).toInt() })
        val later = Button(this).apply {
            text = getString(R.string.friction_later)
            isAllCaps = false
            setTextColor(t.primary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = null
            stateListAnimator = null
            setOnClickListener { goHome() }
        }
        col.addView(later, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40f).toInt()).apply { topMargin = dp(8f).toInt() })

        setContentView(FrameLayout(this).apply {
            addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        })
        show()
        // Back (button or gesture) is "Not now"
        onBackPressedDispatcher.addCallback(this) { goHome() }
    }

    private fun show() {
        val done = left <= 0
        count.text = if (done) "" else left.toString()
        line.text = if (done) getString(R.string.friction_ready, label) else getString(R.string.friction_wait)
        open.isEnabled = done
        open.alpha = if (done) 1f else 0.38f
        if (done) breath?.cancel()
    }

    override fun onResume() {
        super.onResume()
        if (left > 0) {
            main.removeCallbacks(tick)
            main.postDelayed(tick, 1000)
            if (!Theme.reducedMotion(this)) startBreath()
        }
    }

    /** In for 4 s, out for 4 s, on the standard curve; only while the screen shows. */
    private fun startBreath() {
        breath?.cancel()
        breath = ValueAnimator.ofFloat(0.72f, 1f).apply {
            duration = 4000
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener { circle.scaleX = it.animatedValue as Float; circle.scaleY = it.animatedValue as Float }
            start()
        }
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(tick)
        breath?.cancel()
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
    }
}
