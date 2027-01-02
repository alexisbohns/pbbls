package app.pbbls.android.core.data.stones

import android.opengl.GLES30
import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * Thin OpenGL ES helpers for the stone renderer. `packages/stones/src/gl.ts`, and what a browser does by itself: errors
 * that are looked for, and objects that are given back.
 */

private const val TAG = "stones"

/** `GL_CONTEXT_LOST`, which ES 3.0 does not name and newer drivers answer. */
private const val CONTEXT_LOST = 0x0507

/** Creation binds here, so it never disturbs a unit a pass reads. The last one every ES 3 phone has. */
private const val WORK_UNIT = GLES30.GL_TEXTURE15

/** A lost context may repeat its error for ever. */
private const val MAX_ERRORS = 16

/**
 * A stone could not be drawn. With [lost] the renderer is finished and another may do better; without it, this stone
 * failed alone, or this phone cannot draw any when it is the constructor that throws. Whoever catches it logs it.
 */
class StoneGlException(
    message: String,
    val lost: Boolean,
    cause: Throwable? = null,
) : Exception(message, cause)

/** A linked program as this driver wrote it. */
class ProgramBinary(
    val format: Int,
    val bytes: ByteArray,
)

/** Keeps linked programs from one launch to the next. The key names the program only, not the driver or the engine. */
interface ProgramStore {
    fun read(key: String): ProgramBinary?

    fun write(
        key: String,
        binary: ProgramBinary,
    )

    /** The driver refuses what was kept under [key]: it must not be read again. */
    fun forget(key: String)
}

/** A linked program and its uniforms. A name the compiler left out is ignored, as in WebGL. Set them while it is in use. */
internal class StoneProgram(
    val id: Int,
) {
    private class Slot(
        val location: Int,
        /** Rows of an array the compiler kept. */
        val length: Int,
        val type: Int,
    )

    private val slots: Map<String, Slot>

    init {
        val count = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_ACTIVE_UNIFORMS, count, 0)
        val length = IntArray(1)
        val type = IntArray(1)
        slots =
            (0 until count[0]).associate { i ->
                val name = GLES30.glGetActiveUniform(id, i, length, 0, type, 0)
                name.removeSuffix("[0]") to Slot(GLES30.glGetUniformLocation(id, name), length[0], type[0])
            }
    }

    fun use() = GLES30.glUseProgram(id)

    /** Every uniform the compiler kept, textures apart. */
    val numbers: Set<String> get() = slots.filterValues { it.type != GLES30.GL_SAMPLER_2D }.keys

    /**
     * Sets [name] as the shader declares it, whole numbers included: one number or vector, or as many rows of an array
     * of them as [values] holds, which may be none. An array of vectors is flat.
     */
    fun numbers(
        name: String,
        values: DoubleArray,
    ) = at(name) { slot ->
        val floats = floats(values)
        val rows = { size: Int -> minOf(slot.length, values.size / size) }
        if (values.isEmpty()) return@at
        when (slot.type) {
            GLES30.GL_INT -> GLES30.glUniform1iv(slot.location, rows(1), IntArray(values.size) { values[it].toInt() }, 0)
            GLES30.GL_FLOAT -> GLES30.glUniform1fv(slot.location, rows(1), floats, 0)
            GLES30.GL_FLOAT_VEC2 -> GLES30.glUniform2fv(slot.location, rows(2), floats, 0)
            GLES30.GL_FLOAT_VEC3 -> GLES30.glUniform3fv(slot.location, rows(3), floats, 0)
            GLES30.GL_FLOAT_VEC4 -> GLES30.glUniform4fv(slot.location, rows(4), floats, 0)
            else -> throw StoneGlException("stones: $name has a type the renderer does not know", lost = false)
        }
    }

    fun float(
        name: String,
        value: Double,
    ) = at(name) { GLES30.glUniform1f(it.location, value.toFloat()) }

    fun int(
        name: String,
        value: Int,
    ) = at(name) { GLES30.glUniform1i(it.location, value) }

    fun vec2(
        name: String,
        x: Double,
        y: Double,
    ) = at(name) { GLES30.glUniform2f(it.location, x.toFloat(), y.toFloat()) }

    fun vec3s(
        name: String,
        values: DoubleArray,
    ) = at(name) { GLES30.glUniform3fv(it.location, minOf(it.length, values.size / 3), floats(values), 0) }

    fun vec4(
        name: String,
        values: DoubleArray,
    ) = at(name) { GLES30.glUniform4fv(it.location, 1, floats(values), 0) }

    /** Fills the whole array: a program outlives a stone, and the next one must not find rows of the last. */
    fun rows(
        name: String,
        rows: List<DoubleArray>,
    ) = at(name) { slot ->
        val values = FloatArray(slot.length * 4)
        rows.take(slot.length).forEachIndexed { row, four -> floats(four).copyInto(values, row * 4) }
        GLES30.glUniform4fv(slot.location, slot.length, values, 0)
    }

    fun texture(
        name: String,
        texture: Int,
        unit: Int,
    ) = at(name) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glUniform1i(it.location, unit)
    }

    private inline fun at(
        name: String,
        set: (Slot) -> Unit,
    ) {
        slots[name]?.let(set)
    }

    private fun floats(values: DoubleArray) = FloatArray(values.size) { values[it].toFloat() }
}

