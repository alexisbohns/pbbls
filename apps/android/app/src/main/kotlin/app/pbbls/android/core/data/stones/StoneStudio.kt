package app.pbbls.android.core.data.stones

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES30
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.EngineStone
import app.pbbls.android.core.common.stones.StoneBirthFilm
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.stoneFor
import app.pbbls.android.di.StoneDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where stones are drawn. It can be called from any thread, and does its work on its own, in the order it was asked. A
 * failure is an exception; after a [StoneGlException] that says `lost`, only [close] is left to call.
 */
interface StoneStudio {
    /** Matters to try after the others: they may crash the driver. As known when the studio was opened. */
    val doubtful: Set<StoneMaterial>

    /** Null when this phone does not draw that matter, which the studio has logged. */
    suspend fun paint(job: StonePictureJob): Bitmap?

    /** Builds what the first stone of a matter waits for. */
    suspend fun prepare(material: StoneMaterial)

    /**
     * Keeps a stone ready to draw its light again and again. Null as for [paint]. A [StoneGlException] that is not `lost`
     * says that this phone has no light to give, and nothing of the pictures.
     */
    suspend fun light(job: StonePictureJob): StudioLight?

    /** Keeps a stone ready to draw its birth. Null, and failures, as for [light]. */
    suspend fun birth(job: StonePictureJob): StudioBirth?

    /** Builds what the birth of such a stone waits for. */
    suspend fun prepareBirth(like: StoneInputs)

    /** Waits for what is being drawn. The lights go with it. */
    suspend fun close()
}

/** Something a [StoneStudio] keeps for someone, with the same threads and failures. */
interface StudioLoan {
    /** Does nothing once the studio is closed. */
    suspend fun close()
}

/** One stone lit in a [StoneStudio]. */
interface StudioLight : StudioLoan {
    /**
     * The stone as `paint` draws it, but for the light's lean, -1 to 1 each way, and with fewer samples while it [isMoving]. One at a time, each shown before the
     * next is asked for: a picture is drawn over once three others have followed it. The last one lasts.
     */
    suspend fun draw(
        lean: Pair<Float, Float>,
        isMoving: Boolean,
    ): Bitmap
}

/** One stone being born in a [StoneStudio]. */
interface StudioBirth : StudioLoan {
    val film: StoneBirthFilm

    /** The image [seconds] into the film; from its end on, the stone at rest. They follow each other as a light's do. */
    suspend fun draw(seconds: Double): Bitmap
}

fun interface StoneStudios {
    /** Throws a [StoneGlException] when there is none to have: another try may do better only if it says `lost`. */
    suspend fun open(): StoneStudio
}

/**
 * Whether a light gives a [StoneHint]. On a Pixel 8 it takes the matters that ran at 30 to 52 images a second to 44 to 60
 * (onyx, labradorite, hot-crack, mended-basalt), and leaves the two opals and malachite near 30.
 */
private const val HINTED = true

/** Studios over the phone's GPU, all on the stones' one thread. */
@Singleton
class GlStoneStudios
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @StoneDispatcher private val thread: CoroutineDispatcher,
    ) : StoneStudios {
        /** As long as the process, which has one driver. Read and written on [thread] only. */
        private var marks: StoneBuildMarks? = null

        /** See [StoneRenderer.light]. For the lab, which measures others; a light keeps the one it was opened with. */
        @Volatile
        internal var movingScale = 1f

        /** The same for a birth, until its last image. */
        @Volatile
        internal var birthScale = 2f / 3

        /** Whether a light tells the phone how fast it wants to be. The lab measures without. */
        @Volatile
        internal var isHinted = HINTED

        override suspend fun open(): StoneStudio =
            onThread {
                val renderer = StoneRenderer({ context.assets.open("stones/$it") }, DriverPrograms(context))
                runCatchingCancellable {
                    val marks = marks ?: StoneBuildMarks(context, driverString(GLES30.GL_RENDERER), driverString(GLES30.GL_VERSION))
                    this.marks = marks
                    GlStoneStudio(renderer, marks)
                }.onFailure { renderer.close() }.getOrThrow()
            }

        private inner class GlStoneStudio(
            private val renderer: StoneRenderer,
            private val marks: StoneBuildMarks,
        ) : StoneStudio {
            override val doubtful = marks.doubtful

            override suspend fun paint(job: StonePictureJob): Bitmap? =
                onThread {
                    val stone = stoneFor(job.inputs)
                    marks.building(stone.material, drawn = true) { renderer.draw(stone, sizeOf(stone, job), job.night) }
                }

            override suspend fun prepare(material: StoneMaterial) {
                onThread { marks.building(material, drawn = false) { renderer.prepare(material) } }
            }

            /** Marked as a picture is: it may be the first of its matter this process draws, the picture having been kept. */
            override suspend fun light(job: StonePictureJob): StudioLight? =
                onThread {
                    val stone = stoneFor(job.inputs)
                    marks.building(stone.material, drawn = true) {
                        renderer.light(
                            stone,
                            sizeOf(stone, job),
                            job.night,
                            movingScale,
                            ::hint,
                        )
                    }
                }?.let(::GlStudioLight)

            override suspend fun birth(job: StonePictureJob): StudioBirth? =
                onThread {
                    val stone = stoneFor(job.inputs)
                    marks.building(stone.material, drawn = true) {
                        renderer.birth(stone, sizeOf(stone, job), job.night, birthScale, ::hint)
                    }
                }?.let(::GlStudioBirth)

            override suspend fun prepareBirth(like: StoneInputs) {
                onThread {
                    val stone = stoneFor(like)
                    marks.building(stone.material, drawn = false) { renderer.prepareBirth(stone) }
                }
            }

            private fun hint() = if (isHinted) StoneHint.open(context) else null

            override suspend fun close() = onThread { renderer.close() }

            private fun sizeOf(
                stone: EngineStone,
                job: StonePictureJob,
            ) = StonePictureSize(stone.px, job.inputs.displayed, job.density)

            private inner class GlStudioLight(
                private val stone: BakedStone,
            ) : StudioLight {
                override suspend fun draw(
                    lean: Pair<Float, Float>,
                    isMoving: Boolean,
                ): Bitmap = onThread { stone.draw(lean, isMoving) }

                override suspend fun close() = onThread { stone.close() }
            }

            private inner class GlStudioBirth(
                private val birth: BakedBirth,
            ) : StudioBirth {
                override val film get() = birth.film

                override suspend fun draw(seconds: Double): Bitmap = onThread { birth.draw(seconds) }

                override suspend fun close() = onThread { birth.close() }
            }
        }

        /** Runs on the stones' thread. A lack of memory is a lost studio there, wherever it shows. */
        private suspend fun <T> onThread(block: () -> T): T =
            withContext(thread) {
                try {
                    block()
                } catch (e: OutOfMemoryError) {
                    throw StoneGlException("stones: out of memory", lost = true, e)
                }
            }
    }

/** What the driver says of itself. Needs a current context. */
private fun driverString(name: Int): String =
    GLES30.glGetString(name) ?: throw StoneGlException("stones: the driver does not say its name", lost = true)

/** The kept programs of this driver, whose name is only known once the renderer has a context: at the first program. */
private class DriverPrograms(
    context: Context,
) : ProgramStore {
    private val files by lazy { StoneProgramFiles(context, driverString(GLES30.GL_RENDERER), driverString(GLES30.GL_VERSION)) }

    override fun read(key: String) = files.read(key)

    override fun write(
        key: String,
        binary: ProgramBinary,
    ) = files.write(key, binary)

    override fun forget(key: String) = files.forget(key)
}
