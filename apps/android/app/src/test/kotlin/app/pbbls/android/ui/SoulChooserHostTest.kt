package app.pbbls.android.ui

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.souls.SoulChooserSheet
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServices
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A host opens the chooser sheet (#1519): Done hands it the selection,
 * and anything else (back, the sheet's arrow) leaves the previous one standing (S2).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class SoulChooserHostTest {
    @get:Rule
    val compose = createComposeRule()

    private val refs =
        FakeReferenceDataService(
            souls = listOf(UiFixtures.soul(id = "s1", name = "Mo"), UiFixtures.soul(id = "s2", name = "Zed")),
            hasLoaded = true,
        )

    private var chosen by mutableStateOf(listOf("s2"))

    private fun str(
        id: Int,
        vararg args: Any,
    ): String = ApplicationProvider.getApplicationContext<Application>().getString(id, *args)

    private fun host(refs: ReferenceDataServicing = this.refs) {
        compose.setContent {
            PebblesTestHarness(graph = FakeServices(referenceData = refs)) {
                PebblesTheme {
                    var isOpen by remember { mutableStateOf(false) }
                    TextButton(onClick = { isOpen = true }) { Text(OPEN) }
                    if (isOpen) {
                        SoulChooserSheet(
                            title = str(R.string.souls_who_was_there),
                            currentSelection = chosen,
                            allowsSkip = false,
                            startsPartial = true,
                            onDismiss = { isOpen = false },
                            onConfirm = {
                                chosen = it
                                isOpen = false
                            },
                            hapticsOn = false,
                        )
                    }
                }
            }
        }
    }

    private fun openSheet() {
        compose.onNodeWithText(OPEN).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `done hands over the picked souls`() {
        host()
        openSheet()
        compose.onAllNodes(hasText("Mo") and isToggleable()).onFirst().performClick()
        compose.onNodeWithText(str(R.string.souls_done_count, 2)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2", "s1"), chosen)
        compose.onAllNodesWithText(str(R.string.souls_done_count, 2)).assertCountEquals(0)
    }

    /** Its create and its refresh wait to be let through. */
    private class Slow(
        private val inner: FakeReferenceDataService,
    ) : ReferenceDataServicing by inner {
        val create = CompletableDeferred<Unit>()
        var refresh = CompletableDeferred(Unit)

        override suspend fun createSoul(name: String): SoulWithGlyph? {
            create.await()
            return inner.createSoul(name)
        }

        override suspend fun refreshSouls(): Boolean {
            // Read before the wait: what the server had when it was asked.
            val asked = inner.soulsOnRefresh ?: inner.souls
            refresh.await()
            inner.soulsOnRefresh = asked
            return inner.refreshSouls()
        }
    }

    private fun addAna() {
        compose.onNodeWithContentDescription(str(R.string.souls_add_a11y)).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("Ana")
        compose.onNodeWithContentDescription(str(R.string.souls_add_a11y)).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `Done waits for a person being created, who is then in the choice`() {
        val slow = Slow(refs)
        host(slow)
        openSheet()
        addAna()
        compose.onNodeWithText(str(R.string.souls_done_count, 1)).assertIsNotEnabled().performClick()
        assertEquals(listOf("s2"), chosen)

        slow.create.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.souls_done_count, 2)).assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2", "soul-Ana"), chosen)
    }

    @Test
    fun `a creation that fails keeps the sheet and says so, even with the search closed meanwhile`() {
        refs.createSoulResult = { null }
        val slow = Slow(refs)
        host(slow)
        openSheet()
        addAna()
        Espresso.pressBack()
        compose.waitForIdle()
        slow.create.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithText(str(R.string.soul_save_error)).assertExists()
        compose.onNodeWithText(str(R.string.souls_done_count, 1)).assertIsEnabled()
        assertEquals(listOf("s2"), chosen)
    }

    @Test
    fun `someone the cache does not know yet stays chosen until the refresh answers`() {
        chosen = listOf("s2", "s-web")
        val slow = Slow(refs)
        slow.refresh = CompletableDeferred()
        refs.soulsOnRefresh = refs.souls + UiFixtures.soul(id = "s-web", name = "Web")
        host(slow)
        openSheet()
        compose.onNodeWithText(str(R.string.souls_done_count, 2)).assertExists()
        slow.refresh.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText(str(R.string.souls_done_count, 2)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2", "s-web"), chosen)
    }

    @Test
    fun `a refresh that fails takes nobody off the choice`() {
        chosen = listOf("s2", "s-web")
        refs.refreshFails = true
        host()
        openSheet()
        compose.onAllNodes(hasText("Mo") and isToggleable()).onFirst().performClick()
        compose.onNodeWithText(str(R.string.souls_done_count, 3)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2", "s-web", "s1"), chosen)
    }

    @Test
    fun `a person created here stays chosen when the opening refresh, read before them, answers after`() {
        val slow = Slow(refs)
        slow.refresh = CompletableDeferred()
        slow.create.complete(Unit)
        host(slow)
        openSheet()
        addAna()
        slow.refresh.complete(Unit)
        compose.waitForIdle()
        assertEquals(false, refs.souls.any { it.name == "Ana" })
        compose.onNodeWithContentDescription(str(R.string.souls_remove_named, "Ana")).assertExists()
        compose.onNodeWithText(str(R.string.souls_done_count, 2)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2", "soul-Ana"), chosen)
    }

    @Test
    fun `Done tapped while the sheet is on its way out does nothing`() {
        host()
        openSheet()
        compose.onAllNodes(hasText("Mo") and isToggleable()).onFirst().performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(str(R.string.onboarding_back)).performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText(str(R.string.souls_done_count, 2)).performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf("s2"), chosen)
        compose.onAllNodesWithText(str(R.string.souls_done_count, 2)).assertCountEquals(0)
    }

    @Test
    fun `back and the sheet's arrow keep the previous selection`() {
        host()
        openSheet()
        compose.onAllNodes(hasText("Mo") and isToggleable()).onFirst().performClick()
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(listOf("s2"), chosen)
        compose.onAllNodesWithText(str(R.string.souls_done_count, 2)).assertCountEquals(0)

        openSheet()
        compose.onAllNodes(hasText("Mo") and isToggleable()).onFirst().performClick()
        compose.onNodeWithContentDescription(str(R.string.onboarding_back)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2"), chosen)
    }

    @Test
    fun `a sheet opened before the souls load keeps its seed selection`() {
        val unloaded = FakeReferenceDataService(souls = emptyList(), hasLoaded = false)
        host(unloaded)
        openSheet()
        // One id chosen, though no soul is known yet: the unloaded empty list prunes nothing.
        compose.onNodeWithText(str(R.string.souls_done_count, 1)).assertExists()
        compose.onNodeWithText(str(R.string.souls_done_count, 1)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("s2"), chosen)
    }

    @Test
    fun `a failed load offers a retry rather than a spinner`() {
        val failed = FakeReferenceDataService(souls = emptyList(), hasLoaded = false, loadFailed = true)
        host(failed)
        openSheet()
        compose.onNodeWithText(str(R.string.souls_load_error)).assertExists()
        compose.onNodeWithText(str(R.string.profile_retry)).performClick()
        compose.waitForIdle()
        assertEquals(1, failed.loadCount)
    }

    @Test
    fun `back closes the search before the sheet`() {
        host()
        openSheet()
        compose.onNodeWithContentDescription(str(R.string.souls_search)).performClick()
        compose.onNodeWithText(str(R.string.souls_search)).performTextInput("Ze")
        Espresso.pressBack()
        compose.waitForIdle()
        // The field is gone and the sheet still stands.
        compose.onAllNodesWithText(str(R.string.souls_done_count, 1)).assertCountEquals(1)
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onAllNodesWithText(str(R.string.souls_done_count, 1)).assertCountEquals(0)
    }
}

private const val OPEN = "Open"