/** Textures that live and go together. */
internal class StoneTextures : AutoCloseable {
    private val ids = mutableListOf<Int>()

    /** [data] is whole floats, whatever the texture keeps of them. */
    fun make(
        width: Int,
        height: Int,
        format: StoneFormat,
        filter: Int,
        data: FloatArray? = null,
    ): Int {
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        ids += id[0]
        GLES30.glActiveTexture(WORK_UNIT)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val type = if (data == null) format.type else GLES30.GL_FLOAT
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, format.internal, width, height, 0, format.channels, type, data?.let(::direct))
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return id[0]
    }

    /** A texture that starts with [bytes], one a channel, row after row with nothing between them. */
    fun make(
        width: Int,
        height: Int,
        format: StoneFormat,
        filter: Int,
        bytes: ByteArray,
    ): Int {
        val id = make(width, height, format, filter)
        val held = ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { position(0) }
        // Still bound where it was made, with rows packed to the byte.
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, width, height, format.channels, format.type, held)
        return id
    }

    override fun close() {
        GLES30.glDeleteTextures(ids.size, ids.toIntArray(), 0)
        ids.clear()
    }
}

internal enum class StoneFormat(
    val internal: Int,
    val channels: Int,
    val type: Int,
) {
    RGBA16F(GLES30.GL_RGBA16F, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT),
    RG16F(GLES30.GL_RG16F, GLES30.GL_RG, GLES30.GL_HALF_FLOAT),
    RGBA32F(GLES30.GL_RGBA32F, GLES30.GL_RGBA, GLES30.GL_FLOAT),
    RG32F(GLES30.GL_RG32F, GLES30.GL_RG, GLES30.GL_FLOAT),
    RGBA8(GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE),
    R8(GLES30.GL_R8, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE),
}

