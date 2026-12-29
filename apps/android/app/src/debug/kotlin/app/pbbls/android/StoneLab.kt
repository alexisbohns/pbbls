package app.pbbls.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.opengl.EGL14
import android.opengl.GLES30
import android.os.Build
import android.os.Debug
import android.os.Process
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.stones.EngineStone
import app.pbbls.android.core.common.stones.GoldenStones
import app.pbbls.android.core.common.stones.StoneFields
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.StoneLayouts
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.StonePolarity
import app.pbbls.android.core.common.stones.signFrom
import app.pbbls.android.core.common.stones.stoneFor
import app.pbbls.android.core.common.stones.stoneUniforms
import app.pbbls.android.core.data.stones.BakedBirth
import app.pbbls.android.core.data.stones.ProgramStore
import app.pbbls.android.core.data.stones.StoneHint
import app.pbbls.android.core.data.stones.StonePictureSize
import app.pbbls.android.core.data.stones.StoneRenderer
import app.pbbls.android.core.designsystem.ContrastLevel
import app.pbbls.android.core.designsystem.SpineColors
import app.pbbls.android.core.designsystem.pebblesColorScheme
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.concurrent.locks.LockSupport
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Every line the lab leaves in the log. */
internal const val STONE_LAB_TAG = "stones-lab"

/** Density of the golden pictures, the web's. */
private const val GOLDEN_DENSITY = 2f

/** The size a stone has in a list. */
internal const val LIST_SIZE = 56

/** The plan's limit for the graphics memory nine materials add, megabytes. */
private const val MEMORY_LIMIT = 65

/** Long enough to read `dumpsys meminfo` from outside, milliseconds. */
private const val MEMORY_PAUSE = 6000L

/** The size whose graphics memory was measured in December, for the same comparison. */
private const val MEMORY_SIZE = 88

/** The golden births' first rows: one of each pair of a stone and a birth. */
private const val BIRTH_PAIRS = 23

/** The widest a stone is during the ceremony, and the size its images are compared with the web's at. */
private const val HERO_SIZE = 168
private const val COMPARED_SIZE = 96

/** The film is played this much faster, so that the run is short: its images cost the same. */
private const val BIRTH_HURRY = 2.0

/** An image a frame of a 60 Hz screen, at most. */
private const val SCREEN_FRAME_MS = 16.6

/** The reference drawings with more points than a hand makes: a list of ordinary stones leaves them out. */
internal val DENSE_DRAWINGS = setOf("rain", "endless", "longwinded")

/** `TIED` in `packages/stones/scripts/golden-set.ts`: the malachite whose sample points tie. */
private val TIED =
    GoldenStones.Input(
        positiveness = 1,
        intensity = 2,
        families = listOf("anger"),
        sign = "dotted",
        pebbleId = "bed1a458-3207-4574-874b-1a72658e88e7",
        displayed = 240,
    )

internal inline fun millis(block: () -> Unit): Double {
    val start = System.nanoTime()
    block()
    return (System.nanoTime() - start) / 1e6
}

internal fun rounded(value: Double) = (value * 100).roundToInt() / 100.0

/** What a run says of a list of durations, milliseconds. */
internal fun List<Double>.summary(): JSONObject {
    val sorted = sorted()
    if (sorted.isEmpty()) return JSONObject().put("count", 0)

    fun at(share: Double) = rounded(sorted[(ceil(share * size).toInt() - 1).coerceAtLeast(0)])
    return JSONObject()
        .put("count", size)
        .put("median", at(0.5))
        .put("p95", at(0.95))
        .put("worst", at(1.0))
}

/** How a run is asked to be done. */
internal class StoneLabOptions(
    /** Times each thing is measured once warm. */
    val times: Int,
    /** The material whose dense stone is laid out while nothing is warm. */
    val first: String,
    /** At the screen's own priority, not at the one the app gives its stones. */
    val urgent: Boolean,
    /** How long the light leans the one matter [first]; 0, all nine for a few seconds each. */
    val seconds: Int,
    /** Side of what a moving light is drawn in, for one of the picture. The app's own is 1. */
    val movingScale: Float,
    /** Whether a light tells the phone how fast it wants to be. */
    val hint: Boolean,
)

