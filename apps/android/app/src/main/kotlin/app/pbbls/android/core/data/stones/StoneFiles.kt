package app.pbbls.android.core.data.stones

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** SHA-256, in hex, of what [fields] writes. Texts and lists are written after their length: none runs into the next. */
internal fun sha256Of(fields: DataOutputStream.() -> Unit): String {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use(fields)
    return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Unit by unit: an encoding would give two broken characters the same bytes. */
internal fun DataOutputStream.writeText(text: String) {
    writeInt(text.length)
    writeChars(text)
}

/** Written beside, then renamed over, so a write cut short never leaves half a file. False when it was not kept. */
@Throws(IOException::class)
internal fun File.writeWhole(bytes: ByteArray): Boolean {
    parentFile?.mkdirs()
    val partial = File.createTempFile("$name.", ".partial", parentFile)
    try {
        partial.writeBytes(bytes)
        return partial.renameTo(this)
    } finally {
        // Gone already when it was renamed.
        partial.delete()
    }
}
