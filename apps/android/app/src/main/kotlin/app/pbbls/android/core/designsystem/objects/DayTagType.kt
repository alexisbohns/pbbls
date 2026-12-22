package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pbbls.android.R
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.designsystem.ReenieBeanieFamily
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The four day tags' faces and sizes (port of iOS `DayTagFace`). Space Mono Bold is the label maker's die, Courier Prime
 * the typewriter's, Caveat the app's own hand, Reenie Beanie the felt pen. Space Mono and Courier Prime are Latin subsets,
 * the files iOS bundles; a character outside them falls back to the system's.
 */
object DayTagType {
    val SpaceMonoBold: FontFamily = FontFamily(Font(R.font.space_mono_bold, weight = FontWeight.Bold))
    val CourierPrime: FontFamily = FontFamily(Font(R.font.courier_prime, weight = FontWeight.Normal))

    /** From this font scale up, a tag stands straight. */
    const val ACCESSIBLE_SCALE = 1.5f

    fun accessible(fontScale: Float): Boolean = fontScale >= ACCESSIBLE_SCALE

    /** The size in sp at font scale 1. */
    fun base(style: DayTagStyle): Float =
        when (style) {
            DayTagStyle.EMBOSSED, DayTagStyle.TYPED -> 16f
            DayTagStyle.CORNERS -> 25f
            DayTagStyle.MASKING -> 28f
        }

    /** Never larger, whatever the font scale: the longest day still fits the open column. */
    fun max(style: DayTagStyle): Float =
        when (style) {
            DayTagStyle.EMBOSSED -> 27f
            DayTagStyle.TYPED -> 26f
            DayTagStyle.CORNERS -> 40f
            DayTagStyle.MASKING -> 44f
        }

    /** Between letters, in em: the die's pitch, the typewriter's. */
    fun tracking(style: DayTagStyle): Float =
        when (style) {
            DayTagStyle.EMBOSSED -> 0.06f
            DayTagStyle.TYPED -> 0.02f
            DayTagStyle.CORNERS, DayTagStyle.MASKING -> 0f
        }

    /**
     * [base] × [fontScale], capped at [max], in whole sp. The tag sits in a font-scale-1 frame, so the scale is applied
     * here and nowhere else.
     */
    fun size(
        style: DayTagStyle,
        fontScale: Float,
    ): TextUnit = min(base(style) * fontScale, max(style)).roundToInt().sp

    fun textStyle(
        style: DayTagStyle,
        fontScale: Float,
    ): TextStyle {
        val size = size(style, fontScale)
        return when (style) {
            DayTagStyle.EMBOSSED -> face(SpaceMonoBold, FontWeight.Bold, size, tracking(style))
            DayTagStyle.TYPED -> face(CourierPrime, FontWeight.Normal, size, tracking(style))
            DayTagStyle.CORNERS -> ObjectType.hand(size)
            DayTagStyle.MASKING -> face(ReenieBeanieFamily, FontWeight.Normal, size, tracking(style))
        }
    }

    private fun face(
        family: FontFamily,
        weight: FontWeight,
        size: TextUnit,
        trackingEm: Float,
    ): TextStyle =
        TextStyle(
            fontFamily = family,
            fontSize = size,
            fontWeight = weight,
            letterSpacing = trackingEm.em,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            textMotion = TextMotion.Animated,
        )
}
