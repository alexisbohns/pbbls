package app.pbbls.android.core.data.stones

import android.graphics.Bitmap
import android.opengl.GLES30
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.EngineStone
import app.pbbls.android.core.common.stones.FIELD_SIDE
import app.pbbls.android.core.common.stones.StoneField
import app.pbbls.android.core.common.stones.StoneFields
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.StoneLayout
import app.pbbls.android.core.common.stones.StoneLayouts
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.StonePolarity
import app.pbbls.android.core.common.stones.StoneSign
import app.pbbls.android.core.common.stones.StoneUniforms
import app.pbbls.android.core.common.stones.signSegments
import app.pbbls.android.core.common.stones.stoneUniforms
import java.io.InputStream
import java.nio.ByteBuffer

/** A picture is a square this many times the stone's longest side, so that its shadow fits. */
internal const val EXTENT = 1.5

/** More is not seen on a phone, and costs its square. */
private const val MAX_DENSITY = 3f

/** Resolution of the distance-to-the-drawing texture. */
private const val SIGN_SIDE = 512

/** Half of the square it covers, in half drawings. */
private const val SIGN_REACH = 1.18

/** A distance no stone reaches. */
private const val FAR = 9f

/** Longest side of the light pass. */
private const val MAX_LIGHT = 4096

/** How far from a texel's middle its height is probed, in texels. The geometry shader holds the same number. */
private const val PROBE_REACH = 0.75

private class Probe(
    val name: String,
    val x: Int,
    val y: Int,
)

/** The four probes, in the order of the geometry program's textures. */
private val PROBES = listOf(Probe("tRight", 1, 0), Probe("tLeft", -1, 0), Probe("tUp", 0, 1), Probe("tDown", 0, -1))

/** The last pass is this app's own: a browser shrinks the picture by itself. */
private const val SHRINK = """#version 300 es
precision highp float;in vec2 vP;out vec4 o;uniform sampler2D tLight;
void main(){o=texture(tLight,vP);}"""

/** The files of `assets/stones/` the renderer asks for. */
internal object StoneShaders {
    const val VERTEX = "stone.vert"
    const val GEOMETRY = "geometry.frag"
    const val SIGN = "sign.frag"

    fun bake(material: StoneMaterial) = "${material.id}.bake.frag"

    fun light(material: StoneMaterial) = "${material.id}.light.frag"
}

/** The size of a picture: laid out at [px], shown at [displayed] dp on a screen of this density, 3 at most. */
class StonePictureSize(
    val px: Int,
    val displayed: Int,
    density: Float,
) {
    val density: Float = minOf(density, MAX_DENSITY)

    /** Side of the picture, pixels. */
    val side: Int get() = roundHalfUp(EXTENT * displayed * density)

    /** Pixels per unit of [px]. The stone is laid out at one size, then scaled: it does not depend on [displayed]. */
    internal val dpr: Double get() = density.toDouble() * displayed / px

    /** Samples per pixel, along a side. */
    internal val supersample: Double get() = if (px < 130) 2.0 else 1.5
}

/** A stone kept baked, whose light alone is drawn again: [StoneRenderer.light]. Its renderer's thread and failures. */
internal interface BakedStone : AutoCloseable {
    /**
     * The same pixels as [StoneRenderer.draw]'s, or while it [isMoving] the same stone in the same frame with one sample per
     * pixel, in a buffer the screen reads as it is. [StoneFrames] says how long it lasts.
     */
    fun draw(
        lean: Pair<Float, Float>,
        isMoving: Boolean,
    ): Bitmap

    /** Does nothing when it is closed already, or its renderer is. */
    override fun close()
}

