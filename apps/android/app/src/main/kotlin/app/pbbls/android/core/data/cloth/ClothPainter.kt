package app.pbbls.android.core.data.cloth

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES30
import android.os.Build
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothColumn
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothLines
import app.pbbls.android.core.common.cloth.ClothMaterial
import app.pbbls.android.core.common.cloth.ClothPlan
import app.pbbls.android.core.common.cloth.ClothPlanner
import app.pbbls.android.core.common.cloth.ClothUniform
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.stones.ProgramBinary
import app.pbbls.android.core.data.stones.ProgramStore
import app.pbbls.android.core.data.stones.StoneEgl
import app.pbbls.android.core.data.stones.StoneFormat
import app.pbbls.android.core.data.stones.StoneGl
import app.pbbls.android.core.data.stones.StoneGlException
import app.pbbls.android.core.data.stones.StoneProgram
import app.pbbls.android.core.data.stones.StoneProgramFiles
import app.pbbls.android.core.data.stones.StoneTextures
import app.pbbls.android.core.data.stones.sha256Of
import app.pbbls.android.core.data.stones.writeText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Of the programs' folder, apart from the stones': each engine removes what it does not know in its own. */
private const val DIRECTORY = "cloth-programs"

/** Enough of a program's digest to tell its source from another. */
private const val KEY_LETTERS = 16

private const val VERTEX = "cloth.vert"
private const val SAND = "cloth_sand"

/** Every texture a pass may read has its own unit, so none is ever read through another's. */
private val UNITS = listOf("tThread", "tOutline", "tNames", "tRelief", "tDye")

/**
 * Two drawn pixels to one each way: a single tap between four of them gives their mean. The Android app's own, as its
 * source is not among the engine's.
 */
private const val REDUCE = """#version 300 es
precision highp float;out vec4 o0;uniform sampler2D tLit;uniform vec2 uFrom;
void main(){o0=textureLod(tLit,(gl_FragCoord.xy*2.+uFrom)/vec2(textureSize(tLit,0)),0.);}"""

/** What one picture cost, for the lab. */
internal class ClothTimings(
    val plan: Duration,
    val names: Duration,
    /** The programs the first time, the textures, the passes and the reading back. */
    val gl: Duration,
)

/** The working textures of cotton and patches, as large as the largest column: they take turns. */
private class Working(
    val relief: Int,
    val dye: Int,
    val lit: Int,
)

/**
 * Runs the passes of a [ClothPlan], as `renderer.ts` and `ClothPainter.swift` do: for each column a weave, its light,
 * then the reduction. The sand has one pass. It keeps its programs and nothing else: a picture's textures go with it.
 *
 * Row 0 of a picture is the top of the cloth: a pass draws the top into the first row, which is the first row read back.
 *
 * It belongs to the thread that made it, and wants that thread to itself ([StoneEgl]). Throws [StoneGlException]; after
 * one that says `lost`, only [close] is left to call.
 */
