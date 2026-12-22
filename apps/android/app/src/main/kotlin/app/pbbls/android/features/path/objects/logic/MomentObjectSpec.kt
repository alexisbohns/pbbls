package app.pbbls.android.features.path.objects.logic

import androidx.annotation.StringRes

/** Whether a model needs a photo, refuses one, or does not mind. */
enum class PhotoNeed { REQUIRED, FORBIDDEN, EITHER }

/**
 * What a model requires of a moment: a photo (required, forbidden or either),
 * words (an excerpt) and a voice. Port of iOS `MomentObjectNeeds`.
 */
data class MomentObjectNeeds(
    val photo: PhotoNeed,
    val words: Boolean,
    val voice: Boolean,
) {
    fun metBy(snapshot: MomentObjectSnapshot): Boolean {
        val photoMet =
            when (photo) {
                PhotoNeed.REQUIRED -> snapshot.hasPhoto
                PhotoNeed.FORBIDDEN -> !snapshot.hasPhoto
                PhotoNeed.EITHER -> true
            }
        return photoMet && (!words || snapshot.excerpt != null) && (!voice || snapshot.hasVoice)
    }
}

/** The materials a model draws; grain tiles are made only for these. */
enum class ObjectGrain { PAPER, FIBRE, KRAFT, PLASTIC }

/**
 * A card model as data: what resolve, the proposal and the lab read. Drawing is
 * the model's own `MomentObject`.
 */
data class MomentObjectSpec(
    val slug: String,
    @StringRes val displayName: Int,
    val needs: MomentObjectNeeds,
    val grains: Set<ObjectGrain> = emptySet(),
    val wearsCardShell: Boolean = false,
)
