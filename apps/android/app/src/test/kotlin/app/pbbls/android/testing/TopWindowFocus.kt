package app.pbbls.android.testing

import android.view.View
import android.view.WindowManager
import androidx.compose.ui.test.IdlingResource
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowViewRootImpl
import org.robolectric.util.ReflectionHelpers

/**
 * Gives the window on top the focus, and takes it from the one under it, as a phone does: a page has none while a sheet or
 * a question is over it, and has it back after. Robolectric gives it to no window of an activity that a test launches
 * itself, so that a page would wait for ever to be heard.
 *
 * Registered with the Compose rule, which asks it each time it waits. A test that sets the focus itself uses [PageWindow].
 */
class TopWindowFocus : IdlingResource {
    override val isIdleNow: Boolean
        get() {
            val windows = windows()
            val top = windows.lastOrNull { it.isShown && it.takesFocus }
            // The one that loses it first: two windows never have it together.
            val wrong = windows.filter { it.hasWindowFocus() != (it === top) }.sortedBy { it === top }
            wrong.forEach { (Shadow.extract<ShadowViewRootImpl>(it.parent)).callWindowFocusChanged(it === top) }
            return wrong.isEmpty()
        }

    private val View.takesFocus: Boolean
        get() = (layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0

    private fun windows(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = ReflectionHelpers.callStaticMethod<Any>(global, "getInstance")
        return ReflectionHelpers.getField<List<View>>(instance, "mViews").filter { it.parent != null }
    }
}
