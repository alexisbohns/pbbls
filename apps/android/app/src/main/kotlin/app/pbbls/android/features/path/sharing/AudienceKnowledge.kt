package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Who sees each moment, as far as this phone can say it: one answer for every screen that names an audience (the opened
 * moment, the end of the Complete flow, the sheet, the kept page). A label never says fewer people than the truth, so:
 * - while a share has no answer yet, or when its answer was lost, nobody is named;
 * - a share that landed is what was saved, whatever the next read does;
 * - a read counts only if it left after the last share that may have changed something, and after every read already
 *   counted.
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
        }

        private val moments = mutableMapOf<String, Moment>()

        private val namedNow = MutableStateFlow<Map<String, MomentSharing>>(emptyMap())

        /** Moves when who can be named does; [of] reads it. Nothing is said of a moment that is not in it. */
        val named: StateFlow<Map<String, MomentSharing>> = namedNow.asStateFlow()

        fun of(momentId: String): MomentSharing? = named.value[key(momentId)]

        /** Reads [momentId] with [load]. What it holds of the audience is in [named] afterwards, if it counts. */
        suspend fun read(
            momentId: String,
            load: suspend () -> MomentDetail,
        ): MomentDetail {
            val moment = momentOf(momentId)
            val number = ++moment.readsBegun
            val turn = moment.turn
            val detail = load()
            if (turn == moment.turn && number > moment.lastReadCounted) {
                moment.lastReadCounted = number
                moment.sharing = detail.sharing
                publish(momentId, moment)
            }
            return detail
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
                moment.sharing = sharing
            } catch (failure: Throwable) {
                if (!failure.isRefusal()) {
                    moment.turn += 1
                    moment.sharing = null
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
        }
    }
