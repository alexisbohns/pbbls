package app.pbbls.android.core.data.stones

import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.di.ApplicationScope
import app.pbbls.android.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "stones"

/** Pictures held in memory. Beyond it, those nobody shows are let go. */
private const val MAX_BYTES = 20L * 1024 * 1024

/** Rest before the studio is closed. */
private const val REST_MS = 20_000L

/** Studios lost in a row before drawing is given up. */
private const val MAX_LOSSES = 3

/** Wait before a studio that did not open is asked for again: this, then twice as long each time. */
private const val FIRST_WAIT_MS = 3_000L
private const val LONGEST_WAIT_MS = 5 * 60_000L

sealed interface StonePicture {
    data object Waiting : StonePicture

    /** This phone cannot draw that stone, as far as it knows. */
    data object Failed : StonePicture

    /** Not [exact]: the same stone at another size, while its own picture is waited for. */
    class Ready(
        val image: ImageBitmap,
        val exact: Boolean,
    ) : StonePicture
}

/** The stones' pictures, faked in the tests that need one. Everything here is called, and collected, on the main thread. */
@MainThread
interface StonePicturing {
    /** What is in memory now. Cheap enough for composition. */
    fun peek(job: StonePictureJob): StonePicture

    /**
     * The picture, asked for while it is collected. [away] is how far the stone is from the middle of the screen, in
     * pixels: it is read each time a stone is chosen, and the nearest is drawn first.
     */
    fun ask(
        job: StonePictureJob,
        away: () -> Float,
    ): Flow<StonePicture>

    /** Has a picture drawn before any other. Returns when it is kept, when it failed, or when patience is over. */
    suspend fun warm(
        job: StonePictureJob,
        patienceMs: Long,
    )

    /** Has matters built once every asked stone is drawn, so that their first stone comes sooner. */
    fun prepare(materials: Set<StoneMaterial>)

    /** Someone signed out: drops every picture, and what is being drawn or read. Call it before clearing the store. */
    fun forget()

    /** Nothing is drawn for an app nobody sees. */
    fun setPaused(paused: Boolean)

    /** The system wants memory back: the studio's, and that of the pictures nobody shows. */
    fun trimMemory()
}

/**
 * The one place that has stones drawn. A picture comes from memory, from the device, or from the studio, which draws one
 * stone at a time. The studio closes when there is nothing left to draw: at rest nothing runs. The behaviour is that of
 * the web's `stone-pictures.ts`.
 *
 * **Threads.** All of this class's state belongs to the main thread, [scope]'s, because [ask]'s `away` reads the layout
 * and [peek] is called in composition: there is no lock because there is nothing to share. The studio draws on its own
 * thread and the store reads and writes on its own; both hand their results back here. [scope] has no exception handler,
 * so whatever they throw is caught here.
 *
 * On that thread, giving someone a new picture may run their code on the spot, and they may ask or leave: state is
 * settled first, shown last.
 */
