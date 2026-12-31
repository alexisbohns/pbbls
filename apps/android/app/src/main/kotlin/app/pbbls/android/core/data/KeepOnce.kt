package app.pbbls.android.core.data

import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.UnansweredSave.Part
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.WholeSecondTimestampSerializer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "keep-once"

private val MOMENT_EMPTY = DataError.Conflict("moment_empty")

/**
 * What a save that got no answer sent, as much of it as finds the moment it may have made and tells what was changed on
 * this phone since. [happenedAt] is as it was sent: whole seconds, UTC. Serializable, so a form can hold it through a
 * process death.
 *
 * [momentId] is that moment once a look-up has found it, and then the only thing that finds it. [changed] is what the
 * attempts since sent otherwise than this one: any of them may be what is there, so those parts are always sent again.
 * [isKnown] is false when an attempt nothing remembers made the moment: then nothing here says what it holds. A slot
 * that names a moment without saying so is one written before [changed] was kept, and counts as that.
 */
@Serializable
data class UnansweredSave(
    val snapId: String?,
    val voiceId: String?,
    val name: String?,
    val description: String?,
    val happenedAt: String,
    val momentId: String? = null,
    val changed: Set<Part> = emptySet(),
    val isKnown: Boolean = momentId == null,
) {
    @Serializable
    enum class Part { PHOTO, VOICE, NAME, WORDS, DATE }

    /** The parts [other] says otherwise. */
    fun differences(other: UnansweredSave): Set<Part> =
        buildSet {
            if (snapId != other.snapId) add(Part.PHOTO)
            if (voiceId != other.voiceId) add(Part.VOICE)
            // The server trims the name, and stores a blank as none.
            if (name.orEmpty().trim() != other.name.orEmpty().trim()) add(Part.NAME)
            if (description.orEmpty() != other.description.orEmpty()) add(Part.WORDS)
            if (happenedAt != other.happenedAt) add(Part.DATE)
        }
}

/** Nobody could tell whether the moment is there, so nothing more was sent. Never a refusal, whatever [cause] says. */
class SaveUnchecked(
    cause: Throwable,
) : Exception(cause)

/** Another payload's save is running: this one was not sent, so its words must not be taken for saved. */
class StillSaving : Exception("another save of this moment is running")

/**
 * Keeps one new moment once, whatever the network does (F5, iOS `KeepOnce`). `save_moment` takes no new id from the
 * phone, so a save whose answer was lost is remembered, and the next one first looks for the moment it may have made:
 * by its photo's id, else its voice's, else by exactly what it wrote ([lostMoment]). Not found, the save is an ordinary
 * one; if the look-up fails, nothing is sent ([SaveUnchecked]). A photo or voice id that is taken
 * ([DataError.Duplicate]) leads to its moment the same way.
 *
 * A save onto the moment found sends only what was changed on this phone since the attempt, a clear included. What was
 * added or changed on another device is neither removed nor overwritten, unless the same thing was changed here too.
 * When nothing remembers the attempt, what this form shows is sent, and nothing is removed or cleared.
 *
 * One instance per moment being written: what it remembers belongs to that moment, and would send the next one's photo
 * and words over it. A payload that carries an id is the same moment however often it is sent, and goes straight through.
 *
 * Never two saves at once. While one is running, the same payload again (a second tap) sends nothing and gets its
 * answer; any other one throws [StillSaving].
 *
 * [unanswered] is what an earlier process remembered, and [onUnanswered] is told each time it changes: before a save is
 * sent, once its moment is found, and null when a save is answered. A form that writes it down at once can be killed at
 * any point of a save, and still finds the moment.
 *
 * **Limits, the same on iOS:**
 * - If a save never reached the server, and a bare moment with the same name, the same second and the same words exists
 *   already (nothing added, nobody noted, still at Me), the retry reuses that moment instead of making its twin. Nothing
 *   the server answers tells the two apart. Kept on purpose.
 * - A lost save that lands after the look-up said "not found" makes two moments, unless its photo or its voice gives it
 *   away. The same race exists for a discarded file: read as unused and deleted, then named by a save that lands late
 *   ([discardUnused]).
 * - Until its id is known, a moment is known only by what the attempt sent. If its photo or voice was replaced on another
 *   device, or the moment deleted, nothing is found and Keep makes a new one. So does a moment sent with a name alone
 *   that was changed elsewhere in any way [lostMoment] compares: its name, words or date, a photo, a voice, a pebble,
 *   people, or who sees it. A looser match could take another, older moment for it.
 *
 * Main thread only.
 */
