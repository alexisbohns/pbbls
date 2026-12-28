package app.pbbls.android.core.data.stones

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Process
import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneMaterial
import java.io.File

private const val TAG = "stones"
private const val DIRECTORY = "stone-builds"

/** Crashes in a row, while a matter was built, after which it is given up. */
private const val MAX_CRASHES = 2

/** How an earlier process of this app ended. */
internal fun interface ProcessEnds {
    /** Whether [pid], alive at [aliveAt], crashed in native code. Null when the system does not know. */
    fun wasNativeCrash(
        pid: Int,
        aliveAt: Long,
    ): Boolean?
}

/** What Android remembers of them: the last few, for a while. It is a call to the system: keep it off the main thread. */
internal class SystemProcessEnds(
    private val context: Context,
) : ProcessEnds {
    override fun wasNativeCrash(
        pid: Int,
        aliveAt: Long,
    ): Boolean? =
        runCatchingCancellable {
            context
                .getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, pid, 0)
                // A number is used again: this process is the first of that number to end after it was seen alive.
                .filter { it.timestamp >= aliveAt }
                .minByOrNull { it.timestamp }
                ?.let {
                    Log.w(TAG, "process $pid ended while it built a stone's programs, reason ${it.reason}")
                    it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE
                }
        }.onFailure { Log.w(TAG, "the end of process $pid cannot be read", it) }
            .getOrNull()
}

/**
 * A driver that crashes while it builds a matter's programs takes the app with it, at every launch. So a mark is on disk
 * while a matter is built, and is left there only when the process ends. The next build asks the system why: after two
 * crashes in native code in a row the matter is not tried again, until the engine or the driver changes. A process ended
 * for another reason counts for nothing; one the system knows nothing of counts as a crash. Only a stone drawn clears the
 * count: a driver may build without a fault and crash at the first draw.
 *
 * One file per matter: the crashes counted so far, then, while it is built, the process and the time. One instance per
 * process, on one thread. [driver] names the engine and the driver.
 */
internal class StoneBuildMarks(
    private val root: File,
    private val driver: String,
    private val processEnds: ProcessEnds,
    private val pid: Int = Process.myPid(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context, renderer: String, version: String) :
        this(File(context.noBackupFilesDir, DIRECTORY), driverFolderName(renderer, version), SystemProcessEnds(context))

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
        folder
            .listFiles()
            .orEmpty()
            .filter { it.name.endsWith(PARTIAL_SUFFIX) }
            .forEach { it.removeLogged() }
    }

    /**
     * Runs [build], which has the driver build a matter's programs, or load kept ones. Null, without running it, when the
     * matter is given up. [drawn] says that it draws a stone too: a driver may put off its work until then, so the matter
     * is marked until one is drawn. Null too when a matter that crashed cannot be marked: another crash would go uncounted,
     * at every launch.
     */
    fun <T : Any> building(
        material: StoneMaterial,
        drawn: Boolean,
        build: () -> T,
    ): T? {
        if (material in this.drawn) return build()
        if (material in givenUp) return null
        val mark = File(folder, material.id)
        val crashes = crashes(mark)
        if (crashes >= MAX_CRASHES) {
            Log.e(TAG, "building ${material.id} crashed $crashes times in a row, it is not drawn on this driver any more")
            givenUp += material
            // The system forgets how a process ended: what it said is kept.
            write(mark, "$crashes")
            return null
        }
        if (!write(mark, "$crashes $pid ${now()}") && crashes > 0) {
            Log.w(TAG, "${material.id} crashed before and cannot be marked, it is not drawn until the next launch")
            givenUp += material
            return null
        }
        var isProven = false
        try {
            return build().also { isProven = drawn }
        } finally {
            if (isProven) this.drawn += material
            settle(mark, crashes = if (isProven) 0 else crashes)
        }
    }

    /** The build is over, and the process still there: only the crashes before it are left to tell. */
    private fun settle(
        mark: File,
        crashes: Int,
    ) {
        if (crashes > 0) {
            write(mark, "$crashes")
        } else if (mark.exists() && !mark.removeLogged()) {
            // An empty one counts for nothing. In place: where nothing can be removed, nothing can be renamed.
            runCatchingCancellable { mark.writeText("") }
                .onFailure { Log.w(TAG, "the mark of ${mark.name} could not be emptied", it) }
        }
    }

    /** The crashes in a row so far, the one that may have left this mark included. */
    private fun crashes(mark: File): Int {
        val fields =
            runCatchingCancellable { if (mark.exists()) mark.readText().split(' ') else emptyList() }
                .onFailure { Log.w(TAG, "the mark of ${mark.name} cannot be read", it) }
                .getOrDefault(emptyList())
        val counted = fields.getOrNull(0)?.toIntOrNull() ?: return 0
        val left = fields.getOrNull(1)?.toIntOrNull() ?: return counted
        val at = fields.getOrNull(2)?.toLongOrNull() ?: return counted
        return if (processEnds.wasNativeCrash(left, at) == false) counted else counted + 1
    }

    /** On the disk itself before it returns: a driver can take the whole phone down. False when it is not there. */
    private fun write(
        mark: File,
        text: String,
    ): Boolean =
        runCatchingCancellable { check(mark.writeWhole(text.toByteArray(), isSynced = true)) { "not renamed" } }
            .onFailure { Log.w(TAG, "the mark of ${mark.name} could not be written", it) }
            .isSuccess
}
