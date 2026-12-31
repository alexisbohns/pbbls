package app.pbbls.android.features.path.sentence

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.pbbls.android.core.model.EmotionPalette

/**
 * No lighter than what reads on the family's own tint, and than the tint reads on. The web stops the second at 0.53, a hair
 * short of 4.5:1 under the green of peace.
 */
private const val READABLE_LIGHTNESS = 0.52f

/** The colours an emotion's words take from its family, as the web's `emotion-ink.ts`. By night, the family's lighter tone. */
internal class EmotionInk(
    private val palette: EmotionPalette,
    private val isNight: Boolean,
) {
    /** Large words: the question's size and the one above it, never smaller. */
    val word: Color get() = if (isNight) palette.secondary else palette.primary

    /** Small words, on the page or on [cell]. */
    val label: Color get() = if (isNight) palette.secondary else palette.primary.noLighterThan(READABLE_LIGHTNESS)

    val cell: Color get() = if (isNight) palette.surface else palette.light

    val pressedCell: Color get() = palette.primary.noLighterThan(READABLE_LIGHTNESS)

    val onPressedCell: Color get() = palette.light
}

/** The same hue and chroma, at most this light (`oklch(from … min(l, max) c h)`). */
private fun Color.noLighterThan(lightness: Float): Color {
    val lab = convert(ColorSpaces.Oklab)
    if (lab.component1() <= lightness) return this
    return Color(lightness, lab.component2(), lab.component3(), alpha, ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
}
