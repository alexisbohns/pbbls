package app.pbbls.android

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import app.pbbls.android.features.path.objects.ObjectPhotoOverride
import kotlin.math.min
import kotlin.math.sin

/**
 * The lab's sample photos, drawn in code once (the app bundles no sample photo, and the lab never reaches the
 * network): iOS's `MomentObjectLabPhotos` scene, a seawall at the end of the day with a horizon, a low sun and its path
 * on the water, hills, rocks and a post, and a fine grain, so a print can be judged for light, cropping and detail.
 * One image per [ObjectFixtures.Photo] ratio (400 × 600, 500 × 500, 600 × 400), served by storage path through the
 * context. The colours are a photograph's content, not the app's chrome, so they are literals here and nowhere else.
 */
internal object ObjectLabPhotos : ObjectPhotoOverride {
    private val images: Map<String, ImageBitmap> by lazy {
        mapOf(
            ObjectFixtures.Photo.PORTRAIT.path to scene(400, 600),
            ObjectFixtures.Photo.SQUARE.path to scene(500, 500),
            ObjectFixtures.Photo.LANDSCAPE.path to scene(600, 400),
        )
    }

    override fun image(path: String): ImageBitmap? = images[path]

    private fun argb(
        hex: Int,
        alpha: Float = 1f,
    ): Int = ((alpha * 255).toInt() shl 24) or (hex and 0xFFFFFF)

    private fun paint(
        hex: Int,
        alpha: Float = 1f,
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(hex, alpha) }

    /** Where the scene's parts sit in an image of a given size. */
    private class Frame(
        val width: Float,
        val height: Float,
    ) {
        val horizon = height * (if (height > width) 0.56f else 0.54f)
        val sun = PointF(width * 0.68f, horizon - min(width, height) * 0.12f)
    }

    /** A ridge's height over the horizon, its number of waves across the image and their phase. */
    private class Ridge(
        val rise: Float,
        val waves: Float,
        val phase: Float,
    )

