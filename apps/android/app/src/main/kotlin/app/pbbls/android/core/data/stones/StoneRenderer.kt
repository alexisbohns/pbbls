package app.pbbls.android.core.data.stones

import android.graphics.Bitmap
import android.opengl.GLES30
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.BirthRow
import app.pbbls.android.core.common.stones.EngineStone
import app.pbbls.android.core.common.stones.FIELD_SIDE
import app.pbbls.android.core.common.stones.StoneBirthFilm
import app.pbbls.android.core.common.stones.StoneBirthInstant
import app.pbbls.android.core.common.stones.StoneBirths
import app.pbbls.android.core.common.stones.StoneField
import app.pbbls.android.core.common.stones.StoneFields
import app.pbbls.android.core.common.stones.StoneIntensity
import app.pbbls.android.core.common.stones.StoneLayout
import app.pbbls.android.core.common.stones.StoneLayouts
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.StonePolarity
import app.pbbls.android.core.common.stones.StoneSign
import app.pbbls.android.core.common.stones.StoneUniforms
import app.pbbls.android.core.common.stones.birthFor
import app.pbbls.android.core.common.stones.clockOf
import app.pbbls.android.core.common.stones.feelOf
import app.pbbls.android.core.common.stones.filmOf
import app.pbbls.android.core.common.stones.signSegments
import app.pbbls.android.core.common.stones.stoneUniforms
import java.io.InputStream
import java.nio.ByteBuffer

/** A picture is a square this many times the stone's longest side, so that its shadow fits. */
internal const val EXTENT = 1.5

/** The same for a birth: what the breath carries off needs room. */
internal const val BIRTH_EXTENT = 1.9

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

    /** The material's own, unless the stone was hiding something. */
    fun bake(
        material: StoneMaterial,
        birth: BirthRow,
    ) = if (birth.ownBake) "${material.id}~${birth.shader}.bake.frag" else bake(material)

    fun light(
        material: StoneMaterial,
        birth: BirthRow,
    ) = "${material.id}~${birth.shader}.light.frag"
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

    /** Side of a birth's image: the same stone, with more room around it. */
    val birthSide: Int get() = roundHalfUp(BIRTH_EXTENT * displayed * density)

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

/** A stone being born, kept baked: [StoneRenderer.birth]. Its renderer's thread and failures. */
internal interface BakedBirth : AutoCloseable {
    val film: StoneBirthFilm

    /**
     * The image [seconds] into the film, in a buffer the screen reads as it is. From its end on, the stone at rest with the
     * pixels of [StoneRenderer.draw]'s. [isWhole] gives any image all its samples. [StoneFrames] says how long it lasts.
     */
    fun draw(
        seconds: Double,
        isWhole: Boolean = seconds >= film.clock.ends,
    ): Bitmap

    /** Does nothing when it is closed already, or its renderer is. */
    override fun close()
}

