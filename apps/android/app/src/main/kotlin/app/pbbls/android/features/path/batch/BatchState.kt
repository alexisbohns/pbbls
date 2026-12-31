package app.pbbls.android.features.path.batch

import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import app.pbbls.android.core.data.logFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

// Several photos at once (F6): what is taken, in which order it is shown, and how it is kept. The rules of
// `apps/web/lib/record/batch.ts` and of iOS `BatchRules`.

private const val TAG = "batch"

/** The system's picker stops at the same number by itself. */
const val BATCH_MAX = 20

/** Photos sent at the same time. */
const val BATCH_AT_ONCE = 2

enum class BatchStatus { WAITING, SENDING, KEPT, FAILED }

/** One photo of a batch, and the moment it becomes. */
@Immutable
data class BatchItem(
    /** Made once: every attempt sends the same one, so a retry can never make a second moment. */
    val snapId: String,
    val uri: Uri,
    val happenedAt: OffsetDateTime,
    /** False when the photo has no date: it is dated now. */
    val fromPhoto: Boolean = false,
    val status: BatchStatus = BatchStatus.WAITING,
    val momentId: String? = null,
)

@Immutable
data class BatchDay(
    val day: LocalDate,
    val items: List<BatchItem>,
)

/** Nothing goes back to the board once a photo may be kept. */
enum class BatchPhase { BOARD, KEEPING, NAMING, SUMMARY }

/** What leaving would lose. */
enum class BatchQuestion { PHOTOS, TEXTS }

/** Where the person goes from here. */
sealed interface BatchExit {
    /** On the most recent of those kept; null when none was. */
    data class Path(
        val momentId: String?,
    ) : BatchExit

    data class Moment(
        val momentId: String,
    ) : BatchExit
}

@Immutable
data class BatchTexts(
    val name: String = "",
    val words: String = "",
)

/** The photos being named, and which one is on screen. */
@Immutable
data class BatchNaming(
    val ids: List<String>,
    val at: Int,
) {
    val id: String get() = ids[at]
}

@Immutable
data class BatchUiState(
    val phase: BatchPhase = BatchPhase.BOARD,
    /** Oldest first, once they are read. */
    val items: List<BatchItem> = emptyList(),
    /** Picked past the limit, and not taken. */
    val left: Int = 0,
    /** Every photo was read, or given up on: they can be kept. */
    val isRead: Boolean = false,
    /** Small JPEGs, by photo. */
    val thumbs: Map<String, ByteArray> = emptyMap(),
    val naming: BatchNaming? = null,
    /** What the fields of the photo being named hold. */
    val draft: BatchTexts = BatchTexts(),
    /** The photo being named, as it was sent: the others are only [thumbs]. */
    val picture: ByteArray? = null,
    /** Photos are on their way. */
    val isSending: Boolean = false,
    val isRetrying: Boolean = false,
    /** The summary on screen has tried again: what came of it is said. */
    val hasRetried: Boolean = false,
    /** How many times it did: one that fails like the last is said again. */
    val retries: Int = 0,
    val question: BatchQuestion? = null,
    /** On the way out: the texts are being saved. */
    val isLeaving: Boolean = false,
    /** What the person wrote, saved or not, by photo; a photo without a name is not there. */
    val names: Map<String, String> = emptyMap(),
    /** Moments whose last text could not be saved. */
    val unsaved: Int = 0,
) {
    val kept: Int get() = items.count { it.status == BatchStatus.KEPT }

    /** A photo being tried again still counts as failed. */
    val failed: Int get() = items.size - kept

    val unnamed: List<BatchItem> get() = items.filter { it.status == BatchStatus.KEPT && it.snapId !in names }
}

data class TakenPhotos<T>(
    val photos: List<T>,
    /** Picked past the limit, and not taken. */
    val left: Int,
)

fun <T> takeBatch(picked: List<T>) = TakenPhotos(picked.take(BATCH_MAX), left = (picked.size - BATCH_MAX).coerceAtLeast(0))

/** Photos of the same instant keep the order they were picked in. */
fun oldestFirst(items: List<BatchItem>): List<BatchItem> = items.sortedBy { it.happenedAt.toInstant() }

/** By day where the phone is, oldest first. */
fun byDay(
    items: List<BatchItem>,
    zone: ZoneId,
): List<BatchDay> =
    oldestFirst(items)
        .groupBy { it.happenedAt.atZoneSameInstant(zone).toLocalDate() }
        .map { (day, of) -> BatchDay(day, of) }

/** The count TalkBack hears: about four times in a batch, not at each photo. */
fun announcedKept(
    kept: Int,
    total: Int,
): Int {
    if (kept >= total) return kept
    val step = (total + 3) / 4
    return kept / step * step
}

/**
 * Keeps each photo that is not kept yet, [atOnce] at a time; one that fails touches no other. [keep] answers the moment's
 * id, and [onChange] is told of the photo as it leaves and as it lands. Once [isStopped], no other photo starts and those
 * under way finish. Throws only a cancellation of the run itself: one that comes out of [keep] alone is a request the client
 * gave up, and a failure like any other. Main thread only.
 */
suspend fun keepBatch(
    items: List<BatchItem>,
    atOnce: Int = BATCH_AT_ONCE,
    isStopped: () -> Boolean = { false },
    keep: suspend (BatchItem) -> String,
    onChange: (BatchItem) -> Unit,
) = coroutineScope {
    val waiting = ArrayDeque(items.filter { it.status != BatchStatus.KEPT })
    repeat(atOnce) {
        launch {
            while (!isStopped()) {
                val item = waiting.removeFirstOrNull() ?: break
                onChange(item.copy(status = BatchStatus.SENDING))
                onChange(keptOrFailed(item, keep))
            }
        }
    }
}

private suspend fun keptOrFailed(
    item: BatchItem,
    keep: suspend (BatchItem) -> String,
): BatchItem =
    try {
        item.copy(status = BatchStatus.KEPT, momentId = keep(item))
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        logFailure(TAG, "a request for a photo of a batch was given up", e, Log.WARN)
        item.copy(status = BatchStatus.FAILED)
    } catch (e: Exception) {
        logFailure(TAG, "keeping a photo of a batch failed", e)
        item.copy(status = BatchStatus.FAILED)
    }
