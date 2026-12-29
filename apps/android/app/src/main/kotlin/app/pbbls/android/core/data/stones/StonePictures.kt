package app.pbbls.android.core.data.stones

import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneBirthFilm
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.materialOf
import app.pbbls.android.di.ApplicationScope
import app.pbbls.android.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "stones"

/** Pictures held in memory. Beyond it, those nobody shows are let go. */
private const val MAX_BYTES = 20L * 1024 * 1024

/** Rest before the studio is closed. */
private const val REST_MS = 20_000L

/** Stones that lost the studio in a row before drawing is given up. */
private const val MAX_LOST_STONES = 3

/** Studios one stone, or one matter, may lose before it is left there and the others go on. */
private const val MAX_LOSSES_EACH = 2

/** Wait before a studio that did not open is asked for again: this, then twice as long each time. */
private const val FIRST_WAIT_MS = 3_000L
private const val LONGEST_WAIT_MS = 5 * 60_000L

/** Lights and births that failed before the stones stay still, until the app comes back or someone signs out. */
private const val MAX_LIGHT_FAILURES = 3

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

/** The light over one stone, drawn again as it leans. For the main thread. */
@MainThread
interface LightSession {
    /**
     * The stone as its picture shows it, but for the light's lean, -1 to 1 each way: up and right are positive. One at a
     * time, and each must be on screen before the next is asked for: its pixels are drawn over once three others have
     * followed it. The last one lasts.
     *
     * [isMoving] trades detail for time, in the same frame: the next is asked for soon. Without it, the image is the
     * picture's own, for a light that stays.
     *
     * Throws when the light is over: it failed, or the studio was closed under it.
     */
    suspend fun draw(
        lean: Pair<Float, Float>,
        isMoving: Boolean,
    ): ImageBitmap

    fun close()
}

/** A stone being born, for whoever plays its film. For the main thread. */
@MainThread
interface BirthSession {
    val film: StoneBirthFilm

    /**
     * The image [seconds] from the first one; from the end of the film's clock on, the stone at rest. It has more room around
     * the stone than its picture. One at a time, each on screen before the next is asked for, as [LightSession.draw]'s.
     *
     * Throws when the birth is over: it failed, or the studio was closed under it.
     */
    suspend fun draw(seconds: Double): ImageBitmap

    fun close()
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

    /**
     * A light over the stone of [job], to close when it is no longer needed: the studio stays open for it. It ends by itself
     * with the studio, at a sign-out, a pause, for want of memory, or when a birth begins. Null when there is none to have now, which is no
     * error: the picture stays.
     */
    suspend fun openLight(job: StonePictureJob): LightSession?

    /**
     * The birth of the stone of [job], to close as soon as its film is over: until then the stones that are asked for wait,
     * since each would stop its film for longer than an image lasts. One at a time: it ends the lights, and none is given
     * while it lasts. Null when there is none to have now, which is no error: show the picture.
     */
    suspend fun openBirth(job: StonePictureJob): BirthSession?

    /**
     * Has ready what the birth of such a stone is drawn with. Call it as soon as the feeling is known: the studio rests, and
     * forgets it, after a while with nothing to draw.
     */
    suspend fun prepareBirth(like: StoneInputs)

    /**
     * Has matters built once every asked stone is drawn, so that their first stone comes sooner. They wait for a studio
     * opened for a stone: when every picture is kept, none is opened for them.
     */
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
            var isWriting = false

            /** Studios lost under it. */
            var losses = 0

            val shown = MutableStateFlow(pictureOf(job, this))

            /** Nothing more is to come of it. What is shown does not say so: another size may stand in for a failure. */
            val isDone = MutableStateFlow(isDone(this))

