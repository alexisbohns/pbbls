package app.pbbls.android.features.path.complete.ceremony

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.flow.steps.RecordRicherStep
import app.pbbls.android.testing.FakeBirth
import app.pbbls.android.testing.FakeStonePictures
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
import java.time.LocalDate

/** The end step's ceremony under fingers and a screen reader, with a birth of 3 s. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoneCeremonyStepTest {
    @get:Rule
    val compose = createComposeRule()

    private val film = FakeBirth()
    private val stones =
        FakeStonePictures().apply {
            picture = StonePicture.Ready(ImageBitmap(4, 4), exact = true)
            birth = { film }
        }
    private val restoration = StateRestorationTester(compose)
    private var done = 0
    private var edits = 0
    private var settled = 0

    /** On screen, a second into its birth. */
    private fun midBirth(valence: Valence = Valence.NEUTRAL_MEDIUM) {
        compose.mainClock.autoAdvance = false
        restoration.setContent {
            PebblesTestHarness(stones = stones) {
                PebblesTheme {
                    RecordRicherStep(
                        pebbleId = "pebble-1",
                        name = "Swim",
                        nameLoaded = true,
                        happenedAt = LocalDate.of(2026, 10, 14),
                        glyph = null,
                        karmaDelta = 4,
                        valence = valence,
                        families = listOf("joy"),
                        collections = emptyList(),
                        collectionId = null,
                        sharing = null,
                        hasWords = false,
                        hasVoice = false,
                        isEditing = false,
                        editError = null,
                        quiet = valence.quietSuccess,
                        hapticsOn = { false },
                        onEditCollection = {},
                        onWhoCanSee = { edits++ },
                        onAddWords = {},
                        onDone = { done++ },
                        onOpenSupport = {},
                        onSettled = { settled++ },
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun skip() = compose.onNodeWithContentDescription("Skip the ceremony")

    private fun assertNamed(count: Int) = compose.onAllNodesWithText("Swim").assertCountEquals(count)

    @Test
    fun `one tap leaves the birth alone, two give the stone at once`() {
        midBirth()
        skip().performTouchInput { click() }
        compose.mainClock.advanceTimeBy(600)
        assertEquals(0, film.closes)
        assertNamed(0)

        skip().performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(700)
        assertEquals(1, film.closes)
        assertNamed(1)
        compose.onAllNodesWithContentDescription("Skip the ceremony").assertCountEquals(0)
    }

    @Test
    fun `a screen reader has a button for it`() {
        midBirth()
        skip().performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(700)
        assertEquals(1, film.closes)
        assertNamed(1)
    }

    @Test
    fun `left alone, it is born, named, and Continue lands it, then goes on`() {
        midBirth()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(1, film.closes)
        assertNamed(1)
        compose.onAllNodesWithText("Who can see it").assertCountEquals(0)
        assertEquals(0, settled)

        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        assertEquals(0 to 1, done to settled)
        compose.onNodeWithText("Who can see it", useUnmergedTree = true).performClick()
        assertEquals(1, edits)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(1, done)
    }

    @Test
    fun `found again after a recreation, it is finished and is not born twice`() {
        midBirth()
        restoration.emulateSavedInstanceStateRestore()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertNamed(1)
        assertEquals(1, stones.born.size)
        assertTrue(film.closes == 1)
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        assertEquals(0 to 1, done to settled)
    }
}
