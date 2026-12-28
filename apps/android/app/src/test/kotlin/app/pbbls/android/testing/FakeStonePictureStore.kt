package app.pbbls.android.testing

import android.graphics.Bitmap
import app.pbbls.android.core.data.stones.StonePictureStoring
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** In-memory [StonePictureStoring]. With a [disk], reads and writes leave the caller's thread, as the real one's do. */
class FakeStonePictureStore(
    private val disk: CoroutineDispatcher? = null,
) : StonePictureStoring {
    val files = mutableMapOf<String, Bitmap>()
    val reads = mutableListOf<String>()

    /** Set to hold every read, or every write, until it completes. */
    var readGate: CompletableDeferred<Unit>? = null
    var writeGate: CompletableDeferred<Unit>? = null

    /** Thrown by every read and write. */
    var failure: Throwable? = null

    var clearAllCount = 0
        private set

    override suspend fun read(key: String): Bitmap? =
        onDisk {
            reads += key
            readGate?.await()
            failure?.let { throw it }
            files[key]
        }

    override suspend fun write(
        key: String,
        picture: Bitmap,
    ) {
        // The real store's contract: only a write called before a clearing is cancelled by it.
        val asOf = clearAllCount
        onDisk {
            writeGate?.await()
            failure?.let { throw it }
            if (asOf == clearAllCount) files[key] = picture
        }
    }

    override fun clearAll() {
        clearAllCount += 1
        files.clear()
    }

    private suspend fun <T> onDisk(block: suspend () -> T): T = if (disk == null) block() else withContext(disk) { block() }
}
