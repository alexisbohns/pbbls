package app.pbbls.android.core.data

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Moments that landed, or may have, with no page of theirs on screen any more: photos of a batch left on their way (F6), a
 * shot of Home's camera given up after a save that got no answer. A page already in front would show them only at its next
 * resume. Nothing is remembered: a page that was not there reads them as it comes.
 */
@Singleton
class LandedMoments
    @Inject
    constructor() {
        private val told = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        val flow: SharedFlow<Unit> = told.asSharedFlow()

        fun tell() {
            told.tryEmit(Unit)
        }
    }
