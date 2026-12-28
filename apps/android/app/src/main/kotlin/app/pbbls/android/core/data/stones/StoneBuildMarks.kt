package app.pbbls.android.core.data.stones

import android.content.Context
import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneMaterial
import java.io.File
import java.io.FileOutputStream

private const val TAG = "stones"
private const val DIRECTORY = "stone-builds"

/** Unfinished builds in a row after which a matter is given up. */
private const val MAX_UNFINISHED = 2

/**
 * A driver that crashes while it builds a matter's programs takes the app with it, at every launch. So a mark is on disk
 * while a matter is built, and only a killed process leaves one: after two in a row the matter is not tried again, until
 * the engine or the driver changes.
 *
 * One file per matter, one byte per unfinished build. One instance per process, on one thread. [driver] names the engine
 * and the driver.
 */
internal class StoneBuildMarks(
    private val root: File,
    private val driver: String,
) {
    constructor(context: Context, renderer: String, version: String) :
        this(File(context.noBackupFilesDir, DIRECTORY), driverFolderName(renderer, version))

    private val folder = File(root, driver)

    /** This process has drawn a stone of these: their programs are built for good. */
    private val drawn = mutableSetOf<StoneMaterial>()
    private val givenUp = mutableSetOf<StoneMaterial>()

    init {
        root
            .listFiles()
            .orEmpty()
            .filter { it.name != driver }
            .forEach { it.removeLogged() }
    }

    /**
     * Runs [build], which has the driver build a matter's programs, or load kept ones. Null, without running it, when the
     * matter is given up. [drawn] says that it draws a stone too: a driver may put off its work until then, so the matter
     * is marked until one is drawn.
     */
    fun <T : Any> building(
        material: StoneMaterial,
        drawn: Boolean,
        build: () -> T,
    ): T? {
        if (material in this.drawn) return build()
        if (isGivenUp(material)) return null
        val mark = File(folder, material.id)
        add(mark)
        val result =
            try {
                build()
            } finally {
                if (mark.exists()) mark.removeLogged()
            }
        if (drawn) this.drawn += material
        return result
    }

    private fun isGivenUp(material: StoneMaterial): Boolean {
        if (material in givenUp) return true
        val unfinished = File(folder, material.id).length()
        if (unfinished < MAX_UNFINISHED) return false
        givenUp += material
        Log.e(TAG, "building ${material.id} ended the app $unfinished times in a row, it is not drawn on this driver any more")
        return true
    }

    /** On the disk itself before it returns: a driver can take the whole phone down. */
    private fun add(mark: File) {
        runCatchingCancellable {
            folder.mkdirs()
            FileOutputStream(mark, true).use {
                it.write(1)
                it.fd.sync()
            }
        }.onFailure { Log.w(TAG, "the build of ${mark.name} could not be marked", it) }
    }
}
