package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.OffsetDateTime
import java.time.ZoneId

/** The opened page's top bar (iOS `CardTopBar`): back, the moment's date as the page's title, and the ⋮ menu. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "fr-rFR-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailHeaderTest {
    @get:Rule
    val compose = createComposeRule()

    private fun detail(
        at: String = "2026-12-12T19:30:00Z",
        sharing: MomentSharing = MomentSharing.of(MomentAudience.PUBLIC),
    ): MomentDetail =
        UiFixtures
            .momentDetail(sharing = sharing)
            .copy(happenedAt = OffsetDateTime.parse(at))

    private fun show(
        state: PebbleDetailUiState,
        fontScale: Float = 1f,
        print: MarkPrintState? = null,
        leaving: Boolean = false,
        deleting: Boolean = false,
        seed: PathMoment? = null,
        current: () -> PebbleDetailUiState = { state },
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                PebblesTestHarness {
                    PebblesTheme {
                        PebbleDetailContent(
                            uiState = current(),
                            palette = null,
                            families = null,
                            onEditMoment = {},
                            onEditPebble = {},
                            onDelete = {},
                            onRetry = {},
                            ratio = null,
                            soulsById = emptyMap(),
                            domains = emptyList(),
                            showBack = true,
                            onBack = {},
                            zone = ZoneId.of("Europe/Paris"),
                            print = print,
                            leaving = leaving,
                            deleting = deleting,
                            seed = seed,
                        )
                    }
                }
            }
        }
    }

    private fun content(detail: MomentDetail = detail()) = PebbleDetailUiState.Content(detail)

    private val title get() = compose.onNodeWithTag(DETAIL_DATE_TAG, useUnmergedTree = true)
    private val back get() = compose.onNodeWithContentDescription("Retour")
    private val menu get() = compose.onNodeWithContentDescription("Plus d'actions")

    @Test
    fun `the date is the page's title, spoken in full`() {
        show(content())

        compose
            .onNodeWithText("Sam. 12 déc. 2026 · 20:30")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("samedi 12 décembre 2026 à 20:30")
        compose.onNode(isHeading() and hasContentDescription("samedi 12 décembre 2026 à 20:30")).assertExists()
    }

    @Test
    fun `back, the date, then the menu, in TalkBack's order`() {
        show(content())

        val order =
            listOf(back, title, menu).map {
                it.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f
            }
        assertEquals(order.sorted(), order)
        assertEquals(3, order.toSet().size)
    }

    @Test
    fun `share is in the menu, first, and delete last`() {
        show(content())
        compose.onNodeWithContentDescription("Partager ce galet").assertDoesNotExist()
        compose.onNodeWithText("Partager").assertDoesNotExist()

        menu.performClick()

        val tops =
            listOf("Partager", "Modifier le moment", "Supprimer").map {
                compose.onNodeWithText(it).getUnclippedBoundsInRoot().top
            }
        assertEquals(tops.sorted(), tops)
        assertEquals(3, tops.toSet().size)
    }

    @Test
    fun `a loading page has no title, and its menu is off`() {
        show(PebbleDetailUiState.Loading)

        title.assertDoesNotExist()
        menu.assertIsNotEnabled()
    }

    @Test
    fun `the menu rests while the pebble prints`() {
        show(PebbleDetailUiState.Content(detail(), completing = true), print = MarkPrintState(frozenAt = 0.5f))

        menu.assertIsNotEnabled()
        title.assertIsDisplayed()
    }

    @Test
    fun `the menu rests while the page leaves`() {
        show(content(), leaving = true)

        menu.assertIsNotEnabled()
    }

    @Test
    fun `the menu rests while a delete is on its way`() {
        show(content(), deleting = true)

        menu.assertIsNotEnabled()
    }

    @Test
    fun `a page opened from the Path has its date before the load, and it does not move`() {
        val at = "2026-12-12T19:30:00Z"
        var state by mutableStateOf<PebbleDetailUiState>(PebbleDetailUiState.Loading)
        show(state, seed = UiFixtures.pathMoment().copy(happenedAt = OffsetDateTime.parse(at)), current = { state })
        compose.onNodeWithText("Sam. 12 déc. 2026 · 20:30").assertIsDisplayed()
        menu.assertIsNotEnabled()

        state = content(detail(at))

        compose.onNodeWithText("Sam. 12 déc. 2026 · 20:30").assertIsDisplayed()
        menu.assertIsEnabled()
    }

    @Test
    fun `a page that failed to load has no date, seeded or not`() {
        show(PebbleDetailUiState.Error, seed = UiFixtures.pathMoment())

        title.assertDoesNotExist()
    }

    @Test
    fun `at rest the menu is on`() {
        show(content())

        menu.assertIsEnabled()
    }

    @Test
    fun headerAtLargestFontWrapsBetweenTheButtons() = assertHeaderFits()

    @Test
    @Config(qualifiers = "fr-rFR-w320dp-h700dp-xhdpi")
    fun headerAtLargestFontFitsTheNarrowestScreen() = assertHeaderFits()

    private fun assertHeaderFits() {
        show(content(detail(at = "2026-09-30T18:30:00Z")), fontScale = 2f)

        compose.onNodeWithText("Mer. 30 sept. 2026 · 20:30").assertIsDisplayed()
        val date = title.getUnclippedBoundsInRoot()
        val bar = compose.onNodeWithTag(DETAIL_BAR_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val least = with(compose.density) { 48.dp.toPx() }
        listOf(back, menu).forEach {
            val button = it.getUnclippedBoundsInRoot()
            assertTrue("the date $date runs under a button $button", !date.overlaps(button))
            val touch = it.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("a touch target under 48 dp: $touch", touch.width >= least && touch.height >= least)
        }
        assertTrue("the bar $bar clips the date $date", date.top >= bar.top && date.bottom <= bar.bottom)
        val layouts = mutableListOf<TextLayoutResult>()
        title
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val layout = layouts.single()
        assertTrue("${layout.lineCount} lines", layout.lineCount <= 2)
        assertTrue("the date is cut", !layout.hasVisualOverflow)
        assertTrue("the date is cut short", !layout.isLineEllipsized(layout.lineCount - 1))
    }

    private fun DpRect.overlaps(other: DpRect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}
