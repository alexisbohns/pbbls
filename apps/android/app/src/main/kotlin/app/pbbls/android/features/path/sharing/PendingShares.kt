package app.pbbls.android.features.path.sharing

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import javax.inject.Inject
import javax.inject.Singleton

/** The one person a share was to add to those who see the moment already. */
@Immutable
data class AddedPerson(
    /** Who they are in the journal: taken off the moment, they are not asked for any more. */
    val soulId: String,
    val connectionId: String,
    /** Null when their profile has none. */
    val name: String?,
)

/**
 * A moment kept whose second call, the share, did not go through (F12).
 *
 * @property choice who it was for and the photo answer, as the button had them; its `isUnchecked` says whether the answer
 *   was lost or a no.
 * @property adds set when only this person was to be added, whoever else sees the moment: [choice] is then nobody's.
 */
@Immutable
data class PendingShare(
    val choice: SharingChoiceState = SharingChoiceState(),
    val adds: AddedPerson? = null,
) {
    /** [known], who sees the moment now, leaves this share to be made: it is at Me, or the person to add is left out. */
    fun isOwed(known: MomentSharing): Boolean =
        !known.isShared || (adds != null && known.level == MomentAudience.PEOPLE && adds.connectionId !in known.connectionIds)
}

/**
 * The shares that failed, for the page that says so. In memory and nowhere else: names and ids of people never go to
 * disk or to saved state, and after a process death the moment truthfully says who sees it. Emptied at sign-out.
 *
 * Main thread only.
 */
@Singleton
class PendingShares
    @Inject
    constructor() {
        private val held = mutableMapOf<String, PendingShare>()

        /** Moves at each sign-out. */
        var era = 0
            private set

        /** [era] is the one the share was asked in: answered after a sign-out, it is nobody's any more. */
        fun set(
            momentId: String,
            pending: PendingShare,
            era: Int = this.era,
        ) {
            if (era != this.era) return
            held[momentId.lowercase()] = pending
        }

        fun get(momentId: String): PendingShare? = held[momentId.lowercase()]

        fun clear(momentId: String) {
            held -= momentId.lowercase()
        }

        fun clearAll() {
            era += 1
            held.clear()
        }
    }
