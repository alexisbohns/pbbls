package app.pbbls.android.core.data.stones

import android.os.Build
import android.util.Log
import app.pbbls.android.core.common.stones.StoneData
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** What a write leaves behind when the process is killed in the middle of it. */
internal const val PARTIAL_SUFFIX = ".partial"

private const val DRIVER_LETTERS = 16

/** Removes a file or a whole tree, and says whether it is gone. */
internal fun File.removeLogged(): Boolean {
    val gone = deleteRecursively()
    if (!gone) Log.w("stones", "could not remove $name")
    return gone
}

/** SHA-256, in hex, of what [fields] writes. Texts and lists are written after their length: none runs into the next. */
internal fun sha256Of(fields: DataOutputStream.() -> Unit): String {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use(fields)
    return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Names what only this engine, on this driver, may use. [renderer] and [version] are `GL_RENDERER` and `GL_VERSION`. */
internal fun driverFolderName(
    renderer: String,
    version: String,
    fingerprint: String = Build.FINGERPRINT,
    engine: String = StoneData.ENGINE_VERSION,
): String {
    val driver =
        sha256Of {
            writeText(renderer)
            writeText(version)
            writeText(fingerprint)
        }
    return "$engine-${driver.take(DRIVER_LETTERS)}"
}

/** Unit by unit: an encoding would give two broken characters the same bytes. */
internal fun DataOutputStream.writeText(text: String) {
    writeInt(text.length)
    writeChars(text)
}

/**
 * Written beside, then renamed over, so a write cut short never leaves half a file. False when it was not kept. When
 * [isSynced], it is on the disk itself before this returns.
 */
@Throws(IOException::class)
internal fun File.writeWhole(
    bytes: ByteArray,
    isSynced: Boolean = false,
): Boolean {
    parentFile?.mkdirs()
    val partial = File.createTempFile("$name.", PARTIAL_SUFFIX, parentFile)
    try {
        partial.writeBytes(bytes)
        if (isSynced) partial.sync()
        val isKept = partial.renameTo(this)
        // Once more, for its new name.
        if (isKept && isSynced) sync()
        return isKept
    } finally {
        // Gone already when it was renamed.
        partial.delete()
    }
}

private fun File.sync() = FileOutputStream(this, true).use { it.fd.sync() }