/**
 * Draws stones into bitmaps, off screen. A port of `packages/stones/src/renderer.ts`, for a stone at rest: no crop, no
 * reveal, and nothing kept from one stone to the next but the programs and the outlines' fields, unless [light] is asked to.
 *
 * A stone is drawn in two times. The bake computes its matter and geometry into three textures; the light pass reads
 * them, and is the only part that depends on the lean.
 *
 * It belongs to the thread that made it, and calling it from another is a mistake in the code. Every other failure is a
 * [StoneGlException], from the constructor as well. A lack of memory is one too, except in the constructor, which lets
 * its [OutOfMemoryError] out. After one that says `lost`, only [close] is left to call. [open] reads a file of
 * `assets/stones/`.
 */
internal class StoneRenderer(
    private val open: (String) -> InputStream,
    private val programs: ProgramStore,
) : AutoCloseable {
    private class ShapeTextures(
        val textures: StoneTextures,
        /** Full precision, read cell by cell by the bake's bicubic filter. */
        val exact: Int,
        /** Half precision with hardware filtering, for the light pass. */
        val smooth: Int,
    )

    /** What the light pass reads. Its textures belong to whoever asked for it. */
    private class Bake(
        val stone: EngineStone,
        val layout: StoneLayout,
        val uniforms: StoneUniforms,
        val window: BakeWindow,
        val shape: ShapeTextures,
        val sign: Int,
        val relief: Int,
        val matter: Int,
        val geometry: Int,
    )

    private inner class KeptStone(
        private val textures: StoneTextures,
        private val bake: Bake,
        private val size: StonePictureSize,
        private val night: Boolean,
        private val frames: StoneFrames,
        movingScale: Float,
    ) : BakedStone {
        /** Told of each moving image. Closed with the stone. */
        var hint: StoneHint? = null

        /** What the light is drawn in before it is brought to the picture's size. */
        private inner class Samples(
            val side: Int,
        ) {
            val texture = textures.make(side, side, StoneFormat.RGBA8, GLES30.GL_LINEAR)
        }

        private val still = Samples(lightSide(size))

        /** Null when a sample is a pixel: the light is then drawn where it is shown. */
        private val moving = if (movingScale == 1f) null else Samples(roundHalfUp(size.side * movingScale.toDouble()))

        override fun draw(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ): Bitmap = guarded("draw a light") { frame(lean, isMoving) }

        fun frame(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ): Bitmap {
            val samples = if (isMoving) moving else still
            val start = System.nanoTime()
            var submitted = start
            if (samples != null) {
                gl.target(samples.side, samples.side, samples.texture)
                light(bake, size, night, lean)
            }
            return frames
                .frame {
                    gl.targetWindow(size.side, size.side)
                    // A window's first row is the one at the top already.
                    if (samples != null) shrink(samples.texture, turned = false) else light(bake, size, night, lean)
                    // Reading a pixel waits for the GPU.
                    submitted = System.nanoTime()
                    checkCentre(size.side)
                }.also { if (isMoving) hint?.drawn(start, submitted, end = System.nanoTime()) }
        }

        override fun close() {
            check(Thread.currentThread() === owner) { "stones: the renderer belongs to ${owner.name}" }
            if (!lit.remove(this)) return
            egl.makeCurrent()
            free()
        }

        fun free() {
            hint?.close()
            frames.close()
            textures.close()
        }
    }

    private val owner = Thread.currentThread()
    private val egl = StoneEgl()
    private val gl =
        try {
            StoneGl()
        } catch (e: StoneGlException) {
            egl.close()
            throw e
        }
    private val layoutFields = StoneFields(open)
    private val layouts = StoneLayouts(layoutFields)
    private val built = mutableMapOf<String, StoneProgram>()
    private val shapes = mutableMapOf<Pair<StoneIntensity, StonePolarity>, ShapeTextures>()

    /** Their bakes are kept until they, or the renderer, are closed. */
    private val lit = mutableSetOf<KeptStone>()

    private var lost = false
    private var closed = false

    /** Builds a material's programs, and those they all share. The slow part of a first stone. */
    fun prepare(material: StoneMaterial) =
        guarded("prepare ${material.id}") {
            program(StoneShaders.SIGN)
            program(StoneShaders.bake(material))
            program(StoneShaders.GEOMETRY)
            program(StoneShaders.light(material))
            shrinkProgram()
            gl.check("the programs of ${material.id}")
        }

    /** The stone on a clear ground, premultiplied. [lean] is the light's, -1 to 1 each way. */
    fun draw(
        stone: EngineStone,
        size: StonePictureSize,
        night: Boolean,
        lean: Pair<Float, Float> = 0f to 0f,
    ): Bitmap =
        guarded("draw a ${stone.material.id} of ${size.side} pixels") {
            require(stone.px == size.px) { "a stone laid out at ${stone.px} cannot be drawn at ${size.px}" }
            StoneTextures().use { textures ->
                val bake = bake(stone, size, night, textures)
                val side = lightSide(size)
                val light = textures.make(side, side, StoneFormat.RGBA8, GLES30.GL_LINEAR)
                gl.target(side, side, light)
                light(bake, size, night, lean)
                picture(light, size.side, textures)
            }
        }

    /**
     * Bakes a stone and keeps it, to draw its light again and again. A first frame of each kind, at rest, is drawn and
     * dropped: a phone that cannot give one says so here, and the first the screen waits for is not the driver's first.
     *
     * [movingScale] is the side of what a moving light is drawn in, for one of the picture. [hint] is opened once the stone
     * is ready, and closed with it.
     */
    fun light(
        stone: EngineStone,
        size: StonePictureSize,
        night: Boolean,
        movingScale: Float,
        hint: () -> StoneHint?,
    ): BakedStone =
        guarded("light a ${stone.material.id} of ${size.side} pixels") {
            require(stone.px == size.px) { "a stone laid out at ${stone.px} cannot be drawn at ${size.px}" }
            val textures = StoneTextures()
            var frames: StoneFrames? = null
            try {
                // First, as the cheapest to be refused.
                val made = StoneFrames(egl, size.side).also { frames = it }
                KeptStone(textures, bake(stone, size, night, textures), size, night, made, movingScale).also {
                    for (isMoving in listOf(true, false)) it.frame(0f to 0f, isMoving)
                    it.hint = hint()
                    lit += it
                }
            } catch (e: Throwable) {
                egl.makeCurrent()
                frames?.close()
                textures.close()
                throw e
            }
        }

    /** Runs on the owner's thread, with the context current, and lets out nothing but a [StoneGlException]. */
    private inline fun <T> guarded(
        what: String,
        block: () -> T,
    ): T {
        check(Thread.currentThread() === owner) { "stones: the renderer belongs to ${owner.name}" }
        if (closed || lost) throw StoneGlException("stones: could not $what, the renderer is finished", lost = true)
        return try {
            runCatchingCancellable {
                egl.makeCurrent()?.let { throw it }
                // GL may say nothing of a context that dies mid-draw: the picture is then blank, so ask before it goes.
                block().also { egl.makeCurrent()?.let { throw it } }
            }.getOrElse { throw failure(what, it) }
        } catch (e: OutOfMemoryError) {
            throw failure(what, e)
        } finally {
            // The next stone must not be blamed for this one.
            gl.errors()
        }
    }

    private fun failure(
        what: String,
        cause: Throwable,
    ): StoneGlException {
        // A context that dies mid-draw also fails in odd ways.
        lost = cause is OutOfMemoryError || (cause is StoneGlException && cause.lost) || egl.makeCurrent() != null
        return StoneGlException("stones: could not $what", lost, cause)
    }

    private fun bake(
        stone: EngineStone,
        size: StonePictureSize,
        night: Boolean,
        textures: StoneTextures,
    ): Bake {
        val spec = stone.spec
        val field = layoutFields.of(spec.size, spec.polarity)
        val layout = layouts.of(stone)
        val uniforms = stoneUniforms(stone, layout)
        val window = bakeWindow(size.px, size.dpr, size.supersample, field.width, field.height)
        val shape = shapes.getOrPut(spec.size to spec.polarity) { shapeTextures(field) }
        val sign = signTexture(spec.sign, textures)

        fun texture() = textures.make(window.width, window.height, StoneFormat.RGBA16F, GLES30.GL_LINEAR)
        val bake = Bake(stone, layout, uniforms, window, shape, sign, relief = texture(), matter = texture(), geometry = texture())
        StoneTextures().use { scratch ->
            val probes = matter(bake, size, night, scratch)
            geometry(bake, probes)
        }
        return bake
    }

    /** The matter: height, masks, colour. Then its height again, a little to each side, by the same program. */
    private fun matter(
        bake: Bake,
        size: StonePictureSize,
        night: Boolean,
        scratch: StoneTextures,
    ): List<Int> {
        val window = bake.window
        val material = bake.stone.material
        val program = program(StoneShaders.bake(material))
        program.use()
        setBakeMap(program, window)
        setUniforms(program, bake, size, night, lean = 0f to 0f)
        program.texture("tShape", bake.shape.exact, 0)
        program.texture("tGlyph", bake.sign, 1)
        program.float("uProbe", 0.0)
        coverBake(program, window)
        gl.target(window.width, window.height, bake.relief, bake.matter)
        gl.cover("${material.id} matter")

        program.float("uProbe", 1.0)
        return PROBES.map { probe ->
            val texture = scratch.make(window.width, window.height, StoneFormat.RG16F, GLES30.GL_NEAREST)
            val reach = window.texel * PROBE_REACH
            coverBake(program, window, probe.x * reach, probe.y * reach)
            gl.target(window.width, window.height, texture)
            gl.cover("${material.id} ${probe.name}")
            texture
        }
    }

    /** Normals and occlusion, from those heights. */
    private fun geometry(
        bake: Bake,
        probes: List<Int>,
    ) {
        val window = bake.window
        val program = program(StoneShaders.GEOMETRY)
        program.use()
        setBakeMap(program, window)
        coverBake(program, window)
        program.float("uTexel", window.texel)
        program.texture("tRelief", bake.relief, 2)
        PROBES.forEachIndexed { i, probe -> program.texture(probe.name, probes[i], 3 + i) }
        gl.target(window.width, window.height, bake.geometry)
        gl.cover("geometry")
    }

    private fun lightSide(size: StonePictureSize): Int =
        minOf(MAX_LIGHT, roundHalfUp(size.px * size.dpr * size.supersample / 2 * (EXTENT * 2)))

    /** Draws the light into the current target. However few its samples, the stone's lines keep the picture's own width. */
    private fun light(
        bake: Bake,
        size: StonePictureSize,
        night: Boolean,
        lean: Pair<Float, Float>,
    ) {
        val material = bake.stone.material
        val program = program(StoneShaders.light(material))
        program.use()
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        setView(program, EXTENT, EXTENT, 0.0, 0.0)
        setBakeMap(program, bake.window)
        setUniforms(program, bake, size, night, lean)
        program.texture("tShape", bake.shape.smooth, 0)
        program.texture("tGlyph", bake.sign, 1)
        program.texture("tRelief", bake.relief, 2)
        program.texture("tMat", bake.matter, 3)
        program.texture("tGeo", bake.geometry, 4)
        gl.cover("${material.id} light")
    }

    /** Shrinks the light to the picture's size and turns it, so that its first row is the top one, as a bitmap's. */
    private fun picture(
        light: Int,
        side: Int,
        textures: StoneTextures,
    ): Bitmap {
        gl.target(side, side, textures.make(side, side, StoneFormat.RGBA8, GLES30.GL_NEAREST))
        shrink(light, turned = true)
        val pixels = ByteBuffer.allocateDirect(side * side * 4)
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1)
        GLES30.glReadPixels(0, 0, side, side, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        gl.check("read the picture")
        val centre = side / 2 * side + side / 2
        checkDrawn(alpha = pixels.get(centre * 4 + 3))
        // Copied as it is: both are premultiplied, red first.
        return createBitmap(side, side).apply { copyPixelsFromBuffer(pixels) }
    }

    /** Draws the light into the current target, at its size. [turned], the first row written is the top one. */
    private fun shrink(
        light: Int,
        turned: Boolean,
    ) {
        val program = shrinkProgram()
        program.use()
        setView(program, 0.5, if (turned) -0.5 else 0.5, 0.5, 0.5)
        program.texture("tLight", light, 0)
        gl.cover("shrink")
    }

    /** Every stone covers its centre: a clear one was drawn by a context that is gone and says nothing of it. */
    private fun checkDrawn(alpha: Byte) {
        if (alpha == 0.toByte()) throw StoneGlException("stones: the picture is blank", lost = true)
    }

    private fun checkCentre(side: Int) {
        val pixel = ByteBuffer.allocateDirect(4)
        GLES30.glReadPixels(side / 2, side / 2, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel)
        gl.check("read the centre")
        checkDrawn(alpha = pixel.get(3))
    }

    /** Distance to the drawing's centre line, and how far along the drawing it is. Far everywhere without a drawing. */
    private fun signTexture(
        sign: StoneSign?,
        textures: StoneTextures,
    ): Int {
        val texture = textures.make(SIGN_SIDE, SIGN_SIDE, StoneFormat.RG16F, GLES30.GL_LINEAR)
        if (sign == null) {
            gl.target(SIGN_SIDE, SIGN_SIDE, texture)
            GLES30.glClearBufferfv(GLES30.GL_COLOR, 0, floatArrayOf(FAR, 0f, 0f, 0f), 0)
            gl.check("no sign")
            return texture
        }
        val drawing = signSegments(sign)
        val count = drawing.segments.size / 4
        val pairs = FloatArray(count * 4)
        for (i in 0 until count) drawing.along.copyInto(pairs, i * 4, i * 2, i * 2 + 2)
        StoneTextures().use { rows ->
            val segmentRow = rows.make(count, 1, StoneFormat.RGBA32F, GLES30.GL_NEAREST, drawing.segments)
            val alongRow = rows.make(count, 1, StoneFormat.RGBA32F, GLES30.GL_NEAREST, pairs)
            val program = program(StoneShaders.SIGN)
            program.use()
            gl.target(SIGN_SIDE, SIGN_SIDE, texture)
            setView(program, SIGN_REACH, SIGN_REACH, 0.0, 0.0)
            program.int("uN", count)
            program.texture("tSeg", segmentRow, 0)
            program.texture("tPar", alongRow, 1)
            gl.cover("sign")
        }
        return texture
    }

    private fun shapeTextures(field: StoneField): ShapeTextures {
        val texels = FloatArray(FIELD_SIDE * FIELD_SIDE * 2)
        for (i in 0 until FIELD_SIDE * FIELD_SIDE) {
            texels[i * 2] = field.distance[i]
            texels[i * 2 + 1] = field.membrane[i]
        }
        val textures = StoneTextures()
        val shape =
            ShapeTextures(
                textures,
                exact = textures.make(FIELD_SIDE, FIELD_SIDE, StoneFormat.RG32F, GLES30.GL_NEAREST, texels),
                smooth = textures.make(FIELD_SIDE, FIELD_SIDE, StoneFormat.RG16F, GLES30.GL_LINEAR, texels),
            )
        try {
            gl.check("the fields of an outline")
        } catch (e: StoneGlException) {
            // Not kept, so asked for again: they must not pile up.
            textures.close()
            throw e
        }
        return shape
    }

    /** The rectangle the current pass draws: half extents and centre, stone units. */
    private fun setView(
        program: StoneProgram,
        halfX: Double,
        halfY: Double,
        x: Double,
        y: Double,
    ) {
        program.vec2("uExt", halfX, halfY)
        program.vec2("uCen", x, y)
    }

    /** Draws the bake's own rectangle, moved by [x] and [y]. */
    private fun coverBake(
        program: StoneProgram,
        window: BakeWindow,
        x: Double = 0.0,
        y: Double = 0.0,
    ) {
        val halfWidth = window.width * window.texel / 2
        val halfHeight = window.height * window.texel / 2
        setView(program, halfWidth, halfHeight, window.x + halfWidth + x, window.y + halfHeight + y)
    }

    /** Where the bake's textures lie on the stone. */
    private fun setBakeMap(
        program: StoneProgram,
        window: BakeWindow,
    ) {
        val spanX = window.width * window.texel
        val spanY = window.height * window.texel
        program.vec4("uBake", doubleArrayOf(1 / spanX, 1 / spanY, -window.x / spanX, -window.y / spanY))
    }

    /** Feeds one stone's numbers to the program in use. `packages/stones/src/uniforms.ts`, for a stone at rest. */
    private fun setUniforms(
        program: StoneProgram,
        bake: Bake,
        size: StonePictureSize,
        night: Boolean,
        lean: Pair<Float, Float>,
    ) {
        val stone = bake.uniforms
        program.vec3s("uPal", stone.uPal)
        program.vec3s("uFam", stone.uFam)
        program.vec3s("uWeight", stone.uWeight)
        program.int("uEmo", stone.uEmo)
        program.float("uSeed", stone.uSeed)
        program.int("uSize", stone.uSize)
        program.int("uPol", stone.uPol)
        program.vec2("uHalf", stone.uHalf[0], stone.uHalf[1])
        program.float("uGw", stone.uGw)
        program.float("uGs", stone.uGs)
        program.float("uGlyph", stone.uGlyph)
        program.vec4("uGbox", stone.uGbox)
        program.rows("uPlanes", bake.layout.planes)
        program.int("uPlaneN", bake.layout.planes.size)
        program.rows("uData", bake.layout.data)
        program.int("uDataN", bake.layout.data.size)

        program.vec2("uTilt", lean.first.toDouble(), lean.second.toDouble())
        program.float("uPx", size.px.toDouble())
        program.float("uAA", 1 / (size.px * size.dpr * size.supersample) * 1.25)
        program.float("uBlank", 0.0)
        program.float("uNight", if (night) 1.0 else 0.0)
        program.float("uT", 0.0)
        program.float("uK", 1.0)
    }

    /** The program of a fragment shader of the assets, by its file's name. */
    private fun program(file: String): StoneProgram =
        built.getOrPut(file) { gl.program(file.removeSuffix(".frag"), programs) { read(StoneShaders.VERTEX) to read(file) } }

    /** Never kept in the store: the engine's version does not cover its source, and it builds at once. */
    private fun shrinkProgram(): StoneProgram = built.getOrPut("shrink") { gl.build("shrink", read(StoneShaders.VERTEX), SHRINK) }

    private fun read(file: String): String = open(file).use { it.readBytes().decodeToString() }

    /** Gives everything back. The renderer cannot be used afterwards; closing it again does nothing. */
    override fun close() {
        check(Thread.currentThread() === owner) { "stones: the renderer belongs to ${owner.name}" }
        if (closed) return
        closed = true
        // Their readers are not the context's: they go whatever became of it.
        egl.makeCurrent()
        for (stone in lit) stone.free()
        lit.clear()
        if (egl.makeCurrent() == null) {
            for (program in built.values) GLES30.glDeleteProgram(program.id)
            for (shape in shapes.values) shape.textures.close()
            gl.close()
        }
        built.clear()
        shapes.clear()
        egl.close()
    }
}
