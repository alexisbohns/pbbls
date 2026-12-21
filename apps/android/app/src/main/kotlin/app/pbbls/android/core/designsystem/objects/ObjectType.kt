package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.InclusiveSansFamily
import app.pbbls.android.core.designsystem.ysabeauAt

/**
 * The moment objects' type ranks (port of iOS `SpineType.objectHand`, `objectMono`, `objectCaps`, `objectPrint`): the
 * object is a picture, so its text never scales with the font. Sizes are sp read under `ObjectFrame` (font scale 1),
 * which is what pins them; no rank here carries a line height or a size of its own. Every rank sets its glyphs between
 * pixels (`TextMotion.Animated`), as iOS does: Compose's default snaps each advance to a whole pixel, which sets a line 2 to 3 %
 * narrower.
 */
object ObjectType {
    /** Caveat's ascent as a multiple of its size, read from the font file: where its first baseline lies in a line. */
    const val HAND_ASCENT = 0.96f

    /** Inclusive Sans's ascent as a multiple of its size, read from the font file. */
    const val CAPS_ASCENT = 0.95f

    /** The heaviest cut of the system mono. */
    private const val MONO_MAX_WEIGHT = 800

    @OptIn(ExperimentalTextApi::class)
    private val caveat600: FontFamily =
        FontFamily(
            Font(
                R.font.caveat,
                weight = FontWeight(600),
                style = FontStyle.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(600)),
            ),
        )

    private val noFontPadding = PlatformTextStyle(includeFontPadding = false)

    /** The app's own hand on an object: Caveat 600, sparingly. */
    fun hand(size: TextUnit): TextStyle =
        TextStyle(
            fontFamily = caveat600,
            fontSize = size,
            fontWeight = FontWeight(600),
            letterSpacing = 0f.em,
            platformStyle = noFontPadding,
            textMotion = TextMotion.Animated,
        )

    /** An object's dates and figures: the system mono, weight clamped to 800, tabular figures. */
    fun mono(
        size: TextUnit,
        weight: Int,
    ): TextStyle =
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = size,
            fontWeight = FontWeight(weight.coerceIn(1, MONO_MAX_WEIGHT)),
            fontFeatureSettings = "tnum",
            platformStyle = noFontPadding,
            textMotion = TextMotion.Animated,
        )

    /** Printed capitals on an object (a tag's names, a label): Inclusive Sans 600. The caller uppercases, with the locale. */
    fun caps(
        size: TextUnit,
        trackingEm: Float,
    ): TextStyle =
        TextStyle(
            fontFamily = InclusiveSansFamily,
            fontSize = size,
            fontWeight = FontWeight(600),
            letterSpacing = trackingEm.em,
            platformStyle = noFontPadding,
            textMotion = TextMotion.Animated,
        )

    /** An object's printed line: Ysabeau 400, upright or italic. */
    fun print(
        size: TextUnit,
        italic: Boolean,
    ): TextStyle =
        TextStyle(
            fontFamily = ysabeauAt(400),
            fontSize = size,
            fontWeight = FontWeight(400),
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            platformStyle = noFontPadding,
            textMotion = TextMotion.Animated,
        )
}
