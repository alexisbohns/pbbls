package app.pbbls.android.features.path.batch

import android.net.Uri
import app.pbbls.android.core.data.Discarded
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.features.path.ReadPhoto
import app.pbbls.android.testing.FakeMomentServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.yield
import java.io.IOException
import java.time.OffsetDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import app.pbbls.android.core.data.discardUnused as discardByRule

/** Storage: which photos do not go up, how many go at once, what stays. */
internal class BatchStorage(
    private val server: FakeMomentServer,
) : SnapWriteRepositing {
    /** By photo id, one per attempt, in order; an empty queue uploads. */
    val failures = mutableMapOf<String, ArrayDeque<Exception>>()
    val uploads = mutableListOf<String>()
    val owners = mutableListOf<String>()

    /** Asked to go, whatever became of them. */
    val discarded = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var mostAtOnce = 0
        private set
    private var running = 0
    var onUpload: () -> Unit = {}

    /** Holds every upload until [open]. */
    private var held: CompletableDeferred<Unit>? = null

    fun hold() {
        held = held ?: CompletableDeferred()
    }

    fun open() {
        held?.complete(Unit)
        held = null
    }

    fun fail(
        snapId: String,
        vararg errors: Exception,
    ) {
        failures[snapId] = ArrayDeque(errors.toList())
    }

    override suspend fun uploadProcessed(
        processed: ProcessedImage,
        snapId: String,
        userId: String,
    ) {
        uploads += snapId
        owners += userId
        onUpload()
        running += 1
        mostAtOnce = maxOf(mostAtOnce, running)
        try {
            held?.await() ?: yield()
        } finally {
            running -= 1
        }
        failures[snapId]?.removeFirstOrNull()?.let { throw it }
    }

    override suspend fun discardUnused(
        snapId: String,
        userId: String,
    ): Discarded {
        discarded += snapId
        return discardByRule(owner = { server.momentIdOfSnap(snapId) }, deleteFiles = { deleted += snapId })
    }

    override suspend fun deleteFiles(storagePrefix: String) = error("a batch never deletes files without asking")
}

/** A phone with photos to keep several at once, its storage and its server. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class BatchWorld(
    private val test: TestScope,
) {
    val server = FakeMomentServer()
    val storage = BatchStorage(server)
    var account: String? = "user-1"

    /** Holds every save of a text until [openTexts]. */
    private var heldTexts: CompletableDeferred<Unit>? = null
    var textsWaiting = 0
        private set

    private val writes =
        object : MomentWriteServicing by server {
            override suspend fun saveMoment(payload: MomentSavePayload): String {
                heldTexts?.takeIf { payload.id != null }?.let {
                    textsWaiting += 1
                    it.await()
                    textsWaiting -= 1
                }
                return server.saveMoment(payload)
            }
        }

    fun holdTexts() {
        heldTexts = CompletableDeferred()
    }

    fun openTexts() {
        heldTexts?.complete(Unit)
        heldTexts = null
    }

    /** The client gives up the saves that wait. */
    fun giveUpTexts() {
        heldTexts?.cancel()
        heldTexts = null
    }

    /** How many times each photo was read, by its place. */
    val reads = mutableMapOf<Int, Int>()

    /** Places that cannot be read. */
    var unreadable = setOf<Int>()

    /** Places whose bytes never come. */
    var stalled = setOf<Int>()
    var mostReadAtOnce = 0
        private set
    private var reading = 0

    var achievements = 0
        private set

    /** Null when a moment may be there and nobody knows which. */
    val landed = mutableListOf<String?>()

    /** Where each way out led. */
    val exits = mutableListOf<BatchExit>()

    /** What outlives the page: the application's own scope. */
    val application = CoroutineScope(SupervisorJob() + StandardTestDispatcher(test.testScheduler))

    /** Photo `n` was taken `dates[n]`, and without one it carries no date. */
    fun batch(
        dates: List<String?>,
        rest: Duration = Duration.ZERO,
    ) = BatchModel(
        uris = dates.indices.map(::uri),
        now = NOW,
        server =
            BatchServer(
                account = { account },
                photos = storage,
                writes = writes,
                reads = server as MomentReadServicing,
                load = { uri -> read(uri.lastPathSegment!!.toInt(), dates) },
            ),
        scope = application,
        time = test.testScheduler.timeSource,
        rest = rest,
        haptic = { haptics += it },
        onAchievements = { achievements += 1 },
        onLanded = { landed += it },
        onExit = { exits += it },
    )

    val haptics = mutableListOf<TapHaptic>()

    private suspend fun read(
        place: Int,
        dates: List<String?>,
    ): ReadPhoto {
        reads[place] = (reads[place] ?: 0) + 1
        reading += 1
        mostReadAtOnce = maxOf(mostReadAtOnce, reading)
        try {
            if (place in stalled) CompletableDeferred<Unit>().await()
            yield()
        } finally {
            reading -= 1
        }
        if (place in unreadable) throw IOException("no bytes")
        return ReadPhoto(ProcessedImage(byteArrayOf(place.toByte()), byteArrayOf(place.toByte())), dates[place]?.let(OffsetDateTime::parse))
    }

    /** A batch of [count] photos, an hour apart, read and in order. */
    fun ready(
        count: Int,
        rest: Duration = Duration.ZERO,
    ): BatchModel =
        batch(List(count) { "2026-12-19T%02d:00:00Z".format(java.util.Locale.ROOT, it) }, rest).also {
            it.read()
            settle()
        }

    /** The same, kept: the first one is being named. */
    fun kept(
        count: Int,
        rest: Duration = Duration.ZERO,
    ): BatchModel =
        ready(count, rest).also {
            it.keepAll()
            settle()
        }

    /** Every save of a text that reached the server. */
    val texts: List<MomentSavePayload> get() = server.saves.filter { it.id != null }

    /** Lets what can run now finish, time standing still. */
    fun settle() = test.runCurrent()

    companion object {
        val NOW: OffsetDateTime = OffsetDateTime.parse("2026-12-31T09:30:15.250Z")
        val REST = 300.milliseconds

        fun uri(place: Int): Uri = Uri.parse("content://photos/$place")
    }
}

internal val BatchModel.ui get() = state.value
internal val offline get() = IOException("offline")

/** Typed on the photo on screen. */
internal fun BatchModel.editName(name: String) = ui.naming?.let { editName(it.id, name) }

internal fun BatchModel.editWords(words: String) = ui.naming?.let { editWords(it.id, words) }
