package app.pbbls.android.features.path.spine

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.spine.logic.DayDates
import app.pbbls.android.features.path.spine.logic.OpenLayout
import app.pbbls.android.features.path.spine.logic.SpineDay

/** One day line's focus, closed to everything but [request]. */
internal class DayFocus {
    val requester = FocusRequester()

    /** True only inside [request]. Plain state: the line's `canFocus` is read as the request runs, and never observed. */
    var asked = false
        private set

    fun request() {
        asked = true
        try {
            requester.requestFocus()
        } finally {
            asked = false
        }
    }
}

/**
 * A day's opening on the open Path (iOS `DayLine`): its label centred in the column, and nothing more, a still day included
 * (no *still* is written). No hairline: the objects under it carry the day. TalkBack hears one heading, the long date
 * ("Monday, October 5"), with *still* as its state when the day is empty; the label itself is decoration, so no date is read
 * twice. Until the day tags (Task 14) the label is the weekday and the day ([DayDates.weekdayDay]) set in `contentsDay`.
 *
 * The line carries its own pads (iOS `SpineWeekRows.linePad`): [OpenLayout.FEED_TOP] above the week's [first] day, once, then
 * [OpenLayout.linePadBottom] under it: the label gap to its first object, or, for a still day, the gap to the next line
 * (or the week's end when it is the [last]).
 *
 * @param focus when given, the line can take the focus, but only while [DayFocus.request] asks: the week calendar moves
 *   TalkBack here, and a keyboard or D-pad never stops on a day line.
 */
@Composable
internal fun DayLine(
    day: SpineDay,
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    focus: DayFocus? = null,
) {
    val colors = PebblesTheme.spine.colors
    val type = PebblesTheme.spine.type
    val locale = LocalConfiguration.current.locales[0]
    val label = remember(day.date, locale) { DayDates.weekdayDay(day.date, locale) }
    val longDay = remember(day.date, locale) { DayDates.longDay(day.date, locale) }
    val still = if (day.still) stringResource(R.string.path_spine_still) else null
    val target =
        if (focus != null) {
            Modifier
                .focusRequester(focus.requester)
                .focusProperties { canFocus = focus.asked }
                .focusable()
        } else {
            Modifier
        }

    Box(
        modifier
            .fillMaxWidth()
            .padding(
                start = OpenLayout.MARGIN.dp,
                end = OpenLayout.MARGIN.dp,
                top = if (first) OpenLayout.FEED_TOP.dp else 0.dp,
                bottom = OpenLayout.linePadBottom(hasMoments = !day.still, lastDay = last).dp,
            ).then(target)
            .semantics {
                heading()
                contentDescription = longDay
                still?.let { stateDescription = it }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = type.contentsDay,
            color = colors.ink,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}
