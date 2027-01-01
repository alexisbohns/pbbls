package app.pbbls.android.features.path.capture

import androidx.annotation.StringRes
import app.pbbls.android.features.path.sharing.Pick
import java.time.OffsetDateTime

/** Where the when chip's date came from (D4): it reads "From your photo" only for [PHOTO]. */
enum class WhenSource { NOW, PHOTO, EDITED }

data class CaptureDraft(
    val name: String = "",
    val description: String = "",
    val happenedAt: OffsetDateTime = OffsetDateTime.now(),
)

data class CaptureFlowState(
    val draft: CaptureDraft = CaptureDraft(),
    val step: CaptureStep = CaptureStep.PHOTO,
    /** Mirrored from the upload coordinator, so the flow never owns media. */
    val hasSnap: Boolean = false,
    /** Mirrored from the voice's controller, like [hasSnap]. */
    val hasVoice: Boolean = false,
    val isSaving: Boolean = false,
    /** Terminal: the moment exists, and the form waits only for the screen to leave. */
    val isSaved: Boolean = false,
    /** A user edit always wins over the photo's date (D4). */
    val hasEditedDate: Boolean = false,
    val seededFromPhoto: Boolean = false,
    @StringRes val errorRes: Int? = null,
    /** How many times a save failed: one that fails like the last is said again. */
    val failures: Int = 0,
) {
    /** Saving or saved: no step change, photo change, or save of its content. */
    val isFrozen: Boolean get() = isSaving || isSaved

    /** D3: a moment needs a name, a photo or a voice. Words alone do not make one. */
    val canSave: Boolean get() = !isFrozen && (draft.name.isNotBlank() || hasSnap || hasVoice)

    /** Words count, unlike on iOS: leaving must never silently lose what was typed. */
    val hasInput: Boolean get() = draft.name.isNotBlank() || draft.description.isNotBlank() || hasSnap || hasVoice

    /**
     * Nothing on the page yet: only then is a photo just taken, or a voice just recorded, a moment by itself. It joins
     * the page otherwise. A date someone set counts, and so does who the moment is for: one picked for Léa is never
     * kept for the person alone. So does a photo on its way, or a save nobody answered.
     */
    fun isUntouched(
        photoIsComing: Boolean,
        pick: Pick,
        hasUnansweredSave: Boolean,
    ): Boolean = !isFrozen && !hasInput && !hasEditedDate && !photoIsComing && pick.isMe && !hasUnansweredSave

    val whenSource: WhenSource
        get() =
            when {
                hasEditedDate -> WhenSource.EDITED
                seededFromPhoto -> WhenSource.PHOTO
                else -> WhenSource.NOW
            }
}
