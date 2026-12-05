package casa.mignon.shield

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.provider.Settings

/**
 * The kit's color roles for Shield's native screens (the overlay card, the wait screen). The web
 * side sends the roles it shows (ShieldPlugin.setTheme: the seed's palette, light or dark) and the
 * person's mode; until then, the kit's baseline purple values (web/node_modules/@beedywool/kit/web/styles.css).
 */
class Theme(
    val surface: Int, val sc: Int, val sch: Int, val onSurface: Int, val onSv: Int,
    val primary: Int, val onPrimary: Int, val pc: Int, val onPc: Int,
) {
    companion object {
        private val DARK = mapOf(
            "surface" to "#141218", "sc" to "#211f26", "sch" to "#2b2930", "onSurface" to "#e6e0e9", "onSv" to "#cac4d0",
            "primary" to "#d0bcff", "onPrimary" to "#381e72", "pc" to "#4f378b", "onPc" to "#eaddff",
        )
        private val LIGHT = mapOf(
            "surface" to "#fef7ff", "sc" to "#f3edf7", "sch" to "#ece6f0", "onSurface" to "#1d1b20", "onSv" to "#49454f",
            "primary" to "#6750a4", "onPrimary" to "#ffffff", "pc" to "#eaddff", "onPc" to "#4f378b",
        )

        fun of(c: Context): Theme {
            State.init(c)
            val saved = State.theme
            val mode = saved?.optString("mode", "system") ?: "system"
            val night = when (mode) {
                "dark" -> true
                "light" -> false
                else -> (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }
            val base = if (night) DARK else LIGHT
            val roles = saved?.optJSONObject(if (night) "dark" else "light")
            fun pick(k: String): Int {
                val v = roles?.optString(k).orEmpty()
                return runCatching { Color.parseColor(v.ifEmpty { base.getValue(k) }) }.getOrElse { Color.parseColor(base.getValue(k)) }
            }
            return Theme(pick("surface"), pick("sc"), pick("sch"), pick("onSurface"), pick("onSv"), pick("primary"), pick("onPrimary"), pick("pc"), pick("onPc"))
        }

        /** The person turned animations off (Settings → Accessibility → Remove animations). */
        fun reducedMotion(c: Context): Boolean =
            Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
