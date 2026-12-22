package app.pbbls.android.features.path.card

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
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
import java.time.OffsetDateTime

/** The bare moment's page (iOS `BareMomentPage`): its object, then the words, the voice, the empty block and the call. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w400dp-h1400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BareMomentPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val f4 =
        MomentDetail(
            id = "f4",
            name = "Sunday market",
            description = "Elio wanted the yellow tomatoes.",
            happenedAt = OffsetDateTime.parse("2026-10-11T09:40:00+02:00"),
            createdAt = OffsetDateTime.parse("2026-10-11T09:40:00+02:00"),
            snaps = emptyList(),
            pebble = null,
        )

    private val wordless = f4.copy(description = null)

    private var completes = 0
    private var adds = 0

    private fun page(
        detail: MomentDetail = f4,
        hasDraft: Boolean = false,
        onAddWords: (() -> Unit)? = null,
        voice: (@Composable () -> Unit)? = null,
    ) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    BareMomentPage(
                        detail = detail,
                        ratio = null,
                        soulsById = emptyMap(),
                        onComplete = { completes++ },
                        hasDraft = hasDraft,
                        onAddWords = onAddWords,
                        voice = voice,
                    )
                }
            }
        }
    }

    private fun top(node: SemanticsNodeInteraction) = node.getUnclippedBoundsInRoot().top

    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))

    /** The object: the one picture, a heading that says the moment's name. */
    private val objectNode get() = compose.onNode(isHeading() and hasContentDescription("Sunday market", substring = true))

    private val cells =
        hasAnyAncestor(hasTestTag(PEBBLE_BLOCK_TAG)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)

    private val block get() = compose.onNodeWithTag(PEBBLE_BLOCK_TAG)

    private fun readings() =
        compose.onAllNodes(cells).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }

    @Test
    fun `the bare page opens on its object, then the words, the voice, the empty block and the call`() {
        page(detail = f4.copy(voice = VoiceNote("voice-1", "u/voice-1/voice.m4a", 12_000)), voice = { Text("the voice") })

        compose.onAllNodes(isHeading() and hasContentDescription("Sunday market", substring = true)).assertCountEquals(1)
        val tops =
            listOf(
                top(objectNode),
                top(compose.onNodeWithText("Elio wanted the yellow tomatoes.")),
                top(compose.onNodeWithText("the voice")),
                top(block),
                top(text(R.string.complete_cta)),
            )
        assertEquals("top to bottom: $tops", tops.sorted(), tops)
        assertTrue("the object leads", tops[0] < tops[1])
    }

    @Test
    @Config(qualifiers = "fr-rFR-w400dp-h1400dp-xhdpi")
    fun `a bare moment with no words asks in its empty block and calls`() {
        page(detail = wordless, onAddWords = {})

        compose.onNodeWithText("Pas encore un galet").assertDoesNotExist()
        assertEquals(
            listOf("Une pierre", "Émotion, laquelle ?", "Domaines, lesquels ?", "Polarité, quel sens ?", "Intensité, de quand ?"),
            readings(),
        )
        val call = compose.onNodeWithText("En faire un galet")
        assertTrue(top(text(R.string.richer_add_words)) > top(call))
        compose.onNodeWithText("Tu avais commencé").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "fr-rFR-w400dp-h1400dp-xhdpi")
    fun `with a draft, You started this stands over Continue`() {
        page(hasDraft = true)

        val kicker = compose.onNode(hasText("Tu avais commencé") and isHeading())
        kicker.assertExists()
        assertTrue(top(kicker) < top(compose.onNodeWithText("Continuer")))
        compose.onNodeWithText("En faire un galet").assertDoesNotExist()
        compose.onNodeWithText("Continuer").performClick()
        assertEquals(1, completes)
    }

    /** No action of its own for TalkBack, whose route is the button: a finger's tap alone. */
    @Test
    fun `a tap on the empty block asks to make the pebble`() {
        page()

        block.performTouchInput { click(center) }

        assertEquals(1, completes)
        compose.onAllNodes(cells).assertCountEquals(5)
        compose.onAllNodes(cells and hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun `with no words the block is one gap under the object`() {
        page(detail = wordless)

        assertEquals(CardLayout.BLOCKS_GAP.value, (top(block) - objectNode.getUnclippedBoundsInRoot().bottom).value, 0.5f)
    }

    @Test
    fun `the words are read once, under the object`() {
        page()

        compose.onAllNodes(hasContentDescription("yellow tomatoes", substring = true)).assertCountEquals(0)
        compose.onNodeWithText("Elio wanted the yellow tomatoes.").assertExists()
    }

    /** Where the words' first line is inked, in the root: the node spans the measure whatever the alignment. */
    private fun firstLine(words: String): Pair<Float, Float> {
        val node = compose.onNodeWithText(words).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val left = node.positionInRoot.x
        return left + layouts.single().getLineLeft(0) to left + layouts.single().getLineRight(0)
    }

    /** The page margin and the leaf's padding (iOS `MomentPageBlocks`), in px. */
    private fun wordsInset() = with(compose.density) { (CardLayout.PAGE_MARGIN + CardLayout.FOOTER_PADDING_H).toPx() }

    @Test
    fun `the words read from the leading edge`() {
        page()

        assertEquals(wordsInset(), firstLine("Elio wanted the yellow tomatoes.").first, 1f)
    }

    @Test
    @Config(qualifiers = "he-rIL-ldrtl-w400dp-h1400dp-xhdpi")
    fun `in a right-to-left page the words read from the right`() {
        val words = "\u05D0\u05DC\u05D9\u05D5 \u05E8\u05E6\u05D4 \u05E2\u05D2\u05D1\u05E0\u05D9\u05D5\u05EA."
        page(detail = f4.copy(description = words))

        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        assertEquals(width - wordsInset(), firstLine(words).second, 1f)
    }

    @Test
    fun `no kicker line and no separate title`() {
        page()

        compose.onNodeWithText("October 11", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Sunday market").assertDoesNotExist()
    }

    @Test
    fun `make it a pebble calls onComplete`() {
        page()

        text(R.string.complete_cta).performClick()

        assertEquals(1, completes)
    }

    @Test
    fun `without a draft nothing was started`() {
        page()

        text(R.string.bare_place_started).assertDoesNotExist()
        text(R.string.record_action_continue).assertDoesNotExist()
    }

    @Test
    fun `Add a few words shows while the moment has none, and opens the edit`() {
        page(detail = wordless, onAddWords = { adds++ })

        text(R.string.richer_add_words).performClick()

        assertEquals(1, adds)
    }

    @Test
    fun `Add a few words is absent once the moment has words`() {
        page(onAddWords = {})

        text(R.string.richer_add_words).assertDoesNotExist()
    }

    @Test
    fun `no onAddWords, no row`() {
        page(detail = wordless)

        text(R.string.richer_add_words).assertDoesNotExist()
    }
}
