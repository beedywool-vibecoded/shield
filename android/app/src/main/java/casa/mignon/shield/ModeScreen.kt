package casa.mignon.shield

import casa.mignon.shield.service.BlockOverlay
import casa.mignon.shield.service.ShieldService
import casa.mignon.shield.ui.KitShape

/**
 * A mode switched on or off (Shield's switch, or Beacon's MODE from a tag): the same full screen as a
 * key tag's, "Focus on" over "5 apps blocked" (or "Focus off" over "Apps open again"), around the
 * mode's icon; the cookie settles into the gem when it goes on, into the flower when it goes off.
 */
object ModeScreen {
    /** A mode's icon (Config.MODE_ICONS) as its glyph (tools/build-app-icons.mjs) */
    private val GLYPHS = mapOf(
        "focus" to R.drawable.ic_mode_focus_glyph,
        "work" to R.drawable.ic_mode_work_glyph,
        "sleep" to R.drawable.ic_mode_sleep_glyph,
        "school" to R.drawable.ic_mode_school_glyph,
        "book" to R.drawable.ic_mode_book_glyph,
        "sport" to R.drawable.ic_mode_sport_glyph,
        "family" to R.drawable.ic_mode_family_glyph,
        "drive" to R.drawable.ic_mode_drive_glyph,
    )

    fun look(on: Boolean, icon: String?) = BlockOverlay.Look(
        KitShape.COOKIE,
        if (on) KitShape.GEM else KitShape.FLOWER,
        GLYPHS[icon] ?: R.drawable.ic_mode_focus_glyph,
        KeyActivity.FADE_OUT_AT,
        KeyActivity.STILL_MS,
    )

    fun title(name: String, on: Boolean) = if (on) "$name on" else "$name off"

    fun line(on: Boolean, apps: Int) = when {
        !on -> "Apps open again"
        apps == 1 -> "1 app blocked"
        else -> "$apps apps blocked"
    }

    /** From the service's overlay (over any app, the status bar too); false when the service isn't running */
    fun show(name: String, on: Boolean, icon: String?, apps: Int): Boolean =
        ShieldService.instance?.say(title(name, on), line(on, apps), look(on, icon)) == true
}
