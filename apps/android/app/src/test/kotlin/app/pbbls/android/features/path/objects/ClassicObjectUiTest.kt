package app.pbbls.android.features.path.objects

import android.app.Application
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** `classic` drawn through the contract: the card's own reading, and Review Focus 4. A guard, not a proof of HWUI. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClassicObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun snapshot(
        photo: Boolean,
        name: String? = "Le toit",
    ): MomentObjectSnapshot =
        MomentObjectSnapshot(
            momentId = "moment",
            pebbleId = "pebble",
            name = name,
            happenedAt = Instant.ofEpochSecond(1_791_000_000),
            photoPath = if (photo) "owner/moment/photo" else null,
            photoRatio = if (photo) 1.5f else null,
            excerpt = null,
            hasVoice = false,
            intensity = 2,
            positiveness = 1,
            emotion = null,
            secondaryEmotion = null,
            glyph = null,
            souls = emptyList(),
        )

    private fun draw(
        snapshot: MomentObjectSnapshot,
        form: MomentObjectForm,
    ) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    ClassicObject.Draw(snapshot, 300.dp, MomentObjectContext(palette = null, families = null, form = form), Modifier)
                }
            }
        }
    }

    @Test
    fun `draws the moment's name on the Path`() {
        draw(snapshot(photo = true), MomentObjectForm.PATH)
        compose.onNodeWithText("Le toit").assertExists()
    }

    @Test
    fun `the opened form of a photo-less moment shows the slip`() {
        draw(snapshot(photo = false), MomentObjectForm.OPENED)
        // The slip carries the name, so the legend does not repeat it: once, as a heading.
        compose.onAllNodesWithText("Le toit").assertCountEquals(1)
        compose.onNodeWithText("Le toit").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun `an opened photo moment shows the name once, with no slip`() {
        draw(snapshot(photo = true), MomentObjectForm.OPENED)
        compose.onAllNodesWithText("Le toit").assertCountEquals(1)
    }

    @Test
    fun sameBoundsAtFontScaleTwoAndRtl() {
        compose.assertObjectStable(ClassicObject, snapshot(photo = true), expectsLabel = "Le toit", oneNode = false)
    }

    @Test
    fun `a photo-less opened card keeps its bounds at font scale two and in rtl`() {
        compose.assertObjectStable(
            ClassicObject,
            snapshot(photo = false),
            expectsLabel = "Le toit",
            context = MomentObjectContext(palette = null, families = null, form = MomentObjectForm.OPENED),
            oneNode = false,
        )
    }
}
