package app.pbbls.android.core.data.stones

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.di.IoApplicationScope
import app.pbbls.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "stones"
private const val DIRECTORY = "stone-pictures"
private const val CLEARED = ".cleared-"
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
 * One WebP per picture under `<root>/<version>/`, by default the stones' `cacheDir/stone-pictures/<PICTURE_VERSION>/`
 * and lossy (the cloth keeps its own, lossless); other versions' folders are removed. A file's
 * time is when it was last written or read: past [maxBytes], the longest unseen go until [keptBytes] are left.
 *
 * The pictures are drawn from private moments, so [clearAll] is what a sign-out calls. It is quick enough for the main
 * thread: the tree is renamed aside, then unlinked in [scope].
 */
@Singleton
class StonePictureStore(
    private val root: File,
    private val io: CoroutineDispatcher,
    /** For the unlinking that nobody waits for. */
    private val scope: CoroutineScope,
    private val maxBytes: Long,
    private val keptBytes: Long,
    private val version: String = PICTURE_VERSION,
    private val format: Bitmap.CompressFormat = Bitmap.CompressFormat.WEBP_LOSSY,
    private val quality: Int = QUALITY,
    /** The log tag of whose pictures these are. */
    private val tag: String = TAG,
    /**
     * Keeps the premultiplied bytes as they are, for a lossless [format]: the codec would otherwise divide each colour by
     * its alpha and multiply it back, which moves faint ones by a level. Only this store can then read its files.
     */
    private val asDrawn: Boolean = false,
) : StonePictureStoring {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher,
        @IoApplicationScope scope: CoroutineScope,
    ) : this(File(context.cacheDir, DIRECTORY), io, scope, MAX_BYTES, KEPT_BYTES)

    private val folder = File(root, version)

    /** Held to put a file in place and to remove the tree, so that the one never lands after the other. */
    private val lock = Any()

    /** Held to unlink a tree set aside: two walks of one tree trip over each other. */
    private val unlinking = Any()

    private val clearings = AtomicInteger()

    /** False again when something would not go, so that the next use tries it again. */
    @Volatile
    private var cleaned = false

    /** What the folder holds, or a little more; null until counted. */
    private var bytes: Long? = null

    override suspend fun read(key: String): Bitmap? =
        withContext(io) {
            logged("read a picture") {
                synchronized(lock) { cleanUp() }
                val file = file(key)
                if (!file.isFile) return@logged null
                val picture = decode(file)
                if (picture == null) {
                    Log.w(tag, "a kept picture cannot be read, removing it")
                    file.removeLogged()
                } else if (!file.setLastModified(System.currentTimeMillis())) {
                    Log.w(tag, "a picture read could not be marked as seen")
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
                if (!encode(picture, encoded)) {
                    Log.w(tag, "a picture could not be encoded")
                    return@logged
                }
                synchronized(lock) {
                    if (clearings.get() != asOf) return@logged
                    cleanUp()
                    if (file(key).writeWhole(encoded.toByteArray())) {
                        holdToLimit(added = encoded.size().toLong())
                    } else {
                        Log.w(tag, "a picture could not be kept")
                    }
                }
            }
        }
    }

    override fun clearAll() {
        synchronized(lock) {
            logged("clear the pictures") {
                if (root.exists()) {
                    val aside = File(root.parentFile, "${root.name}$CLEARED${UUID.randomUUID()}")
                    if (!root.renameTo(aside)) root.removeLogged()
                }
                removeSetAside()
            }
            bytes = null
            // Last, so that it cancels the writes begun while the tree was going, too.
            clearings.incrementAndGet()
        }
    }

    private fun file(key: String) = File(folder, "$key.webp")

    private fun decode(file: File): Bitmap? {
        if (!asDrawn) return BitmapFactory.decodeFile(file.path)
        val options =
            BitmapFactory.Options().apply {
                inPremultiplied = false
                inMutable = true
            }
        // Only says what the bytes are: none is changed.
        return BitmapFactory.decodeFile(file.path, options)?.apply { isPremultiplied = true }
    }

    private fun encode(
        picture: Bitmap,
        into: ByteArrayOutputStream,
    ): Boolean {
        if (!asDrawn) return picture.compress(format, quality, into)
        // A copy: the picture may be on screen.
        val bytes = picture.copy(Bitmap.Config.ARGB_8888, true) ?: return false
        bytes.isPremultiplied = false
        return bytes.compress(format, quality, into).also { bytes.recycle() }
    }

    /** Other versions' folders, and the trees a killed process had set aside. */
    private fun cleanUp() {
        if (cleaned) return
        val others = root.listFiles().orEmpty().filter { it.name != version }
        // Every one is tried, whatever became of the one before.
        cleaned = others.map { it.removeLogged() }.all { it }
        removeSetAside()
    }

    private fun removeSetAside() {
        val trees = root.parentFile?.listFiles { file -> file.name.startsWith(root.name + CLEARED) }.orEmpty()
        for (tree in trees) {
            scope.launch {
                logged("unlink cleared pictures") {
                    // Two clearings in a row may both ask for it: whichever is second finds it gone.
                    synchronized(unlinking) { if (tree.exists() && !tree.removeLogged()) cleaned = false }
                }
            }
        }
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
            if (file.removeLogged()) total -= length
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
                .onFailure { Log.w(tag, "could not $what", it) }
                .getOrNull()
        } catch (e: OutOfMemoryError) {
            Log.w(tag, "could not $what", e)
            null
        }
}