            fun set(picture: Bitmap?) {
                val image = picture?.asImageBitmap()
                bytes = picture?.allocationByteCount?.toLong() ?: 0
                ready = image?.let { StonePicture.Ready(it, exact = true) }
                standIn = image?.let { StonePicture.Ready(it, exact = false) }
            }
        }

        /** Something the studio keeps for someone, from the moment it is asked for: the studio must not rest under it, nor while it is baked. */
        private abstract inner class Loan<T : StudioLoan>(
            private val lend: suspend (StoneStudio) -> T?,
        ) {
            protected var lent: T? = null
                private set
            private var isOver = false

            /** While it lasts nothing else is drawn, lit or prepared. */
            open val isAlone get() = false

            /** False when there is nothing to have. */
            suspend fun open(): Boolean {
                val studio = studio ?: openStudio()
                if (isOver || studio == null) return false
                val result = runCatchingCancellable { lend(studio) }
                if (isOver) {
                    result.getOrNull()?.let(::giveBack)
                    return false
                }
                lent = result.onFailure(::fail).getOrNull()
                // This phone does not draw that matter: it is not asked at each lean.
                if (result.isSuccess && lent == null) lightFailures++
                return lent != null
            }

            protected suspend fun image(draw: suspend (T) -> Bitmap): ImageBitmap {
                val lent = lent
                if (isOver || lent == null) throw LoanOverException()
                val result = runCatchingCancellable { draw(lent) }
                if (isOver) throw LoanOverException()
                return result.onFailure(::fail).getOrThrow().asImageBitmap()
            }

            /** The pictures' own count of lost studios is left alone: what a loan loses says nothing of them. */
            private fun fail(error: Throwable) {
                Log.w(TAG, "a light or a birth went out", error)
                lightFailures++
                if (error is StoneGlException && error.lost) closeStudio() else close()
            }

            fun close() {
                if (isOver) return
                end()
                lent?.let(::giveBack)
                afterLoan()
            }

            /** Without giving anything back: the studio takes it along. */
            fun end() {
                isOver = true
                loans -= this
            }

            /** On the spot up to the studio's thread, as [closeStudio]. */
            private fun giveBack(lent: T) {
                scope.launch(start = CoroutineStart.UNDISPATCHED) { logged("give a stone back") { lent.close() } }
            }
        }

        private inner class Light(
            job: StonePictureJob,
        ) : Loan<StudioLight>({ it.light(job) }),
            LightSession {
            override suspend fun draw(
                lean: Pair<Float, Float>,
                isMoving: Boolean,
            ) = image { it.draw(lean, isMoving) }
        }

        private inner class Birth(
            job: StonePictureJob,
        ) : Loan<StudioBirth>({ it.birth(job) }),
            BirthSession {
            override val isAlone get() = true
            override val film get() = checkNotNull(lent) { "stones: a birth nobody was given" }.film

            override suspend fun draw(seconds: Double) = image { it.draw(seconds) }
        }

        /** Nothing is kept of it but what was built. */
        private inner class BirthPreparation(
            inputs: StoneInputs,
        ) : Loan<StudioLoan>({
                it.prepareBirth(inputs)
                Built
            })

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

        /** Too many studios were lost. Until the app comes back, or someone signs out. */
        private var hasGivenUp = false

        /** The stones, and matters to prepare, that lost a studio since something was last drawn. */
        private val lostUnder = mutableSetOf<Any>()

        /** Studios lost under each matter to prepare. */
        private val preparingLosses = mutableMapOf<StoneMaterial, Int>()
        private val loans = mutableSetOf<Loan<*>>()
        private var lightFailures = 0
        private val opening = Mutex()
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
                    combine(entry.isDone, era) { isDone, now -> isDone || now != began }.first { it }
                }
            } finally {
                leave(entry, asker)
            }
        }

        override suspend fun openLight(job: StonePictureJob): LightSession? {
            if (isABirthOn()) return null
            val light = Light(job)
            return light.takeIf { isLent(it) }
        }

        override suspend fun openBirth(job: StonePictureJob): BirthSession? {
            val others = loans.toList()
            val birth = Birth(job)
            return birth.takeIf { isLent(it) { others.forEach { other -> other.close() } } }
        }

        override suspend fun prepareBirth(like: StoneInputs) {
            if (isABirthOn()) return
            val preparation = BirthPreparation(like)
            if (isLent(preparation)) preparation.close()
        }

        /** A birth is asked for, or plays. */
        private fun isABirthOn() = loans.any { it.isAlone }

        /** Waits until the studio has it. [begin] runs once it counts, so that no stone comes in between. */
        private suspend fun isLent(
            loan: Loan<*>,
            begin: () -> Unit = {},
        ): Boolean {
            if (!canOpenStudio() || hasGivenUp || lightFailures >= MAX_LIGHT_FAILURES) return false
            loans += loan
            begin()
            rest?.cancel()
            // Not in the caller, who may leave: a studio, or a stone, that opens for nobody must still be closed.
            val opened =
                scope.async(start = CoroutineStart.UNDISPATCHED) {
                    loan.open().also {
                        if (!it) loan.end()
                        if (!it) afterLoan()
                    }
                }
            var isLent = false
            try {
                isLent = opened.await()
            } finally {
                if (!isLent) loan.close()
            }
            return isLent
        }

        override fun prepare(materials: Set<StoneMaterial>) {
            toPrepare += materials - prepared
            work()
        }

        override fun forget() {
            stopWaiting()
            closeStudio()
            toPrepare.clear()
            // One person's losses say nothing of the next one's stones.
            forgetLosses()
            val shown = entries.values.filter { it.askers.isNotEmpty() }
            entries.clear()
            for (entry in shown) {
                entries[entry.job] = entry
                entry.set(null)
                entry.stage = Stage.TO_DRAW
                entry.isPassing = true
                entry.isWriting = false
                entry.losses = 0
            }
            // Nothing of the old era is left when those who wait on it are told, which may be on the spot.
            era.value++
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
            forgetLosses()
            for (entry in entries.values.toList()) {
                if (entry.stage == Stage.FAILED && entry.losses > 0) {
                    entry.stage = Stage.TO_DRAW
                    if (entry.askers.isEmpty()) entries.remove(entry.job)
                }
                entry.losses = 0
            }
            entries.values.toList().forEach(::show)
            work()
        }

        override fun trimMemory() {
            closeStudio()
            val inUse = standingIn()
            entries.values.removeAll { it.askers.isEmpty() && it !in inUse && (it.stage == Stage.READY || it.stage == Stage.FAILED) }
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
                ?: otherSize(job)?.standIn
                ?: if (hasFailed(entry)) StonePicture.Failed else StonePicture.Waiting

        private fun hasFailed(entry: Entry?) = entry?.stage == Stage.FAILED || cannotDraw || hasGivenUp

        private fun isDone(entry: Entry) = if (entry.ready != null) !entry.isWriting else hasFailed(entry)

        /** Who stands in for a stone without its picture. The largest there is: a stone shrinks better than it grows. */
        private fun otherSize(job: StonePictureJob): Entry? =
            entries.values
                .filter { it.ready != null && it.job.face == job.face }
                .maxByOrNull { it.bytes }

        /** Those whose picture is shown for another size. */
        private fun standingIn(): Set<Entry> =
            entries.values
                .filter { it.askers.isNotEmpty() && it.ready == null }
                .mapNotNullTo(mutableSetOf()) { otherSize(it.job) }

        /** Tells those who ask what became of it. To be called after every change. */
        private fun show(entry: Entry) {
            entry.shown.value = pictureOf(entry.job, entry)
            entry.isDone.value = isDone(entry)
        }

        private fun read(entry: Entry) {
            val began = era.value
            scope.launch {
                val kept =
                    logged("read a kept picture") {
                        // A dense drawing makes a long key.
                        val key = withContext(computing) { entry.job.key }
                        // A fling crosses many rows, gone by now: none is decoded for nothing.
                        if (entry.askers.isEmpty()) null else store.read(key)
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
            entry.isWriting = true
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                logged("keep a picture") { store.write(entry.job.key, picture) }
                entry.isWriting = false
                show(entry)
            }
        }

        private fun trim() {
            var held = entries.values.sumOf { it.bytes }
            if (held <= MAX_BYTES) return
            val inUse = standingIn()
            val unasked = entries.values.iterator()
            while (held > MAX_BYTES && unasked.hasNext()) {
                val entry = unasked.next()
                if (entry.askers.isNotEmpty() || entry.ready == null || entry in inUse) continue
                unasked.remove()
                held -= entry.bytes
            }
        }

        /** Doubtful matters wait until every asked stone was looked for: one of a safer matter may turn up. */
        private fun toDraw(): List<Entry> {
            val asked = entries.values.filter { it.stage == Stage.TO_DRAW && it.askers.isNotEmpty() }
            return if (isReading()) asked.filterNot(::isDoubtful) else asked
        }

        private fun isDoubtful(entry: Entry) = studio?.doubtful.orEmpty().let { it.isNotEmpty() && materialOf(entry.job.inputs) in it }

        /** Only in a studio that is open, and once no asked stone may still need it. A build would stop a light for a second. */
        private fun nextToPrepare(): StoneMaterial? =
            studio?.takeUnless { isReading() || loans.isNotEmpty() }?.let { open -> toPrepare.minByOrNull { it in open.doubtful } }

        /** Whether an asked stone may still turn out to need the studio. */
        private fun isReading() = entries.values.any { it.stage == Stage.READING && it.askers.isNotEmpty() }

        private fun hasWork(): Boolean =
            canOpenStudio() && !hasGivenUp && !isABirthOn() && (toDraw().isNotEmpty() || nextToPrepare() != null)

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
            val asked = toDraw()
            val nearest = asked.filterNot(::isDoubtful).ifEmpty { asked }.minByOrNull { entry -> entry.askers.minOf(::distance) }
            if (nearest != null) draw(studio, nearest) else nextToPrepare()?.let { prepare(studio, it) }
        }

        /** A place that is gone cannot say where it is: it comes last. */
        private fun distance(asker: Asker): Float =
            runCatchingCancellable(asker.away).getOrNull()?.takeUnless { it.isNaN() } ?: Float.POSITIVE_INFINITY

        /** A stone and a light may both want one: the second gets the first's. */
        private suspend fun openStudio(): StoneStudio? = opening.withLock { studio ?: if (canOpenStudio()) openAnother() else null }

        private fun canOpenStudio() = !isPaused && !cannotDraw && retry == null

        private suspend fun openAnother(): StoneStudio? {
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
                    lostUnder.clear()
                    if (picture == null) {
                        fail(entry)
                    } else {
                        if (!entry.isPassing) write(entry, picture)
                        if (entry.isCurrent()) receive(entry, picture)
                    }
                }.onFailure { error ->
                    if (error is StoneGlException && error.lost) {
                        if (++entry.losses >= MAX_LOSSES_EACH) entry.stage = Stage.FAILED
                        lose(error, under = entry.job)
                        show(entry)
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
            val began = era.value
            val error = runCatchingCancellable { studio.prepare(material) }.exceptionOrNull()
            if (began != era.value) return
            if (error is StoneGlException && error.lost) {
                val losses = (preparingLosses[material] ?: 0) + 1
                preparingLosses[material] = losses
                if (losses >= MAX_LOSSES_EACH) toPrepare -= material
                lose(error, under = material)
                return
            }
            lostUnder.clear()
            if (error != null) Log.w(TAG, "could not prepare ${material.id}", error)
            toPrepare -= material
            prepared += material
        }

        private fun fail(entry: Entry) {
            entry.stage = Stage.FAILED
            show(entry)
        }

        /** The three in a row are different stones: one that loses them all says nothing of the phone. */
        private fun lose(
            error: StoneGlException,
            under: Any,
        ) {
            Log.w(TAG, "a studio was lost", error)
            closeStudio()
            lostUnder += under
            if (lostUnder.size < MAX_LOST_STONES) return
            Log.e(TAG, "$MAX_LOST_STONES stones in a row lost their studio, none is drawn until the app comes back")
            hasGivenUp = true
            entries.values.toList().forEach(::show)
        }

        /** A light or a birth is over: the stones that waited are drawn, the matters built, or the studio rests. */
        private fun afterLoan() {
            // It may have been opened after the pause.
            if (isPaused) return closeStudio()
            work()
            if (!isWorking) restSoon()
        }

        private fun restSoon() {
            if (studio == null || loans.isNotEmpty()) return
            rest?.cancel()
            rest =
                scope.launch {
                    delay(REST_MS)
                    closeStudio()
                }
        }

        /** Drawing may start again, for as many studios as the first time: only for what a person does, never for a timer. */
        private fun forgetLosses() {
            hasGivenUp = false
            lostUnder.clear()
            preparingLosses.clear()
            lightFailures = 0
        }

        private fun stopWaiting() {
            retry?.cancel()
            retry = null
        }

        private fun closeStudio() {
            rest?.cancel()
            loans.toList().forEach { it.end() }
            val open = studio ?: return
            studio = null
            // On the spot up to the studio's thread: another may be opened right after, and must come second there.
            scope.launch(start = CoroutineStart.UNDISPATCHED) { logged("close the studio") { open.close() } }
        }

        /** A lack of memory is caught too: a picture is only a convenience. */
        private suspend fun <T> logged(
            what: String,
            block: suspend () -> T,
        ): T? =
            try {
                runCatchingCancellable { block() }
                    .onFailure { Log.w(TAG, "could not $what", it) }
                    .getOrNull()
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "could not $what", e)
                null
            }
    }

/** What a preparation leaves: nothing to give back. */
private object Built : StudioLoan {
    override suspend fun close() = Unit
}

/** The light or the birth ended with its studio, or was closed. Said to whoever draws on it, never logged. */
private class LoanOverException : Exception("stones: the light or the birth is over")
