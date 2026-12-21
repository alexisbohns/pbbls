package app.pbbls.android.features.path.spine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.CalendarLabels
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.ui.render.stone.SealSize
import app.pbbls.android.core.ui.render.stone.StoneSeal
import app.pbbls.android.features.path.spine.SpineLayout.READING_DOT
import app.pbbls.android.features.path.spine.logic.CalendarState
import app.pbbls.android.features.path.spine.logic.OpenLayout
import app.pbbls.android.features.path.spine.logic.WeekCalendarCell
import kotlin.math.min

/**
 * The week calendar (iOS `WeekCalendarView`, #1796 D5–D10): under the week's line on the open Path, a band of seven cells,
 * Monday first, each a fixed seventh. A day with moments shows its top stone (and a count badge from 2), a still day a dashed
 * circle, a day after today the same circle at 40 % and no button. The reading day carries a dot under its number. A tap on a
 * drawn day asks the page to scroll to that day ([onGo], with the day's index).
 *
 * Weight: the cells are built once per week and the reading day is [readingDay], a lambda read only in the dot's draw, so a
 * change of reading day redraws seven dots and recomposes nothing.
 *
 * A cell's width is fixed (D10): the type stops growing at font scale [MAX_FONT_SCALE], the nearest step to iOS's cap at
 * accessibility1.
 *
 * @param emotionName the top stone's reference name for the cell's words; lowercased here with the locale.
 * @param readingDay the day index being read (0 = Monday), or null.
 */
@Composable
internal fun WeekCalendarView(
    cells: List<WeekCalendarCell>,
    paletteFor: (PathMoment) -> EmotionPalette?,
    emotionName: (PathMoment) -> String?,
    readingDay: () -> Int?,
    onGo: (dayIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val capped = remember(density) { Density(density.density, min(density.fontScale, MAX_FONT_SCALE)) }
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalResources.current
    val letters =
        remember(
            cells.firstOrNull()?.date,
            locale,
        ) { cells.firstOrNull()?.let { CalendarLabels.weekdayLetters(it.date, locale) }.orEmpty() }
    val hint = stringResource(R.string.path_calendar_hint)
    val bandName = stringResource(R.string.path_calendar_a11y)

    CompositionLocalProvider(LocalDensity provides capped) {
        Row(
            modifier
                .fillMaxWidth()
                .padding(horizontal = OpenLayout.MARGIN.dp)
                .padding(top = OpenLayout.FEED_TOP.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large)
                .padding(horizontal = BAND_PAD_X, vertical = BAND_PAD_Y)
                .semantics {
                    isTraversalGroup = true
                    contentDescription = bandName
                },
        ) {
            for (cell in cells) {
                val words =
                    remember(cell, locale, resources) {
                        val emotion = (cell.state as? CalendarState.Marked)?.top?.let(emotionName)?.lowercase(locale)
                        WeekCalendarCopy.day(cell, emotion, resources, locale)
                    }
                CalendarCell(
                    cell = cell,
                    letter = letters.getOrElse(cell.index) { "" },
                    words = words,
                    hint = hint,
                    paletteFor = paletteFor,
                    readingDay = readingDay,
                    onGo = onGo,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CalendarCell(
    cell: WeekCalendarCell,
    letter: String,
    words: String,
    hint: String,
    paletteFor: (PathMoment) -> EmotionPalette?,
    readingDay: () -> Int?,
    onGo: (Int) -> Unit,
    modifier: Modifier,
) {
    val colors = PebblesTheme.spine.colors
    val type = PebblesTheme.spine.type
    val scheme = MaterialTheme.colorScheme
    val target = cell.target
    val face =
        if (target == null) {
            modifier.alpha(FUTURE_OPACITY).clearAndSetSemantics { contentDescription = words }
        } else {
            modifier
                .clearAndSetSemantics {
                    contentDescription = words
                    role = Role.Button
                    onClick(label = hint) {
                        onGo(target)
                        true
                    }
                }.clickable(role = Role.Button) { onGo(target) }
        }
    Column(face.heightIn(min = TOUCH_TARGET), horizontalAlignment = Alignment.CenterHorizontally) {
        StoneBox(cell, paletteFor, knockout = scheme.surfaceContainerLow, badgeInk = scheme.onSurface, badgeGround = scheme.surface)
        Text(
            text = letter,
            style = type.dayLetter,
            color = scheme.outline,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = INITIAL_GAP),
        )
        Text(
            text = cell.date.dayOfMonth.toString(),
            style = type.contentsTime,
            color = scheme.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = NUMBER_GAP),
        )
        // Every cell keeps the dot's room, so the band's cells share one height; it is drawn only for the day being read.
        Spacer(
            Modifier
                .padding(top = DOT_GAP)
                .size(READING_DOT)
                .drawBehind {
                    if ((readingDay() ?: -1) == cell.index) drawCircle(colors.ink)
                },
        )
    }
}

@Composable
private fun StoneBox(
    cell: WeekCalendarCell,
    paletteFor: (PathMoment) -> EmotionPalette?,
    knockout: Color,
    badgeInk: Color,
    badgeGround: Color,
) {
    val type = PebblesTheme.spine.type
    val dashInk = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.size(BOX), contentAlignment = Alignment.Center) {
        when (val state = cell.state) {
            is CalendarState.Marked ->
                StoneSeal(
                    valence = state.top.valence,
                    palette = paletteFor(state.top),
                    glyph = state.top.pebble?.glyph,
                    knockout = knockout,
                    size = SealSize.CONTENTS,
                )
            CalendarState.Still, CalendarState.Future ->
                Spacer(
                    Modifier.size(EMPTY).drawBehind {
                        val stroke = 1.dp.toPx()
                        drawCircle(
                            color = dashInk,
                            radius = (size.minDimension - stroke) / 2,
                            style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH_GAP.toPx()))),
                        )
                    },
                )
        }
        cell.badge?.let { badge ->
            Text(
                text = badge,
                style = type.contentsTime,
                color = badgeInk,
                maxLines = 1,
                softWrap = false,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .wrapContentSize(Alignment.TopEnd, unbounded = true)
                        // Outward from the box's trailing corner; `offset` mirrors in right-to-left.
                        .offset(BADGE_OFFSET_X, BADGE_OFFSET_Y)
                        .graphicsLayer {
                            scaleX = BADGE_SCALE
                            scaleY = BADGE_SCALE
                        }.background(badgeGround, CircleShape)
                        .padding(horizontal = BADGE_PAD_X),
            )
        }
    }
}

/** The type stops scaling here (iOS: `dynamicTypeSize(...accessibility1)`). */
private const val MAX_FONT_SCALE = 1.3f
private const val FUTURE_OPACITY = 0.4f
private const val BADGE_SCALE = 0.8f
private val BAND_PAD_X = 4.dp
private val BAND_PAD_Y = 12.dp
private val TOUCH_TARGET = 48.dp
private val BOX = 28.dp
private val INITIAL_GAP = 6.dp
private val NUMBER_GAP = 2.dp
private val DOT_GAP = 4.dp
private val EMPTY = 18.dp
private val DASH = 2.dp
private val DASH_GAP = 3.dp
private val BADGE_PAD_X = 4.dp
private val BADGE_OFFSET_X = 6.dp
private val BADGE_OFFSET_Y = (-4).dp
