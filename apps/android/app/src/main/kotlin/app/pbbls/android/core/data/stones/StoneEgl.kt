package app.pbbls.android.core.data.stones

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface

/** `EGL_IMG_context_priority`, which `EGL14` does not name. */
private const val PRIORITY_EXTENSION = "EGL_IMG_context_priority"
private const val CONTEXT_PRIORITY_LEVEL = 0x3100
private const val CONTEXT_PRIORITY_LOW = 0x3103

/**
 * An OpenGL ES 3 context with no screen, current on the thread that made it until [close]. Throws [StoneGlException] when
 * the phone has none to give.
 *
 * It wants a thread of its own: it takes the place of any EGL context current there, and [close] leaves none.
 */
internal class StoneEgl : AutoCloseable {
    val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private lateinit var config: EGLConfig

    /** Never drawn on: a context needs a surface to be current everywhere. */
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

    init {
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw failure("no EGL display")
        try {
            open()
        } catch (e: StoneGlException) {
            close()
            throw e
        }
    }

    private fun open() {
        // A phone that draws into no window still draws pictures, without a light.
        config =
            chooseConfig(EGL14.EGL_PBUFFER_BIT or EGL14.EGL_WINDOW_BIT)
                ?: chooseConfig(EGL14.EGL_PBUFFER_BIT)
                ?: throw failure("no ES 3 configuration")
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttributes(), 0)
        if (context == EGL14.EGL_NO_CONTEXT) throw failure("no ES 3 context")
        val onePixel = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        surface = EGL14.eglCreatePbufferSurface(display, config, onePixel, 0)
        if (surface == EGL14.EGL_NO_SURFACE) throw failure("no pbuffer")
        if (!bind()) throw failure("the context does not become current")
    }

    private fun chooseConfig(surfaces: Int): EGLConfig? {
        val wanted =
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE,
                EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE,
                surfaces,
                EGL14.EGL_RED_SIZE,
                8,
                EGL14.EGL_GREEN_SIZE,
                8,
                EGL14.EGL_BLUE_SIZE,
                8,
                EGL14.EGL_ALPHA_SIZE,
                8,
                EGL14.EGL_NONE,
            )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val found = EGL14.eglChooseConfig(display, wanted, 0, configs, 0, configs.size, count, 0)
        return configs[0]?.takeIf { found && count[0] > 0 }
    }

    /** Low priority where it can be asked for: a stone must not delay the screen. */
    private fun contextAttributes(): IntArray {
        val extensions = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty().split(' ')
        val priority =
            if (PRIORITY_EXTENSION in extensions) intArrayOf(CONTEXT_PRIORITY_LEVEL, CONTEXT_PRIORITY_LOW) else IntArray(0)
        return intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3) + priority + EGL14.EGL_NONE
    }

    private fun bind(target: EGLSurface = surface): Boolean = EGL14.eglMakeCurrent(display, target, target, context)

    /** A surface that draws into [window], to give back with [destroy]. */
    fun window(window: Surface): EGLSurface {
        val made = EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        if (made == null || made == EGL14.EGL_NO_SURFACE) throw failure("no window surface")
        return made
    }

    fun destroy(window: EGLSurface) {
        EGL14.eglDestroySurface(display, window)
    }

    /** Makes the context current again, on [target] or off screen. Null when it is, and what to throw when it is gone. */
    fun makeCurrent(target: EGLSurface = surface): StoneGlException? {
        if (bind(target)) return null
        return StoneGlException("stones: the context is gone, EGL 0x${EGL14.eglGetError().toString(16)}", lost = true)
    }

    /** A refusal for want of memory may pass; any other means that this phone cannot draw stones. */
    fun failure(what: String): StoneGlException {
        val error = EGL14.eglGetError()
        val passing = error == EGL14.EGL_CONTEXT_LOST || error == EGL14.EGL_BAD_ALLOC
        return StoneGlException("stones: $what, EGL 0x${error.toString(16)}", lost = passing)
    }

    override fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        surface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        // Android counts the calls to eglInitialize: this gives back ours and leaves the screen's.
        EGL14.eglTerminate(display)
        EGL14.eglReleaseThread()
    }
}
