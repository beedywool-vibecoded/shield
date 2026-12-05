package casa.mignon.shield.ui

import android.content.Context
import android.graphics.Typeface

/**
 * The kit's typeface (design.md §3: Google Sans Flex) for Shield's native screens. The APK carries
 * the kit's latin file turned into TrueType and cut to printable ASCII (tools/build-native-font.mjs:
 * Android doesn't read WOFF2), with its weight axis kept: one file gives 400 and 500. Falls back to
 * the system sans-serif if the file can't be read.
 */
object KitFont {
    private const val FILE = "fonts/google-sans-flex.ttf"
    private val cache = HashMap<Int, Typeface>()

    fun of(c: Context, weight: Int): Typeface = synchronized(cache) {
        cache.getOrPut(weight) {
            runCatching {
                Typeface.Builder(c.assets, FILE).setFontVariationSettings("'wght' $weight").build()
            }.getOrNull() ?: Typeface.create(if (weight >= 500) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        }
    }
}
