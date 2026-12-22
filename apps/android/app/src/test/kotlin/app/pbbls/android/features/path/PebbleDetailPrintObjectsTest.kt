package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleSkinFixtures
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The objects on the page through a print, the models stubbed by slug: the bare proposal gives way to the pebble's model
 * and nothing fades twice; the words end where the page at rest has them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi")
class PebbleDetailPrintObjectsTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun fullMotion() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private class Stub(
        override val spec: MomentObjectSpec,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = .8f

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) = Box(modifier.size(width, width / .8f).testTag(DRAWN + spec.slug))
    }

    private var detail by mutableStateOf(UiFixtures.momentDetail(description = WORDS, pebble = null))
    private var completing by mutableStateOf(false)
    private var print by mutableStateOf<MarkPrintState?>(null)

    @Composable
    private fun Page() {
        val state = print
        if (state != null) LaunchedEffect(state) { state.play(reduceMotion = false) }
        PebbleDetailContent(
            uiState = PebbleDetailUiState.Content(detail, completing = completing),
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
            print = state,
            drawing = { if (it == MomentObjects.CLASSIC) null else Stub(it) },
        )
    }

    private fun show() {
        compose.setContent { PebblesTestHarness { PebblesTheme { Page() } } }
        compose.waitForIdle()
    }

    private val drawn =
        SemanticsMatcher("a drawn object") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(DRAWN) == true
        }

    private fun drawnSlugs(): List<String> =
        compose
            .onAllNodes(drawn, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.TestTag].removePrefix(DRAWN) }

    private fun complete(
        completed: MomentDetail,
        state: MarkPrintState = MarkPrintState(),
    ) {
        compose.runOnUiThread {
            detail = completed
            completing = true
            print = state
            Snapshot.sendApplyNotifications()
        }
    }

    private fun rest() {
        compose.runOnUiThread {
            completing = false
            print = null
            Snapshot.sendApplyNotifications()
        }
    }

    private fun row(skin: String): MomentDetail =
        Json { ignoreUnknownKeys = true }
            .decodeFromString<MomentDetail>(PebbleSkinFixtures.detailRow("\"$skin\""))
            .copy(snaps = listOf(MomentSnap(id = "snap-1", storagePath = "user/snap-1")))

    @Test
    fun `the print draws the reloaded model, never the bare moment's proposal in its place`() {
        val completed = row("old-print")
        detail = completed.copy(pebble = null)
        show()
        val proposal = drawnSlugs().single()
        assertNotEquals("old-print", proposal)

        complete(completed, MarkPrintState(.5f))
        compose.waitForIdle()

        assertEquals(listOf(proposal, "old-print"), drawnSlugs())
    }

    @Test
    fun `a print never shows a third object, and nothing fades after it`() {
        val snaps = listOf(MomentSnap(id = "snap-1", storagePath = "user/snap-1"))
        detail = UiFixtures.momentDetail(description = WORDS, snaps = snaps, pebble = null)
        show()
        val pebble = UiFixtures.momentPebble().copy(skin = "tag")
        compose.mainClock.autoAdvance = false

        complete(UiFixtures.momentDetail(description = WORDS, snaps = snaps, pebble = pebble))
        val counts = mutableListOf<Int>()
        repeat(40) {
            compose.mainClock.advanceTimeByFrame()
            counts += drawnSlugs().size
        }
        assertEquals("the bare object and the pebble's: $counts", 2, counts.last())
        // A card saved elsewhere lands mid-print: it takes over at once, under no second fade.
        compose.runOnUiThread {
            detail = detail.copy(pebble = pebble.copy(skin = "old-print"))
            Snapshot.sendApplyNotifications()
        }
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            counts += drawnSlugs().size
        }
        assertTrue("three objects at once: $counts", counts.all { it <= 2 })

        rest()
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals("at frame $it after the print", listOf("old-print"), drawnSlugs())
        }
    }

    /** The unsealed side is what the page showed: a reload that brings other words does not change it under the mark. */
    @Test
    fun `the unsealed object and words stay what the page showed`() {
        show()
        val proposal = drawnSlugs().single()

        complete(
            UiFixtures.momentDetail(
                description = null,
                snaps = listOf(MomentSnap(id = "snap-1", storagePath = "user/snap-1")),
                pebble = UiFixtures.momentPebble().copy(skin = "old-print"),
            ),
            MarkPrintState(.5f),
        )
        compose.waitForIdle()

        assertEquals(listOf(proposal, "old-print"), drawnSlugs())
        compose.onNode(hasText(WORDS), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the last frame of a print is where the page at rest stands`() {
        show()
        val pebble = UiFixtures.momentPebble().copy(skin = "tag")
        complete(UiFixtures.momentDetail(description = WORDS, pebble = pebble), MarkPrintState(.9999f))
        compose.waitForIdle()

        fun objectBounds(): DpRect =
            compose
                .onAllNodes(drawn, useUnmergedTree = true)
                .let { nodes -> nodes[nodes.fetchSemanticsNodes().lastIndex].getUnclippedBoundsInRoot() }

        fun words(): DpRect = compose.onNode(hasText(WORDS), useUnmergedTree = true).let { it.getUnclippedBoundsInRoot() }
        // The bare words are still composed at alpha 0 beside the pebble's: the pebble's come last.
        val landingObject = objectBounds()
        val landingWords =
            compose
                .onAllNodes(hasText(WORDS), useUnmergedTree = true)
                .let { nodes -> nodes[nodes.fetchSemanticsNodes().lastIndex].getUnclippedBoundsInRoot() }

        rest()
        compose.waitForIdle()

        assertEquals(landingObject, objectBounds())
        assertEquals(landingWords, words())
    }

    private companion object {
        const val DRAWN = "drawn "
        const val WORDS = "Coffee with Ana before the train."
    }
}
