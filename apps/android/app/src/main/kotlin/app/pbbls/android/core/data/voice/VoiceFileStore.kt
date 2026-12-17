package app.pbbls.android.core.data.voice

import android.content.Context
import android.util.Log
import app.pbbls.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.hours

private const val TAG = "voice-files"

/**
 * The m4a files the app holds for a while, under `cache/voice/`: takes being recorded or not saved yet, and the
 * downloaded copies the player reads.
 *
 * Their owner deletes them. What a killed process left behind goes on the first use of the next one, when it is
 * over a day old; that sweep runs once, before any file is handed out, so it never meets one in use.
 */
@Singleton
class VoiceFileStore(
    private val directory: File,
    private val io: CoroutineDispatcher,
    private val nowMillis: () -> Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(File(context.cacheDir, "voice"), io, System::currentTimeMillis)

    /** `lazy` is the lock: a second first user waits for the sweep. */
    private val sweep by lazy { deleteLeftovers() }

    /** A path for the next take. The file is the recorder's to create. */
    suspend fun newTake(): File = newFile("take")

    /** A path for a voice about to be downloaded. */
    suspend fun newDownload(): File = newFile("download")

    /** Never throws: a file that stays is logged, and the next sweep or the OS takes it. */
    fun delete(file: File) {
        if (!file.delete() && file.exists()) Log.w(TAG, "could not delete ${file.name}")
    }

    private suspend fun newFile(kind: String): File =
        withContext(io) {
            sweep
            // Each time: the user or the OS can clear the cache while the app runs.
            directory.mkdirs()
            File(directory, "$kind-${UUID.randomUUID()}.m4a")
        }

    private fun deleteLeftovers() {
        val oldest = nowMillis() - MAX_AGE.inWholeMilliseconds
        directory.listFiles()?.filter { it.lastModified() < oldest }?.forEach(::delete)
    }

    private companion object {
        val MAX_AGE = 24.hours
    }
}
