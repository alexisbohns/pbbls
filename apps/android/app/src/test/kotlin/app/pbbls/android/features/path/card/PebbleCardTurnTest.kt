package app.pbbls.android.features.path.card

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.Visibility
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * The held card's turn (pebble card spec §Behaviour): the footer's button (TalkBack's turn
 * too) and a drag each bring the other face in front, the
 * face a turn lands on survives a restore, and the face not in front says nothing. The
 * verso's lockup heading ("Your pebble. …") is the verso-only node; both faces stay
 * composed, so it must be absent from the semantics on the recto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleCardTurnTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val detail =
        MomentDetail(
            id = "m1",
            name = "Couldn’t sleep",
            happenedAt = OffsetDateTime.of(2026, 10, 7, 3, 10, 0, 0, ZoneOffset.UTC),
            createdAt = OffsetDateTime.of(2026, 10, 7, 3, 10, 0, 0, ZoneOffset.UTC),
            pebble =
                MomentPebble(
                    id = "p1",
                    intensity = 1,
                    positiveness = -1,
                    visibility = Visibility.SECRET,
                    emotion = EmotionRef(id = "e1", slug = "scared", name = "Fear"),
                ),
        )

    private val versoHeading =
        hasContentDescription(context.getString(R.string.card_verso_heading), substring = true) and isHeading()

    @Before
    fun fullMotion() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun setCard() {
        compose.setContent { Card() }
    }

    @Test
    fun `the turn button shows the verso, and then offers the moment`() {
        setCard()
        compose.onNode(versoHeading).assertDoesNotExist()

        compose.onNodeWithContentDescription(context.getString(R.string.card_turn_action_to_pebble)).performClick()
        compose.waitForIdle()

        compose.onNode(versoHeading).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.card_turn_action_to_moment)).assertExists()
    }

    @Test
    fun `for TalkBack the turn is the footer's button, named for where it leads`() {
        setCard()
        val toPebble = context.getString(R.string.card_turn_action_to_pebble)
        val toMoment = context.getString(R.string.card_turn_action_to_moment)

        compose
            .onNodeWithContentDescription(toPebble)
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        compose.waitForIdle()
        compose.onNode(versoHeading).assertIsDisplayed()

        compose.onNodeWithContentDescription(toMoment).assertHasClickAction().performClick()
        compose.waitForIdle()
        compose.onNode(versoHeading).assertDoesNotExist()
        compose.onNodeWithContentDescription(toPebble).assertExists()
    }

    @Test
    fun `a drag toward the start edge past the half turns the card`() {
        setCard()

        compose.onNode(hasTestTag(PEBBLE_CARD_TAG)).performTouchInput {
            swipe(Offset(width * 0.9f, height * 0.3f), Offset(width * 0.1f, height * 0.3f), durationMillis = 600)
        }
        compose.waitForIdle()

        compose.onNode(versoHeading).assertIsDisplayed()
    }

    @Test
    fun `a short drag reverts`() {
        setCard()

        compose.onNode(hasTestTag(PEBBLE_CARD_TAG)).performTouchInput {
            swipe(Offset(width * 0.6f, height * 0.3f), Offset(width * 0.45f, height * 0.3f), durationMillis = 600)
        }
        compose.waitForIdle()

        compose.onNode(versoHeading).assertDoesNotExist()
    }

    @Test
    fun `under reduced motion the button crossfades to the verso`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        setCard()

        compose.onNodeWithContentDescription(context.getString(R.string.card_turn_action_to_pebble)).performClick()
        compose.waitForIdle()

        compose.onNode(versoHeading).assertIsDisplayed()
    }

    @Test
    fun `a card turned by hand stays turned across a restore`() {
        val restore = StateRestorationTester(compose)
        restore.setContent { Card() }
        compose.onNodeWithContentDescription(context.getString(R.string.card_turn_action_to_pebble)).performClick()
        compose.waitForIdle()

        restore.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        compose.onNode(versoHeading).assertIsDisplayed()
    }

    @Test
    fun `mid-turn the card saves the face the turn lands on, and takes no second turn`() {
        lateinit var turn: CardTurnState
        lateinit var scope: CoroutineScope
        compose.setContent {
            scope = rememberCoroutineScope()
            turn = remember { CardTurnState(CardFace.RECTO, scope) }
        }
        compose.mainClock.autoAdvance = false

        compose.runOnUiThread { assertTrue(turn.turn(reduceMotion = false)) }
        compose.mainClock.advanceTimeBy(TURN_MS / 3L)

        compose.runOnUiThread {
            // Short of the half the recto is still up and in front, but the card is bound for the verso.
            assertEquals(CardFace.RECTO, turn.face)
            assertEquals(CardFace.RECTO, turn.front)
            assertEquals(CardFace.VERSO, with(CardTurnState.saver(scope)) { SaverScope { true }.save(turn) })
            assertFalse(turn.turn(reduceMotion = false))
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnUiThread { assertEquals(CardFace.VERSO, turn.face) }
    }

    @Composable
    private fun Card() {
        PebblesTheme {
            PebbleCard(
                detail = detail,
                palette = null,
                ratio = null,
                photoUrl = null,
                thumbUrl = null,
                soulsById = emptyMap(),
                domains = emptyList(),
                zone = ZoneOffset.UTC,
            )
        }
    }
}
