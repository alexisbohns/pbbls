package app.pbbls.android.ui

import android.app.Application
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.features.path.EditPebbleScreen
import app.pbbls.android.features.path.EditPebbleViewModel
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServices
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.UnhurriedTime
import app.pbbls.android.testing.cell
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.figure
import app.pbbls.android.testing.inMemorySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

/** Edit pebble on its sentence (F24), by tap and by back: a pebble of two emotions, four domains and two collections. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-port-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditPebbleTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun str(id: Int): String = context.getString(id)

    private val slugs = listOf("work", "family", "friends", "health")
    private val collections = listOf(PebbleCollection("c-1", "Wins"), PebbleCollection("c-2", "Walks"))
    private val refs =
        FakeReferenceDataService(
            domains = (slugs + "travel").map { Domain("d-$it", it, it, "About $it") },
            collections = collections,
            hasLoaded = true,
        )
    private val writes = FakeMomentWriteService()
    private val detail =
        UiFixtures.momentDetail(
            pebble =
                UiFixtures
                    .momentPebble(domains = slugs.map { DomainRef("d-$it", it, it) }, collections = collections)
                    .copy(secondaryEmotion = EmotionRef("emotion-fear", "fear", "Fear")),
        )
    private val reads = FakeMomentReadService(moments = mapOf(detail.id to detail))
    private var left = 0

    private fun open(
        rows: EmotionRows = EmotionRows("joy", "fear", "peace"),
        loads: Boolean = true,
    ) {
        val viewModel =
            EditPebbleViewModel(
                moments = reads,
                writes = writes,
                karma = KarmaNotificationService(CoroutineScope(SupervisorJob())),
                achievements = FakeAchievementsService(),
                haptics = HapticsPreference(inMemorySettings()),
                refs = refs,
                time = UnhurriedTime(),
            )
        val palettes = fakeEmotionPaletteService(rows.engine).also { if (loads) runBlocking { it.load() } }
        compose.setContent {
            PebblesTestHarness(graph = FakeServices(referenceData = refs), palettes = palettes) {
                PebblesTheme { EditPebbleScreen(momentId = detail.id, onLeave = { left++ }, viewModel = viewModel) }
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int): SemanticsNodeInteraction = compose.onNodeWithText(str(id))

    private fun named(id: Int): SemanticsNodeInteraction = compose.onNodeWithContentDescription(str(id))

    /** An answer of the written sentence. */
    private fun line(stem: Int): SemanticsNodeInteraction = compose.onNode(hasClickAction() and hasText(str(stem)))

    private fun question(stem: Int): SemanticsNodeInteraction = compose.onNode(isHeading() and hasText(str(stem)))

    private fun SemanticsNodeInteraction.press() {
        performClick()
        compose.waitForIdle()
    }

    private fun systemBack() {
        Espresso.pressBack()
        compose.waitForIdle()
    }

    @Test
    fun `it opens on lists that nobody is loading, and asks for them`() {
        val rows = EmotionRows("joy", "fear", "peace")
        refs.hasLoaded = false
        open(rows, loads = false)
        compose.waitUntil(5_000) { rows.requests == 1 }
        assertEquals(1, refs.loadCount)
    }

    @Test
    fun `the sentence is written out, both emotions, every domain and every collection`() {
        open()
        val lines =
            mapOf(
                R.string.sentence_stem_duration to str(R.string.sentence_duration_week),
                R.string.sentence_stem_polarity to str(R.string.sentence_polarity_positive),
                R.string.sentence_stem_emotion to "joy and fear",
                R.string.sentence_stem_domain to str(R.string.sentence_domain_health),
            )
        lines.forEach { (stem, answer) ->
            line(stem).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            compose.onNode(hasClickAction() and hasText(str(stem)) and hasText(answer, substring = true)).assertExists()
        }
        compose.onNodeWithText("Wins, Walks").performScrollTo().assertIsDisplayed()
        text(R.string.action_save).assertIsNotEnabled()
    }

    @Test
    fun `each answer opens its question, and the last one ends on save`() {
        open()
        line(R.string.sentence_stem_polarity).performScrollTo().press()
        question(R.string.sentence_stem_polarity).assertIsDisplayed()
        // Back already closes it: no cross beside it.
        named(R.string.action_close).assertDoesNotExist()
        compose.figure(R.string.sentence_polarity_negative).press()
        text(R.string.sentence_validate).press()
        text(R.string.sentence_see_my_pebble).assertDoesNotExist()
        text(R.string.action_save).assertIsEnabled().press()

        val sent = writes.completed.single()
        assertEquals(-1, sent.positiveness)
        assertNull("the emotions were only looked at", sent.emotionIds)
        assertNull(sent.domainIds)
        assertNull(sent.collectionIds)
        assertEquals(1, left)
        // No ceremony, nothing of the moment's.
        assertTrue(writes.people.isEmpty() && writes.audiences.isEmpty() && writes.saved.isEmpty())
    }

    @Test
    fun `back closes the list, then the sentence, then asks before losing the change`() {
        open()
        line(R.string.sentence_stem_emotion).performScrollTo().press()
        compose.cell("fear").press()
        text(R.string.sentence_all_emotion).press()
        systemBack()
        question(R.string.sentence_stem_emotion).assertIsDisplayed()
        systemBack()
        text(R.string.edit_pebble_title).assertIsDisplayed()
        assertEquals(0, left)

        systemBack()
        text(R.string.edit_pebble_discard_title).assertIsDisplayed()
        text(R.string.edit_pebble_discard_text).assertIsDisplayed()
        text(R.string.action_keep_editing).press()
        text(R.string.edit_pebble_discard_title).assertDoesNotExist()
        text(R.string.action_cancel).press()
        text(R.string.edit_pebble_discard).press()
        assertEquals(1, left)
        assertTrue(writes.completed.isEmpty())
    }

    /** The kept page's words, where the web says only « Continuer ». */
    @Test
    @Config(qualifiers = "fr-w412dp-h915dp-port-420dpi")
    fun `in French, staying on an edit is said as on the kept page`() {
        open()
        line(R.string.sentence_stem_duration).performScrollTo().press()
        compose.figure(R.string.sentence_duration_month).press()
        named(R.string.action_close).press()
        systemBack()
        text(R.string.edit_pebble_discard_title).assertIsDisplayed()
        compose.onNodeWithText("Continuer à modifier").press()
        text(R.string.edit_pebble_discard_title).assertDoesNotExist()
        assertEquals(0, left)
    }

    @Test
    fun `the cross of a later question goes back to the page with the answers`() {
        open()
        line(R.string.sentence_stem_duration).performScrollTo().press()
        compose.figure(R.string.sentence_duration_month).press()
        named(R.string.action_close).press()
        text(R.string.edit_pebble_title).assertIsDisplayed()
        line(R.string.sentence_stem_duration).assertExists()
        compose.onNode(hasClickAction() and hasText(str(R.string.sentence_duration_month))).assertExists()
        text(R.string.action_save).assertIsEnabled()
    }

    @Test
    fun `a collection is changed from the page, and none is an empty list`() {
        open()
        compose.onNodeWithText("Wins, Walks").performScrollTo().press()
        text(R.string.create_none).press()
        text(R.string.action_save).press()
        assertEquals(emptyList<String>(), writes.completed.single().collectionIds)
    }

    @Test
    fun `a failure is said on the page and at the last question, each with its retry`() {
        open()
        compose.onNodeWithText("Wins, Walks").performScrollTo().press()
        text(R.string.create_none).press()
        writes.failOnComplete = IOException("offline")
        text(R.string.action_save).press()
        text(R.string.moment_save_error_generic).assertIsDisplayed()
        assertEquals(0, left)

        line(R.string.sentence_stem_domain).performScrollTo().press()
        text(R.string.moment_save_error_generic).assertIsDisplayed()
        // The word of every page of the flow, on every surface.
        compose.onNodeWithText("Retry").press()
        assertEquals(emptyList<String>(), writes.completed.single().collectionIds)
        assertEquals(1, left)
    }

    @Test
    fun `a pebble deleted elsewhere is said without a retry, and leaving asks nothing`() {
        open()
        reads.moments = mapOf(detail.id to detail.copy(pebble = null))
        line(R.string.sentence_stem_duration).performScrollTo().press()
        compose.figure(R.string.sentence_duration_month).press()
        named(R.string.action_close).press()
        text(R.string.action_save).press()
        text(R.string.pebble_error_gone).assertIsDisplayed()
        text(R.string.flow_retry).assertDoesNotExist()
        text(R.string.action_save).assertIsNotEnabled()

        line(R.string.sentence_stem_domain).performScrollTo().press()
        text(R.string.pebble_error_gone).assertIsDisplayed()
        text(R.string.flow_retry).assertDoesNotExist()
        text(R.string.action_save).assertIsNotEnabled()
        systemBack()
        systemBack()
        assertEquals(1, left)
        assertTrue(writes.completed.isEmpty())
    }

    @Test
    fun `after an unanswered save the question on leaving no longer says that nothing is saved`() {
        open()
        compose.onNodeWithText("Wins, Walks").performScrollTo().press()
        text(R.string.create_none).press()
        writes.failOnComplete = IOException("the answer was lost")
        text(R.string.action_save).press()
        text(R.string.action_cancel).press()
        text(R.string.edit_pebble_discard_title).assertIsDisplayed()
        text(R.string.edit_pebble_discard_text).assertDoesNotExist()
        text(R.string.edit_pebble_discard).press()
        assertEquals(1, left)
    }

    @Test
    fun `a screen reader comes back to the answer it pressed`() {
        shadowOf(context.getSystemService(AccessibilityManager::class.java)).apply {
            setEnabled(true)
            setTouchExplorationEnabled(true)
        }
        open()
        line(R.string.sentence_stem_emotion).performScrollTo().press()
        question(R.string.sentence_stem_emotion).assertIsFocused()
        named(R.string.record_back_a11y).press()
        line(R.string.sentence_stem_emotion).assertIsFocused()
    }

    @Test
    fun `without motion it is the same page`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        open()
        line(R.string.sentence_stem_duration).performScrollTo().press()
        question(R.string.sentence_stem_duration).assertIsDisplayed()
        named(R.string.record_back_a11y).press()
        text(R.string.edit_pebble_title).assertIsDisplayed()
    }
}
