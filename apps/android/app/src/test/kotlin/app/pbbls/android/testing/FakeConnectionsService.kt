package app.pbbls.android.testing

import app.pbbls.android.core.data.AcceptInviteResult
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionInvite
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.InvitePreview
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.model.SharedMomentsPage
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException

/**
 * In-memory [ConnectionsServicing] (#849) — the connections list, the invite
 * and the accept surface, drivable without a live project. See
 * [PebblesTestHarness] for where these live and why.
 */
class FakeConnectionsService(
    /** What [list] returns on a successful call. Settable mid-test. */
    var connections: List<Connection> = emptyList(),
    /** What [createInvite] returns. */
    var invite: ConnectionInvite = ConnectionInvite(token = "tok-1", expiresAt = "2026-12-31T00:00:00Z"),
    /** What [preview] returns — `status` is the whole contract; it never raises. */
    var previewResult: InvitePreview = InvitePreview(status = "valid", inviter = ConnectionPeer(displayName = "Mo")),
    /** What [accept] returns. */
    var acceptResult: AcceptInviteResult =
        AcceptInviteResult(connectionId = "conn-1", peer = ConnectionPeer(displayName = "Mo")),
) : ConnectionsServicing {
    var listCount = 0
        private set

    /** Every `rotate` flag passed to [createInvite], oldest first. */
    val createInviteCalls = mutableListOf<Boolean>()

    /** Every token passed to [preview], oldest first. */
    val previewCalls = mutableListOf<String>()

    /** Every token passed to [accept], oldest first. */
    val acceptCalls = mutableListOf<String>()

    /** `(connectionId, block)` of every [remove], oldest first. */
    val removeCalls = mutableListOf<Pair<String, Boolean>>()

    /**
     * Awaited by [createInvite] when rotating, by [accept] and by [remove], so a
     * test can hold a write open at the server call and act while it is in
     * flight — the shape of the cancellation #849 is about.
     */
    var writeGate: CompletableDeferred<Unit>? = null

    /** What [sharedMoments] returns, oldest call first; the last one repeats. */
    var sharedPages: List<SharedMomentsPage> = listOf(SharedMomentsPage(emptyList(), hasMore = false))

    /** `(connectionId, id of the cursor)` of every [sharedMoments], oldest first. */
    val sharedMomentsCalls = mutableListOf<Pair<String, String?>>()

    /** Thrown by the next [sharedMoments], then cleared, whatever [list] did before it. */
    var failNextPage: Exception? = null

    /** What [sharedPhoto] returns by path; a missing one throws. */
    var sharedPhotos: Map<String, ByteArray> = emptyMap()
    val sharedPhotoCalls = mutableListOf<String>()

    /** What [sharingSuggestions] returns; null answers with [connections], as they stand. */
    var suggestions: List<String>? = null

    /** Every moment passed to [sharingSuggestions], oldest first; null is one not kept yet. */
    val suggestionCalls = mutableListOf<String?>()

    /** Thrown by the next [sharingSuggestions] only: it is read beside [list], in no fixed order. */
    var failNextSuggestions: Exception? = null

    private val armed = ArmedFailure()

    /** Thrown by the next call, then cleared. */
    var failNext: Exception?
        get() = armed.next
        set(value) {
            armed.next = value
        }

    override suspend fun list(): List<Connection> {
        listCount += 1
        armed.fire()
        return connections
    }

    override suspend fun createInvite(rotate: Boolean): ConnectionInvite {
        createInviteCalls += rotate
        if (rotate) writeGate?.await()
        armed.fire()
        return invite
    }

    override suspend fun preview(token: String): InvitePreview {
        previewCalls += token
        armed.fire()
        return previewResult
    }

    override suspend fun accept(token: String): AcceptInviteResult {
        acceptCalls += token
        writeGate?.await()
        armed.fire()
        return acceptResult
    }

    override suspend fun remove(
        connectionId: String,
        block: Boolean,
    ) {
        removeCalls += connectionId to block
        writeGate?.await()
        armed.fire()
    }

    override suspend fun sharedMoments(
        connectionId: String,
        after: SharedMoment?,
    ): SharedMomentsPage {
        sharedMomentsCalls += connectionId to after?.id
        failNextPage?.let {
            failNextPage = null
            throw it
        }
        return sharedPages.getOrElse(sharedMomentsCalls.lastIndex) { sharedPages.last() }
    }

    override suspend fun sharedPhoto(storagePath: String): ByteArray {
        sharedPhotoCalls += storagePath
        return sharedPhotos[storagePath] ?: throw IOException("no such photo")
    }

    override suspend fun sharingSuggestions(
        momentId: String?,
        limit: Int,
    ): List<String> {
        suggestionCalls += momentId
        failNextSuggestions?.let {
            failNextSuggestions = null
            throw it
        }
        return (suggestions ?: connections.map { it.connectionId }).take(limit)
    }
}
