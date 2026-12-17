package app.pbbls.android.core.designsystem

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The magnéto's corner radii, in its own units (one to a dp), beside its [MagnetoColors]. */
object MagnetoRadii {
    const val BODY = 34f
    const val WINDOW = 20f
    const val DISPLAY = 14f
    const val TRAY = 16f
    const val KEY = 13f
    const val HEAD_TOP = 3f
    const val HEAD_FOOT = 1f
    const val GRILLE = 3f
    const val STOP_GLYPH = 1.4f
    const val PAUSE_GLYPH = 1f

    /** In the reel's own units. */
    const val HUB_TAB = 0.6f
}

/**
 * What the magnéto's display is set in. The machine lays itself out at a font scale of 1, as iOS does: the digits
 * belong to the object, and TalkBack carries the time. `TextMotion.Animated` sets the glyphs between pixels, as iOS does.
 */
object MagnetoTypography {
    private fun figures(
        size: TextUnit,
        tracking: TextUnit,
    ) = TextStyle(
        fontFamily = ysabeauAt(500),
        fontSize = size,
        fontWeight = FontWeight(500),
        letterSpacing = tracking,
        fontFeatureSettings = "lnum, tnum",
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        textMotion = TextMotion.Animated,
    )

    val digits = figures(26.sp, 0.48.sp)

    /** The take's length, under the digits: figures are always Ysabeau. */
    val total = figures(11.sp, 0.4.sp)

    /** The word under a countdown. */
    val word =
        TextStyle(
            fontFamily = InclusiveSansFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.8.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            textMotion = TextMotion.Animated,
        )
}