class KeepOnce(
    private val writes: MomentWriteServicing,
    private val reads: MomentReadServicing,
    unanswered: UnansweredSave? = null,
    private val onUnanswered: (UnansweredSave?) -> Unit = {},
) {
    private class InFlight(
        val payload: MomentSavePayload,
        val answer: CompletableDeferred<Result<String>> = CompletableDeferred(),
    )

    /** The save to look for before the next one: sent with no answer yet, or none that came. */
    private var lost: UnansweredSave? = unanswered
    private var inFlight: InFlight? = null

    /** `save_moment`, once per moment; the moment's id. Throws what the write threw, [SaveUnchecked] or [StillSaving]. */
    suspend fun save(payload: MomentSavePayload): String {
        if (payload.id != null) return writes.saveMoment(payload)
        inFlight?.let { running ->
            if (running.payload != payload) throw StillSaving()
            return running.answer.await().getOrThrow()
        }
        val mine = InFlight(payload)
        inFlight = mine
        val result = runCatching { saveNew(payload) }
        // Before the answer is given, so whoever waits for it can save again.
        inFlight = null
        val error = result.exceptionOrNull()
        // Whoever waits was not cancelled itself, and nobody knows whether this one landed.
        mine.answer.complete(if (error is CancellationException) Result.failure(SaveUnchecked(error)) else result)
        return result.getOrThrow()
    }

    private suspend fun saveNew(payload: MomentSavePayload): String {
        val before = lost
        before?.let { if (it.momentId != null) it else checked { find(it) } }?.let { return saveOnto(it, payload) }
        val mine = payload.attempt()
        // The older attempt was looked for in vain, but may still land: what this one says otherwise is not forgotten.
        val attempt = before?.let { mine.copy(changed = it.changed + it.differences(mine), isKnown = it.isKnown) } ?: mine
        remember(attempt)
        return try {
            writes.saveMoment(payload).also { remember(null) }
        } catch (e: Throwable) {
            when {
                // Refused, so another attempt holds the photo or the voice: the one before, or one nothing remembers.
                e !is CancellationException && e.toDataError() == DataError.Duplicate -> {
                    val holder = if (before?.sharesMediaWith(mine) == true) attempt else mine.copy(isKnown = false)
                    remember(holder)
                    checked { findByMedia(holder) }?.let { return saveOnto(it, payload) }
                    remember(null)
                }
                e.isRefusal() -> remember(null)
            }
            throw e
        }
    }

    /** Sends [payload] onto the moment [found] names, as much of it as was changed here since that attempt. */
    private suspend fun saveOnto(
        found: UnansweredSave,
        payload: MomentSavePayload,
    ): String {
        val momentId = requireNotNull(found.momentId)
        // Before it is sent, as for any save: after a kill, this attempt may be what is there.
        val sent = found.copy(changed = found.changed + found.differences(payload.attempt()))
        remember(sent)
        val update = if (sent.isKnown) payload.only(sent.changed, momentId) else payload.unremembered(sent.changed, momentId)
        return try {
            send(update, payload).also { remember(null) }
        } catch (e: Throwable) {
            when {
                e is CancellationException || !e.isRefusal() -> Unit
                // Deleted meanwhile: nothing left to double.
                e.toDataError() == DataError.NotFound -> remember(null)
                // Refused: it put nothing there.
                else -> remember(found)
            }
            throw e
        }
    }

    /**
     * A moment needs a name, a photo or a voice. Its name taken off elsewhere and its photo here would leave none, and a
     * refusal at every try, though the form shows a name. There is no name left to overwrite, so that one is sent.
     */
    private suspend fun send(
        update: MomentSavePayload,
        form: MomentSavePayload,
    ): String =
        try {
            writes.saveMoment(update)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.toDataError() != MOMENT_EMPTY || update.name != null || form.name.isNullOrBlank()) throw e
            Log.i(TAG, "nothing would be left on the moment; its name is sent again")
            writes.saveMoment(update.copy(name = form.name))
        }

    /** [parts] of the form and nothing else: `save_moment` leaves alone every key it is not sent, and `""` or `[]` clears. */
    private fun MomentSavePayload.only(
        parts: Set<Part>,
        momentId: String,
    ) = MomentSavePayload(
        id = momentId,
        name = name.orEmpty().takeIf { Part.NAME in parts },
        description = description.orEmpty().takeIf { Part.WORDS in parts },
        happenedAt = happenedAt.takeIf { Part.DATE in parts },
        snaps = snaps.orEmpty().takeIf { Part.PHOTO in parts },
        voice = voice.takeIf { Part.VOICE in parts },
        removeVoice = true.takeIf { Part.VOICE in parts && voice == null },
    )

    /**
     * What the form shows, over an attempt nothing remembers, and the clears made since. A photo replaces the whole set and
     * a voice the other one, so each goes only where there is none, unless it was [changed] here since.
     */
    private suspend fun MomentSavePayload.unremembered(
        changed: Set<Part>,
        momentId: String,
    ): MomentSavePayload {
        val asks = (Part.PHOTO !in changed && !snaps.isNullOrEmpty()) || (Part.VOICE !in changed && voice != null)
        val there = if (asks) checked { reads.loadMoment(momentId) } else null
        val shown =
            buildSet {
                if (!name.isNullOrBlank()) add(Part.NAME)
                if (!description.isNullOrBlank()) add(Part.WORDS)
                if (happenedAt != null) add(Part.DATE)
                if (!snaps.isNullOrEmpty() && there?.snaps?.isEmpty() == true) add(Part.PHOTO)
                if (voice != null && there != null && there.voice == null) add(Part.VOICE)
            }
        return only(changed + shown, momentId)
    }

    private fun remember(save: UnansweredSave?) {
        if (save == lost) return
        lost = save
        onUnanswered(save)
    }

    // ---- Finding it ----

    private suspend fun <T> checked(read: suspend () -> T): T =
        runCatchingCancellable { read() }.getOrElse {
            Log.e(TAG, "looking for a kept moment failed; nothing sent", it)
            throw SaveUnchecked(it)
        }

    /** [save] with the id of its moment, or null when it made none. */
    private suspend fun find(save: UnansweredSave): UnansweredSave? {
        if (save.snapId != null || save.voiceId != null) return findByMedia(save)
        val name = save.name?.trim()?.ifEmpty { null } ?: return null
        if (save.happenedAt.isEmpty()) return null
        val rows = reads.momentsNamed(name, WholeSecondTimestampSerializer.parse(save.happenedAt))
        // The row is this attempt to the letter, whatever the ones before it said.
        return lostMoment(save, rows)?.let { save.copy(momentId = it, changed = emptySet(), isKnown = true) }
    }

    private suspend fun findByMedia(save: UnansweredSave): UnansweredSave? =
        (save.snapId?.let { reads.momentIdOfSnap(it) } ?: save.voiceId?.let { reads.momentIdOfVoice(it) })
            ?.let { save.copy(momentId = it) }

    private fun UnansweredSave.sharesMediaWith(other: UnansweredSave) =
        (snapId != null && snapId == other.snapId) || (voiceId != null && voiceId == other.voiceId)

    private fun MomentSavePayload.attempt() =
        UnansweredSave(
            snapId = snaps?.firstOrNull()?.id,
            voiceId = voice?.id,
            name = name,
            description = description,
            happenedAt = happenedAt?.let(WholeSecondTimestampSerializer::encode).orEmpty(),
        )
}