@Singleton
class StonePictures
    @Inject
    constructor(
        private val studios: StoneStudios,
        private val store: StonePictureStoring,
        @ApplicationScope private val scope: CoroutineScope,
        @DefaultDispatcher private val computing: CoroutineDispatcher,
    ) : StonePicturing {
        private class Asker(
            val away: () -> Float,
        )

        private enum class Stage { READING, TO_DRAW, READY, FAILED }

        private inner class Entry(
            val job: StonePictureJob,
        ) {
            val askers = mutableSetOf<Asker>()
            var stage = Stage.READING

            /** It outlived a sign-out on screen: shown while someone looks at it, never kept. */
            var isPassing = false

            var bytes = 0L
                private set
            var ready: StonePicture.Ready? = null
                private set

            /** The same picture, for the other sizes. */
            var standIn: StonePicture.Ready? = null
                private set
            var writing: Job? = null

            val shown = MutableStateFlow(pictureOf(job, this))

            fun set(picture: Bitmap?) {
                val image = picture?.asImageBitmap()
                bytes = picture?.allocationByteCount?.toLong() ?: 0
                ready = image?.let { StonePicture.Ready(it, exact = true) }
                standIn = image?.let { StonePicture.Ready(it, exact = false) }
            }
        }

        /** The longest unasked first. */
        private val entries = LinkedHashMap<StonePictureJob, Entry>()
        private val toPrepare = LinkedHashSet<StoneMaterial>()
        private val prepared = mutableSetOf<StoneMaterial>()

        private var studio: StoneStudio? = null
        private var isWorking = false
        private var drawing: Entry? = null
        private var isPaused = false

        /** This phone has nothing to draw with. */
        private var cannotDraw = false

        /** Too many studios were lost. Until the app comes back. */
        private var hasGivenUp = false
        private var losses = 0
        private var failedOpenings = 0
        private var retry: Job? = null
        private var rest: Job? = null

        /** Changes when everything is forgotten, so that what was under way is dropped when it arrives. */
        private val era = MutableStateFlow(0)

        override fun peek(job: StonePictureJob): StonePicture = pictureOf(job, entries[job])

        override fun ask(
            job: StonePictureJob,
            away: () -> Float,
        ): Flow<StonePicture> =
            flow {
                val asker = Asker(away)
                val entry = enter(job, asker)
                try {
                    emitAll(entry.shown)
                } finally {
                    leave(entry, asker)
                }
            }

        override suspend fun warm(
            job: StonePictureJob,
            patienceMs: Long,
        ) {
            val began = era.value
            val asker = Asker { 0f }
            val entry = enter(job, asker)
            try {
                withTimeoutOrNull(patienceMs) {
                    combine(entry.shown, era) { picture, now ->
                        now != began || picture is StonePicture.Failed || (picture is StonePicture.Ready && picture.exact)
                    }.first { it }
                    entry.writing?.join()
                }
            } finally {
                leave(entry, asker)
            }
        }

        override fun prepare(materials: Set<StoneMaterial>) {
            toPrepare += materials - prepared
            work()
        }

        override fun forget() {
            era.value++
            stopWaiting()
            closeStudio()
            toPrepare.clear()
            val shown = entries.values.filter { it.askers.isNotEmpty() }
            entries.clear()
            for (entry in shown) {
                entries[entry.job] = entry
                entry.set(null)
                entry.stage = Stage.TO_DRAW
                entry.isPassing = true
            }
            shown.forEach(::show)
            work()
        }

        override fun setPaused(paused: Boolean) {
            if (paused == isPaused) return
            isPaused = paused
            stopWaiting()
            if (paused) {
                closeStudio()
                return
            }
            // Coming back is a good moment to try again.
            losses = 0
            if (hasGivenUp) {
                hasGivenUp = false
                entries.values.toList().forEach(::show)
            }
            work()
        }

        override fun trimMemory() {
            closeStudio()
            entries.values.removeAll { it.askers.isEmpty() && (it.stage == Stage.READY || it.stage == Stage.FAILED) }
        }

        private fun enter(
            job: StonePictureJob,
            asker: Asker,
        ): Entry {
            val known = entries[job]
            val entry = known ?: Entry(job).also { entries[job] = it }
            entry.askers += asker
            if (known == null) read(entry) else work()
            return entry
        }

        private fun leave(
            entry: Entry,
            asker: Asker,
        ) {
            entry.askers -= asker
            if (entry.askers.isNotEmpty() || !entry.isCurrent()) return
            // Out, then back in as the last one unasked, if it is worth keeping.
            entries.remove(entry.job)
            val isUnderWay = entry.stage == Stage.READING || entry === drawing
            if (!entry.isPassing && (isUnderWay || entry.stage != Stage.TO_DRAW)) entries[entry.job] = entry
            trim()
        }

        /** It may have been let go, and asked for anew, since. */
        private fun Entry.isCurrent() = entries[job] === this

        private fun pictureOf(
            job: StonePictureJob,
            entry: Entry?,
        ): StonePicture =
            entry?.ready
                ?: standIn(job)
                ?: if (entry?.stage == Stage.FAILED || cannotDraw || hasGivenUp) StonePicture.Failed else StonePicture.Waiting

        /** The largest there is: a stone shrinks better than it grows. */
        private fun standIn(job: StonePictureJob): StonePicture.Ready? =
            entries.values
                .filter { it.ready != null && it.job.face == job.face }
                .maxByOrNull { it.bytes }
                ?.standIn

        private fun show(entry: Entry) {
            entry.shown.value = pictureOf(entry.job, entry)
        }

        private fun read(entry: Entry) {
            val began = era.value
            scope.launch {
                val kept =
                    logged("read a kept picture") {
                        // A dense drawing makes a long key.
                        store.read(withContext(computing) { entry.job.key })
                    }
                if (began != era.value) return@launch
                entry.stage = Stage.TO_DRAW
                if (kept != null) {
                    receive(entry, kept)
                } else if (entry.askers.isEmpty()) {
                    entries.remove(entry.job)
                }
                work()
            }
        }

        private fun receive(
            entry: Entry,
            picture: Bitmap,
        ) {
            entry.set(picture)
            entry.stage = Stage.READY
            trim()
            entries.values.filter { it.job.face == entry.job.face }.forEach(::show)
        }

        /** To be called before the picture is shown: whoever sees it may sign out, and no write may begin after that. */
        private fun write(
            entry: Entry,
            picture: Bitmap,
        ) {
            // On the spot up to the store, which cancels at a clearing only what had reached it.
            entry.writing =
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    logged("keep a picture") { store.write(entry.job.key, picture) }
                }
        }

        private fun trim() {
            var held = entries.values.sumOf { it.bytes }
            val unasked = entries.values.iterator()
            while (held > MAX_BYTES && unasked.hasNext()) {
                val entry = unasked.next()
                if (entry.askers.isNotEmpty() || entry.ready == null) continue
                unasked.remove()
                held -= entry.bytes
            }
        }

        private fun toDraw() = entries.values.filter { it.stage == Stage.TO_DRAW && it.askers.isNotEmpty() }

        /** Only once no asked stone may still need the studio. */
        private fun nextToPrepare(): StoneMaterial? =
            toPrepare.firstOrNull().takeIf { entries.values.none { it.stage == Stage.READING && it.askers.isNotEmpty() } }

        private fun hasWork(): Boolean =
            !isPaused && !cannotDraw && !hasGivenUp && retry == null && (toDraw().isNotEmpty() || nextToPrepare() != null)

        /** Draws until there is nothing left to draw. To be called whenever there may be something new. */
        private fun work() {
            if (isWorking || !hasWork()) return
            isWorking = true
            rest?.cancel()
            scope.launch {
                try {
                    logged("go on drawing") { while (hasWork()) workOnce() }
                } finally {
                    isWorking = false
                }
                // It may have been opened after the pause.
                if (isPaused) closeStudio() else restSoon()
            }
        }

        private suspend fun workOnce() {
            val studio = studio ?: openStudio() ?: return
            // Someone may have paused, or left, while it opened.
            if (!hasWork()) return
            val nearest = toDraw().minByOrNull { entry -> entry.askers.minOf(::distance) }
            if (nearest != null) draw(studio, nearest) else nextToPrepare()?.let { prepare(studio, it) }
        }

        /** A place that is gone cannot say where it is: it comes last. */
        private fun distance(asker: Asker): Float =
            runCatchingCancellable(asker.away).getOrNull()?.takeUnless { it.isNaN() } ?: Float.POSITIVE_INFINITY

        private suspend fun openStudio(): StoneStudio? {
            runCatchingCancellable { studios.open() }
                .onSuccess {
                    failedOpenings = 0
                    studio = it
                }.onFailure { error ->
                    if (error is StoneGlException && !error.lost) {
                        Log.e(TAG, "this phone cannot draw stones", error)
                        cannotDraw = true
                        entries.values.toList().forEach(::show)
                    } else {
                        Log.w(TAG, "could not open a studio, will try again", error)
                        retryLater()
                    }
                }
            return studio
        }

        private fun retryLater() {
            var wait = FIRST_WAIT_MS
            repeat(failedOpenings) { wait = minOf(wait * 2, LONGEST_WAIT_MS) }
            failedOpenings++
            // Coming back tries at once.
            if (isPaused) return
            retry =
                scope.launch {
                    delay(wait)
                    retry = null
                    work()
                }
        }

        private suspend fun draw(
            studio: StoneStudio,
            entry: Entry,
        ) {
            val began = era.value
            drawing = entry
            val result =
                try {
                    runCatchingCancellable { studio.paint(entry.job) }
                } finally {
                    drawing = null
                }
            if (began != era.value) return
            result
                .onSuccess { picture ->
                    losses = 0
                    if (picture == null) {
                        fail(entry)
                    } else {
                        if (!entry.isPassing) write(entry, picture)
                        if (entry.isCurrent()) receive(entry, picture)
                    }
                }.onFailure { error ->
                    if (error is StoneGlException && error.lost) {
                        lose(error)
                    } else {
                        Log.e(TAG, "could not draw a stone", error)
                        fail(entry)
                    }
                }
            // Left while it was drawn, and still not drawn.
            if (entry.stage == Stage.TO_DRAW && entry.askers.isEmpty() && entry.isCurrent()) entries.remove(entry.job)
        }

        private suspend fun prepare(
            studio: StoneStudio,
            material: StoneMaterial,
        ) {
            val error = runCatchingCancellable { studio.prepare(material) }.exceptionOrNull()
            if (error is StoneGlException && error.lost) {
                lose(error)
                return
            }
            losses = 0
            if (error != null) Log.w(TAG, "could not prepare ${material.id}", error)
            toPrepare -= material
            prepared += material
        }

        private fun fail(entry: Entry) {
            entry.stage = Stage.FAILED
            show(entry)
        }

        private fun lose(error: StoneGlException) {
            Log.w(TAG, "a studio was lost", error)
            closeStudio()
            if (++losses < MAX_LOSSES) return
            Log.e(TAG, "$MAX_LOSSES studios were lost in a row, no stone is drawn until the app comes back")
            hasGivenUp = true
            entries.values.toList().forEach(::show)
        }

        private fun restSoon() {
            if (studio == null) return
            rest =
                scope.launch {
                    delay(REST_MS)
                    closeStudio()
                }
        }

        private fun stopWaiting() {
            retry?.cancel()
            retry = null
        }

        private fun closeStudio() {
            rest?.cancel()
            val open = studio ?: return
            studio = null
            // On the spot up to the studio's thread: another may be opened right after, and must come second there.
            scope.launch(start = CoroutineStart.UNDISPATCHED) { logged("close the studio") { open.close() } }
        }

        private suspend fun <T> logged(
            what: String,
            block: suspend () -> T,
        ): T? =
            runCatchingCancellable { block() }
                .onFailure { Log.w(TAG, "could not $what", it) }
                .getOrNull()
    }
