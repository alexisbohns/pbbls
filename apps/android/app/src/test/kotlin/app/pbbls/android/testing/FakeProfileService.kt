package app.pbbls.android.testing

import app.pbbls.android.core.data.ProfileRow
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.model.Collection
import app.pbbls.android.core.model.GlyphStroke
import kotlinx.coroutines.CompletableDeferred
import java.time.OffsetDateTime

/**
 * In-memory [ProfileServicing] (#848) — Settings' load, save and delete paths,
 * drivable without a live project. See [PebblesTestHarness] for where these live
 * and why.
 */
class FakeProfileService(
    var profile: ProfileRow =
        ProfileRow(
            displayName = "Pebbler",
            createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z"),
        ),
    var glyphStrokes: List<GlyphStroke> = emptyList(),
    var collections: List<Collection> = emptyList(),
) : ProfileServicing {
    /** Arguments of every [saveSettings] call, oldest first. */
    val saveSettingsCalls = mutableListOf<Triple<String?, String?, String?>>()

    /** Every handle passed to [setHandle] (null means "release"), oldest first. */
    val setHandleCalls = mutableListOf<String?>()

    /** Every flag passed to [setPublicProfile], oldest first. */
    val setPublicProfileCalls = mutableListOf<Boolean>()

    /** Every glyph id passed to [loadGlyphStrokes], oldest first. */
    val loadGlyphStrokesCalls = mutableListOf<String>()

    var loadProfileCount = 0
        private set

    var loadCollectionsCount = 0
        private set

    var deleteAccountCount = 0
        private set

    /**
     * Awaited by [setHandle] when set, so a test can hold the save sequence
     * open at its first server call and act while it is in flight — the shape
     * of the cancellation #849 is about. Complete it to let the save proceed.
     */
    var setHandleGate: CompletableDeferred<Unit>? = null

    /**
     * Thrown by every [loadGlyphStrokes] call while set. Separate from
     * [failNext] because Profile's load has three parts that fail
     * *independently* by design, and a one-shot arming cannot express "the
     * glyph is unavailable but the row is fine".
     */
    var glyphStrokesFailure: Exception? = null

    /** As [glyphStrokesFailure], for the collections card. */
    var collectionsFailure: Exception? = null

    /**
     * Thrown by the next [setPublicProfile] call only, then cleared. [failNext]
     * would be consumed by whichever call comes first, and a save reaches the
     * public write last — after the password has already landed (#976).
     */
    var setPublicProfileFailNext: Exception?
        get() = armedPublicProfile.next
        set(value) {
            armedPublicProfile.next = value
        }

    private val armedPublicProfile = ArmedFailure()

    private val armed = ArmedFailure()

    /** Thrown by the next call, then cleared. */
    var failNext: Exception?
        get() = armed.next
        set(value) {
            armed.next = value
        }

    override suspend fun loadProfile(): ProfileRow {
        loadProfileCount += 1
        armed.fire()
        return profile
    }

    override suspend fun loadGlyphStrokes(glyphId: String): List<GlyphStroke> {
        loadGlyphStrokesCalls += glyphId
        glyphStrokesFailure?.let { throw it }
        armed.fire()
        return glyphStrokes
    }

    override suspend fun loadCollections(): List<Collection> {
        loadCollectionsCount += 1
        collectionsFailure?.let { throw it }
        armed.fire()
        return collections
    }

    override suspend fun saveSettings(
        displayName: String?,
        glyphId: String?,
        password: String?,
    ) {
        saveSettingsCalls += Triple(displayName, glyphId, password)
        armed.fire()
    }

    override suspend fun setHandle(handle: String?) {
        setHandleCalls += handle
        setHandleGate?.await()
        armed.fire()
    }

    override suspend fun setPublicProfile(isPublic: Boolean) {
        setPublicProfileCalls += isPublic
        armedPublicProfile.fire()
        armed.fire()
    }

    /** `default_share_photos`; null when never asked. */
    var usualPhotoAnswer: Boolean? = null

    /** Thrown by every [usualPhotoAnswer] read while set. */
    var usualPhotoAnswerFailure: Exception? = null

    /** Every usual answer kept, oldest first. */
    val setUsualPhotoAnswerCalls = mutableListOf<Boolean>()

    /** Thrown by the next [setUsualPhotoAnswer] only. */
    var setUsualPhotoAnswerFailNext: Exception? = null

    override suspend fun usualPhotoAnswer(): Boolean? {
        usualPhotoAnswerFailure?.let { throw it }
        return usualPhotoAnswer
    }

    override suspend fun setUsualPhotoAnswer(share: Boolean) {
        setUsualPhotoAnswerFailNext?.let {
            setUsualPhotoAnswerFailNext = null
            throw it
        }
        setUsualPhotoAnswerCalls += share
        usualPhotoAnswer = share
    }

    override suspend fun deleteAccount() {
        deleteAccountCount += 1
        armed.fire()
    }
}
