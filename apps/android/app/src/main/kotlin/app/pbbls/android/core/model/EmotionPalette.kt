package app.pbbls.android.core.model

import androidx.compose.ui.graphics.Color

/**
 * The colors of an emotion category palette — mirrors iOS `EmotionPalette.swift`.
 * Initialized from the 8-digit `#RRGGBBAA` hex strings stored on
 * `emotion_categories` (hand-entered in Supabase Studio — may carry stray
 * whitespace, trimmed at this boundary). [fromHex] returns `null` if any hex
 * fails to parse; callers treat the palette as unavailable and fall back to the
 * brand accent.
 *
 * [dark] is the #599 addition: the small/medium Petroglyph backfill in dark
 * mode (the "palette.dark" role). [shaded] is the #605 addition (the
 * "shaded_color" role on the view): it tinted the read page, which uses theme
 * roles since #940, so Android no longer reads it. It is still decoded because
 * the view carries it for every surface.
 */
data class EmotionPalette(
    val primary: Color,
    val secondary: Color,
    val light: Color,
    val surface: Color,
    val dark: Color,
    val shaded: Color,
    val primaryHex: String,
    val secondaryHex: String,
    val lightHex: String,
    val surfaceHex: String,
    val darkHex: String,
    val shadedHex: String,
) {
    /** Pebble stroke color: `primary` in light mode, `secondary` in dark. */
    fun stroke(isDark: Boolean): Color = if (isDark) secondary else primary

    /**
     * 6-digit `#RRGGBB` for SVG-text injection — SVG engines misparse the
     * 8-digit DB form; strokes are always opaque so dropping the alpha bytes
     * is lossless.
     */
    fun strokeHex(isDark: Boolean): String = rgbHex(if (isDark) secondaryHex else primaryHex)

    companion object {
        /** Builds a palette from the DB hex columns; null if any fails. */
        fun fromHex(
            primaryHex: String,
            secondaryHex: String,
            lightHex: String,
            surfaceHex: String,
            darkHex: String,
            shadedHex: String,
        ): EmotionPalette? {
            val trimmedPrimary = primaryHex.trim()
            val trimmedSecondary = secondaryHex.trim()
            val trimmedLight = lightHex.trim()
            val trimmedSurface = surfaceHex.trim()
            val trimmedDark = darkHex.trim()
            val trimmedShaded = shadedHex.trim()
            return EmotionPalette(
                primary = parseColor(trimmedPrimary) ?: return null,
                secondary = parseColor(trimmedSecondary) ?: return null,
                light = parseColor(trimmedLight) ?: return null,
                surface = parseColor(trimmedSurface) ?: return null,
                dark = parseColor(trimmedDark) ?: return null,
                shaded = parseColor(trimmedShaded) ?: return null,
                primaryHex = trimmedPrimary,
                secondaryHex = trimmedSecondary,
                lightHex = trimmedLight,
                surfaceHex = trimmedSurface,
                darkHex = trimmedDark,
                shadedHex = trimmedShaded,
            )
        }

        /**
         * Parses `#RRGGBB` / `#RRGGBBAA` (leading `#` optional, surrounding
         * whitespace tolerated) into a Compose [Color]; null on anything
         * else. Note the DB stores RGBA byte order while Compose wants ARGB —
         * the alpha byte moves from the tail to the head.
         */
        fun parseColor(hex: String): Color? {
            val trimmed = hex.trim().removePrefix("#")
            val value = trimmed.toLongOrNull(16) ?: return null
            return when (trimmed.length) {
                6 -> Color(0xFF000000L or value)
                8 -> {
                    val alpha = value and 0xFF
                    val rgb = value ushr 8
                    Color((alpha shl 24) or rgb)
                }
                else -> null
            }
        }

        /** `#RRGGBBAA` → `#RRGGBB`; 6-digit and unrecognized input pass through. */
        internal fun rgbHex(hex: String): String = if (hex.length == 9) hex.take(7) else hex
    }
}
