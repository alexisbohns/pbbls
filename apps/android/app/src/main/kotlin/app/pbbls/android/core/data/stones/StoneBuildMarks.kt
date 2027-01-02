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

/** Crashes, all matters together, after which a phone that never drew a stone is given up. */
private const val MAX_CRASHES_BEFORE_ANY = 4

/** The file that says a stone was drawn on this driver, beside the marks. No matter has that name. */
internal const val DRAWN = "drawn"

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
    private val tag: String = TAG,
    /** Whose programs were being built, for the log. */
    private val whose: String = "a stone's",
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
                    Log.w(tag, "process $pid ended while it built $whose programs, reason ${it.reason}")
                    it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE
                }
        }.onFailure { Log.w(tag, "the end of process $pid cannot be read", it) }
            .getOrNull()
}

/**
 * A driver that crashes while it builds a matter's programs takes the app with it, at every launch. So a mark is on disk
 * while a matter is built, and is left there only when the process ends. The next build asks the system why: after two
 * crashes in native code in a row the matter is not tried again, until the engine or the driver changes. A process ended
 * for another reason counts for nothing; one the system knows nothing of counts as a crash. Only a stone drawn clears the
 * count: a driver may build without a fault and crash at the first draw.
 *
 * A driver may also crash on what every matter shares. While no stone was ever drawn on this driver, four crashes in all
 * give the phone up. A phone where two matters alone are bad must not end there: until a stone is drawn, those that
 * crashed are [doubtful], to be tried after the others, so that a good one comes before the fourth crash if any is asked.
 *
 * One file per matter: the crashes counted so far, then, while it is built, the process and the time. One more, [DRAWN],
 * once a stone was drawn. One instance per process, on one thread. [driver] names the engine and the driver.
 *
 * The stones' are [StoneBuildMarks]; the cloth has its own, of its matters, in a folder of its own.
 */
internal open class BuildMarks<M : Any>(
    private val root: File,
    private val driver: String,
    private val processEnds: ProcessEnds,
    matters: List<M>,
    /** Names a matter's file, and the matter in the logs. */
    private val nameOf: (M) -> String,
    private val tag: String,
    /** What is drawn, for the logs. */
    private val noun: String,
    private val pid: Int,
    private val now: () -> Long,
) {
    private val folder = File(root, driver)
    private val proof = File(folder, DRAWN)
    private var hasEverDrawn = proof.exists()

    /** This process has drawn a stone of these: their programs are built for good. */
    private val drawn = mutableSetOf<M>()
    private val givenUp = mutableSetOf<M>()

    /** The crashes in a row of each matter that has any. */
    private val crashes = mutableMapOf<M, Int>()
    private val isPhoneGivenUp: Boolean

    /** The matters that crashed, while no stone was ever drawn. */
    val doubtful: Set<M> get() = if (hasEverDrawn) emptySet() else crashes.keys.toSet()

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
        for (material in matters) {
            val counted = countCrashes(File(folder, nameOf(material)))
            if (counted > 0) crashes[material] = counted
        }
        val total = crashes.values.sum()
        isPhoneGivenUp = !hasEverDrawn && total >= MAX_CRASHES_BEFORE_ANY
        if (isPhoneGivenUp) Log.e(tag, "$total crashes and no $noun ever drawn, none is drawn on this driver any more")
    }

    /**
     * Runs [build], which has the driver build a matter's programs, or load kept ones. Null, without running it, when the
     * matter or the phone is given up, or when a matter that crashed cannot be marked: another crash would go uncounted,
     * at every launch. [drawn] says that it draws a stone too: a driver may put off its work until then, so the matter is
     * marked until one is drawn.
     */
    fun <T : Any> building(
        material: M,
        drawn: Boolean,
        build: () -> T,
    ): T? {
        if (material in this.drawn) return build()
        if (isPhoneGivenUp || material in givenUp) return null
        val mark = File(folder, nameOf(material))
        val before = crashes[material] ?: 0
        if (before >= MAX_CRASHES) {
            Log.e(tag, "building ${nameOf(material)} crashed $before times in a row, it is not drawn on this driver any more")
            givenUp += material
            return null
        }
        if (!write(mark, "$before $pid ${now()}") && before > 0) {
            Log.w(tag, "${nameOf(material)} crashed before and cannot be marked, it is not drawn until the next launch")
            givenUp += material
            return null
        }
        var isProven = false
        try {
            return build().also { isProven = drawn }
        } finally {
            if (isProven) prove(material)
            settle(mark, crashes = if (isProven) 0 else before)
        }
    }

    private fun prove(material: M) {
        drawn += material
        crashes -= material
        hasEverDrawn = true
        if (!proof.exists()) write(proof, "")
    }

    /** The build is over: only the crashes are left to tell. */
    private fun settle(
        mark: File,
        crashes: Int,
    ) {
        if (crashes > 0) {
            write(mark, "$crashes")
        } else if (mark.exists() && !mark.removeLogged()) {
            // An empty one counts for nothing. In place: where nothing can be removed, nothing can be renamed.
            runCatchingCancellable { mark.writeText("") }
                .onFailure { Log.w(tag, "the mark of ${mark.name} could not be emptied", it) }
        }
    }

    /**
     * The crashes in a row so far, the one that may have left this mark included. The system forgets how a process ended:
     * what it says is kept.
     */
    private fun countCrashes(mark: File): Int {
        val fields =
            runCatchingCancellable { if (mark.exists()) mark.readText().split(' ') else emptyList() }
                .onFailure { Log.w(tag, "the mark of ${mark.name} cannot be read", it) }
                .getOrDefault(emptyList())
        val counted = fields.getOrNull(0)?.toIntOrNull() ?: return 0
        val left = fields.getOrNull(1)?.toIntOrNull() ?: return counted
        val at = fields.getOrNull(2)?.toLongOrNull() ?: return counted
        val total = if (processEnds.wasNativeCrash(left, at) == false) counted else counted + 1
        settle(mark, total)
        return total
    }

    /** On the disk itself before it returns: a driver can take the whole phone down. False when it is not there. */
    private fun write(
        mark: File,
        text: String,
    ): Boolean =
        runCatchingCancellable { check(mark.writeWhole(text.toByteArray(), isSynced = true)) { "not renamed" } }
            .onFailure { Log.w(tag, "the mark of ${mark.name} could not be written", it) }
            .isSuccess
}

/** [BuildMarks] of the stones' matters. */
internal class StoneBuildMarks(
    root: File,
    driver: String,
    processEnds: ProcessEnds,
    pid: Int = Process.myPid(),
    now: () -> Long = System::currentTimeMillis,
) : BuildMarks<StoneMaterial>(root, driver, processEnds, StoneMaterial.entries, StoneMaterial::id, TAG, "stone", pid, now) {
    constructor(context: Context, renderer: String, version: String) :
        this(File(context.noBackupFilesDir, DIRECTORY), driverFolderName(renderer, version), SystemProcessEnds(context))
}