/**
 * Draws stones into bitmaps, off screen. A port of `packages/stones/src/renderer.ts`, without its crops. Nothing is
 * kept from one stone to the next but the programs and the outlines' fields, unless [light] or [birth] is asked to.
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

    /** What only a birth's light reads. */
    private class Born(
        val at: StoneBirthInstant,
        val soft: Double,
        /** The stone before the tool. */
        val before: Bake,
    )

    /** What is baked once and drawn again and again, into frames of [side] pixels. */
    private abstract inner class Kept(
        protected val textures: StoneTextures,
        private val frames: StoneFrames,
        private val side: Int,
        stillSide: Int,
        movingScale: Float,
    ) : AutoCloseable {
        /** Told of each moving image. Closed with the stone. */
        var hint: StoneHint? = null

        /** What the light is drawn in before it is brought to the picture's size. */
        private inner class Samples(
            val side: Int,
        ) {
            val texture = textures.make(side, side, StoneFormat.RGBA8, GLES30.GL_LINEAR)
        }

        private val still by lazy { Samples(stillSide) }

        /** Null when a sample is a pixel: the light is then drawn where it is shown. */
        private val moving = if (movingScale == 1f) null else Samples(roundHalfUp(side * movingScale.toDouble()))

        /** One image, whose light [draw] puts in the current target. */
        protected fun frame(
            isMoving: Boolean,
            draw: () -> Unit,
        ): Bitmap {
            val samples = if (isMoving) moving else still
            val start = System.nanoTime()
            var submitted = start
            if (samples != null) {
                gl.target(samples.side, samples.side, samples.texture)
                draw()
            }
            return frames
                .frame {
                    gl.targetWindow(side, side)
                    // A window's first row is the one at the top already.
                    if (samples != null) shrink(samples.texture, turned = false) else draw()
                    // Reading a pixel waits for the GPU.
                    submitted = System.nanoTime()
                    checkCentre(side)
                }.also { if (isMoving) hint?.drawn(start, submitted, end = System.nanoTime()) }
        }

        /** Draws and drops a first image of each kind. */
        abstract fun warmUp()

        override fun close() {
            check(Thread.currentThread() === owner) { "stones: the renderer belongs to ${owner.name}" }
            if (!kept.remove(this)) return
            egl.makeCurrent()
            free()
        }

        fun free() {
            hint?.close()
            frames.close()
            textures.close()
        }
    }

    private inner class KeptStone(
        textures: StoneTextures,
        private val bake: Bake,
        private val size: StonePictureSize,
        private val night: Boolean,
        frames: StoneFrames,
        movingScale: Float,
    ) : Kept(textures, frames, size.side, lightSide(size, EXTENT), movingScale),
        BakedStone {
        override fun draw(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ): Bitmap = guarded("draw a light") { image(lean, isMoving) }

        private fun image(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ) = frame(isMoving) { light(bake, size, night, lean) }

        override fun warmUp() {
            for (isMoving in listOf(true, false)) image(0f to 0f, isMoving)
        }
    }

    private inner class KeptBirth(
        textures: StoneTextures,
        private val bake: Bake,
        private val before: Bake,
        /** The stone at rest, for a birth that dissolves into it. */
        private val rest: Bake?,
        private val row: BirthRow,
        override val film: StoneBirthFilm,
        private val size: StonePictureSize,
        private val night: Boolean,
        frames: StoneFrames,
        movingScale: Float,
    ) : Kept(textures, frames, size.birthSide, lightSide(size, BIRTH_EXTENT), movingScale),
        BakedBirth {
        private val instantAt = filmOf(row, film.clock)

        override fun draw(
            seconds: Double,
            isWhole: Boolean,
        ): Bitmap = guarded("draw a birth") { image(seconds, isWhole) }

        private fun image(
            seconds: Double,
            isWhole: Boolean = false,
        ) = frame(isMoving = !isWhole) { light(instantAt(seconds)) }

        private fun light(at: StoneBirthInstant) {
            val material = bake.stone.material
            val far = row.settleFrom?.let { ((at.progress - it) / (1 - it)).coerceIn(0.0, 1.0) } ?: 0.0
            if (rest == null || far < 1) {
                light(bake, size, night, at.lean, StoneShaders.light(material, row), Born(at, film.clock.soft, before))
            }
            if (rest == null || far == 0.0) return
            val share = far * far * (3 - 2 * far)
            gl.over(share.toFloat()) { light(rest, size, night, at.lean, extent = BIRTH_EXTENT, clears = far == 1.0) }
        }

        /** The last image is the same programs': it only takes longer. */
        override fun warmUp() {
            image(film.clock.begins)
            if (rest != null) image(film.clock.ends - 0.01)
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
    private val births = StoneBirths(open)
    private val built = mutableMapOf<String, StoneProgram>()
    private val shapes = mutableMapOf<Pair<StoneIntensity, StonePolarity>, ShapeTextures>()

    /** Their bakes are kept until they, or the renderer, are closed. */
    private val kept = mutableSetOf<Kept>()

    private var lost = false
    private var closed = false

    /** Builds a material's programs, and those they all share. The slow part of a first stone. */
    fun prepare(material: StoneMaterial) =
        guarded("prepare ${material.id}") { build(StoneShaders.bake(material), StoneShaders.light(material)) }

    /** The same for the birth of such a stone, and for the stone itself: a ceremony waits for its finished picture first. */
    fun prepareBirth(stone: EngineStone) =
        guarded("prepare a birth of ${stone.material.id}") {
            val row = births.row(birthOf(stone))
            val material = stone.material
            build(StoneShaders.bake(material, row), StoneShaders.light(material, row))
            build(StoneShaders.bake(material), StoneShaders.light(material))
        }

    private fun build(vararg own: String) {
        for (file in listOf(StoneShaders.SIGN, StoneShaders.GEOMETRY, *own)) program(file)
        shrinkProgram()
        gl.check("the programs of ${own.first()}")
    }

    private fun birthOf(stone: EngineStone) = birthFor(stone.spec.polarity, stone.spec.size, stone.spec.emotions)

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
                val side = lightSide(size, EXTENT)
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
            keep(stone, size, size.side, hint) { textures, frames ->
                KeptStone(textures, bake(stone, size, night, textures), size, night, frames, movingScale)
            }
        }

    /** Bakes a stone, and what it was before the tool, to draw its birth. The rest is [light]'s. */
    fun birth(
        stone: EngineStone,
        size: StonePictureSize,
        night: Boolean,
        movingScale: Float,
        hint: () -> StoneHint?,
    ): BakedBirth =
        guarded("keep the birth of a ${stone.material.id} of ${size.birthSide} pixels") {
            val birth = birthOf(stone)
            val row = births.row(birth)
            val file = StoneShaders.bake(stone.material, row)
            val clock = clockOf(row.course, stone.spec.sign)
            val film = StoneBirthFilm(birth, clock, feelOf(row, clock, stone.spec.size))
            keep(stone, size, size.birthSide, hint) { textures, frames ->
                val bake = bake(stone, size, night, textures, file)
                val hides = stone.spec.sign != null || row.ownBake
                val before = if (hides) bakeAgain(bake, size, night, textures, file, isBlank = true) else bake
                val rest = row.settleFrom?.let { bakeAgain(bake, size, night, textures, StoneShaders.bake(stone.material)) }
                KeptBirth(textures, bake, before, rest, row, film, size, night, frames, movingScale)
            }
        }

    private fun <T : Kept> keep(
        stone: EngineStone,
        size: StonePictureSize,
        side: Int,
        hint: () -> StoneHint?,
        bake: (StoneTextures, StoneFrames) -> T,
    ): T {
        require(stone.px == size.px) { "a stone laid out at ${stone.px} cannot be drawn at ${size.px}" }
        val textures = StoneTextures()
        var frames: StoneFrames? = null
        try {
            // First, as the cheapest to be refused.
            val made = StoneFrames(egl, side).also { frames = it }
            return bake(textures, made).also {
                it.warmUp()
                it.hint = hint()
                kept += it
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
        file: String = StoneShaders.bake(stone.material),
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
        return bake.also { fill(it, size, night, file, isBlank = false) }
    }

    /** The same stone by another shader, or [isBlank], without its sign and what it hides. */
    private fun bakeAgain(
        like: Bake,
        size: StonePictureSize,
        night: Boolean,
        textures: StoneTextures,
        file: String,
        isBlank: Boolean = false,
    ): Bake {
        fun texture() = textures.make(like.window.width, like.window.height, StoneFormat.RGBA16F, GLES30.GL_LINEAR)
        val bake = with(like) { Bake(stone, layout, uniforms, window, shape, sign, texture(), texture(), texture()) }
        return bake.also { fill(it, size, night, file, isBlank) }
    }

    private fun fill(
        bake: Bake,
        size: StonePictureSize,
        night: Boolean,
        file: String,
        isBlank: Boolean,
    ) = StoneTextures().use { scratch -> geometry(bake, matter(bake, size, night, scratch, file, isBlank)) }

    /** The matter: height, masks, colour. Then its height again, a little to each side, by the same program. */
    private fun matter(
        bake: Bake,
        size: StonePictureSize,
        night: Boolean,
        scratch: StoneTextures,
        file: String,
        isBlank: Boolean,
    ): List<Int> {
        val window = bake.window
        val material = bake.stone.material
        val program = program(file)
        program.use()
        setBakeMap(program, window)
        setUniforms(program, bake, size, night, lean = 0f to 0f)
        if (isBlank) program.float("uBlank", 1.0)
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

    private fun lightSide(
        size: StonePictureSize,
        extent: Double,
    ): Int = minOf(MAX_LIGHT, roundHalfUp(size.px * size.dpr * size.supersample / 2 * (extent * 2)))

    /** Draws the light into the current target. However few its samples, the stone's lines keep the picture's own width. */
    private fun light(
        bake: Bake,
        size: StonePictureSize,
        night: Boolean,
        lean: Pair<Float, Float>,
        file: String = StoneShaders.light(bake.stone.material),
        born: Born? = null,
        extent: Double = if (born == null) EXTENT else BIRTH_EXTENT,
        clears: Boolean = true,
    ) {
        val program = program(file)
        program.use()
        if (clears) {
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
        setView(program, extent, extent, 0.0, 0.0)
        setBakeMap(program, bake.window)
        setUniforms(program, bake, size, night, lean)
        program.texture("tShape", bake.shape.smooth, 0)
        program.texture("tGlyph", bake.sign, 1)
        program.texture("tRelief", bake.relief, 2)
        program.texture("tMat", bake.matter, 3)
        program.texture("tGeo", bake.geometry, 4)
        if (born != null) {
            program.float("uK", born.at.progress)
            program.float("uCut", born.at.cut)
            program.float("uSoft", born.soft)
            program.texture("tRelief0", born.before.relief, 5)
            program.texture("tMat0", born.before.matter, 6)
            program.texture("tGeo0", born.before.geometry, 7)
        }
        gl.cover(file)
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

    /** Distance to the drawing's centre line, in widths of the tool, and how far along the drawing it is. Far everywhere without a drawing. */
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
        StoneTextures().use { rows ->
            val segmentRow = rows.make(count, 1, StoneFormat.RGBA32F, GLES30.GL_NEAREST, drawing.segments)
            val penRow = rows.make(count, 1, StoneFormat.RGBA32F, GLES30.GL_NEAREST, drawing.pens)
            val program = program(StoneShaders.SIGN)
            program.use()
            gl.target(SIGN_SIDE, SIGN_SIDE, texture)
            setView(program, SIGN_REACH, SIGN_REACH, 0.0, 0.0)
            program.int("uN", count)
            program.texture("tSeg", segmentRow, 0)
            program.texture("tPar", penRow, 1)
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
        for (stone in kept) stone.free()
        kept.clear()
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
