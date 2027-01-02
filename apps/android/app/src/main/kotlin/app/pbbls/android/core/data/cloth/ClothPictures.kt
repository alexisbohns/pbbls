package app.pbbls.android.core.data.cloth

import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.common.cloth.ringOf
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.stones.StoneGlException
import app.pbbls.android.di.ApplicationScope
import app.pbbls.android.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "cloth"

/** Pictures held in memory. Beyond it, those nobody shows are let go. */
private const val MAX_BYTES = 24L * 1024 * 1024

/**
 * Bytes of pictures that may wait to be saved while another is drawn: a band of six, not a sand nor one of twelve.
 * Saving takes nearly twice a picture beside it, for a limit of 40 MB with the drawing's own.
 */
private const val UNSAVED_LIMIT = 4L * 1024 * 1024

/** Rest before the studio is closed. */
private const val REST_MS = 20_000L

/** Studios lost in a row before drawing is given up. */
private const val MAX_LOSSES = 3

/** Wait before a studio that did not open is asked for again: this, then twice as long each time. */
private const val FIRST_WAIT_MS = 3_000L
private const val LONGEST_WAIT_MS = 5 * 60_000L

sealed interface ClothPicture {
    data object Waiting : ClothPicture

    /** This phone cannot draw that piece, as far as it knows. */
    data object Failed : ClothPicture

    class Ready(
        val image: ImageBitmap,
    ) : ClothPicture
}

/** The cloth's pictures, faked in the tests that need one. Everything here is called, and collected, on the main thread. */
@MainThread
interface ClothPicturing {
    /** What is in memory now. Cheap enough for composition, and snapshot state: whoever reads it is told of a change. */
    fun peek(job: ClothJob): ClothPicture

    /**
     * Changes at each sign-out, and is snapshot state as [peek] is. Whoever holds on to a picture of its own drops it
     * then: it may bear the names of the account before.
     */
    val era: Int

    /**
     * The picture, wanted while it is collected. From a sign-out to the next session it is waited for, and asked for
     * once the session has started.
     */
    fun ask(job: ClothJob): Flow<ClothPicture>

    /** Where a month's stones sit, one seat for each in the order asked. Worked out off the main thread. */
    suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat>

    /**
     * Has the programs of cotton and sand built before the first picture, which on a new install waits for the driver to
     * compile them. For a page about to show a cover. Once in a process; it gives way to every picture asked for.
     */
    fun prepare()

    /** For whoever lays a band out. */
    val names: ClothNames

    /**
     * Someone signed out: drops every picture, and what is being drawn or read. Nothing is drawn until
     * [sessionStarted]. Call it before clearing the store.
     */
    fun forget()

    /** Somebody signed in. */
    fun sessionStarted()

    /** Nothing is drawn for an app nobody sees. */
    fun setPaused(paused: Boolean)

    /** The system wants memory back: the studio's, and that of the pictures nobody shows. */
    fun trimMemory()
}

/**
 * The one place that has cloth drawn, as `StonePictures` is for the stones, for the few pieces a screen has. A picture
 * comes from memory, from the device, or from the studio, which draws one at a time, the first asked first. The studio
 * closes after 20 s with nothing to draw: at rest nothing runs. The behaviour is that of iOS's `ClothPictures`.
 *
 * **Threads.** All of this class's state belongs to the main thread, [scope]'s. The studio draws on its own thread and
 * the store reads and writes on its own; both hand their results back here. [scope] has no exception handler, so
 * whatever they throw is caught here. Giving someone a new picture may run their code on the spot: state is settled
 * first, shown last.
 */
