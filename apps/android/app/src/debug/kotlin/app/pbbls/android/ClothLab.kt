package app.pbbls.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Debug
import android.util.Log
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.cloth.ClothPiece
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPainting
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.ClothPictureStoring
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.cloth.GlClothStudios
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

internal const val CLOTH_LAB_TAG = "cloth-lab"

/** The limits of the plan, on the Pixel 8. */
private const val BAND_LIMIT_MS = 100.0
private const val SAND_LIMIT_MS = 113.0
private const val DISK_LIMIT_MS = 10.0
private const val MEMORY_LIMIT_MB = 40.0

/** Pictures drawn while the memory is watched. */
private const val MEMORY_DRAWINGS = 40

/** A piece laid on its paper, the patch over it. */
internal class ClothLabDrawn(
    val cloth: Bitmap,
    val patch: Bitmap?,
)

/**
 * The runs of the cloth lab. Each gives its report and writes its pictures in [folder]. Its studios are the app's own,
 * on [thread].
 */
internal class ClothLab(
    private val context: Context,
    val folder: File,
    thread: CoroutineDispatcher,
    private val say: (String) -> Unit,
) {
    val density: Float = context.resources.displayMetrics.density
    val set by lazy { ClothLabSet(context) }
    private val studios = GlClothStudios(context, thread)

    /** Where the app keeps the compiled programs, and where the driver does. */
    private val programs = File(context.noBackupFilesDir, "cloth-programs")
    private val driverCaches = context.createDeviceProtectedStorageContext().run { listOf(cacheDir, codeCacheDir) }

    /** Read before anything is drawn: when both are empty, every program of this process is built from nothing. */
    private val keptAtStart = programs.walk().any { it.isFile }
    private val driverBytesAtStart = driverBytes()

    private fun driverBytes() = driverCaches.sumOf { folder -> folder.walk().filter { it.isFile }.sumOf { it.length() } }

    /** Forgets the kept programs and the driver's. This process may hold them still: only the next one is cold. */
    fun clear(): JSONObject {
        programs.deleteRecursively()
        driverCaches.forEach { folder -> folder.listFiles()?.forEach { it.deleteRecursively() } }
        return JSONObject().put("driverBytes", driverBytes()).put("programs", programs.exists())
    }

    /**
     * The first pictures asked of the app's own queue some seconds after [ClothPicturing.prepare], from asked to there.
     * In a process with no kept program, after `clear`, this is the first cover after an install.
     */
    suspend fun prepared(
        cloth: ClothPicturing,
        sandFirst: Boolean,
    ): JSONObject {
        File(context.cacheDir, "cloth-pictures").deleteRecursively()
        cloth.prepare()
        say("prepared, wait")
        delay(PREPARING_MS)
        val pieces = listOf("band" to set.cover(), "sand" to set.sand("charge")).let { if (sandFirst) it.reversed() else it }
        val report =
            JSONObject()
                .put("programs", if (keptAtStart) "kept" else "cold")
                .put("driverBytesAtStart", driverBytesAtStart)
                .put("first", pieces.first().first)
        for ((name, piece) in pieces) {
            val (shown, took) = measureTimedValue { cloth.ask(job(piece)).first { it !is ClothPicture.Waiting } }
            report.put(name, JSONObject().put("ms", hundredths(took)).put("drawn", shown is ClothPicture.Ready))
        }
        return report
    }

    /**
     * As [prepared] but past the queue and the store: a studio prepares, then paints, and each picture says where its
     * time went. It tells the drawing's own cost from the queue's.
     */
    suspend fun preparedAlone(sandFirst: Boolean): JSONObject {
        val pieces = listOf("band" to set.cover(), "sand" to set.sand("charge")).let { if (sandFirst) it.reversed() else it }
        val report =
            JSONObject()
                .put("programs", if (keptAtStart) "kept" else "cold")
                .put("first", pieces.first().first)
        val (painting, opening) = measureTimedValue { studios.open() }
        try {
            val (_, preparing) = measureTimedValue { painting.prepare() }
            report.put("openMs", hundredths(opening)).put("prepareMs", hundredths(preparing))
            say("prepared alone, wait")
            delay(PREPARING_MS)
            for ((name, piece) in pieces) {
                val (painted, took) = measureTimedValue { studios.paintMeasured(painting, job(piece)) }
                val parts = painted.second
                report.put(
                    name,
                    JSONObject().put("ms", hundredths(took)).put("parts", partsOf(parts.plan, parts.names, parts.gl)),
                )
            }
        } finally {
            painting.close()
        }
        return report
    }

    /** A full sand and a band read back from the store, the median of [times]. */
    suspend fun disk(
        store: ClothPictureStoring,
        times: Int,
    ): JSONObject {
        val report = JSONObject()
        for ((name, piece) in listOf("band" to set.cover(), "sand" to set.sand("charge"))) {
            val job = job(piece)
            val drawn = withPainting { it.paint(job) }
            store.write(job.key, drawn)
            val reads = List(times) { measureTimedValue { checkNotNull(store.read(job.key)) } }.map { ms(it.duration) }
            report.put(
                name,
                JSONObject().put("medianMs", hundredths(median(reads))).put("maxMs", hundredths(reads.max())),
            )
        }
        return report
    }

    private fun job(
        piece: ClothPiece,
        night: Boolean = false,
    ) = ClothJob(piece, density, night)

    private suspend fun <T> withPainting(block: suspend (ClothPainting) -> T): T {
        val painting = studios.open()
        return try {
            block(painting)
        } finally {
            painting.close()
        }
    }

    suspend fun draw(
        painting: ClothPainting,
        picture: ClothLabPicture,
    ) = ClothLabDrawn(
        painting.paint(job(picture.piece, picture.night)),
        picture.patch?.let { painting.paint(job(it, picture.night)) },
    )

    /** The pictures of [page], for the screen. */
    suspend fun look(page: ClothLabPage): List<Pair<ClothLabPicture, ClothLabDrawn>> =
        withPainting { painting -> set.pictures().filter { it.page == page }.map { it to draw(painting, it) } }

    /**
     * Every picture, clear as the engine draws it, with what it was asked in `set.json`, and what each took. Those with
     * a patch over them, and the sand, are also written on their paper.
     */
    suspend fun pictures(paperOf: (ClothPaper) -> Int): JSONObject {
        val out = File(folder, "pictures").apply { deleteRecursively() }.also { it.mkdirs() }
        val asked = JSONArray()
        val times = JSONObject()
        withPainting { painting ->
            set.pictures().forEachIndexed { i, picture ->
                val name = "%03d-%s".format(i + 1, picture.name)
                say("picture $name")
                val (bitmap, timings) = studios.paintMeasured(painting, job(picture.piece, picture.night))
                write(bitmap, File(out, "$name.png"))
                times.put(
                    name,
                    JSONObject()
                        .put("ms", hundredths(timings.plan + timings.names + timings.gl))
                        .put("width", bitmap.width)
                        .put("height", bitmap.height),
                )
                val patch = picture.patch?.let { painting.paint(job(it, picture.night)) }
                val isOnPaper = patch != null || picture.page == ClothLabPage.SAND
                if (isOnPaper) {
                    val laid = laid(bitmap, patch, picture.patchAt, paperOf(picture.paper))
                    write(laid, File(out, "$name-on-paper.png"))
                }
                asked.put(
                    JSONObject()
                        .put("name", name)
                        .put("piece", picture.piece.json())
                        .put("night", picture.night)
                        .put("paper", "#%06x".format(paperOf(picture.paper) and 0xFFFFFF))
                        .put("onPaper", isOnPaper)
                        .put("patch", picture.patch?.json() ?: JSONObject.NULL)
                        .put("patchAt", picture.patchAt),
                )
            }
        }
        File(folder, "set.json").writeText(JSONObject().put("density", density.toDouble()).put("pictures", asked).toString())
        return JSONObject().put("density", density.toDouble()).put("times", times)
    }

    private fun laid(
        cloth: Bitmap,
        patch: Bitmap?,
        patchAt: Double,
        paper: Int,
    ): Bitmap {
        val laid = createBitmap(cloth.width, cloth.height)
        // A canvas has a `density` of its own.
        val patchTop = patch?.let { (patchAt + CLOTH_LAB_PAD) * density - it.height / 2.0 }
        Canvas(laid).apply {
            drawColor(paper)
            drawBitmap(cloth, 0f, 0f, null)
            if (patch != null && patchTop != null) {
                drawBitmap(patch, (cloth.width - patch.width) / 2f, patchTop.toFloat(), null)
            }
        }
        return laid
    }

    private fun write(
        bitmap: Bitmap,
        file: File,
    ) {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "no PNG for ${file.name}" } }
    }

    /**
     * The first drawing of the process and the median of [times] more, for the cover's band and the fullest sand.
     * [sandFirst] says which is drawn first: only that one meets a driver that has built nothing.
     */
    suspend fun timings(
        times: Int,
        sandFirst: Boolean,
    ): JSONObject {
        val report =
            JSONObject()
                .put("density", density.toDouble())
                .put("programs", if (keptAtStart) "kept" else "cold")
                .put("driverBytesAtStart", driverBytesAtStart)
        val pieces = listOf("band" to set.cover(), "sand" to set.sand("charge")).let { if (sandFirst) it.reversed() else it }
        report.put("first", pieces.first().first)
        val (painting, opening) = measureTimedValue { studios.open() }
        report.put("openMs", hundredths(opening))
        try {
            for ((name, piece) in pieces) {
                say("timings, $name")
                val job = job(piece)
                val first = measureTimedValue { studios.paintMeasured(painting, job) }
                val parts = first.value.second
                val again = List(times) { studios.paintMeasured(painting, job) }
                val totals = again.map { ms(it.second.plan + it.second.names + it.second.gl) }
                val limit = if (name == "band") BAND_LIMIT_MS else SAND_LIMIT_MS
                val median = median(totals)
                report.put(
                    name,
                    JSONObject()
                        .put("width", first.value.first.width)
                        .put("height", first.value.first.height)
                        .put("firstMs", hundredths(first.duration))
                        .put("firstParts", partsOf(parts.plan, parts.names, parts.gl))
                        .put("medianMs", hundredths(median))
                        .put("worstMs", hundredths(totals.max()))
                        .put(
                            "medianParts",
                            JSONObject()
                                .put("plan", hundredths(median(again.map { ms(it.second.plan) })))
                                .put("names", hundredths(median(again.map { ms(it.second.names) })))
                                .put("gl", hundredths(median(again.map { ms(it.second.gl) }))),
                        ).put("limitMs", limit)
                        .put("within", ms(first.duration) <= limit && median <= limit)
                        .put("disk", disk(first.value.first, times)),
                )
            }
        } finally {
            painting.close()
        }
        return report
    }

    private fun partsOf(
        plan: Duration,
        names: Duration,
        gl: Duration,
    ) = JSONObject().put("plan", hundredths(plan)).put("names", hundredths(names)).put("gl", hundredths(gl))

    /** A lossless WebP of the picture, written and read back: what keeping it costs, the app's store apart. */
    private fun disk(
        picture: Bitmap,
        times: Int,
    ): JSONObject {
        val file = File(context.cacheDir, "cloth-lab.webp")
        val writing =
            measureTimedValue {
                file.outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 50, it) }
            }.duration
        val reads =
            List(times) {
                val start = TimeSource.Monotonic.markNow()
                checkNotNull(BitmapFactory.decodeFile(file.path)).recycle()
                ms(start.elapsedNow())
            }
        return JSONObject()
            .put("bytes", file.length())
            .put("writeMs", hundredths(writing))
            .put("readMedianMs", hundredths(median(reads)))
            .put("limitMs", DISK_LIMIT_MS)
            .also { file.delete() }
    }

    /** The most the process holds while the cover's band and the fullest sand are drawn over and over, above rest. */
    suspend fun memory(drawings: Int = MEMORY_DRAWINGS): JSONObject =
        coroutineScope {
            say("memory, leave the screen as it is")
            delay(3000)
            val rest = held()
            val restParts = parts()
            var peakParts = restParts
            var peak = rest
            var samples = 0
            val watch =
                async(Dispatchers.Default) {
                    while (isActive) {
                        val now = held()
                        if (now > peak) {
                            peak = now
                            peakParts = parts()
                        }
                        samples++
                        delay(1)
                    }
                }
            withPainting { painting ->
                val jobs = listOf(job(set.cover()), job(set.sand("charge")))
                repeat(drawings) { painting.paint(jobs[it % jobs.size]).recycle() }
            }
            watch.cancel()
            watch.join()
            JSONObject()
                .put("restMb", hundredths(rest))
                .put("peakMb", hundredths(peak))
                .put("riseMb", hundredths(peak - rest))
                .put("restParts", restParts)
                .put("peakParts", peakParts)
                .put("samples", samples)
                .put("limitMb", MEMORY_LIMIT_MB)
                .put("within", peak - rest <= MEMORY_LIMIT_MB)
        }

    /** Total PSS, the graphics' memory included, megabytes. */
    private fun held(): Double {
        val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        return info.getMemoryStat("summary.total-pss").toDouble() / 1024
    }

    /** What [held] is made of, kilobytes, as the system sorts it. */
    private fun parts(): JSONObject {
        val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        return JSONObject(info.memoryStats.filterKeys { it.startsWith("summary.") }.toSortedMap() as Map<*, *>)
    }

    fun log(what: String) {
        Log.i(CLOTH_LAB_TAG, what)
    }
}

/** Long past what the two programs take to build. */
private const val PREPARING_MS = 8000L

private fun ms(duration: Duration) = duration.inWholeMicroseconds / 1000.0

private fun hundredths(value: Double) = (value * 100).roundToInt() / 100.0

private fun hundredths(duration: Duration) = hundredths(ms(duration))

private fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val half = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[half] else (sorted[half - 1] + sorted[half]) / 2
}
