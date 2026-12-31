package app.pbbls.android.features.path.batch

import android.net.Uri
import app.pbbls.android.core.common.takeSafely
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.kept.KeptFields
import app.pbbls.android.features.path.kept.KeptFieldsSaver
import app.pbbls.android.features.path.kept.SaveQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "batch-model"

/**
 * Several photos at once (F6; iOS `BatchModel`), from the board to the summary: each one becomes a moment of its own, for
 * its owner alone, two at a time, and one that fails touches no other. Nothing is written on the phone: after a kill, what
 * was kept is kept and nothing resumes. The rules of `apps/web/lib/record/batch-run.ts`. Main thread only.
 *
 * Everything runs in [scope], which must outlive the page: once photos leave, they finish whatever becomes of it.
 *
 * [onAchievements] runs once, after the last photo has landed. [onLanded] runs with the latest moment kept (or the one
 * asked for) once the page is left, and again if more land after that; it is given null when a moment may be there and
 * nobody knows which. [onExit] is where the person goes, said once. [rest]: a second tap is not a tap on the page that
 * has just come.
 */
class BatchModel(
    uris: List<Uri>,
    now: OffsetDateTime,
    server: BatchServer,
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
    private val rest: Duration = 300.milliseconds,
    private val haptic: (TapHaptic) -> Unit = {},
    private val onAchievements: () -> Unit,
    private val onLanded: (String?) -> Unit,
    private val onExit: (BatchExit) -> Unit,
) {
    /** What was written on one moment, held until it is saved. */
    private inner class Text(
        photo: BatchPhoto,
        momentId: String,
        happenedAt: OffsetDateTime,
    ) {
        private val saver = KeptFieldsSaver(momentId, KeptFields("", "", happenedAt), hasMedia = { true }, send = photo::saveText)
        val queue = SaveQueue(scope, ::save)
        var fields = KeptFields("", "", happenedAt)
        var hasFailed = false
            private set

        private suspend fun save(typed: KeptFields) {
            try {
                saver.save(typed)
                hasFailed = false
            } catch (e: CancellationException) {
                // The queue is never cancelled: this is a request the client gave up, a failure like any other.
                hasFailed = true
                throw IOException(e)
            } catch (e: Exception) {
                logFailure(TAG, "the text of a photo was not saved", e)
                hasFailed = true
                throw e
            } finally {
                publishTexts()
            }
        }
    }

    private val photos: Map<String, BatchPhoto>
    private val texts = mutableMapOf<String, Text>()

    private val _state: MutableStateFlow<BatchUiState>
    val state: StateFlow<BatchUiState>
    private val ui get() = _state.value

    /** What the photo on screen had when it came: Skip goes back to it. */
    private var before = BatchTexts()

    /** The moment the way out was asked to, and where it led once the page is left. */
    private var asked: String? = null
    private var landed: BatchExit? = null
    private var isReading = false
    private var isLeft = false

    /** "Leave" was pressed, or the page is gone: no other photo starts. */
    private var isStopped = false
    private var hasCelebrated = false

    /** What the pages behind were last told of. */
    private var toldKept = 0
    private var toldUnanswered = 0
    private var pageCame: TimeMark? = null

    init {
        val taken = takeBatch(uris)
        val items = taken.photos.map { BatchItem(snapId = UUID.randomUUID().toString(), uri = it, happenedAt = now) }
        photos = items.associate { it.snapId to BatchPhoto(it.snapId, it.uri, server, scope) }
        _state = MutableStateFlow(BatchUiState(items = items, left = taken.left))
        state = _state.asStateFlow()
    }

    // ---- The board ----

    /** One photo after another, never two decoded at once. Then they are in order. */
    fun read() {
        if (ui.phase != BatchPhase.BOARD || ui.isRead || isReading) return
        isReading = true
        scope.launch {
            for (id in ui.items.map { it.snapId }) {
                if (isLeft) return@launch
                val photo = photos.getValue(id)
                photo.read(BatchPhoto.BOARD_READ_LIMIT)
                show(photo)
            }
            if (isLeft) return@launch
            _state.update { it.copy(items = oldestFirst(it.items), isRead = true) }
        }
    }

    private fun show(photo: BatchPhoto) {
        val picture = photo.picture ?: return
        _state.update { it.copy(thumbs = it.thumbs + (photo.id to picture.processed.thumb)) }
        picture.takenAt?.let { takenAt -> change(photo.id) { it.copy(happenedAt = takenAt, fromPhoto = true) } }
    }

    fun keepAll() {
        if (ui.phase != BatchPhase.BOARD || !ui.isRead || isLeft) return
        haptic(TapHaptic.ADVANCE)
        _state.update { it.copy(phase = BatchPhase.KEEPING, isSending = true) }
        scope.launch {
            send()
            // On its way out, the page stays as it is.
            if (isLeft) return@launch
            haptic(if (ui.failed == 0) TapHaptic.SUCCESS else TapHaptic.WARNING)
            nameThese(ui.items.filter { it.status == BatchStatus.KEPT })
        }
    }

    private fun change(
        id: String,
        change: (BatchItem) -> BatchItem,
    ) = _state.update { state -> state.copy(items = state.items.map { if (it.snapId == id) change(it) else it }) }

    // ---- Sending ----

    private suspend fun send() {
        isStopped = isLeft
        _state.update { it.copy(isSending = true) }
        keepBatch(
            items = ui.items,
            isStopped = { isStopped },
            keep = { keep(photos.getValue(it.snapId)) },
            // Its date may have been read meanwhile.
            onChange = { told -> change(told.snapId) { it.copy(status = told.status, momentId = told.momentId) } },
        )
        _state.update {
            it.copy(
                items = oldestFirst(it.items),
                isSending = false,
                // Nothing to ask once the last photo is in.
                question = it.question.takeUnless { question -> question == BatchQuestion.PHOTOS },
            )
        }
        if (isLeft) tellLanded()
    }

    private suspend fun keep(photo: BatchPhoto): String {
        // One that could not be read on the board gets its own date here, before anything is sent.
        if (photo.picture == null) {
            if (photo.read() == null || isStopped) throw UnreadablePhoto()
        }
        show(photo)
        return photo.keep(at = ui.items.first { it.snapId == photo.id }.happenedAt)
    }

    /** The photos and the texts that failed, together. */
    fun retry() {
        if (ui.phase != BatchPhase.SUMMARY || ui.isRetrying || ui.isLeaving || isLeft) return
        val hasPhotos = ui.failed > 0
        _state.update { it.copy(isRetrying = true, hasRetried = true, retries = it.retries + 1, isSending = hasPhotos) }
        scope.launch {
            coroutineScope {
                if (hasPhotos) launch { send() }
                launch { saveTexts() }
            }
            _state.update { it.copy(isRetrying = false) }
            if (isLeft) return@launch
            haptic(if (ui.failed == 0 && ui.unsaved == 0) TapHaptic.SUCCESS else TapHaptic.WARNING)
            if (ui.phase == BatchPhase.SUMMARY) celebrate()
        }
    }

    // ---- Naming ----

    private fun nameThese(these: List<BatchItem>) {
        if (these.isEmpty()) sumUp() else show(BatchNaming(these.map { it.snapId }, at = 0))
    }

    private fun show(next: BatchNaming) {
        val held = texts[next.id]?.fields
        before = BatchTexts(name = held?.name.orEmpty(), words = held?.description.orEmpty())
        val picture =
            photos
                .getValue(next.id)
                .picture
                ?.processed
                ?.original
        _state.update { it.copy(phase = BatchPhase.NAMING, naming = next, draft = before, picture = picture) }
        pageCame = time.markNow()
    }

    /** The end of a double tap on the page before. */
    private val isResting: Boolean get() = pageCame?.let { it.elapsedNow() < rest } ?: false

    /** Each text says which photo it was typed on: one that comes late is not the next one's. */
    fun editName(
        id: String,
        name: String,
    ) = edit(id) { it.copy(name = name.takeSafely(CaptureFlowModel.NAME_LIMIT)) }

    fun editWords(
        id: String,
        words: String,
    ) = edit(id) { it.copy(words = words.takeSafely(CaptureFlowModel.DESCRIPTION_LIMIT)) }

    private fun edit(
        id: String,
        change: (BatchTexts) -> BatchTexts,
    ) {
        if (ui.naming?.id == id) _state.update { it.copy(draft = change(it.draft)) }
    }

    fun next() {
        if (ui.naming == null || isResting) return
        haptic(TapHaptic.ADVANCE)
        validate()
        advance()
    }

    /** Leaves the photo as it came, even if leaving the screen saved a text meanwhile. */
    fun skip() {
        if (ui.naming == null || isResting) return
        haptic(TapHaptic.ADVANCE)
        _state.update { it.copy(draft = before) }
        validate()
        advance()
    }

    fun finishLater() {
        if (ui.naming == null) return
        haptic(TapHaptic.ADVANCE)
        validate()
        sumUp()
    }

    fun nameOthers() {
        if (ui.phase != BatchPhase.SUMMARY || ui.isLeaving || isLeft || isResting) return
        haptic(TapHaptic.ADVANCE)
        nameThese(ui.unnamed)
    }

    private fun advance() {
        val now = ui.naming ?: return
        if (now.at + 1 < now.ids.size) show(now.copy(at = now.at + 1)) else sumUp()
    }

    /**
     * The text on screen becomes the photo's, and is sent behind the page. The app leaving the screen does it too: it may
     * not come back.
     */
    fun validate() {
        val id = ui.naming?.id ?: return
        val text = textOf(id) ?: return
        text.fields = text.fields.copy(name = ui.draft.name, description = ui.draft.words)
        publishTexts()
        text.queue.edit(text.fields)
        text.queue.start()
    }

    private fun textOf(id: String): Text? =
        texts[id] ?: ui.items.firstOrNull { it.snapId == id }?.let { item ->
            item.momentId?.let { momentId -> Text(photos.getValue(id), momentId, item.happenedAt).also { texts[id] = it } }
        }

    private fun publishTexts() =
        _state.update { state ->
            state.copy(
                names =
                    texts
                        .mapNotNull { (id, text) ->
                            text.fields.name
                                .trim()
                                .ifEmpty { null }
                                ?.let { id to it }
                        }.toMap(),
                unsaved = texts.values.count { it.hasFailed },
            )
        }

    /**
     * Those on their way are waited for, and those that failed are sent again: all together, so that a dead network holds
     * the page for one time limit, not one each.
     */
    private suspend fun saveTexts(): Boolean {
        val saves = texts.values.mapNotNull { it.queue.start() }
        saves.forEach { it.await() }
        return ui.unsaved == 0
    }

    // ---- The end ----

    private fun sumUp() {
        _state.update { it.copy(phase = BatchPhase.SUMMARY, naming = null, draft = BatchTexts(), picture = null, hasRetried = false) }
        pageCame = time.markNow()
        celebrate()
    }

    private fun celebrate() {
        if (hasCelebrated || ui.kept == 0) return
        hasCelebrated = true
        onAchievements()
    }

    /** The most recent of those kept: the Path opens on it. */
    private val latest: String? get() = oldestFirst(ui.items).lastOrNull { it.momentId != null }?.momentId

    /** Asks before photos on their way are dropped, or a text that cannot be saved. [to] is the page of one moment. */
    fun leave(to: String? = null) {
        if (ui.isLeaving || isLeft || ui.question == BatchQuestion.PHOTOS) return
        asked = to
        _state.update { it.copy(question = BatchQuestion.PHOTOS.takeIf { ui.isSending }) }
        if (!ui.isSending) leaveOnceSaved()
    }

    /** "Leave", to the question on screen. */
    fun leaveAnyway(answered: BatchQuestion) {
        if (ui.isLeaving || isLeft) return
        isStopped = true
        _state.update { it.copy(question = null) }
        if (answered == BatchQuestion.PHOTOS) leaveOnceSaved() else leaveNow()
    }

    fun stay(answered: BatchQuestion) = _state.update { if (it.question == answered) it.copy(question = null) else it }

    private fun leaveOnceSaved() {
        _state.update { it.copy(isLeaving = true) }
        scope.launch {
            val isSaved = saveTexts()
            _state.update { it.copy(isLeaving = false) }
            when {
                isLeft -> Unit
                isSaved -> leaveNow()
                else -> _state.update { it.copy(question = BatchQuestion.TEXTS) }
            }
        }
    }

    private fun leaveNow() {
        val exit = asked?.let(BatchExit::Moment) ?: BatchExit.Path(latest)
        landed = exit
        close()
        onExit(exit)
    }

    /**
     * The page is gone, whatever took it: the text on screen is saved, no other photo starts, those under way finish on
     * their own, and what was uploaded for nothing goes.
     */
    fun close() {
        if (isLeft) return
        validate()
        isLeft = true
        isStopped = true
        photos.values.forEach { it.leave() }
        tellLanded()
    }

    /**
     * The pages behind read again: on leaving, then once more if a photo landed after that. A save nobody answered for may
     * have landed too.
     */
    private fun tellLanded() {
        // Before they read: their own check would take the news.
        if (!ui.isSending) celebrate()
        val unanswered = ui.items.count { it.status != BatchStatus.KEPT && photos.getValue(it.snapId).mayBeUsed }
        if (ui.kept <= toldKept && unanswered <= toldUnanswered) return
        toldKept = ui.kept
        toldUnanswered = unanswered
        onLanded((landed as? BatchExit.Moment)?.momentId ?: latest)
    }
}
