package app.pbbls.android.core.data.stones

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "stones"
private const val DIRECTORY = "stone-pictures"
private const val QUALITY = 95
private const val MAX_BYTES = 80L * 1024 * 1024
private const val KEPT_BYTES = 64L * 1024 * 1024

/** The stones' pictures on the device, faked in the tests that need one. A failure is logged and reads as a miss. */
interface StonePictureStoring {
    suspend fun read(key: String): Bitmap?

    suspend fun write(
        key: String,
        picture: Bitmap,
    )

    /** Every picture, on sign-out. A [write] that began before leaves nothing. */
    fun clearAll()
}

/**
 * One WebP per picture under `cacheDir/stone-pictures/<PICTURE_VERSION>/`; other versions' folders are removed. A file's
 * time is when it was last written or read: past [maxBytes], the longest unseen go until [keptBytes] are left.
 *
 * The pictures are drawn from private moments, so [clearAll] is what a sign-out calls.
 */
@Singleton
class StonePictureStore(
    private val root: File,
    private val io: CoroutineDispatcher,
    private val maxBytes: Long,
    private val keptBytes: Long,
) : StonePictureStoring {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(File(context.cacheDir, DIRECTORY), io, MAX_BYTES, KEPT_BYTES)

    private val folder = File(root, PICTURE_VERSION)

    /** Held to put a file in place and to remove the tree, so that the one never lands after the other. */
    private val lock = Any()

    private val clearings = AtomicInteger()

    private var pruned = false

    /** What the folder holds, or a little more; null until counted. */
    private var bytes: Long? = null

    override suspend fun read(key: String): Bitmap? =
        withContext(io) {
            logged("read a picture") {
                synchronized(lock) { pruneOtherVersions() }
                val file = file(key)
                if (!file.isFile) return@logged null
                val picture = BitmapFactory.decodeFile(file.path)
                if (picture == null) {
                    Log.w(TAG, "a kept picture cannot be read, removing it")
                    file.delete()
                } else if (!file.setLastModified(System.currentTimeMillis())) {
                    Log.w(TAG, "a picture read could not be marked as seen")
                }
                picture
            }
        }

    override suspend fun write(
        key: String,
        picture: Bitmap,
    ) {
        // Read before leaving the caller: a clearing from here on cancels this write.
        val asOf = clearings.get()
        withContext(io) {
            logged("keep a picture") {
                val encoded = ByteArrayOutputStream()
                if (!picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, encoded)) {
                    Log.w(TAG, "a picture could not be encoded")
                    return@logged
                }
                synchronized(lock) {
                    if (clearings.get() != asOf) return@logged
                    pruneOtherVersions()
                    if (file(key).writeWhole(encoded.toByteArray())) {
                        holdToLimit(added = encoded.size().toLong())
                    } else {
                        Log.w(TAG, "a picture could not be kept")
                    }
                }
            }
        }
    }

    override fun clearAll() {
        synchronized(lock) {
            logged("clear the pictures") {
                if (root.exists() && !root.deleteRecursively()) Log.w(TAG, "could not clear every kept picture")
            }
            bytes = null
            // Last, so that it cancels the writes begun while the tree was going, too.
            clearings.incrementAndGet()
        }
    }

    private fun file(key: String) = File(folder, "$key.webp")

    private fun pruneOtherVersions() {
        if (pruned) return
        pruned = true
        root.listFiles()?.filter { it.name != PICTURE_VERSION }?.forEach { it.deleteRecursively() }
    }

    /** Lists the folder only when it was never counted or has grown past the limit. */
    private fun holdToLimit(added: Long) {
        val grown = bytes?.plus(added)
        bytes = if (grown != null && grown <= maxBytes) grown else trim()
    }

    /** Counts the folder, removes the longest unseen if it is over the limit, and says what is left. */
    private fun trim(): Long {
        val files = folder.listFiles().orEmpty()
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return total
        // The times are read once: a sort must not see them move.
        for ((file, _) in files.map { it to it.lastModified() }.sortedBy { it.second }) {
            if (total <= keptBytes) break
            val length = file.length()
            if (file.delete()) total -= length
        }
        return total
    }

    /** A lack of memory is caught too: a picture is only a convenience. */
    private inline fun <T> logged(
        what: String,
        block: () -> T,
    ): T? =
        try {
            runCatchingCancellable(block)
                .onFailure { Log.w(TAG, "could not $what", it) }
                .getOrNull()
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "could not $what", e)
            null
        }
}