/**
 * The moment a lost save with neither a photo nor a voice made, and no other: exactly what that save writes, untouched
 * since. Two moments can share a name and a minute, and new words must never land on the older one, or show to whoever
 * sees it. What a row does not say counts against it. Several: the newest. Pure.
 */
fun lostMoment(
    save: UnansweredSave,
    among: List<MomentDetail>,
): String? {
    val name = save.name?.trim()?.ifEmpty { null } ?: return null
    return among
        .filter { row ->
            row.name?.trim() == name &&
                WholeSecondTimestampSerializer.encode(row.happenedAt) == save.happenedAt &&
                row.description.orEmpty() == save.description.orEmpty() &&
                row.snaps.isEmpty() &&
                row.voice == null &&
                row.pebble == null &&
                row.souls?.isEmpty() == true &&
                row.sharing?.level == MomentAudience.SECRET
        }.maxByOrNull { it.createdAt.toInstant() }
        ?.id
}

/** What became of an uploaded photo or voice the form no longer wants. */
enum class Discarded {
    REMOVED,

    /** A moment holds it: its save landed, whatever the phone was told. */
    IN_USE,

    /** The read or the removal failed. The files stay, for the orphan sweep. */
    UNKNOWN,
}

/**
 * Deletes an upload only once a read shows no row uses it (F5). [owner] is the moment that holds it, null for none, and
 * must throw when it cannot tell; [deleteFiles] throws when it fails. This never throws, but lets cancellation through.
 */
suspend fun discardUnused(
    owner: suspend () -> String?,
    deleteFiles: suspend () -> Unit,
): Discarded =
    runCatchingCancellable {
        if (owner() != null) {
            Log.i(TAG, "discard: a moment uses these files, kept")
            Discarded.IN_USE
        } else {
            deleteFiles()
            Discarded.REMOVED
        }
    }.getOrElse {
        Log.e(TAG, "discard failed, the files stay", it)
        Discarded.UNKNOWN
    }
