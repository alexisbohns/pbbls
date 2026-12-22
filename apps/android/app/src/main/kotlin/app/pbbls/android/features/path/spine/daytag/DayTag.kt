package app.pbbls.android.features.path.spine.daytag

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.DayTagType
import app.pbbls.android.features.path.objects.forms.ObjectFrame
import java.time.LocalDate

internal const val DAY_TAG_TEST_TAG = "path.day.tag"

/**
 * A day's tag on the open Path (iOS `DayTag`): the day's words in the chosen material, the same on a still day.
 * Decoration only: the day line speaks the day, so the tag is silent.
 *
 * Cost at rest: one raster per tag, as a moment object is ([TagSheet]): its gradients, the shared grain tile, its
 * letters and its shadows drawn once, never per frame. Its marks (tilt, drift, cuts, tears) come from the day
 * ([DayTagMarks]), so nothing is random and nothing animates. A tag is a printed object: it keeps its own size (the font
 * scale is applied once, in [DayTagType.size], up to the material's ceiling), it is laid out left to right whatever the
 * locale, and at a large font scale it stands straight.
 *
 * @param onDraw a test's probe: called each time the tag's picture is drawn again.
 */
@Composable
internal fun DayTag(
    date: LocalDate,
    style: DayTagStyle,
    modifier: Modifier = Modifier,
    onDraw: () -> Unit = {},
) {
    val fontScale = LocalDensity.current.fontScale
    val locale = LocalConfiguration.current.locales[0]
    val night = PebblesTheme.spine.colors.isNight
    val words = remember(date, style, locale) { DayTagWords.words(style, date, locale) }
    val marks = remember(date) { DayTagMarks.of(date) }
    val size = DayTagType.size(style, fontScale)
    val textStyle = DayTagType.textStyle(style, fontScale)
    val tilt = dayTagRotation(date, style, fontScale)
    val silent = modifier.clearAndSetSemantics { testTag = DAY_TAG_TEST_TAG }

    ObjectFrame {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val tag = TagText(words, textStyle, size)
            when (style) {
                DayTagStyle.EMBOSSED -> EmbossedTag(tag, marks, tilt, night, onDraw, silent)
                DayTagStyle.TYPED -> TypedTag(tag, marks, tilt, night, onDraw, silent)
                DayTagStyle.CORNERS -> CornersTag(tag, night, onDraw, silent)
                DayTagStyle.MASKING -> MaskingTag(tag, marks, tilt, night, onDraw, silent)
            }
        }
    }
}

/** The tag's tilt in degrees: the day's, within its material's range; the corners' card lies square, and so does every tag at a large font scale. */
internal fun dayTagRotation(
    date: LocalDate,
    style: DayTagStyle,
    fontScale: Float,
): Float {
    val range =
        when (style) {
            DayTagStyle.EMBOSSED -> 1.6
            DayTagStyle.TYPED -> 1.2
            DayTagStyle.CORNERS -> return 0f
            DayTagStyle.MASKING -> 2.0
        }
    return if (DayTagType.accessible(fontScale)) 0f else DayTagMarks.of(date).tilt(range).toFloat()
}