internal class ClothPainter(
    private val shader: (String) -> String,
    private val programs: ProgramStore,
) : AutoCloseable {
    private val owner = Thread.currentThread()
    private val egl = StoneEgl()
    private val gl =
        try {
            StoneGl().also { requireFloats(it) }
        } catch (e: StoneGlException) {
            egl.close()
            throw e
        }
    private val widest = IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, it, 0) }[0]
    private val built = mutableMapOf<String, StoneProgram>()

    /** Where a picture is read back, kept from one to the next. */
    private var read = ByteBuffer.allocateDirect(0)

    private var lost = false
    private var closed = false

    /** The weave keeps height and distance in two floats: the half floats the stones also take are not enough. */
    private fun requireFloats(made: StoneGl) {
        val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().split(' ')
        if ("GL_EXT_color_buffer_float" in extensions) return
        made.close()
        throw StoneGlException("cloth: this phone cannot draw into float textures", lost = false)
    }

    /** Builds the programs that draw [material], or loads the kept ones, and draws nothing. */
    fun prepare(material: ClothMaterial) =
        guarded("build the programs of ${material.slug}") {
            if (material == ClothMaterial.SAND) {
                built(SAND)
            } else {
                built("${material.slug}_weave")
                built("${material.slug}_light")
                reduction()
            }
            Unit
        }

    /** The picture of [plan], premultiplied. [names] are the masks of the columns that have one, in their order. */
    fun draw(
        plan: ClothPlan,
        names: List<ByteArray?>,
    ): Bitmap =
        guarded("draw a piece of ${plan.width} by ${plan.height}") {
            if (maxOf(plan.width, plan.height) > widest) {
                throw StoneGlException("cloth: a picture wider than this phone's $widest", lost = false)
            }
            StoneTextures().use { textures -> picture(plan, names, textures) }
        }

    private fun picture(
        plan: ClothPlan,
        names: List<ByteArray?>,
        textures: StoneTextures,
    ): Bitmap {
        val own = mutableMapOf<String, Int>()
        plan.thread?.let {
            own["tThread"] = textures.make(it.width, it.height, StoneFormat.RGBA32F, GLES30.GL_NEAREST, it.floats)
        }
        plan.outline?.let {
            val width = ClothData.OUTLINE_STEPS + 1
            own["tOutline"] = textures.make(width, 1, StoneFormat.RGBA32F, GLES30.GL_NEAREST, it)
        }
        // Stands for a texture the piece has not got: no names, no thread.
        val blank = textures.make(1, 1, StoneFormat.RGBA8, GLES30.GL_NEAREST, ByteArray(4))
        val picture = textures.make(plan.width, plan.height, StoneFormat.RGBA8, GLES30.GL_NEAREST)
        val working =
            if (plan.material == ClothMaterial.SAND) {
                null
            } else {
                val width = plan.columns.maxOf { it.drawnWidth }
                val height = plan.columns.maxOf { it.drawnHeight }
                Working(
                    relief = textures.make(width, height, StoneFormat.RG32F, GLES30.GL_NEAREST),
                    dye = textures.make(width, height, StoneFormat.RGBA8, GLES30.GL_NEAREST),
                    lit = textures.make(width, height, StoneFormat.RGBA8, GLES30.GL_LINEAR),
                )
            }
        plan.columns.forEachIndexed { i, column ->
            StoneTextures().use { slices ->
                val slice = column.letters
                val mask = names.getOrNull(i)
                if (slice != null && mask != null) {
                    own["tNames"] = slices.make(slice.width, slice.height, StoneFormat.R8, GLES30.GL_NEAREST, mask)
                } else {
                    own.remove("tNames")
                }
                if (working == null) {
                    gl.target(column.drawnWidth, column.drawnHeight, picture)
                    pass(SAND, column, own, blank)
                } else {
                    weaveAndLight(plan.material, column, own, blank, working)
                    reduce(plan, column, working.lit, picture)
                }
            }
        }
        return readBack(picture, plan.width, plan.height)
    }

    private fun weaveAndLight(
        material: ClothMaterial,
        column: ClothColumn,
        own: Map<String, Int>,
        blank: Int,
        working: Working,
    ) {
        gl.target(column.drawnWidth, column.drawnHeight, working.relief, working.dye)
        pass("${material.slug}_weave", column, own, blank)
        gl.target(column.drawnWidth, column.drawnHeight, working.lit)
        pass("${material.slug}_light", column, own + ("tRelief" to working.relief) + ("tDye" to working.dye), blank)
    }

    private fun reduce(
        plan: ClothPlan,
        column: ClothColumn,
        lit: Int,
        picture: Int,
    ) {
        val program = reduction()
        program.use()
        program.texture("tLit", lit, 0)
        // From a pixel of the picture to the same place among the column's own drawn pixels.
        program.vec2("uFrom", -column.drawnX.toDouble(), 0.0)
        program.vec2("uExt", 1.0, 1.0)
        gl.target(plan.width, plan.height, picture)
        GLES30.glViewport(column.x, 0, column.width, plan.height)
        gl.cover("cloth: the reduction")
    }

    private fun pass(
        name: String,
        column: ClothColumn,
        textures: Map<String, Int>,
        blank: Int,
    ) {
        val program = built(name)
        program.use()
        UNITS.forEachIndexed { unit, texture -> program.texture(texture, textures[texture] ?: blank, unit) }
        val values = column.uniforms.associateBy(ClothUniform::name)
        for (uniform in program.numbers) {
            val value =
                values[uniform]
                    ?: throw StoneGlException("cloth: no value for $uniform in $name", lost = false)
            program.numbers(uniform, value.values)
        }
        gl.cover("cloth: $name")
    }

    private fun built(name: String): StoneProgram = built.getOrPut(name) { program(name, shader("$name.frag")) }

    private fun reduction(): StoneProgram = built.getOrPut("reduce") { program("reduce", REDUCE) }

    /** Kept under the digest of its source, so that no change of a shader finds the program of the last. */
    private fun program(
        name: String,
        fragment: String,
    ): StoneProgram {
        val vertex = shader(VERTEX)
        val digest =
            sha256Of {
                writeText(vertex)
                writeText(fragment)
            }
        return gl.program("$name-${digest.take(KEY_LETTERS)}", programs) { vertex to fragment }
    }

    private fun readBack(
        picture: Int,
        width: Int,
        height: Int,
    ): Bitmap {
        val bytes = width * height * 4
        if (read.capacity() < bytes) read = ByteBuffer.allocateDirect(bytes)
        read.clear()
        gl.target(width, height, picture)
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, read)
        gl.check("cloth: reading a picture of $width by $height")
        // Premultiplied as the light writes it, and as a bitmap keeps it.
        return createBitmap(width, height).also { it.copyPixelsFromBuffer(read) }
    }

    /** Runs on the owner's thread, with the context current, and lets out nothing but a [StoneGlException]. */
    private inline fun <T> guarded(
        what: String,
        block: () -> T,
    ): T {
        check(Thread.currentThread() === owner) { "cloth: the painter belongs to ${owner.name}" }
        if (closed || lost) throw StoneGlException("cloth: could not $what, the painter is finished", lost = true)
        return try {
            runCatchingCancellable {
                egl.makeCurrent()?.let { throw it }
                // GL may say nothing of a context that dies mid-draw: the picture is then blank, so ask before it goes.
                block().also { egl.makeCurrent()?.let { throw it } }
            }.getOrElse { throw failure(what, it) }
        } catch (e: OutOfMemoryError) {
            throw failure(what, e)
        } finally {
            // The next picture must not be blamed for this one.
            gl.errors()
        }
    }

    private fun failure(
        what: String,
        cause: Throwable,
    ): StoneGlException {
        // A context that dies mid-draw also fails in odd ways.
        lost = cause is OutOfMemoryError || (cause is StoneGlException && cause.lost) || egl.makeCurrent() != null
        return StoneGlException("cloth: could not $what", lost, cause)
    }

    /** On the owner's thread. A second call does nothing. */
    override fun close() {
        if (closed) return
        closed = true
        egl.makeCurrent()
        for (program in built.values) GLES30.glDeleteProgram(program.id)
        built.clear()
        gl.close()
        egl.close()
    }
}

