package app.pbbls.android.features.path.sharing

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing

/** What the sharing sheet shows: who sees each part, the four choices, or the people to pick. */
enum class SharingPage { PARTS, CHOICES, PEOPLE }

enum class PeoplePhase { LOADING, LOADED, FAILED }

/**
 * One moment's sharing while its sheet is up (iOS `SharingModel`): the choice as it stands. Nothing is written
 * before Save, and a failed save keeps the choice so Save tries again.
 *
 * @property root the page the sheet opened on: the parts from the opened moment, the choices from the Complete flow.
 */
@Immutable
data class SharingState(
    val momentId: String,
    val hasPhoto: Boolean,
    /** The moment has a name or a description: something to show without its photo. */
    val hasText: Boolean,
    /** Who saw the moment when the sheet opened: not to be relied on while [isUnchecked]. */
    val saved: MomentSharing,
    val root: SharingPage,
    val page: SharingPage = root,
    val level: MomentAudience = saved.level,
    val selectedIds: Set<String> = saved.connectionIds,
    val photo: PhotoAnswer = PhotoAnswer(current = saved.photosShared.takeIf { saved.level.canCarryPhoto }),
    val connections: List<Connection> = emptyList(),
    /** Whom the sheet was opened for, named by the tap before it. */
    private val picked: Connection? = null,
    val people: PeoplePhase = PeoplePhase.LOADING,
    val isSaving: Boolean = false,
    @StringRes val errorRes: Int? = null,
    /** How many saves failed: one that fails like the last is said again. */
    val failures: Int = 0,
    /** A save's answer was lost: the server may hold another choice than [saved], so any choice can be saved again. */
    val isUnchecked: Boolean = false,
) {
    /** For the names of who sees it: whoever the sheet was opened for keeps theirs while the list does not come. */
    val named: List<Connection>
        get() =
            if (people == PeoplePhase.LOADED) connections else (connections + listOfNotNull(picked)).distinctBy { it.connectionId }

    /** The photo question applies: the moment has one, and someone else can see it. */
    val asksPhoto: Boolean get() = hasPhoto && level.canCarryPhoto

    /** `people` with nobody chosen yet: [MomentSharing] would read it as Only you. */
    val needsPeople: Boolean get() = level == MomentAudience.PEOPLE && selectedIds.isEmpty()

    val choice: MomentSharing get() = MomentSharing.of(level, selectedIds, photosShared = asksPhoto && photo.value == true)

    val canSave: Boolean
        get() = !isSaving && !needsPeople && (!asksPhoto || photo.value != null) && (choice != saved || isUnchecked)

    /** Shared, but with nothing in it for anyone else to see. Not said while the photo question is still open. */
    val showsNothing: Boolean
        get() = level != MomentAudience.SECRET && !hasText && (!asksPhoto || photo.value == false)

    /** The page back goes to; null when it leaves the sheet. */
    val previousPage: SharingPage?
        get() =
            when (page) {
                root -> null
                SharingPage.PEOPLE -> SharingPage.CHOICES
                SharingPage.CHOICES, SharingPage.PARTS -> root
            }

    companion object {
        fun of(
            detail: MomentDetail,
            saved: MomentSharing,
            root: SharingPage,
            /** Someone to find picked beside whoever sees the moment; a wider audience shows it to them already. */
            picked: Connection? = null,
        ): SharingState =
            SharingState(
                momentId = detail.id,
                hasPhoto = detail.snaps.isNotEmpty(),
                hasText = !detail.name.isNullOrBlank() || detail.hasWords,
                saved = saved,
                root = root,
            ).let {
                val widens = picked != null && it.level != MomentAudience.CONNECTIONS && it.level != MomentAudience.PUBLIC
                if (widens) {
                    it.copy(
                        level = MomentAudience.PEOPLE,
                        selectedIds = it.selectedIds + picked.connectionId,
                        picked = picked,
                    )
                } else {
                    it
                }
            }
    }
}
