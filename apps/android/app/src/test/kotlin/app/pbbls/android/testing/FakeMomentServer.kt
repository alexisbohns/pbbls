package app.pbbls.android.testing

import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.WholeSecondTimestampSerializer
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException
import java.time.OffsetDateTime
import kotlin.coroutines.cancellation.CancellationException

/**
 * `save_moment` and the reads around it, with the real primary keys: a photo or a voice id is written once, an unknown
 * moment id is refused, and any answer can be lost after its write landed.
 */
class FakeMomentServer :
    MomentWriteServicing by FakeMomentWriteService(),
    MomentReadServicing by FakeMomentReadService() {
    sealed interface Fault {
        data object LostAnswer : Fault

        data object NeverArrived : Fault

        /** The client gave the request up, with a cancellation that is not the caller's. */
        data object Dropped : Fault

        data class Refused(
            val slug: String,
        ) : Fault
    }

    /** Oldest first. */
    val moments = mutableListOf<MomentDetail>()
    val saves = mutableListOf<MomentSavePayload>()
    val lookups = mutableListOf<String>()

    /** One per save, in order; an empty queue answers. */
    val faults = ArrayDeque<Fault?>()
    var readsFail = false

    /** How many of the next reads of a moment fail, before they work again. */
    var failingReads = 0

    /** Holds every save in flight until completed. */
    var gate: CompletableDeferred<Unit>? = null
    private var made = 0

    /** Puts a moment there that no save of the test made, newer than those before it. */
    fun add(moment: MomentDetail): String {
        made += 1
        moments += moment.copy(id = "moment-$made", createdAt = CREATED.plusSeconds(made.toLong()))
        return moments.last().id
    }

    override suspend fun saveMoment(payload: MomentSavePayload): String {
        saves += payload
        gate?.await()
        val fault = faults.removeFirstOrNull()
        if (fault is Fault.Refused) throw postgrestException(fault.slug)
        if (fault is Fault.NeverArrived) throw IOException("offline")
        if (fault is Fault.Dropped) throw CancellationException("dropped")
        val id = write(payload)
        if (fault is Fault.LostAnswer) throw IOException("the answer was lost")
        return id
    }

    private fun write(payload: MomentSavePayload): String {
        val others = moments.filter { it.id != payload.id }
        val snapIds = payload.snaps.orEmpty().map { it.id }
        if (others.any { row -> row.snaps.any { it.id in snapIds } || (payload.voice != null && row.voice?.id == payload.voice?.id) }) {
            throw duplicateKey()
        }
        val snaps = payload.snaps?.map { MomentSnap(it.id, it.storagePath, it.sortOrder) }
        val voice = payload.voice?.let { VoiceNote(it.id, it.storagePath, it.durationMs) }
        val id =
            payload.id ?: return add(
                MomentDetail(
                    id = "",
                    name = payload.name?.trim()?.ifEmpty { null },
                    description = payload.description?.ifEmpty { null },
                    happenedAt = payload.happenedAt ?: CREATED,
                    createdAt = CREATED,
                    snaps = snaps.orEmpty(),
                    voice = voice,
                    audience = MomentAudience.SECRET.wire,
                    souls = emptyList(),
                ),
            )
        val index = moments.indexOfFirst { it.id == id }
        if (index < 0) throw postgrestException("moment_not_found", "P0002")
        val row = moments[index]
        val updated =
            row.copy(
                name = payload.name?.let { it.trim().ifEmpty { null } } ?: row.name.takeIf { payload.name == null },
                description = if (payload.description == null) row.description else payload.description?.ifEmpty { null },
                happenedAt = payload.happenedAt ?: row.happenedAt,
                snaps = snaps ?: row.snaps,
                voice = if (payload.removeVoice == true) null else voice ?: row.voice,
            )
        if (updated.name == null && updated.snaps.isEmpty() && updated.voice == null) throw postgrestException("moment_empty")
        moments[index] = updated
        return id
    }

    /** What happens as a moment is being looked for. */
    var onLookup: () -> Unit = {}

    private fun read(lookup: String) {
        lookups += lookup
        onLookup()
        // As supabase-kt words it: what is looked for is in the URL.
        if (readsFail) throw IOException("HTTP request to https://fake.supabase.test/?$lookup failed")
    }

    /** Every audience asked for, landed or not. */
    val audiences = mutableListOf<MomentSharing>()

    /** One per audience, as [faults]. */
    val audienceFaults = ArrayDeque<Fault?>()
    var audienceGate: CompletableDeferred<Unit>? = null

    override suspend fun setAudience(
        momentId: String,
        sharing: MomentSharing,
    ) {
        audiences += sharing
        audienceGate?.await()
        val fault = audienceFaults.removeFirstOrNull()
        if (fault is Fault.Refused) throw postgrestException(fault.slug)
        if (fault is Fault.NeverArrived) throw IOException("offline")
        change(momentId) { it.withSharing(sharing) }
        if (fault is Fault.LostAnswer) throw IOException("the answer was lost")
    }

    /** What another device does to the moment. */
    fun change(
        momentId: String,
        to: (MomentDetail) -> MomentDetail,
    ) {
        val index = moments.indexOfFirst { it.id == momentId }
        if (index < 0) throw postgrestException("moment_not_found", "P0002")
        moments[index] = to(moments[index])
    }

    /** Holds a read once it has seen the moment, so that something may cross it. */
    var readGate: CompletableDeferred<Unit>? = null

    override suspend fun loadMoment(momentId: String): MomentDetail {
        val seen = moments.firstOrNull { it.id == momentId }
        readGate?.await()
        if (failingReads > 0) {
            failingReads -= 1
            throw IOException("offline")
        }
        if (seen != null && !readsFail) return seen
        if (readsFail) throw IOException("offline")
        return moments.first { it.id == momentId }
    }

    override suspend fun momentIdOfSnap(snapId: String): String? {
        read("snap $snapId")
        return moments.firstOrNull { row -> row.snaps.any { it.id == snapId } }?.id
    }

    override suspend fun momentIdOfVoice(voiceId: String): String? {
        read("voice $voiceId")
        return moments.firstOrNull { it.voice?.id == voiceId }?.id
    }

    override suspend fun momentsNamed(
        name: String,
        happenedAt: OffsetDateTime,
    ): List<MomentDetail> {
        read("name $name")
        val second = WholeSecondTimestampSerializer.encode(happenedAt)
        return moments.reversed().filter { it.name == name && WholeSecondTimestampSerializer.encode(it.happenedAt) == second }
    }

    companion object {
        private val CREATED: OffsetDateTime = OffsetDateTime.parse("2026-12-31T09:00:00Z")

        fun duplicateKey() = postgrestException("duplicate key value violates unique constraint \"snaps_pkey\"", "23505")
    }
}
