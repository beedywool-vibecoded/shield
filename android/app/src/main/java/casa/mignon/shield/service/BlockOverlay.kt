package casa.mignon.shield.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import casa.mignon.shield.R
import casa.mignon.shield.Theme

/**
 * The brief "Reels blocked" card: a native view in a TYPE_ACCESSIBILITY_OVERLAY window (no
 * SYSTEM_ALERT_WINDOW, no WebView), in the kit's roles (card on --sc, 28 dp corners, 20 × 22 dp
 * padding, title 20 sp medium, the glyph in --primary). Fades and scales in like a kit dialog
 * (300 ms, emphasized decelerate), stays 1.5 s, fades out (180 ms, standard). Touches pass through.
 */
class BlockOverlay(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var titleView: TextView? = null
    private val hide = Runnable { fadeOut() }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, service.resources.displayMetrics)

    fun show(text: String, line: String) {
        val existing = view
        if (existing != null) {
            titleView?.text = text
            main.removeCallbacks(hide)
            existing.animate().cancel()
            existing.alpha = 1f
            main.postDelayed(hide, HOLD_MS)
            return
        }
        val t = Theme.of(service)
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22f).toInt(), dp(20f).toInt(), dp(22f).toInt(), dp(20f).toInt())
            background = GradientDrawable().apply { cornerRadius = dp(28f); setColor(t.sc) }
            elevation = dp(6f)
        }
        val icon = ImageView(service).apply {
            setImageResource(R.drawable.ic_shield_glyph)
            setColorFilter(t.primary)
        }
        card.addView(icon, LinearLayout.LayoutParams(dp(28f).toInt(), dp(28f).toInt()).apply { marginEnd = dp(16f).toInt() })
        val texts = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        val head = TextView(service).apply {
            this.text = text
            setTextColor(t.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val sub = TextView(service).apply {
            this.text = line
            setTextColor(t.onSv)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        texts.addView(head)
        texts.addView(sub)
        card.addView(texts)
        titleView = head

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            setTitle("Shield")
        }
        try {
            wm.addView(card, lp)
        } catch (e: Exception) {
            return
        }
        view = card
        if (Theme.reducedMotion(service)) {
            card.alpha = 1f
        } else {
            card.alpha = 0f
            card.scaleX = 0.94f
            card.scaleY = 0.94f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(DECEL).start()
        }
        main.postDelayed(hide, HOLD_MS)
    }

    private fun fadeOut() {
        val v = view ?: return
        if (Theme.reducedMotion(service)) return remove()
        v.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(180).setInterpolator(STANDARD).withEndAction { remove() }.start()
    }

    fun remove() {
        main.removeCallbacks(hide)
        val v = view ?: return
        view = null
        titleView = null
        runCatching { wm.removeView(v) }
    }

    companion object {
        const val HOLD_MS = 1500L
        private val DECEL = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
        private val STANDARD = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}
