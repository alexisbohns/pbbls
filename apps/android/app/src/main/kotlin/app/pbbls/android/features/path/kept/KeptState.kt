package app.pbbls.android.features.path.kept

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.features.path.sharing.SharingChoiceState

/** What the page says of a share that did not go through. */
sealed interface ShareNotice {
    /** The server said no: who does not see the moment yet, with Try again. */
    data object Refused : ShareNotice

    /** As [Refused], for the one person who was to be added to those who see it. */
    data class NotAdded(
        val name: String,
    ) : ShareNotice

    /** The answer was lost: nobody is named, and Check again reads the moment. */
    data object Unchecked : ShareNotice

    /** Nobody picked is still a connection. */
    data object StaysWithYou : ShareNotice

    /** The one person to add is no longer a connection; the others see the moment as before. */
    data object SomeoneGone : ShareNotice
}

sealed interface KeptUiState {
    data object Loading : KeptUiState

    data object Error : KeptUiState

    /**
     * @property detail the moment, its audience being what may be said of it now: null names nobody.
     * @property fields what is on screen when the moment was [keptAtOnce]; [fieldsVersion] moves when it was changed from
     *   elsewhere than the keyboard.
     * @property take a voice recorded here and not on the moment yet.
     * @property isSharing a share, or the read that must come before one, is on its way.
     * @property isLeaving a button waits for the last text, or for a voice, to be saved.
     * @property asksToLeave a second way out was tried with a text that will not save: leave without it, or keep editing.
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
        val isSharing: Boolean = false,
        val isChecking: Boolean = false,
        val isLeaving: Boolean = false,
        val asksToLeave: Boolean = false,
    ) : KeptUiState {
        val doors: List<KeptDoor> by lazy { keptDoors(detail, canRecord).filterNot { it == KeptDoor.VOICE && take != null } }

        /** "Show to…": while the moment kept at once is for the person alone. It stays through its own share. */
        val showsBar: Boolean
            get() = keptAtOnce && notice != ShareNotice.Unchecked && (choice.isHeld || detail.sharing?.isShared == false)

        /** Who sees the moment, when that can be said and nothing else says it. */
        val seenBy: MomentSharing?
            get() = detail.sharing.takeUnless { showsBar || notice == ShareNotice.Refused || notice == ShareNotice.Unchecked }

        /** The bar's button. Nobody is shown a moment while a share, or a read before it, is on its way. */
        val canShow: Boolean
            get() = !isSharing && !isLeaving && !choice.pick.isMe && choice.isReady && !choice.isHeld && !choice.isUnchecked

        /** What was sent is what they see: nothing is typed while the moment is being shown. */
        val fieldsEnabled: Boolean get() = !isSharing
    }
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
    ) : KeptEffect
}
