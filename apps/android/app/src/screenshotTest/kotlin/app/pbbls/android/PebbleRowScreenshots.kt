package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.PebbleRow
import com.android.tools.screenshot.PreviewTest

/**
 * Shared-list-row previews (#565): the `Components/PebbleRow.swift` port the
 * souls/collections detail lists consume — the stone's silhouette per valence
 * (previews draw no picture), an untitled moment (R3), and a pebble whose
 * emotions are not loaded — light and dark.
 */
private fun moment(
    name: String?,
    valence: Valence,
): PathMoment =
    MomentPreviewFixtures.pathMoment(id = name ?: "untitled", name = name, pebble = MomentPreviewFixtures.pathPebble(valence = valence))

@Composable
private fun PebbleRowGallery() {
    Column(
        modifier =
            Modifier
                .background(MaterialTheme.colorScheme.surface)
                .padding(24.dp),
    ) {
        PebbleRow(
            hapticsOn = true,
            moment = moment("Medium neutral", Valence.NEUTRAL_MEDIUM),
            families = listOf("peace"),
            onTap = {},
            onDelete = {},
            modifier = Modifier.fillMaxWidth(),
        )
        PebbleRow(
            hapticsOn = true,
            moment = moment("Large highlight", Valence.HIGHLIGHT_LARGE),
            families = listOf("peace"),
            onTap = {},
            onDelete = {},
            modifier = Modifier.fillMaxWidth(),
        )
        PebbleRow(
            hapticsOn = true,
            moment = moment(null, Valence.NEUTRAL_MEDIUM),
            families = listOf("peace"),
            onTap = {},
            onDelete = {},
            modifier = Modifier.fillMaxWidth(),
        )
        PebbleRow(
            hapticsOn = true,
            moment = MomentPreviewFixtures.pathMoment(id = "bare", name = "Not a pebble yet", pebble = null),
            families = null,
            onTap = {},
            onDelete = {},
            modifier = Modifier.fillMaxWidth(),
        )
        PebbleRow(
            hapticsOn = true,
            moment = moment("Emotions not loaded", Valence.LOWLIGHT_SMALL),
            families = null,
            onTap = {},
            onDelete = {},
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SharedPebbleRowsLight() {
    PebblesTheme { PebbleRowGallery() }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SharedPebbleRowsDark() {
    PebblesTheme { PebbleRowGallery() }
}
