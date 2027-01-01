package app.pbbls.android.core.data.voice

import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Discarded
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.core.data.discardUnused
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.resolveStorageUrl
import app.pbbls.android.di.IoDispatcher
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * The Storage operations on `pebbles-voice` a form needs, extracted so the upload coordinator is JVM-testable
 * (ports `PebbleVoiceRepositoryProtocol`). [PebbleVoiceRepository] is the live conformance.
 */
interface VoiceRepositing {
    /**
     * Upload [file] at `{user}/{voice}/voice.m4a`, never as an upsert. Throws: [VoiceUploadError.EmptyFile] and
     * [VoiceUploadError.FileTooLarge] before any request, [VoiceUploadError.AlreadyExists] when the object is there.
     */
    suspend fun upload(
        file: File,
        voiceId: String,
        userId: String,
    )

    /**
     * Deletes a pending take's file, once a read shows no moment uses it ([discardUnused]). Never throws, but lets
     * cancellation through; the only way a form lets go of a take it uploaded.
     */
    suspend fun discardUnused(
        voiceId: String,
        storagePath: String,
    ): Discarded

    /** Best-effort cleanup of a file whose row is gone: logs a failure and never throws, but lets cancellation through. */
    suspend fun delete(storagePath: String)

    /** A signed read URL for [storagePath], valid for one hour, absolute. */
    suspend fun signedUrl(storagePath: String): String
}

/** Why a voice upload did not happen, or did not need to. */
sealed class VoiceUploadError(
    message: String,
) : Exception(message) {
    /** Nothing was recorded. */
    class EmptyFile : VoiceUploadError("voice file is empty")

    /** More than the bucket takes ([VoiceFiles.MAX_BYTES]). */
    class FileTooLarge(
        val byteCount: Long,
    ) : VoiceUploadError("voice file is $byteCount bytes")

    /**
     * Storage already holds an object at this path. The path is a fresh id only one attachment ever writes, so an
     * earlier attempt landed and only its response was lost: the file is there.
     */
    class AlreadyExists : VoiceUploadError("voice object already exists")
}

/** What the `pebbles-voice` bucket and `save_moment` agree on. */
object VoiceFiles {
    /** The bucket's `file_size_limit`. */
    const val MAX_BYTES = 1_048_576

    /** What the bucket's `allowed_mime_types` accepts. */
    const val CONTENT_TYPE = "audio/mp4"

    /**
     * The one place an object path is built, both ids lowercased so the first segment matches Postgres'
     * `auth.uid()::text` in the bucket policy and the check `save_moment` runs on `storage_path`.
     */
    fun storagePath(
        userId: String,
        voiceId: String,
    ): String = "${userId.lowercase()}/${voiceId.lowercase()}/voice.m4a"

    /** Refuses what the bucket would: an empty file, or one over [MAX_BYTES]. */
    fun validate(byteCount: Long) {
        if (byteCount <= 0L) throw VoiceUploadError.EmptyFile()
        if (byteCount > MAX_BYTES) throw VoiceUploadError.FileTooLarge(byteCount)
    }

    /**
     * Whether Storage, for either bucket, answered "that object already exists": `409`, or on older servers a `400` whose error is
     * `Duplicate`.
     */
    internal fun isAlreadyExists(error: Throwable): Boolean =
        error is RestException && (error.statusCode == 409 || error.error.equals("duplicate", ignoreCase = true))
}

/** Storage operations for the private `pebbles-voice` bucket; stateless beyond the injected client. */
@Singleton
class PebbleVoiceRepository
    @Inject
    constructor(
        private val supabase: SupabaseService,
        private val reads: MomentReadServicing,
        @IoDispatcher private val io: CoroutineDispatcher,
    ) : VoiceRepositing {
        override suspend fun upload(
            file: File,
            voiceId: String,
            userId: String,
        ) {
            // The length first: an oversize take is refused without being read into memory.
            VoiceFiles.validate(file.length())
            val bytes = withContext(io) { file.readBytes() }
            VoiceFiles.validate(bytes.size.toLong())
            try {
                supabase.client.storage
                    .from(BUCKET_ID)
                    .upload(VoiceFiles.storagePath(userId, voiceId), bytes) {
                        contentType = ContentType.parse(VoiceFiles.CONTENT_TYPE)
                        upsert = false
                    }
            } catch (e: RestException) {
                if (VoiceFiles.isAlreadyExists(e)) throw VoiceUploadError.AlreadyExists()
                throw e
            }
        }

        override suspend fun discardUnused(
            voiceId: String,
            storagePath: String,
        ): Discarded = discardUnused(owner = { reads.momentIdOfVoice(voiceId) }, deleteFiles = { remove(storagePath) })

        override suspend fun delete(storagePath: String) {
            // Best-effort by contract: the orphan sweep is the backstop.
            runCatchingCancellable { remove(storagePath) }
                .onFailure { logFailure(TAG, "voice delete failed", it) }
        }

        private suspend fun remove(storagePath: String) {
            supabase.client.storage
                .from(BUCKET_ID)
                .delete(listOf(storagePath))
        }

        override suspend fun signedUrl(storagePath: String): String {
            val signed =
                supabase.client.storage
                    .from(BUCKET_ID)
                    .createSignedUrls(SIGNED_URL_TTL_SECONDS.seconds, storagePath)
            check(signed.size == 1) { "expected 1 signed url, got ${signed.size}" }
            return resolveStorageUrl(supabase.client.supabaseUrl, signed.single().signedURL)
        }

        private companion object {
            const val TAG = "voice-repo"
            const val BUCKET_ID = "pebbles-voice"
            const val SIGNED_URL_TTL_SECONDS = 3_600L
        }
    }