/**
 * The runs of the stone lab but the scroll. Every one is called on the lab's own thread, gives its report, and writes its
 * pictures in [folder].
 */
internal class StoneLab(
    private val context: Context,
    val folder: File,
    private val say: (String) -> Unit,
) {
    val density: Float = context.resources.displayMetrics.density

    /** The last pictures to look at, one per theme. */
    var sheets: List<Bitmap> = emptyList()
        private set

    private val programs = File(context.noBackupFilesDir, "stone-lab-programs")

    /** Where Android has the driver keep the programs it built (`ActivityThread.setupGraphicsSupport`). */
    private val driverCaches = context.createDeviceProtectedStorageContext().run { listOf(cacheDir, codeCacheDir) }

    /** Read before this screen draws anything. When it is not empty, a program may come back without being built. */
    private val driverCacheAtStart: JSONObject = driverCache()

    /** Whether the run under way is the first of its process: another may have left programs and warm code in memory. */
    private var isFirstRun = false

    /** Whether the driver must build every program of the run under way. */
    val isDriverCold: Boolean get() = isFirstRun && driverCacheAtStart.getLong("bytes") == 0L

    private fun driverCache(): JSONObject {
        val files = driverCaches.flatMap { folder -> folder.walk().filter { it.isFile } }
        return JSONObject()
            .put("bytes", files.sumOf { it.length() })
            .put("files", JSONObject(files.groupBy({ it.parentFile?.name.orEmpty() }, { it.length() }).mapValues { it.value.sum() }))
    }

    val runs: Map<String, (StoneLabOptions) -> JSONObject> =
        linkedMapOf(
            CLEAR to { _ -> clear() },
            "timings" to ::timings,
            "pictures" to { _ -> pictures() },
            "numbers" to { _ -> numbers() },
            "births" to ::births,
            "dense" to ::dense,
            "memory" to { _ -> memory() },
            "look" to { _ -> look() },
        )

    fun asset(name: String): InputStream = context.assets.open("stones/$name")

    /** Before every run, on the lab's thread. The run's own old reports go: were it to fail, they would pass for its own. */
    fun begin(
        name: String,
        options: StoneLabOptions,
    ) {
        Process.setThreadPriority(if (options.urgent) Process.THREAD_PRIORITY_DEFAULT else Process.THREAD_PRIORITY_BACKGROUND)
        isFirstRun = !hasRun
        hasRun = true
        val old =
            when (name) {
                // From nothing and from kept programs are read together: only a new start from nothing ends the pair.
                "timings" -> if (StoneLabPrograms(programs).isEmpty) "timings" else "timings-kept"
                "dense" -> "dense-${options.first}"
                else -> name
            }
        folder.listFiles()?.filter { it.isFile && it.name.startsWith(old) }?.forEach { it.delete() }
    }

    /** Forgets the lab's kept programs and the driver's. This process may hold them still: only the next one is cold. */
    private fun clear(): JSONObject {
        val report = JSONObject().put("before", driverCache())
        programs.deleteRecursively()
        driverCaches.forEach { folder -> folder.listFiles()?.forEach { it.deleteRecursively() } }
        val after = driverCache()
        report.put("after", after)
        if (after.getLong("bytes") > 0 || programs.exists()) report.put(FAILED, "something is left in a cache")
        return report
    }

    /** One golden stone of each material, the plain layout of a list's. Its sign is read already. */
    private fun stonesAt(displayed: Int): Map<StoneMaterial, EngineStone> =
        StoneMaterial.entries.associateWith { material ->
            val golden = GoldenStones.stones.first { it.expect.material == material.id && it.expect.px == 96 && it.input.sign != null }
            stoneFor(golden.input.toStoneInputs(displayed = displayed))
        }

    private fun StoneRenderer.draw(
        stone: EngineStone,
        displayed: Int,
        night: Boolean = false,
    ) = draw(stone, StonePictureSize(stone.px, displayed, density), night)

    /** What the phone is, asked on the thread that has just opened a renderer. */
    fun phone(): JSONObject {
        val priority = IntArray(1)
        EGL14.eglQueryContext(EGL14.eglGetCurrentDisplay(), EGL14.eglGetCurrentContext(), PRIORITY_LEVEL, priority, 0)
        return JSONObject()
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("android", Build.VERSION.SDK_INT)
            .put("density", density.toDouble())
            .put("debuggable", BuildConfig.DEBUG)
            .put("gl", listOf(GLES30.GL_RENDERER, GLES30.GL_VERSION).joinToString { GLES30.glGetString(it).orEmpty() })
            .put("contextPriority", PRIORITIES[priority[0]] ?: "not said, 0x${priority[0].toString(16)}")
            .put("driverCacheAtStart", driverCacheAtStart)
            .put("firstRunOfItsProcess", isFirstRun)
    }

    private fun <T> withRenderer(
        store: ProgramStore,
        block: (StoneRenderer) -> T,
    ): T = StoneRenderer(::asset, store).use(block)

    /** The first stone of each material, programs and all, then the same ones once everything is warm. */
    private fun timings(options: StoneLabOptions): JSONObject {
        val store = StoneLabPrograms(programs)
        val start =
            if (!store.isEmpty) {
                "kept"
            } else if (isDriverCold) {
                "none"
            } else {
                "driver-warm"
            }
        val report = JSONObject().put("programsAtStart", start)
        val stones = stonesAt(LIST_SIZE)
        lateinit var renderer: StoneRenderer
        report.put("open", rounded(millis { renderer = StoneRenderer(::asset, store) }))
        renderer.use {
            report.put("phone", phone())
            val firsts = JSONObject()
            var worst = 0.0
            for ((material, stone) in stones) {
                say("first ${material.id}")
                val prepare = millis { renderer.prepare(material) }
                val draw = millis { renderer.draw(stone, LIST_SIZE).recycle() }
                worst = maxOf(worst, prepare + draw)
                firsts.put(
                    material.id,
                    JSONObject().put("prepare", rounded(prepare)).put("firstDraw", rounded(draw)).put("both", rounded(prepare + draw)),
                )
            }
            report.put("firstStone", firsts).put("firstStoneWorst", rounded(worst)).put("programs", store.report())
            val warm = JSONObject()
            for (size in listOf(LIST_SIZE, 100, 240)) {
                val bySize = JSONObject()
                for ((material, stone) in stonesAt(size)) {
                    say("warm ${material.id} at $size")
                    renderer.draw(stone, size).recycle()
                    bySize.put(material.id, List(options.times) { millis { renderer.draw(stone, size).recycle() } }.summary())
                }
                warm.put("$size dp", bySize)
            }
            report.put("warmDraw", warm)
        }
        return report
    }

    /** The golden stones as `golden-page.ts` draws and names them. */
    private fun pictures(): JSONObject {
        val out = File(folder, "pictures").apply { deleteRecursively() }
        val store = StoneLabPrograms(programs)
        val report = JSONObject()
        withRenderer(store) { renderer ->
            report.put("phone", phone())

            fun picture(
                name: String,
                input: GoldenStones.Input,
            ) {
                val stone = stoneFor(input.toStoneInputs())
                val file = "$name-${stone.material.id}-${input.sign ?: "plain"}-${stone.px}.png"
                say(file)
                val picture = renderer.draw(stone, StonePictureSize(stone.px, input.displayed, GOLDEN_DENSITY), input.night)
                write(picture, File(out, file))
                picture.recycle()
            }
            GoldenStones.stones.forEachIndexed { i, golden -> picture("$i".padStart(2, '0'), golden.input) }
            picture("tied", TIED)
        }
        return report.put("pictures", out.list()?.size ?: 0).put("programs", store.report())
    }

    /**
     * The 23 pairs of a stone and a birth (#1692): how soon each gives its first image and how many it gives in a second, as
     * a screen would ask for them. Then five images of each, as `births-page.ts` draws and names the web's.
     */
    private fun births(options: StoneLabOptions): JSONObject {
        val out = File(folder, "births").apply { deleteRecursively() }
        val each = JSONObject()
        val pairs = GoldenStones.births.take(BIRTH_PAIRS)
        val hint = { if (options.hint) StoneHint.open(context) else null }
        val report = JSONObject().put("scale", options.movingScale.toDouble()).put("hint", options.hint).put("displayed", HERO_SIZE)
        for (golden in pairs) {
            // One renderer each: what is built for one must not serve another.
            withRenderer(StoneLabPrograms(programs)) { renderer ->
                if (!report.has("phone")) report.put("phone", phone())
                val name = "${golden.expect.material} ${golden.expect.birth}"
                say(name)
                val stone = stoneFor(golden.input.toStoneInputs(HERO_SIZE))
                val size = StonePictureSize(stone.px, HERO_SIZE, density)

                fun open() = renderer.birth(stone, size, night = false, options.movingScale, hint)
                val prepare = millis { renderer.prepareBirth(stone) }
                val before = graphicsMegabytes()
                lateinit var birth: BakedBirth
                val opened = millis { birth = open() }
                val first = millis { birth.draw(0.0) }
                val ends = birth.film.clock.ends
                val draws = mutableListOf<Double>()
                val start = System.nanoTime()
                while (true) {
                    val seconds = (System.nanoTime() - start) / 1e9 * BIRTH_HURRY
                    if (seconds >= ends) break
                    val drawn = millis { birth.draw(seconds) }
                    draws += drawn
                    LockSupport.parkNanos(((SCREEN_FRAME_MS - drawn) * 1e6).toLong())
                }
                val played = (System.nanoTime() - start) / 1e9
                val last = millis { birth.draw(ends) }
                val held = graphicsMegabytes() - before
                birth.close()
                each.put(
                    name,
                    JSONObject()
                        .put("prepare", rounded(prepare))
                        .put("open", rounded(opened))
                        .put("first", rounded(first))
                        .put("again", rounded(millis { open().use { it.draw(0.0) } }))
                        .put("imagesPerSecond", rounded(draws.size / played))
                        .put("draw", draws.summary())
                        .put("last", rounded(last))
                        .put("graphicsMB", rounded(held)),
                )
                Log.i(STONE_LAB_TAG, "birth $name: ${each[name]}")
            }
        }
        say("pictures")
        withRenderer(StoneLabPrograms(programs)) { renderer ->
            pairs.forEachIndexed { row, golden ->
                val stone = stoneFor(golden.input.toStoneInputs(COMPARED_SIZE))
                val size = StonePictureSize(stone.px, COMPARED_SIZE, GOLDEN_DENSITY)
                renderer.birth(stone, size, night = false, movingScale = 1f, hint = { null }).use { birth ->
                    val clock = birth.film.clock
                    val after = clock.ends - clock.closes
                    val cut = (clock.begins + clock.closes) / 2
                    val moments = listOf(clock.begins * 0.7, cut, clock.closes + after * 0.45, clock.closes + after * 0.9, clock.ends)
                    moments.forEachIndexed { i, seconds ->
                        val picture = birth.draw(seconds, isWhole = true).copy(Bitmap.Config.ARGB_8888, false)
                        val file = "${"$row".padStart(2, '0')}-${golden.expect.material}-${golden.expect.birth}-$i.png"
                        write(picture, File(out, file))
                        picture.recycle()
                    }
                }
            }
        }
        return report.put("births", each).put("pictures", out.list()?.size ?: 0)
    }

    private fun graphicsMegabytes(): Double =
        Debug
            .MemoryInfo()
            .also(Debug::getMemoryInfo)
            .getMemoryStat("summary.graphics")
            .toDouble() / 1024

    private fun write(
        picture: Bitmap,
        file: File,
    ) {
        file.parentFile?.mkdirs()
        check(file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }) { "${file.name} was not written" }
    }

    /** The golden numbers, found again by this phone's own arithmetic. */
    private fun numbers(): JSONObject {
        val layouts = StoneLayouts(StoneFields(::asset))
        val wrong =
            GoldenStones.stones
                .withIndex()
                .associate { (i, golden) ->
                    val stone = stoneFor(golden.input.toStoneInputs())
                    val layout = layouts.of(stone)
                    val inputs =
                        listOf(
                            stone.material.id == golden.expect.material,
                            stone.px == golden.expect.px,
                            stone.spec.seed == golden.expect.seed,
                        )
                    val numbers = GoldenStones.differences("", golden.expect, stoneUniforms(stone, layout), layout)
                    "$i" to (if (false in inputs) listOf("another stone") else emptyList()) + numbers
                }.filterValues { it.isNotEmpty() }
        return JSONObject()
            .put("stones", GoldenStones.stones.size)
            .put("right", GoldenStones.stones.size - wrong.size)
            .put("wrong", JSONObject(wrong.mapValues { (_, lines) -> JSONArray(lines) }))
            .apply { if (wrong.isNotEmpty()) put(FAILED, "${wrong.size} stones have other numbers") }
    }

    /** How long a layout takes: the two slowest known stones first, while no code is warm, then every golden stone. */
    private fun dense(options: StoneLabOptions): JSONObject {
        val drawing = GoldenStones.drawings.getValue("rain")
        val report = JSONObject().put("readingRainCold", rounded(millis { signFrom(drawing) }))
        val fields = StoneFields(::asset)
        val outlines = StoneIntensity.entries.flatMap { size -> StonePolarity.entries.map { size to it } }
        report.put("outline", outlines.map { (size, polarity) -> millis { fields.of(size, polarity) } }.summary())

        // Nothing is remembered from one layout to the next: each has its own StoneLayouts.
        fun layout(stone: EngineStone) = millis { StoneLayouts(fields).of(stone) }

        val rain =
            mapOf(
                "labradorite" to GoldenStones.Input(-1, 3, listOf("sadness"), "rain", TIED.pebbleId, 240),
                "mended-basalt" to GoldenStones.Input(-1, 3, listOf("sadness", "joy"), "rain", TIED.pebbleId, 240),
            ).mapValues { (_, input) -> stoneFor(input.toStoneInputs()) }
        require(options.first in rain) { "no dense stone of ${options.first}" }
        for ((name, stone) in rain.entries.sortedByDescending { it.key == options.first }) {
            // Only the first one meets code that has never run.
            val once = if (isFirstRun && name == options.first) "cold" else "first"
            check(stone.material.id == name) { "$name is ${stone.material.id}" }
            say("rain on $name")
            report.put(
                "rain on $name",
                JSONObject().put(once, rounded(layout(stone))).put("warm", List(options.times) { layout(stone) }.summary()),
            )
        }
        val firsts = mutableListOf<Double>()
        val warms = mutableListOf<Double>()
        val each = JSONObject()
        GoldenStones.stones.forEachIndexed { i, golden ->
            val stone = stoneFor(golden.input.toStoneInputs())
            val first = layout(stone)
            val warm = List(options.times) { layout(stone) }
            firsts += first
            warms += warm
            val name = "$i ${stone.material.id} ${golden.input.sign ?: "plain"} ${stone.px}"
            each.put(name, JSONObject().put("first", rounded(first)).put("warm", warm.summary()))
        }
        val signs = JSONObject()
        for (name in listOf("rain", "endless", "longwinded", "hatched", "scribble")) {
            val strokes = GoldenStones.drawings.getValue(name)
            signs.put(name, List(options.times) { millis { signFrom(strokes) } }.summary())
        }
        return report
            .put("goldenFirst", firsts.summary())
            .put("goldenWarm", warms.summary())
            .put("golden", each)
            .put("readingASign", signs)
            .put("coldFirst", options.first)
    }

    /**
     * The process's memory at each step, in megabytes. Graphics is what the driver and the screen hold together, so the
     * limit is on its rise, and nothing on the screen changes during the run. Each step says its name in the log, then
     * waits for whoever reads `dumpsys meminfo`: its GL mtrack is the driver's part alone.
     */
    private fun memory(): JSONObject {
        val steps = JSONObject()

        fun note(step: String): Double {
            // The driver gives memory back a little later.
            Thread.sleep(1500)
            val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
            val graphics = info.getMemoryStat("summary.graphics").toDouble() / 1024
            val total = info.getMemoryStat("summary.total-pss").toDouble() / 1024
            steps.put(step, JSONObject().put("graphics", rounded(graphics)).put("totalPss", rounded(total)))
            Log.i(STONE_LAB_TAG, "memory step, $step: graphics ${rounded(graphics)} MB")
            Thread.sleep(MEMORY_PAUSE)
            return graphics
        }

        val store = StoneLabPrograms(programs)
        val report = JSONObject()
        val stones = stonesAt(MEMORY_SIZE)
        val large = stonesAt(240)
        say("memory, leave the screen as it is")
        // The screen gives back the buffers of its last changes.
        Thread.sleep(3000)
        val read = mutableListOf(note("1 before"))
        withRenderer(store) { renderer ->
            report.put("phone", phone())
            val open = note("2 open, no material")
            for (stone in stones.values) renderer.draw(stone, MEMORY_SIZE).recycle()
            val nine = note("3 nine materials at $MEMORY_SIZE dp")
            report.put(
                "judged",
                JSONObject()
                    .put("figure", "rise of graphics from step 2 to step 3")
                    .put("megabytes", rounded(nine - open))
                    .put("limit", MEMORY_LIMIT)
                    .put("within", nine - open <= MEMORY_LIMIT),
            )
            repeat(4) { for (stone in stones.values) renderer.draw(stone, MEMORY_SIZE).recycle() }
            read += listOf(open, nine, note("4 the same, five times"))
            for (stone in large.values) renderer.draw(stone, 240).recycle()
            note("5 nine materials at 240 dp")
        }
        note("6 closed")
        if (read.any { it == 0.0 }) {
            report.remove("judged")
            report.put(FAILED, "this device does not tell its graphics memory, it reads 0")
        }
        return report.put("megabytes", steps).put("programs", store.report())
    }

    /** Every material at the size of a list beside itself, large, in both themes. */
    private fun look(): JSONObject {
        val report = JSONObject()
        val small = stonesAt(LIST_SIZE)
        val large = stonesAt(240)

        fun px(dp: Int) = dp * density
        sheets =
            withRenderer(StoneLabPrograms(programs)) { renderer ->
                report.put("phone", phone())
                listOf(false, true).map { night ->
                    val colors = SpineColors.from(pebblesColorScheme(night, ContrastLevel.STANDARD), night)
                    val sheet = createBitmap(px(408).toInt(), px(280 * small.size).toInt())
                    val canvas = Canvas(sheet)
                    canvas.drawColor(colors.ground.toArgb())
                    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.ink.toArgb() }.apply { textSize = px(12) }
                    StoneMaterial.entries.forEachIndexed { row, material ->
                        say("${material.id}, ${if (night) "night" else "day"}")

                        fun put(
                            stone: EngineStone,
                            displayed: Int,
                            x: Int,
                        ) {
                            val picture = renderer.draw(stone, displayed, night)
                            canvas.drawBitmap(
                                picture,
                                (px(x) - picture.width / 2).toInt().toFloat(),
                                (
                                    px(280 * row + 140) -
                                        picture.height / 2
                                ).toInt().toFloat(),
                                null,
                            )
                            picture.recycle()
                        }
                        put(small.getValue(material), LIST_SIZE, x = 44)
                        put(large.getValue(material), 240, x = 226)
                        canvas.drawText(material.id, px(16), px(280 * row + 20), ink)
                    }
                    sheet.also { write(it, File(folder, if (night) "look-night.png" else "look-day.png")) }
                }
            }
        return report
    }

    companion object {
        /** The key a run puts in its report when it finished but found something wrong. */
        const val FAILED = "failed"

        /** Outlives the screen, as what the driver holds does. */
        private var hasRun = false

        /** The run that must be the last of its process. */
        const val CLEAR = "clear"

        /** `EGL_CONTEXT_PRIORITY_LEVEL_IMG` and its values. */
        private const val PRIORITY_LEVEL = 0x3100
        private val PRIORITIES = mapOf(0x3101 to "high", 0x3102 to "medium", 0x3103 to "low")
    }
}