/**
 * The cloth's compiled programs. Their folder is named after the cloth's engine, which every change of its shaders
 * changes, the app's own reduction and the driver: every other is removed. The stones' are in another root.
 */
internal fun clothProgramFiles(
    root: File,
    renderer: String,
    version: String,
    fingerprint: String = Build.FINGERPRINT,
) = StoneProgramFiles(
    root,
    renderer,
    version,
    fingerprint,
    engine = "${ClothData.ENGINE_VERSION}-${sha256Of { writeText(REDUCE) }.take(KEY_LETTERS)}",
)

/** The kept programs of this driver, whose name is only known once there is a context: at the first program. */
private class ClothPrograms(
    private val context: Context,
) : ProgramStore {
    private val files by lazy {
        clothProgramFiles(
            File(context.noBackupFilesDir, DIRECTORY),
            GLES30.glGetString(GLES30.GL_RENDERER).orEmpty(),
            GLES30.glGetString(GLES30.GL_VERSION).orEmpty(),
        )
    }

    override fun read(key: String) = files.read(key)

    override fun write(
        key: String,
        binary: ProgramBinary,
    ) = files.write(key, binary)

    override fun forget(key: String) = files.forget(key)
}

/**
 * Studios over the phone's GPU. [thread] must be one thread that nothing else draws on: the context takes the place of
 * any other current there.
 */
