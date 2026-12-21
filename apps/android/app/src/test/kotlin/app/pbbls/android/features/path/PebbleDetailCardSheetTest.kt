package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The "Change card" sheet: the picker in a stock modal sheet that slides away when the ViewModel clears it. The rule
 * that nothing dismisses it while the card saves is pinned in the ViewModel (`the sheet stays while the change
 * saves`); Robolectric does not carry a scrim tap or a swipe through to `onDismissRequest`, so the gestures are an
 * emulator check.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailCardSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val words = ObjectSnapshots.snapshot(photo = false, words = true, voice = false)
    private val state = mutableStateOf<CardChoiceState?>(null)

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
                        context = MomentObjectContext(palette = null),
                        onSelect = {},
                        onStep = {},
                        onConfirm = {},
                        onClose = {},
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
}