    private fun scene(
        width: Int,
        height: Int,
    ): ImageBitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val frame = Frame(width.toFloat(), height.toFloat())
        val generator = Lcg(0x5EA3A11uL)
        sky(canvas, frame)
        hills(canvas, frame, Ridge(frame.height * 0.07f, 3.2f, 0.4f), 0x6F6F8F)
        hills(canvas, frame, Ridge(frame.height * 0.04f, 5.1f, 1.7f), 0x4B4E6E)
        sea(canvas, frame, generator)
        foreground(canvas, frame)
        grain(canvas, frame)
        return bitmap.asImageBitmap()
    }

    /** The sky: deep blue at the top to a warm band on the horizon, the sun's glow and disc, and a thin cloud bank across it. */
    private fun sky(
        canvas: Canvas,
        frame: Frame,
    ) {
        val gradient =
            LinearGradient(
                0f,
                0f,
                0f,
                frame.horizon,
                intArrayOf(argb(0x24416B), argb(0x5D7FA6), argb(0xE9A974), argb(0xF6C98E)),
                floatArrayOf(0f, 0.45f, 0.9f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 0f, frame.width, frame.horizon, Paint().apply { shader = gradient })
        val short = min(frame.width, frame.height)
        val glow =
            RadialGradient(
                frame.sun.x,
                frame.sun.y,
                short * 0.45f,
                intArrayOf(argb(0xFFF1C9, 0.95f), argb(0xFFD58A, 0.35f), argb(0xF6C98E, 0f)),
                floatArrayOf(0f, 0.25f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, 0f, frame.width, frame.horizon, Paint().apply { shader = glow })
        val disc = short * 0.045f
        canvas.drawOval(RectF(frame.sun.x - disc, frame.sun.y - disc, frame.sun.x + disc, frame.sun.y + disc), paint(0xFFF6E0))
        val cloud = paint(0x9A7A86, 0.55f)
        for (index in 0 until 5) {
            val y = frame.horizon * (0.62f + index * 0.035f)
            val x = frame.width * (0.2f + (index % 3) * 0.22f)
            canvas.drawOval(RectF(x, y, x + frame.width * 0.42f, y + frame.height * 0.012f), cloud)
        }
    }

    /** A range of hills: a sine ridge over the horizon, filled down to it. */
    private fun hills(
        canvas: Canvas,
        frame: Frame,
        range: Ridge,
        colour: Int,
    ) {
        val path = Path()
        path.moveTo(0f, frame.horizon)
        for (step in 0..64) {
            val angle = step / 64f * range.waves * 2f * Math.PI.toFloat() + range.phase
            val ridge = (0.55f + 0.45f * sin(angle)) * (0.7f + 0.3f * sin(angle * 2.3f + 1f))
            path.lineTo(frame.width * step / 64f, frame.horizon - range.rise * ridge)
        }
        path.lineTo(frame.width, frame.horizon)
        path.close()
        canvas.drawPath(path, paint(colour))
    }

    /** The sea, darker towards the viewer, and the sun's path on it: short bright strokes that widen as they come closer. */
    private fun sea(
        canvas: Canvas,
        frame: Frame,
        generator: Lcg,
    ) {
        val span = frame.height - frame.horizon
        val gradient =
            LinearGradient(
                0f,
                frame.horizon,
                0f,
                frame.height,
                intArrayOf(argb(0xC58F6E), argb(0x5A6F8A), argb(0x2E4561), argb(0x1A2A3D)),
                floatArrayOf(0f, 0.18f, 0.6f, 1f),
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(0f, frame.horizon, frame.width, frame.height, Paint().apply { shader = gradient })
        repeat(140) {
            val depth = generator.unit()
            val y = frame.horizon + span * 0.8f * depth * depth + 2f
            val spread = frame.width * (0.03f + 0.16f * depth)
            val x = frame.sun.x + (generator.unit() - 0.5f) * 2f * spread
            val length = frame.width * (0.01f + 0.05f * depth) * (0.5f + generator.unit())
            val glint = paint(0xFFE2A8, 0.35f + 0.5f * (1f - depth))
            canvas.drawRect(x - length / 2f, y, x + length / 2f, y + 1f + 2f * depth, glint)
        }
    }

    /** The seawall's rocks in the foreground, and a mooring post lit on one side. */
    private fun foreground(
        canvas: Canvas,
        frame: Frame,
    ) {
        val dark = paint(0x14161C)
        val ground = frame.height * 0.86f
        canvas.drawRect(0f, ground, frame.width, frame.height, dark)
        for (index in 0 until 9) {
            val radius = frame.width * (0.06f + 0.03f * (index % 4))
            val x = frame.width * (index / 8f) - radius * 0.6f
            canvas.drawOval(RectF(x, ground - radius * 0.55f, x + radius * 2.1f, ground - radius * 0.55f + radius * 1.3f), dark)
        }
        val left = frame.width * 0.22f
        val top = frame.horizon + (frame.height - frame.horizon) * 0.32f
        val postWidth = frame.width * 0.022f
        val postHeight = frame.height * 0.3f
        canvas.drawRect(left, top, left + postWidth, top + postHeight, paint(0x241D1A))
        canvas.drawRect(left + postWidth * 0.75f, top, left + postWidth, top + postHeight, paint(0xF2B880, 0.5f))
    }

    /** Grain: a 64 px tile, one pixel in five lifted or pressed a little, made once and laid over the whole image. */
    private val grainTile: Bitmap by lazy {
        val side = 64
        val generator = Lcg(0x6AA1uL)
        val tile = createBitmap(side, side)
        val canvas = Canvas(tile)
        repeat(side * side / 5) {
            val x = (generator.unit() * side).toInt().toFloat()
            val y = (generator.unit() * side).toInt().toFloat()
            val speck = if (generator.unit() < 0.5f) paint(0xFFFFFF, 0.07f) else paint(0x000000, 0.09f)
            canvas.drawRect(x, y, x + 1f, y + 1f, speck)
        }
        tile
    }

    private fun grain(
        canvas: Canvas,
        frame: Frame,
    ) {
        val laid = Paint().apply { shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        canvas.drawRect(0f, 0f, frame.width, frame.height, laid)
    }

    /** A fixed linear congruential generator, so the photos are the same on every run. */
    private class Lcg(
        private var state: ULong,
    ) {
        fun unit(): Float {
            state = state * 6_364_136_223_846_793_005uL + 1_442_695_040_888_963_407uL
            return ((state shr 11).toDouble() / (1L shl 53).toDouble()).toFloat()
        }
    }
}
