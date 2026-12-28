package app.pbbls.android.features.path.objects.choosing

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The picker over states built by hand. The window is tall and wide so the row's options and the button are all
 * composed (a `LazyRow` does not compose what is off screen, and the default window is 320 x 470 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w600dp-h1600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MomentCardPickerTest {
    // The v2 rule: the first one resumes an effect on the thread its background work ended on (the stone is drawn on
    // one), so the row could scroll to its card in the middle of a layout pass and throw.
    @get:Rule
    val compose = createComposeRule()

    private val words = ObjectSnapshots.snapshot(photo = false, words = true, voice = false)
    private val bare = ObjectSnapshots.snapshot(photo = false, words = false, voice = false)
    private val selected = mutableListOf<String>()
    private val steps = mutableListOf<Int>()
    private var confirms = 0

    private fun state(
        snapshot: MomentObjectSnapshot = words,
        selection: String = MomentObjects.TELEGRAM.slug,
        phase: CardChoicePhase = CardChoicePhase.CHOOSING,
    ) = CardChoiceState(
        momentId = "m-1",
        snapshot = snapshot,
        options = MomentObjects.allowed(snapshot).map { it.slug },
        selection = selection,
        drawn = selection,
        phase = phase,
    )

    private fun show(state: CardChoiceState) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    MomentCardPicker(
                        state = state,
                        context = MomentObjectContext(palette = null, families = null),
                        onSelect = { selected += it },
                        onStep = { steps += it },
                        onConfirm = { confirms++ },
                    )
                }
            }
        }
    }

    @Test
    fun `shows its title, subtitle and one button`() {
        show(state())
        compose.onNodeWithText("Its card").assertIsDisplayed()
        compose.onNodeWithText("Pick how this moment looks.").assertIsDisplayed()
        compose.onNodeWithText("Looks good").assertIsDisplayed()
        compose.onNodeWithText("Its card").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).assert(
            SemanticsMatcher("pane title is its card") { it.config[SemanticsProperties.PaneTitle] == "Its card" },
        )
    }

    @Test
    fun `the row offers the options in order, classic last`() {
        show(state())
        val order = listOf(MomentObjects.TAG, MomentObjects.TELEGRAM, MomentObjects.CLASSIC).map { it.slug }
        val lefts = order.map { compose.onNodeWithTag(PickerTags.option(it)).getUnclippedBoundsInRoot().left }
        assertEquals(lefts.sorted(), lefts)
        assertEquals(3, lefts.toSet().size)
    }

    @Test
    fun `tapping an option selects it`() {
        show(state())
        compose.onNodeWithTag(PickerTags.option(MomentObjects.TAG.slug)).performClick()
        assertEquals(listOf(MomentObjects.TAG.slug), selected)
    }

    @Test
    fun `the row reads as one adjustable control`() {
        show(state())
        val row = compose.onNodeWithTag(PickerTags.ROW)
        row.assertContentDescriptionEquals("Card")
        row.assert(
            SemanticsMatcher("state description is the selection's name") {
                it.config[SemanticsProperties.StateDescription] == "Telegram"
            },
        )
        row.performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        assertEquals(listOf(1), steps)
    }

    // Two options give `steps = 0`: TalkBack then asks for a twentieth of the range, which rounds back to where it is.
    @Test
    fun `a row of two moves forward from its first under TalkBack's smallest step`() {
        show(state(snapshot = bare, selection = MomentObjects.TAG.slug))
        compose.onNodeWithTag(PickerTags.ROW).performSemanticsAction(SemanticsActions.SetProgress) { it(0.05f) }
        assertEquals(listOf(1), steps)
    }

    @Test
    fun `a row of two moves back from its last under TalkBack's smallest step`() {
        show(state(snapshot = bare, selection = MomentObjects.CLASSIC.slug))
        compose.onNodeWithTag(PickerTags.ROW).performSemanticsAction(SemanticsActions.SetProgress) { it(0.95f) }
        assertEquals(listOf(-1), steps)
    }

    @Test
    fun `a failure shows the line and Try again`() {
        show(state(phase = CardChoicePhase.FAILED))
        compose.onNodeWithText("Couldn't save the card.").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed().performClick()
        assertEquals(1, confirms)
    }

    @Test
    fun `the button is off while saving`() {
        show(state(phase = CardChoicePhase.SAVING))
        compose.onNodeWithTag(PickerTags.BUTTON).assertIsNotEnabled()
        compose.onAllNodesWithText("Looks good").assertCountEquals(0)
    }

    @Test
    fun `the button is off once the choice is done`() {
        show(state(phase = CardChoicePhase.DONE))
        compose.onNodeWithTag(PickerTags.BUTTON).assertIsNotEnabled()
    }

    @Test
    fun `a failed save is announced`() {
        show(state(phase = CardChoicePhase.FAILED))
        compose.onNodeWithText("Couldn't save the card.").assert(
            SemanticsMatcher("is a polite live region") {
                it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite
            },
        )
    }

    @Test
    fun `the classic preview reads as one node with the card's label`() {
        show(state(snapshot = bare, selection = MomentObjects.CLASSIC.slug))
        // The card's title is inside the card: no node of its own, but the card's label has it.
        compose.onAllNodesWithText("A moment").assertCountEquals(0)
        compose.onNode(hasContentDescription("A moment", substring = true)).assertExists()
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h800dp-xhdpi")
    fun `the selected option is still in view after an option is inserted before it`() {
        val state = mutableStateOf(state(snapshot = bare, selection = MomentObjects.CLASSIC.slug))
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    MomentCardPicker(state.value, MomentObjectContext(palette = null, families = null), {}, {}, {})
                }
            }
        }
        // Words read later offer the telegram before the card; the selected card must follow the shift.
        state.value = state(snapshot = words, selection = MomentObjects.CLASSIC.slug)
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag(PickerTags.option(MomentObjects.CLASSIC.slug)).getUnclippedBoundsInRoot()
        assertTrue("left ${bounds.left}", bounds.left >= 0.dp)
        assertTrue("right ${bounds.right}", bounds.right <= 360.dp)
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-xhdpi")
    fun `at font scale two in a small window the button is reachable and clickable`() {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                        MomentCardPicker(state(), MomentObjectContext(palette = null, families = null), {}, {}, { confirms++ })
                    }
                }
            }
        }
        compose
            .onNodeWithTag(PickerTags.BUTTON)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, confirms)
    }

    @Test
    @Config(qualifiers = "fr-rFR-w600dp-h1600dp-xhdpi")
    fun `French`() {
        show(state())
        compose.onNodeWithText("Sa carte").assertIsDisplayed()
        compose.onNodeWithText("C'est bon").assertIsDisplayed()
        compose.onNodeWithTag(PickerTags.ROW).assert(
            SemanticsMatcher("state description is the selection's name") {
                it.config[SemanticsProperties.StateDescription] == "Télégramme"
            },
        )
    }
}
