package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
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

/**
 * The "Change card" sheet: the picker in a stock modal sheet that slides away when the ViewModel clears it, and that
 * nothing dismisses while the card saves. The refusal goes through the sheet's `Dismiss` action, which asks the same
 * `confirmValueChange` as the scrim and the swipe (and is TalkBack's route); the scrim's own tap does not carry
 * through in Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailCardSheetTest {
    // The v2 rule: the first one resumes an effect on the thread its background work ended on (the stone is drawn on
    // one), so the row could scroll to its card in the middle of a layout pass and throw.
    @get:Rule
    val compose = createComposeRule()

    private val words = ObjectSnapshots.snapshot(photo = false, words = true, voice = false)
    private val state = mutableStateOf<CardChoiceState?>(null)
    private var closes = 0

    private fun choice(phase: CardChoicePhase) =
        CardChoiceState(
            momentId = "m-1",
            snapshot = words,
            options = MomentObjects.allowed(words).map { it.slug },
            selection = MomentObjects.TELEGRAM.slug,
            drawn = MomentObjects.TELEGRAM.slug,
            phase = phase,
        )

    private fun show(phase: CardChoicePhase) {
        state.value = choice(phase)
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    CardChoiceSheet(
                        state = state.value,
                        context = MomentObjectContext(palette = null, families = null),
                        onSelect = {},
                        onStep = {},
                        onConfirm = {},
                        onClose = { closes++ },
                    )
                }
            }
        }
    }

    @Test
    fun `the picker is in the sheet`() {
        show(CardChoicePhase.CHOOSING)
        compose.onNodeWithText("Its card").assertIsDisplayed()
        compose.onNodeWithText("Looks good").assertIsDisplayed()
    }

    @Test
    fun `clearing the state takes the sheet away`() {
        show(CardChoicePhase.CHOOSING)
        state.value = null
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Its card").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Its card").assertDoesNotExist()
    }

    private fun dismiss() =
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss) {
            it()
        }

    @Test
    fun `dismissing while the card saves does nothing`() {
        show(CardChoicePhase.SAVING)
        dismiss()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals(0, closes)
        compose.onNodeWithText("Its card").assertIsDisplayed()
    }

    @Test
    fun `dismissing while choosing closes once`() {
        show(CardChoicePhase.CHOOSING)
        dismiss()
        compose.waitUntil(5_000) { closes == 1 }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(1, closes)
    }

    @Test
    fun `a picker that arrives while the sheet slides away is shown`() {
        show(CardChoicePhase.CHOOSING)
        compose.mainClock.autoAdvance = false
        state.value = null
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(32)
        state.value = choice(CardChoicePhase.CHOOSING)
        Snapshot.sendApplyNotifications()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Its card").assertIsDisplayed()
    }
}