@Singleton
class ClothPictures(
    private val studios: ClothStudios,
    private val store: ClothPictureStoring,
    override val names: ClothNames,
    ring: (List<RingPebble>) -> List<ClothSeat>,
    private val scope: CoroutineScope,
    private val computing: CoroutineDispatcher,
) : ClothPicturing {
    @Inject
    constructor(
        studios: ClothStudios,
        store: ClothPictureStoring,
        names: ClothNames,
        @ApplicationScope scope: CoroutineScope,
        @DefaultDispatcher computing: CoroutineDispatcher,
    ) : this(studios, store, names, ::ringOf, scope, computing)

    private enum class Stage { READING, TO_DRAW, READY, FAILED }

    /** Of the programs built ahead: [DONE] whether they were built or could not be. */
    private enum class Preparation { UNASKED, WANTED, DONE }

    private class Entry(
        val job: ClothJob,
    ) {
        var askers = 0

        /** The first asked is the first drawn. */
        var order = 0L
        var stage = Stage.READING
        var bytes = 0L
        val shown = MutableStateFlow<ClothPicture>(ClothPicture.Waiting)
    }

    /** [era] changes when everything is forgotten; not [isOpen] from then to the next session. */
    private data class Session(
        val era: Int,
        val isOpen: Boolean,
    )

    private val rings = ClothRings(computing, ring)
    private val session = MutableStateFlow(Session(era = 0, isOpen = true))

    /** The longest unasked first. */
    private val entries = LinkedHashMap<ClothJob, Entry>()

    /** Whoever peeks reads this, and is told of every picture: a screen has only a few. */
    private var changes by mutableIntStateOf(0)

    private var painter: ClothPainting? = null
    private var isWorking = false
    private var drawing: Entry? = null
    private var preparation = Preparation.UNASKED
    private var isPaused = false

    /** Drawing was given up, until the app is launched again. */
    private var isUnable = false
    private var losses = 0
    private var failedOpenings = 0
    private var retry: Job? = null
    private var rest: Job? = null

    /** Pauses so far, to know whether work was crossed by one. */
    private var pauses = 0
    private var lastOrder = 0L

    /** The pictures waiting to be saved, in bytes. */
    private var unsaved = 0L

    override val era: Int
        get() {
            // Read for the reader to be told.
            changes
            return session.value.era
        }

    override fun peek(job: ClothJob): ClothPicture {
        // Read for the reader to be told.
        changes
        return entries[job]?.shown?.value ?: ClothPicture.Waiting
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun ask(job: ClothJob): Flow<ClothPicture> =
        session.transformLatest { now ->
            if (!now.isOpen) {
                emit(ClothPicture.Waiting)
                return@transformLatest
            }
            val entry = enter(job)
            try {
                emitAll(entry.shown)
            } finally {
                leave(entry)
            }
        }

    override suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat> = rings.seats(pebbles)

    override fun prepare() {
        if (preparation != Preparation.UNASKED || !session.value.isOpen || isUnable) return
        preparation = Preparation.WANTED
        work()
    }

    override fun forget() {
        stopWaiting()
        // It may hold the last job.
        closePainter()
        entries.clear()
        if (preparation == Preparation.WANTED) preparation = Preparation.UNASKED
        // Last: those who wait are told on the spot, and must find nothing.
        session.value = Session(era = session.value.era + 1, isOpen = false)
        changes++
    }

    override fun sessionStarted() {
        if (session.value.isOpen) return
        session.value = session.value.copy(isOpen = true)
        changes++
    }

    override fun setPaused(paused: Boolean) {
        if (paused == isPaused) return
        isPaused = paused
        stopWaiting()
        if (paused) {
            pauses++
            // Work under way ends first: `work` closes after it.
            if (!isWorking) closePainter()
        } else {
            work()
        }
    }

    override fun trimMemory() {
        if (!isWorking) closePainter()
        entries.values.removeAll { it.askers == 0 && it.stage == Stage.READY }
    }

    private fun enter(job: ClothJob): Entry {
        val known = entries[job]
        val entry = known ?: Entry(job).also { entries[job] = it }
        if (entry.askers++ == 0) entry.order = ++lastOrder
        if (known == null) read(entry) else work()
        return entry
    }

    /** One who leaves takes nothing from the others, nor from a drawing under way. */
    private fun leave(entry: Entry) {
        // Forgotten since, or asked for anew.
        if (--entry.askers > 0 || entries[entry.job] !== entry) return
        // Out, then back in as the last one unasked, if it is worth keeping.
        entries.remove(entry.job)
        if (entry.stage != Stage.TO_DRAW || entry === drawing) entries[entry.job] = entry
        trim()
    }

    private fun read(entry: Entry) {
        val era = session.value.era
        scope.launch {
            val kept =
                logged("read a kept cloth") {
                    // A dense drawing makes a long key.
                    val key = withContext(computing) { entry.job.key }
                    store.read(key)
                }
            if (era != session.value.era) return@launch
            when {
                kept != null -> receive(entry, kept)
                isUnable -> fail(entry)
                else -> {
                    entry.stage = Stage.TO_DRAW
                    if (entry.askers == 0) entries.remove(entry.job)
                }
            }
            // For this picture, or for the preparing that waited for it.
            work()
        }
    }

    private fun receive(
        entry: Entry,
        picture: Bitmap,
    ) {
        entry.bytes = picture.allocationByteCount.toLong()
        entry.stage = Stage.READY
        val ready = ClothPicture.Ready(picture.asImageBitmap())
        entry.shown.value = ready
        trim()
        changes++
    }

    private fun fail(entry: Entry) {
        entry.stage = Stage.FAILED
        entry.shown.value = ClothPicture.Failed
        changes++
    }

    /** To be called before the picture is shown: whoever sees it may sign out, and no write may begin after that. */
    private fun write(
        job: ClothJob,
        picture: Bitmap,
    ) {
        val weight = picture.allocationByteCount.toLong()
        unsaved += weight
        // On the spot up to the store, which cancels at a clearing only what had reached it. The key was made to read.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                logged("keep a cloth") { store.write(job.key, picture) }
            } finally {
                // Kept, failed or dropped by a sign-out: its memory is free again.
                unsaved -= weight
            }
            work()
            if (!isWorking && rest == null) restSoon()
        }
    }

    private fun trim() {
        var held = entries.values.sumOf { it.bytes }
        val unasked = entries.values.iterator()
        while (held > MAX_BYTES && unasked.hasNext()) {
            val entry = unasked.next()
            if (entry.askers > 0 || entry.stage != Stage.READY) continue
            unasked.remove()
            held -= entry.bytes
        }
    }

    private fun nextToDraw(): Entry? = entries.values.filter { it.stage == Stage.TO_DRAW && it.askers > 0 }.minByOrNull { it.order }

    /** Every picture asked for comes first, one still being read too: it may be to draw. */
    private fun mayPrepare() =
        preparation == Preparation.WANTED &&
            entries.values.none { it.askers > 0 && (it.stage == Stage.READING || it.stage == Stage.TO_DRAW) }

    private fun mayWork() = !isPaused && !isUnable && retry == null && (nextToDraw() != null || mayPrepare())

    /** Draws, and prepares, until there is nothing left to do. To be called whenever there may be something new. */
    private fun work() {
        if (isWorking || !mayWork()) return
        stopResting()
        // The end of a write calls again.
        if (unsaved > UNSAVED_LIMIT) return
        isWorking = true
        scope.launch {
            try {
                while (mayWork() && unsaved <= UNSAVED_LIMIT) step()
            } finally {
                isWorking = false
            }
            // It may have been opened after the pause.
            if (isPaused) closePainter() else restSoon()
        }
    }

    private suspend fun step() {
        val era = session.value.era
        val pausesBefore = pauses

        fun wasOffScreen() = isPaused || pauses != pausesBefore

        var open = painter
        if (open == null) {
            val opened = attempt { studios.open() }
            open =
                opened.getOrElse {
                    if (era == session.value.era) openingFailed(it, wasOffScreen())
                    return
                }
            painter = open
            // Opened for a session, or a screen, that is gone.
            if (era != session.value.era || isPaused) return closePainter()
            failedOpenings = 0
        }
        // Chosen once the studio is ready: whoever asked may have left since.
        val entry = nextToDraw() ?: return prepareWith(open, era, ::wasOffScreen)
        drawing = entry
        val painted =
            try {
                attempt { open.paint(entry.job) }
            } finally {
                drawing = null
            }
        if (era != session.value.era) return
        painted
            .onSuccess { picture ->
                losses = 0
                write(entry.job, picture)
                receive(entry, picture)
            }.onFailure { paintingFailed(it, entry, wasOffScreen()) }
        // Left while it was drawn, and still not drawn.
        if (entry.stage == Stage.TO_DRAW && entry.askers == 0 && entries[entry.job] === entry) entries.remove(entry.job)
    }

    private suspend fun prepareWith(
        open: ClothPainting,
        era: Int,
        wasOffScreen: () -> Boolean,
    ) {
        if (!mayPrepare()) return
        val built = attempt { open.prepare() }
        if (era != session.value.era) return
        built
            .onSuccess { preparation = Preparation.DONE }
            .onFailure { error ->
                if (error is StoneGlException && error.lost) {
                    studioLost(error, wasOffScreen())
                } else {
                    // The first picture builds them, or says why it cannot.
                    Log.w(TAG, "the cloth's programs were not built ahead", error)
                    preparation = Preparation.DONE
                }
            }
    }

    /** A lack of memory is a failure like another: a picture is only a convenience. */
    private inline fun <T> attempt(block: () -> T): Result<T> =
        try {
            runCatchingCancellable(block)
        } catch (e: OutOfMemoryError) {
            Result.failure(e)
        }

    /** A studio lost off the screen counts for nothing: the picture is still wanted, and drawn on return. */
    private fun paintingFailed(
        error: Throwable,
        entry: Entry,
        wasOffScreen: Boolean,
    ) {
        if (error is StoneGlException && error.lost) {
            studioLost(error, wasOffScreen)
        } else {
            // The job's own fault: it fails alone, and is not tried again.
            Log.e(TAG, "could not draw a cloth", error)
            fail(entry)
        }
    }

    private fun studioLost(
        error: Throwable,
        wasOffScreen: Boolean,
    ) {
        closePainter()
        if (wasOffScreen) return
        Log.w(TAG, "a studio was lost", error)
        if (++losses >= MAX_LOSSES) giveUp()
    }

    private fun openingFailed(
        error: Throwable,
        wasOffScreen: Boolean,
    ) {
        // Nothing to draw with: final.
        if (error is StoneGlException && !error.lost) {
            if (!wasOffScreen) {
                Log.e(TAG, "this phone cannot draw cloth", error)
                giveUp()
            }
            return
        }
        // The return to the app is the next try.
        if (isPaused) return
        Log.w(TAG, "could not open a studio, will try again", error)
        var wait = FIRST_WAIT_MS
        repeat(failedOpenings) { wait = minOf(wait * 2, LONGEST_WAIT_MS) }
        if (!wasOffScreen) failedOpenings++
        // The pause may be over already: it waits all the same, or it would spin.
        retry =
            scope.launch {
                delay(wait)
                retry = null
                work()
            }
    }

    private fun giveUp() {
        Log.e(TAG, "no more cloth is drawn in this launch")
        isUnable = true
        closePainter()
        // The others are still being read.
        entries.values.filter { it.stage == Stage.TO_DRAW }.forEach(::fail)
    }

    private fun stopWaiting() {
        retry?.cancel()
        retry = null
    }

    /** To wait for a picture to be saved is not to rest. */
    private fun restSoon() {
        stopResting()
        if (painter == null || nextToDraw() != null) return
        rest =
            scope.launch {
                delay(REST_MS)
                rest = null
                closePainter()
            }
    }

    private fun stopResting() {
        rest?.cancel()
        rest = null
    }

    private fun closePainter() {
        stopResting()
        val open = painter ?: return
        painter = null
        // On the spot up to the studio's thread: another may be opened right after, and must come second there.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { logged("close the studio") { open.close() } }
    }

    /** A lack of memory is caught too. */
    private suspend fun <T> logged(
        what: String,
        block: suspend () -> T,
    ): T? =
        attempt { block() }
            .onFailure { Log.w(TAG, "could not $what", it) }
            .getOrNull()
}
