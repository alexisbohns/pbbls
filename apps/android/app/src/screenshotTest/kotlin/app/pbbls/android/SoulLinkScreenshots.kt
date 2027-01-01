package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.features.profile.SoulConnectionRow
import app.pbbls.android.features.profile.SoulConnectionSheetContent
import app.pbbls.android.features.profile.SoulConnectionState
import app.pbbls.android.features.profile.SoulDetailContent
import app.pbbls.android.features.profile.SoulDetailUiState
import com.android.tools.screenshot.PreviewTest

private fun peer(
    id: String,
    name: String?,
) = Connection(id, "2026-10-03T12:00:00Z", ConnectionPeer(name))

private val connections = listOf(peer("c-1", "Inès Moreau"), peer("c-2", "Tom"), peer("c-3", null))

private val asked =
    SoulConnectionState(
        soulId = "s-1",
        connections = connections,
        links = listOf(SoulLink("s-1", "Inès"), SoulLink("s-2", "Tommy", "c-2")),
        isLoaded = true,
    )

private val linked = asked.copy(links = listOf(SoulLink("s-1", "Inès", "c-1"), SoulLink("s-2", "Tommy", "c-2")))

@Composable
private fun Page(state: SoulConnectionState) {
    PebblesTheme {
        SoulDetailContent(
            uiState =
                SoulDetailUiState.Content(
                    soul = SoulWithGlyph("s-1", "Inès", "g", Glyph("g", strokes = emptyList(), viewBox = "0 0 200 200")),
                    moments = emptyList(),
                ),
            onBack = {},
            onEditSoul = {},
            onRetry = {},
            onOpenMoment = {},
            onDeletePebble = {},
            familiesFor = { emptyList() },
            hapticsOn = true,
            connection = { SoulConnectionRow(state = state, name = it.name, onChoose = {}, onUndo = {}) },
        )
    }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 500, locale = "fr")
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 700, locale = "fr", fontScale = 2f, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SoulConnection_Asked() = Page(asked)

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 500, locale = "fr")
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 700, locale = "fr", fontScale = 2f)
@Composable
fun SoulConnection_Linked() = Page(linked)

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 500, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SoulConnection_UndoFailed() = Page(linked.copy(unlinkErrorRes = R.string.soul_link_undo_error))

@Composable
private fun Sheet(state: SoulConnectionState) {
    PebblesTheme {
        Surface { SoulConnectionSheetContent(state, "Inès", onPick = {}, onLink = {}, onInvite = {}, onClose = {}) }
    }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 760, locale = "fr")
@Preview(name = "dark", showBackground = true, widthDp = 412, heightDp = 760, uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fs2", showBackground = true, widthDp = 412, heightDp = 1100, locale = "fr", fontScale = 2f)
@Composable
fun SoulConnectionSheet_Picked() = Sheet(asked.copy(pickedId = "c-1"))

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 760, locale = "fr")
@Composable
fun SoulConnectionSheet_Refused() = Sheet(asked.copy(linkErrorRes = R.string.soul_link_error_taken))
