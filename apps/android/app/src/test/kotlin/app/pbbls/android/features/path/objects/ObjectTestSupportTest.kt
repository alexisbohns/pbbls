package app.pbbls.android.features.path.objects

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjectStubs
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shared helper catches what it claims to: a reflowing object, a missing label, a label read twice. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ObjectTestSupportTest {
    @get:Rule
    val compose = createComposeRule()

    private val snapshot: MomentObjectSnapshot = ObjectSnapshots.snapshot(photo = false, words = false, voice = false)

    private class Fake(
        private val body: @Composable (Dp, Modifier) -> Unit,
    ) : MomentObject {
        override val spec: MomentObjectSpec = MomentObjectStubs.BARE_STUB

        override fun aspect(snapshot: MomentObjectSnapshot): Float = 1f

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) = body(width, modifier)
    }

    @Test
    fun `a fixed picture with one label passes`() {
        val fixed =
            Fake { width, modifier ->
                Text(
                    "x",
                    Modifier
                        .then(modifier)
                        .width(width)
                        .height(120.dp)
                        .objectImage("A card"),
                )
            }
        compose.assertObjectStable(fixed, snapshot, expectsLabel = "A card")
    }

    @Test
    fun `an object that grows with the font scale fails`() {
        val reflowing =
            Fake { width, modifier ->
                val tall = with(LocalDensity.current) { 60.sp.toDp() }
                Text(
                    "x",
                    Modifier
                        .then(modifier)
                        .width(width)
                        .height(tall)
                        .objectImage("A card"),
                )
            }
        assertThrows(AssertionError::class.java) { compose.assertObjectStable(reflowing, snapshot, expectsLabel = "A card") }
    }

    @Test
    fun `an object without its label fails`() {
        val unlabelled =
            Fake { width, modifier ->
                Text(
                    "x",
                    Modifier
                        .then(modifier)
                        .width(width)
                        .height(120.dp)
                        .objectImage("Another"),
                )
            }
        assertThrows(AssertionError::class.java) { compose.assertObjectStable(unlabelled, snapshot, expectsLabel = "A card") }
    }

    @Test
    fun `an object with a part of its own under the image node fails on that part`() {
        // Exactly one node carries the label, so the label count passes: only the one-node check can fail.
        val parts =
            Fake { width, modifier ->
                Column(
                    Modifier
                        .then(modifier)
                        .width(width)
                        .height(120.dp)
                        .semantics { contentDescription = "A card" },
                ) {
                    Text("part")
                }
            }
        val failure = assertThrows(AssertionError::class.java) { compose.assertObjectStable(parts, snapshot, expectsLabel = "A card") }
        assertTrue(failure.message.orEmpty(), failure.message.orEmpty().contains("Did not expect any node but found '1' node"))
    }

    @Test
    fun `the same object passes when the host owns the reading`() {
        val parts =
            Fake { width, modifier ->
                Column(
                    Modifier
                        .then(modifier)
                        .width(width)
                        .height(120.dp)
                        .semantics { contentDescription = "A card" },
                ) {
                    Text("part")
                }
            }
        compose.assertObjectStable(parts, snapshot, expectsLabel = "A card", oneNode = false)
    }
}
