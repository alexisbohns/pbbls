package app.pbbls.android.features.path.objects

import android.app.Application
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectLabContent
import app.pbbls.android.PROPOSALS_HEADING
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.objectLabEntries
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

/** The lab composes in both forms, at both ends of its toggles, and names the model it draws first. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectLabContentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the lab composes on paper at font scale one on the Path`() {
        compose.setContent { PebblesTestHarness { ObjectLabContent(night = false, fontScale = 1f, form = MomentObjectForm.PATH) } }
        compose.onAllNodesWithText("Card · ", substring = true).onFirst().assertExists()
    }

    @Test
    fun `the lab composes at night at font scale two opened`() {
        compose.setContent { PebblesTestHarness { ObjectLabContent(night = true, fontScale = 2f, form = MomentObjectForm.OPENED) } }
        compose.onAllNodesWithText("Card · ", substring = true).onFirst().assertExists()
    }

    @Test
    fun `the lab lists only what a drawn model can show of a moment that meets its needs`() {
        val entries = objectLabEntries()
        assertTrue(entries.isNotEmpty())
        val stored = entries.filter { !it.proposal }
        assertTrue(stored.isNotEmpty())
        assertTrue(
            stored.all {
                it.model.spec.needs
                    .metBy(it.snapshot)
            },
        )
        assertTrue(entries.all { MomentObjectDrawings.all[it.model.spec.slug] === it.model })
    }

    @Test
    fun `a proposal is listed for every fixture whose model is drawn, as the registry resolves it with no stored model`() {
        val proposals = objectLabEntries().filter { it.proposal }
        // Not vacuous: the photo fixtures propose `instant`, which is drawn.
        assertTrue(proposals.isNotEmpty())
        assertTrue(proposals.any { it.model.spec == MomentObjects.INSTANT })
        assertTrue(proposals.all { MomentObjects.resolve(null, it.snapshot) == it.model.spec })
        val drawn = ObjectFixtures.all.filter { MomentObjectDrawings.of(MomentObjects.resolve(null, it)) != null }
        assertEquals(drawn.map { it.momentId }, proposals.map { it.snapshot.momentId })
    }

    @Test
    fun `the lab shows the proposals under their own heading`() {
        compose.setContent { PebblesTestHarness { ObjectLabContent(night = false, fontScale = 1f, form = MomentObjectForm.PATH) } }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(PROPOSALS_HEADING))
        compose.onNodeWithText(PROPOSALS_HEADING).assertExists()
        compose.onAllNodesWithText("Proposal: ", substring = true).onFirst().assertExists()
    }

    /** Where the lab's "Forms" heading, which sits at the start of its column, begins in the lab laid out [rtl] or not. */
    private fun headingStart(rtl: Boolean): Dp {
        compose.setContent {
            PebblesTestHarness { ObjectLabContent(night = false, fontScale = 1f, form = MomentObjectForm.PATH, rtl = rtl) }
        }
        return compose.onNodeWithText("Forms").getUnclippedBoundsInRoot().left
    }

    @Test
    fun `the lab lays out left to right by default`() {
        assertTrue(headingStart(rtl = false) < 100.dp)
    }

    @Test
    fun `the lab lays out right to left when asked, so a start-aligned line begins at the right`() {
        assertTrue(headingStart(rtl = true) > 200.dp)
    }
}
