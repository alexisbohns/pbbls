package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.features.path.card.CardPlaceholder
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The page while the moment loads, when the Path handed it the pressed moment: that moment's own object stands where the
 * blank card did, at the width the held card will have, and no spinner sits on it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardPlaceholderSeedTest {
    @get:Rule
    val compose = createComposeRule()

    private class Fake(
        override val spec: MomentObjectSpec,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = 1.8f

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            Box(modifier.size(width, width / 1.8f).testTag("seed ${spec.slug}"))
        }
    }

    private fun setPlaceholder(seed: app.pbbls.android.core.model.PathMoment?) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    SharedTransitionLayout {
                        AnimatedContent(targetState = "moment-1", label = "flight") { momentId ->
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides this@SharedTransitionLayout,
                                LocalNavAnimatedContentScope provides this,
                            ) {
                                CardPlaceholder(momentId, seed = seed, drawing = { Fake(it) })
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `a seeded page shows the pressed object at the held card's width, with no spinner`() {
        setPlaceholder(UiFixtures.pathMoment())
        compose.waitForIdle()

        val seed =
            compose.onNode(
                SemanticsMatcher("a seeded object") {
                    it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("seed ") ==
                        true
                },
            )
        seed.assertIsDisplayed()
        val bounds = seed.getUnclippedBoundsInRoot()
        assertEquals(ObjectSizes.openedWidth(Dp(390f)).value, (bounds.right - bounds.left).value, 1f)
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertCountEquals(0)
    }

    @Test
    fun `a page with no seed waits on the spinner, as before`() {
        setPlaceholder(null)
        compose.waitForIdle()

        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(1)
    }
}
