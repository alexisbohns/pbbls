package app.pbbls.android

import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.data.stones.ProgramBinary
import app.pbbls.android.core.data.stones.ProgramStore
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer

/** The lab's kept programs, one file each, and what became of every program asked for since it was made. */
internal class StoneLabPrograms(
    folder: File,
) : ProgramStore {
    private val folder = File(folder, StoneData.ENGINE_VERSION).apply { mkdirs() }
    private val fates = sortedMapOf<String, String>()

    val isEmpty: Boolean get() = folder.list().isNullOrEmpty()

    override fun read(key: String): ProgramBinary? {
        val file = File(folder, key)
        fates[key] = if (file.exists()) ACCEPTED else "built, and its binary is not kept"
        if (!file.exists()) return null
        val bytes = ByteBuffer.wrap(file.readBytes())
        return ProgramBinary(bytes.getInt(), ByteArray(bytes.remaining()).also(bytes::get))
    }

    /** Called for a program that was just built: one that was read before was refused. */
    override fun write(
        key: String,
        binary: ProgramBinary,
    ) {
        fates[key] = if (fates[key] == ACCEPTED) "kept binary refused, built again" else "built, and its binary is kept"
        val bytes = ByteBuffer.allocate(Int.SIZE_BYTES + binary.bytes.size).putInt(binary.format).put(binary.bytes)
        File(folder, key).writeBytes(bytes.array())
    }

    override fun forget(key: String) {
        File(folder, key).delete()
    }

    fun report() = JSONObject(fates as Map<*, *>)

    private companion object {
        const val ACCEPTED = "kept binary accepted"
    }
}

/** Builds every program, and keeps none. */
internal object NoPrograms : ProgramStore {
    override fun read(key: String): ProgramBinary? = null

    override fun write(
        key: String,
        binary: ProgramBinary,
    ) = Unit

    override fun forget(key: String) = Unit
}
