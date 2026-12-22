package app.pbbls.android.features.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings' Path group (iOS `pathSection`): the layout, as two segments, and, without the rail, the day labels as radio rows. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPathSectionTest {
    @get:Rule
    val compose = createComposeRule()

    private var layout by mutableStateOf(PathLayout.OPEN)
    private var dayTag by mutableStateOf(DayTagStyle.EMBOSSED)

    private val names = listOf("Embossed tape", "Typed strip", "Photo corners", "Masking tape")
    private val footer = "How each day is labelled on the Path, on this phone."

    private fun host(fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PebblesTestHarness {
                    PebblesTheme {
                        // A 320 dp phone, less the page's margins.
                        Box(Modifier.width(288.dp).verticalScroll(rememberScrollState())) {
                            SettingsPathSection(
                                layout = layout,
                                dayTag = dayTag,
                                onLayoutChange = { layout = it },
                                onDayTagChange = { dayTag = it },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `the section reads Path and Layout`() {
        host()
        compose.onNodeWithText("Path").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("Layout").assertExists()
        compose.onNodeWithText("With the rail").assertExists()
        compose.onNodeWithText("Without the rail").assertExists()
    }

    @Test
    fun `the open layout is selected by default`() {
        host()
        compose.onNodeWithText("Without the rail").assertIsSelected()
    }

    @Test
    fun `a tap chooses the rail`() {
        host()
        compose.onNodeWithText("With the rail").performClick()
        compose.waitForIdle()
        assertEquals(PathLayout.RAIL, layout)
        compose.onNodeWithText("With the rail").assertIsSelected()
    }

    @Test
    fun `day labels show only when open`() {
        host()
        compose.onNodeWithText("Day labels").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        names.forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText(footer).assertExists()
        compose.onNodeWithText("Embossed tape").assertIsSelected()
        val tops = names.map { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals("the rows are in the styles' order", tops.sortedBy { it.value }, tops)

        layout = PathLayout.RAIL
        compose.waitForIdle()

        compose.onNodeWithText("Day labels").assertDoesNotExist()
        names.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText(footer).assertDoesNotExist()
    }

    @Test
    fun `a tap chooses masking`() {
        host()
        compose.onNodeWithText("Masking tape").performClick()
        compose.waitForIdle()
        assertEquals(DayTagStyle.MASKING, dayTag)
        compose.onNodeWithText("Masking tape").assertIsSelected()
        compose.onNodeWithText("Embossed tape").assertIsNotSelected()
    }

    @Test
    fun `the chosen label is still chosen after a trip to the rail`() {
        host()
        compose.onNodeWithText("Typed strip").performClick()
        compose.onNodeWithText("With the rail").performClick()
        compose.onNodeWithText("Typed strip").assertDoesNotExist()
        compose.onNodeWithText("Without the rail").performClick()
        compose.onNodeWithText("Typed strip").assertIsSelected()
    }

    @Test
    fun `each row is one radio for TalkBack`() {
        host()
        names.forEach { name ->
            compose.onNodeWithText(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            compose
                .onNode(hasAnyAncestor(isSelectable() and hasAnyDescendant(hasText(name))) and hasClickAction(), useUnmergedTree = true)
                .assertDoesNotExist()
        }
    }

    @Test
    fun `the four rows are one radio group, and the layout is not in it`() {
        host()
        // The layout's segments are a group of their own, so the day labels' is found by one of its rows.
        val group = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and hasAnyDescendant(hasText(names.first()))
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onAllNodes(radio and hasAnyAncestor(group), useUnmergedTree = true).assertCountEquals(names.size)
        names.forEach { compose.onNodeWithText(it).assert(hasAnyAncestor(group)) }
    }

    @Test
    fun `labels wrap at font scale 2`() {
        host(fontScale = 2f)
        (listOf("With the rail", "Without the rail", footer) + names).forEach(::assertWhole)
    }

    @Test
    @Config(qualifiers = "+fr")
    fun `french labels wrap at font scale 2`() {
        host(fontScale = 2f)
        listOf(
            "Avec le rail",
            "Sans rail",
            "Ruban gaufré",
            "Bande tapée",
            "Coins photo",
            "Ruban de masquage",
            "Comment chaque jour s'annonce sur le Chemin, sur ce téléphone.",
        ).forEach(::assertWhole)
    }

    /**
     * Every character of [text] is laid out inside its own box, and no ancestor cuts that box. `hasVisualOverflow`
     * alone says nothing here: a label held to one line reports none.
     */
    private fun assertWhole(text: String) {
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        val lines = 0 until layout.lineCount
        assertEquals("$text: cut short", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        assertFalse("$text: ellipsized", lines.any(layout::isLineEllipsized))
        // What the parents leave of the box: a segment trims its text's box by a hair without touching a letter.
        val seen = node.boundsInRoot
        assertTrue("$text: cut at the side", lines.all { layout.getLineRight(it) <= seen.width + 1f })
        assertTrue("$text: cut below", layout.getLineBottom(layout.lineCount - 1) <= seen.height + 1f)
    }
}
