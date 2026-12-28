package app.pbbls.android.core.data.stones

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES30
import app.pbbls.android.core.common.runCatchingCancellable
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

    /** Waits for what is being drawn. */
    suspend fun close()
}

fun interface StoneStudios {
    /** Throws a [StoneGlException] when there is none to have: another try may do better only if it says `lost`. */
    suspend fun open(): StoneStudio
}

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
                    val size = StonePictureSize(stone.px, job.inputs.displayed, job.density)
                    marks.building(stone.material, drawn = true) { renderer.draw(stone, size, job.night) }
                }

            override suspend fun prepare(material: StoneMaterial) {
                onThread { marks.building(material, drawn = false) { renderer.prepare(material) } }
            }

            override suspend fun close() = onThread { renderer.close() }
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
