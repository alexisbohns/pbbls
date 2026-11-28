package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedSnap.UploadState.UPLOADED
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.capture.CaptureFlowState
import app.pbbls.android.features.path.capture.CaptureFlowUiState
import app.pbbls.android.features.path.capture.CaptureStep
import app.pbbls.android.features.path.capture.QuickMomentForm
import com.android.tools.screenshot.PreviewTest
import java.time.OffsetDateTime

/**
 * The quick moment sheet's body (#1717) through the stateless [QuickMomentForm], on the sheet's own
 * ground: empty (Save disabled, both chips), and filled with a photo and a note near its limit (the
 * counter showing, the note chip gone). A fixed date: no clock in the screenshot path.
 */
private val quickAt: OffsetDateTime = OffsetDateTime.parse("2026-10-11T18:05:27+02:00")

@Composable
private fun QuickPreview(
    name: String = "",
    words: String = "",
    snap: FormSnap? = null,
) {
    val flow =
        CaptureFlowState(
            draft = CaptureDraft(name = name, description = words, happenedAt = quickAt),
            step = CaptureStep.MOMENT,
            hasSnap = snap != null,
        )
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        QuickMomentForm(
            uiState = CaptureFlowUiState(flow = flow, snap = snap, startsAtMomentPage = true, cameraAvailable = true),
            model = CaptureFlowModel(haptic = {}, initial = flow),
            onSave = {},
            onPickPhoto = {},
            onTakePhoto = {},
            onRetryPhoto = {},
            onRemovePhoto = {},
            focusesName = false,
        )
    }
}

/** Nothing typed: the placeholder, Save disabled, and both chips. */
@PreviewTest
@Preview(showBackground = true)
@Preview(name = "fr", showBackground = true, locale = "fr")
@Preview(name = "dark", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun QuickMoment_Empty() {
    PebblesTheme { QuickPreview() }
}

/** A name, an uploaded photo and a note 30 characters from the limit: the counter shows. */
@PreviewTest
@Preview(showBackground = true)
@Composable
fun QuickMoment_Filled() {
    PebblesTheme {
        QuickPreview(
            name = "Swim at dawn",
            words = "a".repeat(CaptureFlowModel.DESCRIPTION_LIMIT - 30),
            snap = FormSnap.Pending(AttachedSnap(id = "preview-snap", localThumb = ByteArray(0), state = UPLOADED)),
        )
    }
}
