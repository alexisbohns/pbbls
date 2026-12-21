package app.pbbls.android.features.path.card

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSnap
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

/** The bare moment's page (iOS `BareMomentPage`): its object, then the words, the voice and the one call to action. */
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

    @Test
    fun `the bare page opens on its object, then the words, the voice, the place and the call`() {
        page(voice = { Text("the voice") })

        compose.onAllNodes(isHeading() and hasContentDescription("Sunday market", substring = true)).assertCountEquals(1)
        val tops =
            listOf(
                top(objectNode),
                top(compose.onNodeWithText("Elio wanted the yellow tomatoes.")),
                top(compose.onNodeWithText("the voice")),
                top(text(R.string.bare_place_kicker)),
                top(text(R.string.complete_cta)),
            )
        assertEquals("top to bottom: $tops", tops.sorted(), tops)
        assertTrue("the object leads", tops[0] < tops[1])
    }

    @Test
    fun `the words are read once, under the object`() {
        page()

        compose.onAllNodes(hasContentDescription("yellow tomatoes", substring = true)).assertCountEquals(0)
        compose.onNodeWithText("Elio wanted the yellow tomatoes.").assertExists()
    }

    @Test
    fun `no matted photo, no kicker line and no separate title`() {
        page(detail = f4.copy(snaps = listOf(MomentSnap("s", "user/s", 0))))

        compose.onNodeWithContentDescription(context.getString(R.string.photo_label)).assertDoesNotExist()
        compose.onNodeWithText("11 October", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Sunday market").assertDoesNotExist()
    }

    @Test
    fun `make it a pebble calls onComplete`() {
        page()

        text(R.string.complete_cta).performClick()

        assertEquals(1, completes)
    }

    @Test
    fun `continue when a draft waits, and Continue still calls onComplete`() {
        page(hasDraft = true)

        text(R.string.bare_place_started).assertExists()
        text(R.string.bare_place_kicker).assertDoesNotExist()
        text(R.string.complete_cta).assertDoesNotExist()
        text(R.string.record_action_continue).performClick()
        assertEquals(1, completes)
    }

    @Test
    fun `without a draft the page keeps its kicker and Make it a pebble`() {
        page()

        text(R.string.bare_place_kicker).assertExists()
        text(R.string.bare_place_started).assertDoesNotExist()
        text(R.string.record_action_continue).assertDoesNotExist()
    }

    @Test
    fun `the sentence speaks of a pebble`() {
        page()

        compose.onNodeWithText("It becomes a pebble", substring = true).assertExists()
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
