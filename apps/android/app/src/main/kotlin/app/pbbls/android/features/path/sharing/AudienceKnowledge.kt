package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Who sees each moment, as far as this phone can say it: one answer for every screen that names an audience (the opened
 * moment, the end of the Complete flow, the sheet, the kept page). A label never says fewer people than the truth, so:
 * - while a share has no answer yet, or when its answer was lost, nobody is named;
 * - after a lost answer the share may still land: a read the app makes by itself ends the doubt only by finding what was
 *   asked, one the person asks for ends it either way;
 * - a share that landed is what was saved, whatever the next read does; what was only read is not named once a newer
 *   read fails;
 * - a read counts only if it left after the last share that may have changed something, and after every read already
 *   counted.
 *
 * Where nobody can be named and a read could tell ([unsure]), the screen says so and lets the person ask.
 *
 * Every share goes through [send] and every read whose audience is shown through [read]; screens print [named] and
 * nothing else. Main thread only, and for as long as the app lives.
 */
@Singleton
class AudienceKnowledge
    @Inject
    constructor() {
        private class Moment {
            /** Moves with each share that landed or was lost: a read begun before says nothing. */
            var turn = 0
            var sending = 0
            var readsBegun = 0
            var lastReadCounted = 0
            var sharing: MomentSharing? = null

            /** [sharing] was saved from here, not read. */
            var isSaved = false

            /** What the last share without an answer asked for. */
            var owed: MomentSharing? = null
            var hasReadFailed = false

            val isUnsure get() = sending == 0 && sharing == null && (owed != null || hasReadFailed)
        }

        private val moments = mutableMapOf<String, Moment>()

        private val namedNow = MutableStateFlow<Map<String, MomentSharing>>(emptyMap())

        /** Moves when who can be named does; [of] reads it. Nothing is said of a moment that is not in it. */
        val named: StateFlow<Map<String, MomentSharing>> = namedNow.asStateFlow()

        fun of(momentId: String): MomentSharing? = named.value[key(momentId)]

        private val unsureNow = MutableStateFlow<Set<String>>(emptySet())

        /** The moments nobody can be named for until a read tells: [isUnsure] reads it. */
        val unsure: StateFlow<Set<String>> = unsureNow.asStateFlow()

        fun isUnsure(momentId: String): Boolean = key(momentId) in unsure.value

        /**
         * Reads [momentId] with [load]. What it holds of the audience is in [named] afterwards, if it counts.
         *
         * @param isAsked the person asked for this read (Check again, opening the moment or the sheet). A resume, a reload
         *   after another save and a retry of the app's own are not asked for.
         */
        suspend fun read(
            momentId: String,
            isAsked: Boolean,
            load: suspend () -> MomentDetail,
        ): MomentDetail {
            val moment = momentOf(momentId)
            val number = ++moment.readsBegun
            val turn = moment.turn

            fun counts() = turn == moment.turn && number > moment.lastReadCounted
            val detail =
                try {
                    load()
                } catch (failure: Exception) {
                    // Given up for another read, it says nothing; a time-out is a failure.
                    val isGivenUp = failure is CancellationException && failure !is TimeoutCancellationException
                    if (counts() && !isGivenUp && !moment.isSaved) {
                        moment.lastReadCounted = number
                        moment.sharing = null
                        moment.hasReadFailed = true
                        publish(momentId, moment)
                    }
                    throw failure
                }
            val settles = isAsked || moment.owed == null || detail.sharing == moment.owed
            if (counts() && settles) {
                moment.lastReadCounted = number
                moment.settle(detail.sharing, isSaved = false)
                publish(momentId, moment)
            }
            return detail
        }

        private fun Moment.settle(
            sharing: MomentSharing?,
            isSaved: Boolean,
        ) {
            this.sharing = sharing
            this.isSaved = isSaved
            owed = null
            hasReadFailed = false
        }

        /** Shows [momentId] to [sharing] with [write], whose failure is thrown on. A refusal changed nothing. */
        suspend fun send(
            momentId: String,
            sharing: MomentSharing,
            write: suspend () -> Unit,
        ) {
            val moment = momentOf(momentId)
            moment.sending += 1
            publish(momentId, moment)
            try {
                write()
                moment.turn += 1
                moment.settle(sharing, isSaved = true)
            } catch (failure: Throwable) {
                if (!failure.isRefusal()) {
                    moment.turn += 1
                    moment.settle(null, isSaved = false)
                    moment.owed = sharing
                }
                throw failure
            } finally {
                moment.sending -= 1
                publish(momentId, moment)
            }
        }

        private fun momentOf(momentId: String) = moments.getOrPut(key(momentId)) { Moment() }

        /** Ids are compared whatever their case, as the Path does. */
        private fun key(momentId: String) = momentId.lowercase()

        private fun publish(
            momentId: String,
            moment: Moment,
        ) {
            val sharing = moment.sharing.takeIf { moment.sending == 0 }
            namedNow.update { if (sharing == null) it - key(momentId) else it + (key(momentId) to sharing) }
            unsureNow.update { if (moment.isUnsure) it + key(momentId) else it - key(momentId) }
        }
    }
