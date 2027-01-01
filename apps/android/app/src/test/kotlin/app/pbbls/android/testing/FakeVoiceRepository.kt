package app.pbbls.android.testing

import app.pbbls.android.core.data.Discarded
import app.pbbls.android.core.data.discardUnused
import app.pbbls.android.core.data.voice.VoiceRepositing
import java.io.File

/**
 * In-memory [VoiceRepositing]: records every call in order and lets an upload be stubbed or held.
 *
 * `delete` does not throw, as the real one: a test that wants a failing delete drives the real repository.
 */
class FakeVoiceRepository : VoiceRepositing {
    sealed interface Call {
        data class Upload(
            val voiceId: String,
            val userId: String,
        ) : Call

        data class Delete(
            val path: String,
        ) : Call
    }

    val calls = mutableListOf<Call>()

    /** One entry per upload, oldest first: null succeeds, an exception is thrown. An empty queue succeeds. */
    val uploadResults = ArrayDeque<Throwable?>()

    /**
     * Runs inside an upload with the voice id, before it returns, so a test can act on the form while that
     * upload is still in flight. Cleared by the test when it should run once.
     */
    var onUpload: (suspend (String) -> Unit)? = null

    var signedUrlResult: Result<String> = Result.success("https://fake.supabase.test/storage/v1/object/sign/voice.m4a")
    val signedUrlRequests = mutableListOf<String>()

    val uploads: List<Call.Upload> get() = calls.filterIsInstance<Call.Upload>()
    val deletedPaths: List<String> get() = calls.filterIsInstance<Call.Delete>().map { it.path }

    override suspend fun upload(
        file: File,
        voiceId: String,
        userId: String,
    ) {
        calls += Call.Upload(voiceId, userId)
        onUpload?.invoke(voiceId)
        uploadResults.removeFirstOrNull()?.let { throw it }
    }

    /** The moment a voice id is on, as the read answers it; throws to fail that read. */
    var momentOf: suspend (voiceId: String) -> String? = { null }

    /** The production rule over [momentOf]: [deletedPaths] holds only what it let go. */
    override suspend fun discardUnused(
        voiceId: String,
        storagePath: String,
    ): Discarded = discardUnused(owner = { momentOf(voiceId) }, deleteFiles = { delete(storagePath) })

    override suspend fun delete(storagePath: String) {
        calls += Call.Delete(storagePath)
    }

    override suspend fun signedUrl(storagePath: String): String {
        signedUrlRequests += storagePath
        return signedUrlResult.getOrThrow()
    }
}
