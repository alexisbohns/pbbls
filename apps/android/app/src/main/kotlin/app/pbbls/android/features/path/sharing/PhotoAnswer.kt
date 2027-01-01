package app.pbbls.android.features.path.sharing

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.logFailure

private const val TAG = "sharing-photo"

/**
 * The answer to "share the photo too" for one moment (#1849 A8, iOS `PhotoAnswer`). It starts on the moment's own
 * answer, or the person's usual one; the first time there is neither, nothing is preselected and they must pick.
 * That first pick becomes their usual answer; changing it on one moment later does not.
 *
 * @property current the answer of a moment already shared; null otherwise.
 */
@Immutable
data class PhotoAnswer(
    val current: Boolean? = null,
    val usual: Usual = Usual.Loading,
    val picked: Boolean? = null,
) {
    sealed interface Usual {
        data object Loading : Usual

        /** `profiles.default_share_photos`; null when never asked. */
        data class Known(
            val answer: Boolean?,
        ) : Usual

        /** Unreadable: the question is asked, and nothing is remembered, since a usual answer may exist. */
        data object Failed : Usual
    }

    private val preselected: Boolean? get() = current ?: (usual as? Usual.Known)?.answer

    /** Null while the person still has to pick. */
    val value: Boolean? get() = picked ?: preselected

    /** Drawn as two choices with none selected, not as a switch. */
    val mustPick: Boolean get() = preselected == null
    val isLoading: Boolean get() = current == null && usual == Usual.Loading

    /** The first answer ever given, to keep as the usual one; null when there is nothing to keep. */
    val toRemember: Boolean? get() = picked.takeIf { mustPick && usual == Usual.Known(null) }
}

/** Never throws: a failed read is [PhotoAnswer.Usual.Failed]. */
internal suspend fun ProfileServicing.readUsualPhotoAnswer(): PhotoAnswer.Usual =
    runCatchingCancellable { usualPhotoAnswer() }
        .onFailure { logFailure(TAG, "usual photo answer read failed", it) }
        .fold({ PhotoAnswer.Usual.Known(it) }, { PhotoAnswer.Usual.Failed })

/** Best effort: when it fails, the question is simply asked again next time. */
internal suspend fun ProfileServicing.remember(answer: PhotoAnswer) {
    val first = answer.toRemember ?: return
    runCatchingCancellable { setUsualPhotoAnswer(first) }
        .onFailure { logFailure(TAG, "usual photo answer write failed", it) }
}
