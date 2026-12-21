package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.features.path.card.CardCompletionState
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.SpineSlot
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A bare moment's flight, as a pebble's (iOS `CardFlightTests` `bareOpensFlying` and `opensFromObjects`): the object its slot
 * draws on the Path and the one its page draws are one, so the page's object starts where the slot stood.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w400dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BareFlightTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun fullMotion() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private class Plain(
        override val spec: MomentObjectSpec,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = 1.5f

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            Box(modifier.size(width, width / 1.5f).testTag(PAGE_OBJECT))
        }
    }

    private val bare: PathMoment = UiFixtures.pathMoment(id = "moment-1", pebble = null)

    private var open by mutableStateOf(false)

    private val loading: @Composable (PathMoment) -> Unit = { Page(it, PebbleDetailUiState.Loading) }

    @Composable
    private fun Page(
        moment: PathMoment,
        state: PebbleDetailUiState,
        leaving: Boolean = false,
        completion: CardCompletionState? = null,
    ) {
        PebbleDetailContent(
            uiState = state,
            palette = null,
            onEditMoment = {},
            onEditPebble = {},
            onDelete = {},
            onShare = null,
            onRetry = {},
            photo = null,
            ratio = null,
            soulsById = emptyMap(),
            domains = emptyList(),
            showBack = true,
            onBack = {},
            flightMomentId = moment.id,
            seed = moment,
            leaving = leaving,
            completion = completion,
            drawing = { Plain(it) },
        )
    }

    /** The tops of the objects the page draws (the bare one, and the printing card's over it), from the top down the tree. */
    private fun tops(): List<Dp> {
        val nodes = compose.onAllNodesWithTag(PAGE_OBJECT, useUnmergedTree = true)
        return List(nodes.fetchSemanticsNodes().size) { nodes[it].getUnclippedBoundsInRoot().top }
    }

    /** The page's objects' tops a few frames into the open, and at rest. */
    private fun openFrom(
        moment: PathMoment,
        opened: @Composable (PathMoment) -> Unit = loading,
    ): Pair<List<Dp>, List<Dp>> {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    SharedTransitionLayout {
                        AnimatedContent(
                            targetState = open,
                            transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
                            label = "flight",
                        ) { isOpen ->
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides this@SharedTransitionLayout,
                                LocalNavAnimatedContentScope provides this,
                            ) {
                                if (isOpen) {
                                    opened(moment)
                                } else {
                                    Box(Modifier.fillMaxSize()) {
                                        SpineSlot(
                                            moment = moment,
                                            palette = null,
                                            soulsById = emptyMap(),
                                            personsOrder = emptyList(),
                                            aspect = null,
                                            column = 300.dp,
                                            description = "slot",
                                            hapticsOn = { false },
                                            onPress = {},
                                            onOpen = {},
                                            onRequestDelete = {},
                                            modifier = Modifier.offset(x = 40.dp, y = 560.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            open = true
            Snapshot.sendApplyNotifications()
        }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        val early = tops()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val rest = tops()
        return early to rest
    }

    @Test
    fun `a bare moment's object flies from its slot to its page`() {
        assertTrue(MomentObjects.drawsObject(bare))
        val (early, rest) = openFrom(bare)

        assertTrue("it starts near the slot, $early to rest at $rest", early.single() - rest.single() > 200.dp)
    }

    @Test
    fun `a bare moment's object does not fly once its moment is deleted`() {
        val (early, rest) = openFrom(bare) { Page(it, PebbleDetailUiState.Loading, leaving = true) }

        assertEquals(1, rest.size)
        assertEquals(rest, early)
    }

    @Test
    fun `a bare moment's object does not fly while its pebble prints over it`() {
        val detail = UiFixtures.momentDetail()
        val print = CardCompletionState(frozenAt = 0f)

        val (early, rest) =
            openFrom(bare) { Page(it, PebbleDetailUiState.Content(detail, completing = true), completion = print) }

        assertTrue("the bare page and the card over it: $rest", rest.size == 2)
        assertEquals("the bare object stays put", rest.first(), early.first())
    }

    private companion object {
        const val PAGE_OBJECT = "page_object"
    }
}
