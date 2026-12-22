package app.pbbls.android.features.path.objects

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals

/** The tag of the box an object is drawn in by [assertObjectStable]. */
internal const val OBJECT_HOST_TAG = "object-host"

/**
 * Review Focus 4 of the moment objects stack, shared by every model's UI test:
 * [model] drawing [snapshot] at [width] keeps the same size at font scale 2 and
 * in a right-to-left layout as at font scale 1 and left-to-right (an object is a
 * picture: it never reflows with the user's text size or reading direction), and
 * exactly one node carries [expectsLabel] in each of the three configurations.
 *
 * It calls `setContent` itself: the rule must be fresh (one call per test). The
 * three configurations are driven through state on one composition, so it also
 * proves the object survives the change without being rebuilt differently. No
 * signing cache is provided, so a photo draws its bed.
 *
 * [expectsLabel] is matched as the node's content description or its text. A model
 * that reads as a picture (`objectImage`) is then asserted to be one node with
 * nothing under it ([oneNode]); `classic`, whose host owns the reading
 * (`wearsCardShell`), passes `oneNode = false` and keeps the other checks.
 */
internal fun ComposeContentTestRule.assertObjectStable(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    expectsLabel: String,
    width: Dp = 300.dp,
    context: MomentObjectContext = MomentObjectContext(palette = null),
    oneNode: Boolean = true,
) {
    var fontScale by mutableFloatStateOf(1f)
    var direction by mutableStateOf(LayoutDirection.Ltr)
    setContent {
        val base = LocalDensity.current
        PebblesTestHarness {
            CompositionLocalProvider(
                LocalSnapURLCache provides null,
                LocalDensity provides Density(base.density, fontScale),
                LocalLayoutDirection provides direction,
            ) {
                PebblesTheme {
                    Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                        model.Draw(snapshot, width, context, Modifier)
                    }
                }
            }
        }
    }

    val labelled = hasContentDescription(expectsLabel) or hasText(expectsLabel)

    fun check(name: String): DpRect {
        waitForIdle()
        onAllNodes(labelled).assertCountEquals(1)
        if (oneNode) {
            val host = onNodeWithTag(OBJECT_HOST_TAG)
            host.onChildren().assertCountEquals(1)
            host.onChild().onChildren().assertCountEquals(0)
        }
        val bounds = onNodeWithTag(OBJECT_HOST_TAG).getBoundsInRoot()
        assertEquals("$name: the object is the width it was given", width, bounds.right - bounds.left)
        return bounds
    }

    val reference = check("font scale 1, ltr")
    fontScale = 2f
    val large = check("font scale 2")
    direction = LayoutDirection.Rtl
    val rtl = check("font scale 2, rtl")
    fontScale = 1f
    val rtlSmall = check("font scale 1, rtl")

    for ((name, bounds) in listOf("font scale 2" to large, "font scale 2, rtl" to rtl, "font scale 1, rtl" to rtlSmall)) {
        assertEquals("$name: same height", reference.bottom - reference.top, bounds.bottom - bounds.top)
        assertEquals("$name: same top", reference.top, bounds.top)
    }
}
