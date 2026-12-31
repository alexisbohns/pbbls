package app.pbbls.android.core.ui.souls

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pbbls.android.R
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.LinkDeclining
import app.pbbls.android.core.data.LinkQuestion
import app.pbbls.android.core.data.SoulLinkRefusal
import app.pbbls.android.core.data.connectionOf
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.data.linkQuestion
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.matching
import app.pbbls.android.core.data.soulLinkErrorMessage
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulWithGlyph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "soul-linking"

/**
 * "Is Inès also your connection?" while noting who was there (F16, iOS `SoulLinking`), for one opening of the chooser. The
 * link is written at once and on its own: it shares nothing, and whatever becomes of it the person and the choice stay.
 *
 * @param before who was there when the chooser opened: they are not asked about.
 * @param scope outlives the chooser, so a write is not cut short. Main thread only.
 */
@Stable
class SoulLinking(
    private val before: List<String>,
    private val ownerId: String,
    private val service: ConnectionsServicing,
    private val declines: LinkDeclining,
    private val scope: CoroutineScope,
) {
    /** Said under its question, alone when there is no longer one to ask. */
    data class Failure(
        val soulId: String,
        @StringRes val messageRes: Int,
        /** One that fails like the last is said again. */
        val times: Int,
    )

    /** Someone is being linked, or created to be: nothing else may be touched or closed. */
    var isSaving: Boolean by mutableStateOf(false)
        private set

    var failure: Failure? by mutableStateOf(null)
        private set
    private var failures = 0

    /** The links made here, oldest first: Undo takes back the last one. */
    private var undoable: List<LinkQuestion> by mutableStateOf(emptyList())

    /** Sent, not answered, and not readable since: the link may be there. */
    private var unsure: List<LinkQuestion> by mutableStateOf(emptyList())

    /** Someone new is being created: not asked about meanwhile. */
    private var isCreating by mutableStateOf(false)

    /** Answered in this chooser. */
    private var answered: Set<String> by mutableStateOf(emptySet())

    /** Null until they are read: nothing is asked then. */
    private var connections: List<Connection>? by mutableStateOf(null)
    private var links: List<SoulLink> by mutableStateOf(emptyList())

    /** People created here, whom an older list does not have. */
    private var newcomers: List<SoulLink> = emptyList()

    /** Counts the writes: a read that crossed one is done again. */
    private var writes = 0

    // ---- What the chooser shows ----

    /** The link Undo takes back. */
    val made: LinkQuestion? get() = undoable.lastOrNull()

    /** The failure to say now. An Undo stays on screen, and may fail, once its person is unpicked. */
    fun shownFailure(staged: List<String>): Failure? = failure?.takeIf { it.soulId in staged || it.soulId == made?.soulId }

    /** One at a time, the latest picked first. */
    fun question(staged: List<String>): LinkQuestion? {
        if (isCreating) return null
        return linkQuestion(before, staged, links, connections) { soulId, connectionId ->
            soulId in answered || declines.isDeclined(ownerId, soulId, connectionId)
        }
    }

    /** The one connection a new name could be. */
    fun match(name: String): Connection? = connections?.let { links.matching(name, it) }

    fun isLinked(soulId: String): Boolean = connections?.let { links.connectionOf(soulId, it) } != null

    // ---- Reads ----

    /** Without the lists nothing is asked, and who was there can still be noted. */
    fun load() {
        scope.launch { runCatchingCancellable { readLinks() } }
    }

    private suspend fun readLinks(): List<SoulLink> {
        while (true) {
            val crossed = writes
            val (people, fresh) =
                runCatchingCancellable {
                    coroutineScope {
                        val connections = async { service.list() }
                        val links = async { service.soulLinks() }
                        connections.await() to links.await()
                    }
                }.onFailure { logFailure(TAG, "the links could not be read", it, Log.WARN) }.getOrThrow()
            if (crossed != writes) continue
            connections = people
            links = fresh + newcomers.filter { new -> fresh.none { it.id == new.id } }
            foundMade()
            return links
        }
    }

    /** Links nobody could check are there after all: said, with Undo. One not found stays unsure, as it may still land. */
    private fun foundMade() {
        val found =
            unsure.filter { question ->
                links.any { it.id == question.soulId && it.connectionId == question.connection.connectionId }
            }
        if (found.isEmpty()) return
        unsure = unsure - found.toSet()
        undoable = undoable + found
        if (found.any { it.soulId == failure?.soulId }) failure = null
    }

    // ---- Someone new. [create] notes them before it returns, and answers null when they could not be created. ----

    /** By name alone: the question follows, if a connection has that name. */
    suspend fun add(create: suspend () -> SoulWithGlyph?) {
        isCreating = true
        try {
            create()?.let(::created)
        } finally {
            isCreating = false
        }
    }

    /** "Add Inès and link". A link that fails leaves the person noted, and the question asks to link again. */
    suspend fun addAndLink(
        connection: Connection,
        create: suspend () -> SoulWithGlyph?,
    ) = addThen(create) { write(LinkQuestion(it.id, it.name, connection)) }

    /** "Add Inès without linking": someone else by the same name, never asked about. */
    suspend fun addApart(
        connection: Connection,
        create: suspend () -> SoulWithGlyph?,
    ) = addThen(create) { declines.decline(ownerId, it.id, connection.connectionId) }

    private suspend fun addThen(
        create: suspend () -> SoulWithGlyph?,
        then: suspend (SoulWithGlyph) -> Unit,
    ) {
        if (isSaving) return
        isSaving = true
        isCreating = true
        failure = null
        try {
            val soul = create() ?: return
            created(soul)
            then(soul)
        } finally {
            isSaving = false
            isCreating = false
        }
    }

    private fun created(soul: SoulWithGlyph) {
        if (links.any { it.id == soul.id }) return
        val link = SoulLink(soul.id, soul.name)
        newcomers = newcomers + link
        links = links + link
    }

    // ---- Answers ----

    fun link(question: LinkQuestion) {
        if (isLinked(question.soulId)) return
        saving { write(question) }
    }

    /**
     * After a Yes nobody could check, the links are read before the No is kept: a link found there is said, with its Undo.
     */
    fun decline(question: LinkQuestion) {
        if (isSaving) return
        failure = null
        if (question !in unsure) {
            keepNo(question)
            return
        }
        saving {
            runCatchingCancellable { isStanding(question) }
                .onSuccess { stands ->
                    if (stands) return@onSuccess
                    unsure = unsure - question
                    keepNo(question)
                }.onFailure { fail(question, R.string.connections_error_generic) }
        }
    }

    private fun keepNo(question: LinkQuestion) {
        answered = answered + question.soulId
        declines.decline(ownerId, question.soulId, question.connection.connectionId)
    }

    /**
     * Takes back [link], the last one made here, unless it was changed elsewhere since. Not asked about again: it was answered
     * twice.
     */
    fun undo(link: LinkQuestion) {
        if (link != made) return
        saving {
            failure = null
            runCatchingCancellable { if (isStanding(link)) send(link.soulId, null) }
                .onSuccess { forget(link) }
                .onFailure { failure ->
                    // Only its answer may be lost.
                    val isDone = !failure.isRefusal() && runCatchingCancellable { !isStanding(link) }.getOrDefault(false)
                    if (isDone) forget(link) else fail(link, soulLinkErrorMessage(failure, R.string.soul_link_undo_error))
                }
        }
    }

    private fun forget(link: LinkQuestion) {
        undoable = undoable - link
        answered = answered + link.soulId
    }

    /** One write at a time, and to its end. */
    private fun saving(block: suspend () -> Unit) {
        if (isSaving) return
        isSaving = true
        scope.launch(start = CoroutineStart.ATOMIC) {
            try {
                withContext(NonCancellable) { block() }
            } finally {
                isSaving = false
            }
        }
    }

    private suspend fun write(question: LinkQuestion) {
        failure = null
        unsure = unsure - question
        runCatchingCancellable { send(question.soulId, question.connection.connectionId) }
            .onSuccess { undoable = undoable + question }
            .onFailure { failure ->
                if (!failure.isRefusal()) {
                    // Not answered: the link may be there.
                    val stands =
                        runCatchingCancellable { isStanding(question) }.getOrElse {
                            unsure = unsure + question
                            fail(question, R.string.connections_error_generic)
                            return
                        }
                    if (stands) {
                        undoable = undoable + question
                        return
                    }
                }
                fail(question, soulLinkErrorMessage(failure, R.string.soul_link_error))
                // The lists were out of date.
                if (SoulLinkRefusal.of(failure) != null) runCatchingCancellable { readLinks() }
            }
    }

    /** Whether the person is that connection on the server now. */
    private suspend fun isStanding(link: LinkQuestion): Boolean =
        readLinks().firstOrNull { it.id == link.soulId }?.connectionId == link.connection.connectionId

    private suspend fun send(
        soulId: String,
        connectionId: String?,
    ) {
        try {
            service.linkSoul(soulId, connectionId)
        } catch (failure: Exception) {
            logFailure(TAG, "link_soul failed", failure)
            throw failure
        } finally {
            // Unanswered too: it may have landed.
            writes += 1
        }
        links = links.map { if (it.id == soulId) it.copy(connectionId = connectionId) else it }
    }

    private fun fail(
        question: LinkQuestion,
        @StringRes messageRes: Int,
    ) {
        failures += 1
        failure = Failure(question.soulId, messageRes, failures)
    }
}
