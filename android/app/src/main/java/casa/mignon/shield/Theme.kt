package casa.mignon.shield

import android.app.UiModeManager
import android.content.Context
import android.content.res.Resources
import android.content.res.Configuration
import android.graphics.Color
import android.provider.Settings

/**
 * The kit's color roles for Shield's native screens (the block screen, the wait screen). The web
 * side sends both palettes of the seed (ShieldPlugin.setTheme: light and dark) and the person's mode;
 * until then, the kit's baseline purple values (web/node_modules/@beedywool/kit/web/styles.css).
 */
class Theme(
    val surface: Int, val sc: Int, val sch: Int, val onSurface: Int, val onSv: Int,
    val primary: Int, val onPrimary: Int, val pc: Int, val onPc: Int,
    val schh: Int, val secc: Int, val tc: Int, val dark: Boolean,
) {
    companion object {
        private val DARK = mapOf(
            "surface" to "#141218", "sc" to "#211f26", "sch" to "#2b2930", "onSurface" to "#e6e0e9", "onSv" to "#cac4d0",
            "primary" to "#d0bcff", "onPrimary" to "#381e72", "pc" to "#4f378b", "onPc" to "#eaddff",
            "schh" to "#36343b", "secc" to "#4a4458", "tc" to "#633b48",
        )
        private val LIGHT = mapOf(
            "surface" to "#fef7ff", "sc" to "#f3edf7", "sch" to "#ece6f0", "onSurface" to "#1d1b20", "onSv" to "#49454f",
            "primary" to "#6750a4", "onPrimary" to "#ffffff", "pc" to "#eaddff", "onPc" to "#4f378b",
            "schh" to "#e6e0e9", "secc" to "#e8def8", "tc" to "#ffd8e4",
        )

        fun of(c: Context): Theme {
            State.init(c)
            val saved = State.theme
            val mode = saved?.optString("mode", "system") ?: "system"
            val night = when (mode) {
                "dark" -> true
                "light" -> false
                else -> phoneIsDark(c)
            }
            val base = if (night) DARK else LIGHT
            val roles = saved?.optJSONObject(if (night) "dark" else "light")
            fun pick(k: String): Int {
                val v = roles?.optString(k).orEmpty()
                return runCatching { Color.parseColor(v.ifEmpty { base.getValue(k) }) }.getOrElse { Color.parseColor(base.getValue(k)) }
            }
            return Theme(
                pick("surface"), pick("sc"), pick("sch"), pick("onSurface"), pick("onSv"), pick("primary"), pick("onPrimary"),
                pick("pc"), pick("onPc"), pick("schh"), pick("secc"), pick("tc"), night,
            )
        }

        /**
         * The phone's dark mode now, read when a screen is shown. The service's own context keeps the
         * configuration it started with until Android hands it a new one, so ask the UI mode manager
         * first (dark on / off), and the system's current configuration for "automatic" and schedules.
         */
        fun phoneIsDark(c: Context): Boolean {
            when (c.getSystemService(UiModeManager::class.java)?.nightMode) {
                UiModeManager.MODE_NIGHT_YES -> return true
                UiModeManager.MODE_NIGHT_NO -> return false
            }
            val ui = Resources.getSystem().configuration.uiMode
            return (ui and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }

        /** The person turned animations off (Settings → Accessibility → Remove animations). */
        fun reducedMotion(c: Context): Boolean =
            Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
