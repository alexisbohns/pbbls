package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.features.path.spine.SpineGround
import app.pbbls.android.features.path.spine.SpineLayout
import com.android.tools.screenshot.PreviewTest

/**
 * The mark a moment with a voice carries on the Path (#1729), laid out as iOS's `PathVoiceReferences`: beside the time
 * of a row set as type, of a voice-only moment (untitled, no stone's emotion), and upright in the rail of a card. The
 * held card carries none: its page has the machine.
 */
private fun moment(n: Int) = SpineFixtureWeek.entry.moments.first { it.id == "spine-fixture-%02d".format(n) }

private val withVoice: List<PathMoment> =
    listOf(
        moment(8).copy(hasVoice = true),
        // A voice and nothing else: no name, no photo, no pebble.
        moment(14).copy(name = null, hasVoice = true),
        moment(9).copy(hasVoice = true),
    )

@Composable
private fun VoiceMarkRows(moments: List<PathMoment> = withVoice) {
    Surface(color = PebblesTheme.spine.colors.ground) {
        Box(Modifier.width(390.dp)) {
            SpineGround(Modifier.matchParentSize())
            Column {
                moments.forEach { FixturePebble(it, Modifier.padding(top = SpineLayout.DAY_PAD_TOP, bottom = SpineLayout.DAY_PAD_BOTTOM)) }
            }
        }
    }
}

@PreviewTest
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun SpineVoiceMarks() {
    PebblesTheme { VoiceMarkRows() }
}

/** At the largest font scale the mark grows with the line and the row still does not. */
@PreviewTest
@PreviewLargeFont
@Composable
fun SpineVoiceMarksLargeFont() {
    PebblesTheme { VoiceMarkRows(withVoice.take(2)) }
}
