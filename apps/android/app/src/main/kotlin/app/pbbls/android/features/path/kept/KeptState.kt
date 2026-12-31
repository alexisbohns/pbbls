package app.pbbls.android.features.path.kept

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.ShowProposal

/** What the page says of a share that did not go through. */
sealed interface ShareNotice {
    /** The server said no: who does not see the moment yet, with Try again. */
    data object Refused : ShareNotice

    /** As [Refused], for the one person who was to be added to those who see it. */
    data class NotAdded(
        val person: AddedPerson,
    ) : ShareNotice

    /** The answer was lost: nobody is named, and Check again reads the moment. */
    data object Unchecked : ShareNotice

    /** Nobody picked is still a connection. */
    data object StaysWithYou : ShareNotice

    /** The one person to add is no longer a connection; the others see the moment as before. */
    data object SomeoneGone : ShareNotice
}

/** How many times each thing the page saves or reads has failed. */
data class KeptFailures(
    val fields: Int = 0,
    val take: Int = 0,
    val share: Int = 0,
    val reads: Int = 0,
)

sealed interface KeptUiState {
    data object Loading : KeptUiState

    data object Error : KeptUiState

    /**
     * @property detail the moment, its audience being what may be said of it now: null names nobody.
     * @property fields what is on screen when the moment was [keptAtOnce]; [fieldsVersion] moves when it was changed from
     *   elsewhere than the keyboard.
     * @property take a voice recorded here and not on the moment yet.
     * @property peopleErrorRes nobody knows who is noted, and the moment could not be read: said in place of their row.
     * @property arePeopleKnown false while who is noted is in doubt: [detail] then names nobody, and their door is closed.
     * @property isSharing a share, or the read that must come before one, is on its way.
     * @property isLeaving a button waits for the last text, a voice or a share.
     * @property failures how many times each thing failed: one that fails like the last is said again.
     * @property isNoticeSettled false while the moment is read after a share that failed: it may be gone, and then nothing is said.
     * @property holds how many presses ended with the page held by something that failed: each one brings its line into view.
     */
    @Immutable
    data class Content(
        val detail: MomentDetail,
        val keptAtOnce: Boolean = false,
        val canRecord: Boolean = false,
        val fields: KeptFields = KeptFields.of(detail),
        val fieldsVersion: Int = 0,
        @StringRes val fieldsErrorRes: Int? = null,
        val take: FormVoice.Pending? = null,
        @StringRes val takeErrorRes: Int? = null,
        val choice: SharingChoiceState = SharingChoiceState(),
        val notice: ShareNotice? = null,
        @StringRes val peopleErrorRes: Int? = null,
        val arePeopleKnown: Boolean = true,
        val isSharing: Boolean = false,
        val isChecking: Boolean = false,
        val isLeaving: Boolean = false,
        val holds: Int = 0,
        val failures: KeptFailures = KeptFailures(),
        val isNoticeSettled: Boolean = true,
        /** "Show this moment to Tom too?", once nothing else is to be settled of who sees the moment. */
        val question: ShowProposal? = null,
        /** The question's Show could not read what it needs, and sent nothing. */
        val hasQuestionProblem: Boolean = false,
        /** A sentence was begun and not finished: the pebble's door says so. */
        val hasStartedPebble: Boolean = false,
    ) : KeptUiState {
        val doors: List<KeptDoor> by lazy {
            keptDoors(detail, canRecord).filterNot {
                (it == KeptDoor.VOICE && take != null) || (it == KeptDoor.PEOPLE && !arePeopleKnown)
            }
        }

        /** "Show to…": while the moment kept at once is for the person alone. It stays through its own share. */
        val showsBar: Boolean
            get() = keptAtOnce && notice != ShareNotice.Unchecked && (choice.isHeld || detail.sharing?.isShared == false)

        /** Who sees the moment, when that can be said and nothing else says it. */
        val seenBy: MomentSharing?
            get() = detail.sharing.takeUnless { showsBar || notice == ShareNotice.Refused || notice == ShareNotice.Unchecked }

        /** The bar's button. Nobody is shown a moment while a share, or a read before it, is on its way. */
        val canShow: Boolean
            get() = !isSharing && !isLeaving && !choice.pick.isMe && choice.isReady && !choice.isHeld && !choice.isUnchecked

        /** Try again on a share that failed: pressed, it always sends something or reads who it was for. */
        val canRetryShare: Boolean
            get() = !isSharing && !isLeaving && (notice is ShareNotice.NotAdded || choice.mustReadPeople || choice.isReady)

        /** What was sent is what they see: nothing is typed while the moment is being shown. */
        val fieldsEnabled: Boolean get() = !isSharing
    }
}

/** How far the person is from leaving with a text that will not save. Apart from the page, which may not be read yet. */
enum class KeptWayOut {
    FREE,

    /** One way out was tried, and the page stayed. */
    HELD,

    /** A second one failed too: leave without the text, or keep editing. */
    ASKS,
}

sealed interface KeptEffect {
    /** Back to where the flow started. */
    data object Done : KeptEffect

    /** The moment was deleted elsewhere: the page closes. */
    data object Gone : KeptEffect

    data object MakePebble : KeptEffect

    data class AskPeople(
        val detail: MomentDetail,
    ) : KeptEffect

    data class ChangeSharing(
        val detail: MomentDetail,
        /** Someone to find picked there: the photo is to be answered for first. */
        val picked: Connection? = null,
    ) : KeptEffect
}
