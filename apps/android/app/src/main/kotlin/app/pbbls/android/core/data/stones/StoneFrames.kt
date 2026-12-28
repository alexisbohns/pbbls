package app.pbbls.android.core.data.stones

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.opengl.EGL14
import android.opengl.EGLSurface
import java.time.Duration

/**
 * Frames held back from the reader: the one on screen, the one the next pass of the screen may still replace it with, and
 * two for the screen's own GPU work, which runs a frame or two behind.
 */
private const val HELD = 4

/**
 * The frames made last, held back from being drawn over: a frame is given back when the [HELD]th after it is asked for,
 * by whoever makes room before each.
 */
internal class LastFrames<T>(
    private val giveBack: (T) -> Unit,
) {
    /** The oldest first. */
    private val held = ArrayDeque<T>()

    fun makeRoom() {
        while (held.size >= HELD) giveBack(held.removeFirst())
    }

    fun keep(frame: T) {
        held += frame
    }

    /** Lets go of them all and gives none back: one may still be on screen. */
    fun forget() = held.clear()
}

/** A frame the GPU has not finished by then never will be. */
private val PATIENCE: Duration = Duration.ofSeconds(2)

private const val WAIT_MS = 1L
private const val MAX_WAITS = 200

/**
 * Pictures the GPU draws and the screen reads, without a copy: a square of [side] pixels, drawn again and again as a
 * light leans. Thread and errors are [StoneRenderer]'s, which also wants its own surface current again after each call.
 *
 * **What is on screen is never drawn over.** A frame's buffer goes back to the reader, and its bitmap is recycled, only
 * when the [HELD]th frame after it is asked for. Whoever draws asks for one at a time, a screen frame apart, and shows each
 * before the next (`StoneLight`), so by then three others have taken its place. After [close] no buffer is drawn into
 * any more, and the bitmaps keep the memory they show: the last one may stay on screen for as long as it likes.
 */
internal class StoneFrames(
    private val egl: StoneEgl,
    side: Int,
) : AutoCloseable {
    private class Frame(
        val image: Image,
        val picture: Bitmap,
    )

    private val reader =
        ImageReader.newInstance(
            side,
            side,
            PixelFormat.RGBA_8888,
            HELD,
            HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE,
        )
    private val surface: EGLSurface =
        try {
            egl.window(reader.surface)
        } catch (e: StoneGlException) {
            reader.close()
            throw e
        }

    private val last =
        LastFrames<Frame> {
            it.picture.recycle()
            it.image.close()
        }

    /** The picture [draw] leaves in the window, its first row on top. Its pixels are as they were drawn: nothing converts them. */
    fun frame(draw: () -> Unit): Bitmap {
        last.makeRoom()
        egl.makeCurrent(surface)?.let { throw it }
        draw()
        if (!EGL14.eglSwapBuffers(egl.display, surface)) throw egl.failure("a frame was not swapped")
        val image = next()
        try {
            // Shown before the GPU has finished, it would be an old frame, or half of this one.
            image.fence.use { if (it.isValid && !it.await(PATIENCE)) throw StoneGlException("stones: a frame does not end", lost = true) }
            val picture =
                image.hardwareBuffer?.use { Bitmap.wrapHardwareBuffer(it, null) }
                    ?: throw StoneGlException("stones: a frame is not a hardware buffer", lost = false)
            last.keep(Frame(image, picture))
            return picture
        } catch (e: Exception) {
            image.close()
            throw e
        }
    }

    /** Some drivers hand a frame over from a thread of their own. */
    private fun next(): Image {
        repeat(MAX_WAITS) {
            reader.acquireNextImage()?.let { return it }
            Thread.sleep(WAIT_MS)
        }
        throw StoneGlException("stones: a frame does not come", lost = false)
    }

    /** The surface first: nothing may write once the reader has let its buffers go. */
    override fun close() {
        egl.destroy(surface)
        last.forget()
        reader.close()
    }
}
