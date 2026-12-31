package app.pbbls.android.features.path

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What an opened page changed about a moment, for a Path that is on screen or kept beside or under it. */
sealed interface PathChange {
    val momentId: String

    /** The pebble's card model was saved: [skin] is the stored slug. */
    data class Skin(
        override val momentId: String,
        val skin: String?,
    ) : PathChange

    /** Who can see the moment was saved. */
    data class Audience(
        override val momentId: String,
    ) : PathChange

    /** Who was there was saved. */
    data class People(
        override val momentId: String,
    ) : PathChange

    /** "Delete the pebble only": the moment stays, as a blank stone. */
    data class PebbleDeleted(
        override val momentId: String,
    ) : PathChange

    /** "Delete the moment": the whole row goes, its pebble with it. */
    data class MomentDeleted(
        override val momentId: String,
    ) : PathChange
}

/**
 * The opened page's word to the Path (beside it in two panes, under it on a phone), which otherwise reloads only on
 * resume. After "Change card", "Delete the pebble only" or deleting the whole moment it would keep drawing the old object
 * or the deleted row: beside the page until the Path's next resume, under it until its reload lands (the page would fly
 * back to the old object). A flow with no replay and no memory: a Path that was not there loads fresh, and a change
 * nobody heard is dropped.
 */
@Singleton
class PathChanges
    @Inject
    constructor() {
        private val _changes = MutableSharedFlow<PathChange>(extraBufferCapacity = BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        val changes: SharedFlow<PathChange> = _changes.asSharedFlow()

        private val unsurePeople = mutableSetOf<String>()

        /** A write of [momentId]'s people had no answer: a page under this one must not go on showing its old list. */
        fun peopleAreUnsure(momentId: String) {
            unsurePeople += momentId
        }

        /** A write of them was answered. */
        fun peopleAreSettled(momentId: String) {
            unsurePeople -= momentId
        }

        /** Whether [momentId]'s people were left unsure, told once. */
        fun takeUnsurePeople(momentId: String): Boolean = unsurePeople.remove(momentId)

        fun send(change: PathChange) {
            _changes.tryEmit(change)
        }

        private companion object {
            const val BUFFER = 16
        }
    }
