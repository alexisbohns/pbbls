package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.features.path.sharing.PeoplePhase
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.SharingActions
import app.pbbls.android.features.path.sharing.SharingPage
import app.pbbls.android.features.path.sharing.SharingSheetContent
import app.pbbls.android.features.path.sharing.SharingState
import com.android.tools.screenshot.PreviewTest

// The sharing sheet's three pages (#1852), without the sheet.

private val people =
    listOf("Léa", "Tom", "Alexandrine de la Tour", null).mapIndexed { index, name ->
        Connection(connectionId = "c-$index", connectedAt = "2026-10-01T00:00:00Z", peer = ConnectionPeer(displayName = name))
    }

private fun state(
    root: SharingPage,
    level: MomentAudience,
    page: SharingPage = root,
    picked: Set<String> = emptySet(),
    usual: Boolean? = true,
    hasText: Boolean = true,
    errorRes: Int? = null,
) = SharingState(
    momentId = "m",
    hasPhoto = true,
    hasText = hasText,
    saved = MomentSharing.ONLY_ME,
    root = root,
    page = page,
    level = level,
    selectedIds = picked,
    photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(usual)),
    connections = people,
    people = PeoplePhase.LOADED,
    errorRes = errorRes,
)

@Composable
private fun Sheet(state: SharingState) {
    PebblesTheme {
        SharingSheetContent(state, SharingActions(), Modifier.background(MaterialTheme.colorScheme.surface))
    }
}

@PreviewTest
@Preview(name = "Sharing · parts", showBackground = true, heightDp = 720)
@PreviewLargeFontTall
@PreviewFrench
@Composable
private fun SharingPartsPreview() = Sheet(state(SharingPage.PARTS, MomentAudience.PEOPLE, picked = setOf("c-0", "c-1", "c-2")))

@PreviewTest
@Preview(name = "Sharing · choices, first photo", showBackground = true, heightDp = 860)
@PreviewLargeFontTall
@PreviewFrench
@Composable
private fun SharingChoicesPreview() = Sheet(state(SharingPage.CHOICES, MomentAudience.PEOPLE, picked = setOf("c-0", "c-1"), usual = null))

@PreviewTest
@Preview(name = "Sharing · nothing to show, dark", uiMode = UI_MODE_NIGHT_YES, showBackground = true, heightDp = 720)
@Composable
private fun SharingNothingDarkPreview() =
    Sheet(state(SharingPage.CHOICES, MomentAudience.PUBLIC, hasText = false, errorRes = R.string.sharing_error))

@PreviewTest
@Preview(name = "Sharing · people", showBackground = true, heightDp = 560)
@PreviewFrench
@Composable
private fun SharingPeoplePreview() =
    Sheet(state(SharingPage.CHOICES, MomentAudience.PEOPLE, page = SharingPage.PEOPLE, picked = setOf("c-1")))