private fun direct(values: FloatArray): ByteBuffer =
    ByteBuffer
        .allocateDirect(values.size * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
        .apply { asFloatBuffer().put(values) }

/** What every pass shares: one triangle that covers the target, one framebuffer. Needs a current context, and keeps it so. */
internal class StoneGl : AutoCloseable {
    private val framebuffer = IntArray(1)
    private val triangle = IntArray(1)

    init {
        // The bake draws into float textures: without that it gives black stones, not an error.
        val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().split(' ')
        if ("GL_EXT_color_buffer_float" !in extensions && "GL_EXT_color_buffer_half_float" !in extensions) {
            throw StoneGlException("stones: this phone cannot draw into float textures", lost = false)
        }
        GLES30.glGenFramebuffers(1, framebuffer, 0)
        GLES30.glGenBuffers(1, triangle, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, triangle[0])
        val corners = floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, corners.size * Float.SIZE_BYTES, direct(corners), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DITHER)
    }

    /** Draws into [textures], two at most. */
    fun target(
        width: Int,
        height: Int,
        vararg textures: Int,
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
        for (i in 0 until 2) {
            val attachment = GLES30.GL_COLOR_ATTACHMENT0 + i
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, attachment, GLES30.GL_TEXTURE_2D, textures.getOrElse(i) { 0 }, 0)
        }
        GLES30.glDrawBuffers(textures.size, IntArray(textures.size) { GLES30.GL_COLOR_ATTACHMENT0 + it }, 0)
        GLES30.glViewport(0, 0, width, height)
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            check("a target of $width by $height")
            throw StoneGlException("stones: a target of $width by $height is not complete, 0x${status.toString(16)}", lost = false)
        }
    }

    /** Draws into the window that is current. */
    fun targetWindow(
        width: Int,
        height: Int,
    ) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
    }

    /** Draws the pass that is set up. [pass] names it in an error. */
    fun cover(pass: String) {
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        check(pass)
    }

    /** Whatever [draw] draws is mixed with what the target holds: [share] of it, the rest of what was there. Premultiplied. */
    inline fun over(
        share: Float,
        draw: () -> Unit,
    ) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendColor(0f, 0f, 0f, share)
        GLES30.glBlendFunc(GLES30.GL_CONSTANT_ALPHA, GLES30.GL_ONE_MINUS_CONSTANT_ALPHA)
        try {
            draw()
        } finally {
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    /** Throws when a call since the last check failed. */
    fun check(what: String) {
        val errors = errors()
        if (errors.isNotEmpty()) throw failure(what, errors)
    }

    private fun failure(
        what: String,
        errors: List<Int>,
    ) = StoneGlException("stones: $what, GL ${errors.joinToString { "0x${it.toString(16)}" }}", isLost(errors))

    /** After either of these nothing the context holds can be trusted. */
    private fun isLost(errors: List<Int>) = GLES30.GL_OUT_OF_MEMORY in errors || CONTEXT_LOST in errors

    /** Whether the calls since the last check went well. They may be refused, but a lost context still throws. */
    private fun allowed(what: String): Boolean {
        val errors = errors()
        if (isLost(errors)) throw failure(what, errors)
        return errors.isEmpty()
    }

    /** Takes the errors of a call that may fail, so that the next check does not find them. */
    fun errors(): List<Int> = generateSequence { GLES30.glGetError().takeIf { it != GLES30.GL_NO_ERROR } }.take(MAX_ERRORS).toList()

    /**
     * The program of [key], as it was kept or built from its sources. The store only saves time: whatever it does, or
     * the driver says of what it kept, the program is built.
     */
    fun program(
        key: String,
        store: ProgramStore,
        sources: () -> Pair<String, String>,
    ): StoneProgram {
        // What is asked for below may be refused: an error from before must not pass for one of its own.
        check("before the program $key")
        kept(key, store)?.let { return it }
        val (vertex, fragment) = sources()
        val program = build(key, vertex, fragment)
        val binary = binaryOf(key, program) ?: return program
        runCatchingCancellable { store.write(key, binary) }
            .onFailure { Log.w(TAG, "the program $key was not kept", it) }
        return program
    }

    private fun kept(
        key: String,
        store: ProgramStore,
    ): StoneProgram? {
        val binary =
            runCatchingCancellable { store.read(key) }
                .onFailure { Log.w(TAG, "the kept program $key cannot be read", it) }
                .getOrNull() ?: return null
        val id = GLES30.glCreateProgram()
        GLES30.glProgramBinary(id, binary.format, ByteBuffer.wrap(binary.bytes), binary.bytes.size)
        if (allowed("the kept program $key") && isLinked(id)) return StoneProgram(id)
        GLES30.glDeleteProgram(id)
        Log.w(TAG, "the driver refuses the kept program $key, building it again")
        runCatchingCancellable { store.forget(key) }
            .onFailure { Log.w(TAG, "the refused program $key was not forgotten", it) }
        return null
    }

    fun build(
        key: String,
        vertex: String,
        fragment: String,
    ): StoneProgram {
        val id = GLES30.glCreateProgram()
        val shaders = listOf(compile(GLES30.GL_VERTEX_SHADER, vertex), compile(GLES30.GL_FRAGMENT_SHADER, fragment))
        for (shader in shaders) GLES30.glAttachShader(id, shader)
        GLES30.glBindAttribLocation(id, 0, "a")
        GLES30.glProgramParameteri(id, GLES30.GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GLES30.GL_TRUE)
        GLES30.glLinkProgram(id)
        val linked = isLinked(id)
        val log = if (linked) "" else shaders.joinToString("\n") { GLES30.glGetShaderInfoLog(it) } + GLES30.glGetProgramInfoLog(id)
        // A linked program keeps what it needs of them.
        for (shader in shaders) GLES30.glDeleteShader(shader)
        val errors = errors()
        if (linked && errors.isEmpty()) return StoneProgram(id)
        GLES30.glDeleteProgram(id)
        if (errors.isNotEmpty()) throw failure("the program $key", errors)
        throw StoneGlException("stones: the program $key was refused\n$log", lost = false)
    }

    private fun compile(
        type: Int,
        source: String,
    ): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        return shader
    }

    private fun isLinked(program: Int): Boolean {
        val linked = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
        return linked[0] == GLES30.GL_TRUE
    }

    /** Null when the driver gives none. */
    private fun binaryOf(
        key: String,
        program: StoneProgram,
    ): ProgramBinary? {
        val size = IntArray(1)
        GLES30.glGetProgramiv(program.id, GLES30.GL_PROGRAM_BINARY_LENGTH, size, 0)
        if (size[0] == 0) return null
        val bytes = ByteBuffer.allocateDirect(size[0])
        val length = IntArray(1)
        val format = IntArray(1)
        GLES30.glGetProgramBinary(program.id, size[0], length, 0, format, 0, bytes)
        if (!allowed("the binary of $key") || length[0] == 0) return null
        return ProgramBinary(format[0], ByteArray(length[0]).also(bytes::get))
    }

    override fun close() {
        GLES30.glDeleteFramebuffers(1, framebuffer, 0)
        GLES30.glDeleteBuffers(1, triangle, 0)
    }
}
