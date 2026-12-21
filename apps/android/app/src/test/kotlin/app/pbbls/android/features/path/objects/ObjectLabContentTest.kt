package app.pbbls.android.features.path.objects

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import app.pbbls.android.ObjectLabContent
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.objectLabEntries
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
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
        // Without a stored model, a row is a proposal: its model is the one the registry resolves for the moment.
        assertTrue(
            entries.filter { !it.proposal }.all {
                it.model.spec.needs
                    .metBy(it.snapshot)
            },
        )
        assertTrue(entries.filter { it.proposal }.all { MomentObjects.resolve(null, it.snapshot) == it.model.spec })
        assertTrue(entries.all { MomentObjectDrawings.all[it.model.spec.slug] === it.model })
    }
}
