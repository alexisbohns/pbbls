package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.choosing.MomentCardPicker
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import com.android.tools.screenshot.PreviewTest

/**
 * The card picker (#1744) over the lab's fixtures, on demand: "Its card" as the Complete flow and the opened page
 * show it. Controls are stock Material 3; only the objects are drawn by hand.
 */
@Composable
private fun PickerPreview(
    snapshot: MomentObjectSnapshot,
    drawn: String,
    phase: CardChoicePhase = CardChoicePhase.CHOOSING,
) {
    PebblesTheme {
        Surface(color = PebblesTheme.spine.colors.ground) {
            Box(Modifier.fillMaxWidth()) {
                MomentCardPicker(
                    state =
                        CardChoiceState(
                            momentId = snapshot.momentId,
                            snapshot = snapshot,
                            options = MomentObjects.allowed(snapshot).map { it.slug },
                            selection = drawn,
                            drawn = drawn,
                            phase = phase,
                        ),
                    context = ObjectFixtures.context(snapshot),
                    onSelect = {},
                    onStep = {},
                    onConfirm = {},
                )
            }
        }
    }
}

/** A landscape photo moment, drawn as the old print: four options, the old print ringed. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun PickerPhotoFamily() {
    PickerPreview(ObjectFixtures.photo(ObjectFixtures.Photo.LANDSCAPE), MomentObjects.OLD_PRINT.slug)
}

/** A moment of words, drawn as the telegram: three options. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun PickerWords() {
    PickerPreview(ObjectFixtures.noPhotoWords(), MomentObjects.TELEGRAM.slug)
}

/** A moment with a voice, drawn as the cassette: two options. */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun PickerVoice() {
    PickerPreview(ObjectFixtures.noPhotoVoice(), MomentObjects.CASSETTE.slug)
}

/** The save failed: the error line and "Try again". */
@PreviewTest
@Preview(name = "paper", showBackground = true)
@Preview(name = "night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@PreviewFrench
@Composable
fun PickerFailed() {
    PickerPreview(ObjectFixtures.noPhotoWords(), MomentObjects.TELEGRAM.slug, CardChoicePhase.FAILED)
}

/** The largest font scale: the names under the options keep one line, nothing is cut. */
@PreviewTest
@PreviewLargeFont
@Composable
fun PickerLargeFont() {
    PickerPreview(ObjectFixtures.noPhotoWords(), MomentObjects.TELEGRAM.slug)
}