class GlClothStudios(
    private val context: Context,
    private val thread: CoroutineDispatcher,
) : ClothStudios {
    private val letters = ClothLetters(context)
    private val planner = ClothPlanner(ClothLines { context.assets.open("cloth/letters.json") })

    /** As long as the process, which has one driver. Read and written on [thread] only. */
    private var marks: ClothBuildMarks? = null

    override suspend fun open(): ClothPainting =
        onThread {
            val painter = ClothPainter({ asset(it) }, ClothPrograms(context))
            runCatchingCancellable {
                val marks =
                    marks ?: ClothBuildMarks(
                        context,
                        GLES30.glGetString(GLES30.GL_RENDERER).orEmpty(),
                        GLES30.glGetString(GLES30.GL_VERSION).orEmpty(),
                    )
                this.marks = marks
                GlClothPainting(painter, marks)
            }.onFailure { painter.close() }.getOrThrow()
        }

    private fun asset(file: String): String = context.assets.open("cloth/$file").use { it.readBytes().decodeToString() }

    private inner class GlClothPainting(
        private val painter: ClothPainter,
        private val marks: ClothBuildMarks,
    ) : ClothPainting {
        override suspend fun paint(job: ClothJob): Bitmap = onThread { measured(job).first }

        /** Cotton and sand: no screen shows a patch yet. */
        override suspend fun prepare() =
            onThread {
                for (material in listOf(ClothMaterial.COTTON, ClothMaterial.SAND)) {
                    marks.building(material, drawn = false) { painter.prepare(material) }
                }
            }

        override suspend fun close() = onThread { painter.close() }

        fun measured(job: ClothJob): Pair<Bitmap, ClothTimings> {
            val clock = TimeSource.Monotonic
            val start = clock.markNow()
            val plan = planner.of(job.piece, job.density.toDouble(), job.night)
            val planned = clock.markNow()
            val names = namesOf(job, plan)
            val written = clock.markNow()
            val picture =
                marks.building(plan.material, drawn = true) { painter.draw(plan, names) }
                    ?: throw StoneGlException("cloth: ${plan.material.slug} is not drawn on this driver", lost = false)
            return picture to ClothTimings(planned - start, written - planned, written.elapsedNow())
        }
    }

    /** As [ClothPainting.paint], with what each part of it took. For the lab. */
    internal suspend fun paintMeasured(
        painting: ClothPainting,
        job: ClothJob,
    ): Pair<Bitmap, ClothTimings> = onThread { (painting as GlClothPainting).measured(job) }

    /** Each column's slice of the names left to the font. */
    private fun namesOf(
        job: ClothJob,
        plan: ClothPlan,
    ): List<ByteArray?> {
        val strip = (job.piece as? ClothBand)?.names ?: return emptyList()
        val unsewn = plan.unsewn.map { strip.texts[it] }
        return plan.columns.map { column ->
            column.letters?.let { letters.mask(unsewn, strip, plan.pad, it, plan.perPoint) }
        }
    }

    /** Runs on the cloth's thread. A lack of memory is a lost studio there, wherever it shows. */
    private suspend fun <T> onThread(block: () -> T): T =
        withContext(thread) {
            try {
                block()
            } catch (e: OutOfMemoryError) {
                throw StoneGlException("cloth: out of memory", lost = true, e)
            }
        }
}
