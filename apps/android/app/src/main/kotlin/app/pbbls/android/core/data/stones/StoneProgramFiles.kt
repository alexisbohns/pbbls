package app.pbbls.android.core.data.stones

import android.content.Context
import android.os.Build
import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneData
import java.io.File
import java.nio.ByteBuffer

private const val TAG = "stones"
private const val DIRECTORY = "stone-programs"
private const val DRIVER_LETTERS = 16

/**
 * The compiled programs, one file each: the format, then the binary. Their folder is named after the engine and the
 * driver, so none is read by another, and every other folder is removed. [renderer] and [version] are `GL_RENDERER` and
 * `GL_VERSION`, known once a context is open. They say nothing of anyone, and survive a sign-out.
 */
internal class StoneProgramFiles(
    private val root: File,
    renderer: String,
    version: String,
    fingerprint: String = Build.FINGERPRINT,
) : ProgramStore {
    constructor(context: Context, renderer: String, version: String) :
        this(File(context.noBackupFilesDir, DIRECTORY), renderer, version)

    private val folder: File

    init {
        val driver =
            sha256Of {
                writeText(renderer)
                writeText(version)
                writeText(fingerprint)
            }
        folder = File(root, "${StoneData.ENGINE_VERSION}-${driver.take(DRIVER_LETTERS)}")
    }

    private val pruned by lazy {
        root.listFiles()?.filter { it.name != folder.name }?.forEach { it.deleteRecursively() }
    }

    override fun read(key: String): ProgramBinary? =
        logged("read the program $key") {
            val file = file(key)
            if (!file.isFile) return@logged null
            val bytes = ByteBuffer.wrap(file.readBytes())
            if (bytes.remaining() <= Int.SIZE_BYTES) {
                Log.w(TAG, "the kept program $key is cut short, removing it")
                file.delete()
                return@logged null
            }
            ProgramBinary(bytes.getInt(), ByteArray(bytes.remaining()).also(bytes::get))
        }

    override fun write(
        key: String,
        binary: ProgramBinary,
    ) {
        logged("keep the program $key") {
            val bytes = ByteBuffer.allocate(Int.SIZE_BYTES + binary.bytes.size).putInt(binary.format).put(binary.bytes)
            if (!file(key).writeWhole(bytes.array())) Log.w(TAG, "the program $key was not kept")
        }
    }

    override fun forget(key: String) {
        logged("forget the program $key") {
            val file = file(key)
            if (file.exists() && !file.delete()) Log.w(TAG, "the program $key could not be removed")
        }
    }

    private fun file(key: String): File {
        pruned
        return File(folder, key)
    }

    private inline fun <T> logged(
        what: String,
        block: () -> T,
    ): T? =
        runCatchingCancellable(block)
            .onFailure { Log.w(TAG, "could not $what", it) }
            .getOrNull()
}
