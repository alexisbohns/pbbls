package app.pbbls.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesListSection
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.ui.PebbleRow
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.features.connections.SharedMomentRow

/**
 * The moments with no stone of their own, off the rail: the fixtures' that are not pebbles yet, between two that are, in
 * the rows of a person's or a collection's list, then a connection's shared moment with no photo.
 */
@Composable
internal fun BlankLab(modifier: Modifier = Modifier) {
    val (bare, pebbles) = SpineFixtureWeek.entry.moments.partition { it.pebble == null }
    val shown = pebbles.take(1) + bare + pebbles.drop(1).take(1)
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(24.dp)) {
        PebblesListSection(
            rows =
                shown.map { moment ->
                    {
                        PebbleRow(
                            moment = moment,
                            families =
                                familiesOf(moment.pebble?.emotion?.id, moment.pebble?.secondaryEmotion?.id, SpineFixtureWeek.emotionsById),
                            onTap = {},
                            onDelete = {},
                            hapticsOn = false,
                        )
                    }
                },
        )
        SharedMomentRow(
            moment = SharedMoment(id = "shared", name = "Bread", happenedAt = shown.first().happenedAt, description = "It rose twice."),
            ownerName = "Mo",
            onReport = {},
            loadPhoto = { null },
        )
    }
}
