package app.pbbls.android.testing

import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleGlyph
import java.time.Instant
import java.time.OffsetDateTime

class FakeMomentReadService(
    var path: List<PathMoment> = emptyList(),
    var moments: Map<String, MomentDetail> = emptyMap(),
    var withSoul: List<MomentDetail> = emptyList(),
    var inCollection: List<MomentDetail> = emptyList(),
    var glyph: PebbleGlyph? = null,
) : MomentReadServicing {
    var loadPathCount = 0
        private set
    val loadedMomentIds = mutableListOf<String>()
    val resolvedGlyphFor = mutableListOf<String>()
    private val armed = ArmedFailure()

    var failNext: Exception?
        get() = armed.next
        set(value) {
            armed.next = value
        }

    /** Fails every `loadPath` while set, whatever else is armed: the first-pebble read is not `loadMoment`. */
    var failPath: Exception? = null

    /** Parks `loadPath` until completed, to prove a slow read holds nothing up. */
    var pathGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun loadPath(): List<PathMoment> {
        loadPathCount += 1
        pathGate?.await()
        failPath?.let { throw it }
        armed.fire()
        return path
    }

    /** The ranges `loadPathBetween` was asked for, in order. */
    val ranges = mutableListOf<Pair<Instant, Instant>>()

    /** Fails every `loadPathBetween` while set. */
    var failRange: Exception? = null

    /** Parks `loadPathBetween` until completed. */
    var rangeGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun loadPathBetween(
        start: Instant,
        end: Instant,
    ): List<PathMoment> {
        ranges += start to end
        rangeGate?.await()
        failRange?.let { throw it }
        return path
    }

    /** Parks `loadMoment` until completed, to prove what waits for its answer. */
    var momentGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Fails every `loadMoment` while set: no answer, unlike a moment that is not there. */
    var failMoment: Exception? = null

    override suspend fun loadMoment(momentId: String): MomentDetail {
        loadedMomentIds += momentId
        momentGate?.await()
        failMoment?.let { throw it }
        armed.fire()
        return moments[momentId] ?: throw NoSuchElementException(momentId)
    }

    override suspend fun loadMomentsWithSoul(soulId: String): List<MomentDetail> {
        armed.fire()
        return withSoul
    }

    override suspend fun loadMomentsInCollection(collectionId: String): List<MomentDetail> {
        armed.fire()
        return inCollection
    }

    /** The moment each photo or voice id is on, for the look-ups that ask before a file goes or a save is sent again. */
    val momentOfMedia = mutableMapOf<String, String>()
    var named: List<MomentDetail> = emptyList()

    /** Fails every look-up while set. */
    var failLookups: Exception? = null

    override suspend fun momentIdOfSnap(snapId: String): String? {
        failLookups?.let { throw it }
        return momentOfMedia[snapId]
    }

    override suspend fun momentIdOfVoice(voiceId: String): String? {
        failLookups?.let { throw it }
        return momentOfMedia[voiceId]
    }

    override suspend fun momentsNamed(
        name: String,
        happenedAt: OffsetDateTime,
    ): List<MomentDetail> {
        failLookups?.let { throw it }
        return named
    }

    override suspend fun resolveGlyph(pebbleId: String): PebbleGlyph? {
        resolvedGlyphFor += pebbleId
        armed.fire()
        return glyph
    }
}
