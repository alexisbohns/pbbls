package app.pbbls.android.features.path.objects

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.forms.pathWidth
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [DrawnObject], the one way a resolved model is drawn outside a card: the drawing it asks for, and the one it falls back to. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w600dp-h1600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawnObjectTest {
    @get:Rule
    val compose = createComposeRule()

    private val snapshot: MomentObjectSnapshot = ObjectSnapshots.snapshot(photo = false, words = true, voice = false)

    private class FakeObject(
        override val spec: MomentObjectSpec,
        private val aspect: Float = 2f,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = aspect

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            Box(modifier.size(width, width / aspect)) { Text("fake ${spec.slug}") }
        }
    }

    private fun draw(drawing: (MomentObjectSpec) -> MomentObject?) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    DrawnObject(
                        MomentObjects.TELEGRAM,
                        snapshot,
                        200.dp,
                        MomentObjectContext(palette = null, families = null),
                        drawing = drawing,
                    )
                }
            }
        }
    }

    @Test
    fun `it draws the model the drawing gives for the spec`() {
        draw { FakeObject(it) }
        compose.onNodeWithText("fake telegram").assertIsDisplayed()
    }

    @Test
    fun `a spec this build draws nothing for is drawn as classic`() {
        draw { if (it == MomentObjects.CLASSIC) FakeObject(MomentObjects.CLASSIC) else null }
        compose.onNodeWithText("fake classic").assertIsDisplayed()
    }

    private var clicks = 0

    private fun drawWithButton(spec: MomentObjectSpec) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    DrawnObject(
                        spec,
                        snapshot,
                        200.dp,
                        MomentObjectContext(palette = null, families = null),
                        button = Modifier.testTag("host-button").clickable { clicks++ },
                        drawing = { FakeObject(it) },
                    )
                }
            }
        }
    }

    @Test
    fun `a click on the card reaches the host's button once`() {
        drawWithButton(MomentObjects.CLASSIC)
        compose.onNodeWithTag("host-button").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `the classic card with a label and a button is one node that reads and clicks`() {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    DrawnObject(
                        MomentObjects.CLASSIC,
                        snapshot,
                        200.dp,
                        MomentObjectContext(palette = null, families = null),
                        button = Modifier.testTag("host-button").clickable { clicks++ },
                        label = "A card about rain",
                        drawing = { FakeObject(it) },
                    )
                }
            }
        }
        compose
            .onNodeWithTag("host-button")
            .assert(
                SemanticsMatcher("reads as the label") {
                    it.config.getOrNull(SemanticsProperties.ContentDescription) ==
                        listOf("A card about rain")
                },
            ).assert(SemanticsMatcher("has a click action") { it.config.getOrNull(SemanticsActions.OnClick) != null })
    }

    @Test
    fun `a click on any other model reaches the host's button once`() {
        drawWithButton(MomentObjects.TELEGRAM)
        compose.onNodeWithTag("host-button").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun `the Path width of a model that wears no shell comes from its aspect`() {
        val model = FakeObject(MomentObjects.TELEGRAM, aspect = 0.5f)
        val column = 358f
        val expected =
            app.pbbls.android.features.path.objects.forms.ObjectSizes
                .pathWidth(0.5f, snapshot.intensity, column, "telegram")
        assertEquals(expected, model.pathWidth(snapshot, column).value, 0.001f)
    }

    @Test
    fun `the Path width of the card is the Spine's rule`() {
        val model = FakeObject(MomentObjects.CLASSIC)
        val column = 358f
        val expected =
            app.pbbls.android.features.path.spine.logic.CardSizes
                .size(snapshot.valence.intensity, snapshot.photoRatio, column)
                .width
        assertEquals(expected, model.pathWidth(snapshot, column).value, 0.001f)
    }
}
