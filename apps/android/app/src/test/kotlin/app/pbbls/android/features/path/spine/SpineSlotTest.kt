package app.pbbls.android.features.path.spine

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.forms.pathWidth
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.resolveDrawing
import app.pbbls.android.features.path.spine.logic.CardSizes
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/** A moment's slot on the Path (iOS `SpineSlot`): its object, or the text entry for a stored classic with no photo. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpineSlotTest {
    @get:Rule
    val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    /** A moment with no pebble yet and words: it draws its proposal, a telegram, unsealed. */
    private val bare: PathMoment =
        UiFixtures.pathMoment(id = "bare", name = "Coffee", pebble = null).copy(excerpt = "Coffee with Ana before the train.")

    private fun classic(photo: String?): PathMoment {
        val base = UiFixtures.pathMoment(id = "classic-${photo != null}", name = "Walk", firstSnapPath = photo)
        return base.copy(pebble = base.pebble?.copy(skin = "classic"))
    }

    /** The width a moment is drawn at in a column: its model's own rule (what the slot sizes the object by). */
    private fun widthOf(
        moment: PathMoment,
        ratio: Float?,
        column: Float,
    ): Float {
        val snapshot = MomentObjectSnapshot.from(moment, ratio)
        return resolveDrawing(MomentObjects.resolve(moment.pebble?.skin, { snapshot })).pathWidth(snapshot, column).value
    }

    private val opened = mutableListOf<String>()
    private val deleted = mutableListOf<String>()
    private val events = mutableListOf<String>()

    private fun show(
        moment: PathMoment,
        column: Dp = 300.dp,
        ratio: Float? = null,
    ) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.width(column)) {
                        SpineSlot(
                            moment = moment,
                            palette = null,
                            families = null,
                            soulsById = emptyMap(),
                            personsOrder = emptyList(),
                            aspect = null,
                            column = column,
                            description = rememberSlotDescription(moment, ZoneId.of("UTC")),
                            hapticsOn = { false },
                            onPress = { events += "press" },
                            onOpen = {
                                events += "open"
                                opened += it.id
                            },
                            onRequestDelete = { deleted += it.id },
                            modifier = Modifier.testTag(SLOT),
                            ratioOverride = ratio,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `a bare moment with words draws its proposal, not the entry`() {
        show(bare)

        val width = widthOf(bare, null, 300f)
        assertTrue("the telegram is narrower than the column an entry fills", width < 300f)
        compose.onNodeWithTag(SLOT).getUnclippedBoundsInRoot().let { assertEquals(width.dp, it.width) }
        // The one node reads the moment; the object adds no text node of its own to the tree.
        compose.onNodeWithTag(SLOT).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        compose.onAllNodes(hasText("Coffee", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `a stored classic with no photo draws the entry`() {
        show(classic(photo = null))

        compose.onNode(hasText("Walk"), useUnmergedTree = true).assertExists()
        // The entry spans the column, as the web's does.
        assertEquals(300.dp, compose.onNodeWithTag(SLOT).getUnclippedBoundsInRoot().width)
    }

    @Test
    fun `the slot reads as one button saying the moment`() {
        show(bare)

        compose.onAllNodes(hasContentDescription("Coffee", substring = true)).assertCountEquals(1)
        compose.onNodeWithTag(SLOT).assert(hasContentDescription("Coffee", substring = true))
    }

    @Test
    fun `a tap presses the row, then opens, once`() {
        show(bare)

        compose.onNodeWithTag(SLOT).performClick()

        assertEquals(listOf("press", "open"), events)
        assertEquals(listOf("bare"), opened)
    }

    @Test
    fun `a tap on a classic card opens it too`() {
        show(classic(photo = "u/s"), ratio = 1.5f)

        compose.onNodeWithTag(SLOT).performClick()

        assertEquals(listOf("classic-true"), opened)
    }

    @Test
    fun `a tap on the entry opens`() {
        show(classic(photo = null))

        compose.onNodeWithTag(SLOT).performClick()

        assertEquals(listOf("classic-false"), opened)
    }

    @Test
    fun `a long press offers delete`() {
        show(bare)

        compose.onNodeWithTag(SLOT).performTouchInput { longClick() }
        compose.onNodeWithText(context.getString(R.string.pebble_delete)).performClick()

        assertEquals(listOf("bare"), deleted)
        assertEquals("a long press opens nothing", emptyList<String>(), opened)
    }

    @Test
    fun `slot width follows the model`() {
        val photo = classic(photo = "u/s")
        assertEquals(CardSizes.size(2, 1f, 300f).width, widthOf(photo, 1f, 300f), 0.001f)

        // A bare moment draws at intensity 2 (iOS `?? 2`), not 1.
        val spec = MomentObjects.resolve(null, MomentObjectSnapshot.from(bare, null))
        val aspect = resolveDrawing(spec).aspect(MomentObjectSnapshot.from(bare, null))
        assertEquals(ObjectSizes.pathWidth(aspect, 2, 300f, spec.slug), widthOf(bare, null, 300f), 0.001f)
    }

    @Test
    fun `a photo's shape changes a card's width, and a bare moment's is the column's share at any ratio`() {
        val wide = widthOf(classic(photo = "u/s"), 2f, 300f)
        val tall = widthOf(classic(photo = "u/s"), 0.5f, 300f)
        assertTrue("a tall card is no wider than a wide one", tall <= wide)
        assertEquals(widthOf(bare, null, 300f), widthOf(bare, 1.5f, 300f), 0.001f)
    }

    @Test
    fun `a tall portrait at intensity 3 is capped in a narrow column`() {
        val base = UiFixtures.pathMoment(id = "tall", firstSnapPath = "u/s")
        val moment = base.copy(pebble = base.pebble?.copy(intensity = 3, skin = "instant"))
        val width = widthOf(moment, 0.5f, 280f)
        assertTrue("never wider than the column", width <= 280f)
        val spec = MomentObjects.resolve("instant", MomentObjectSnapshot.from(moment, 0.5f))
        val snapshot = MomentObjectSnapshot.from(moment, 0.5f)
        val height = width / resolveDrawing(spec).aspect(snapshot)
        assertTrue("capped at 400 dp high, was $height", height <= 400.5f)
    }

    @Test
    fun `soul ids and the persons order match whatever their case`() {
        val glyph =
            SoulWithGlyph(
                id = "ABC-1",
                name = "Ana",
                glyphId = "g",
                glyph = Glyph(id = "g", strokes = emptyList(), viewBox = "0 0 200 200"),
            )
        val souls = slotSouls(mapOf("ABC-1" to glyph))
        assertSame(glyph, souls["abc-1"])
        assertEquals(listOf("abc-1", "def-2"), slotOrder(listOf("ABC-1", "def-2")))
    }

    private companion object {
        const val SLOT = "slot"
    }
}
