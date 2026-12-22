package app.pbbls.android.features.profile

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings' Path group (iOS `pathSection`): the layout, as two segments, saved as it is chosen. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPathSectionTest {
    @get:Rule
    val compose = createComposeRule()

    private var layout by mutableStateOf(PathLayout.OPEN)

    private fun host(fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PebblesTestHarness {
                    PebblesTheme {
                        Box(Modifier.width(320.dp)) {
                            SettingsPathSection(layout = layout, onLayoutChange = { layout = it })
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
    fun `labels wrap at font scale 2`() {
        host(fontScale = 2f)
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText("Without the rail").fetchSemanticsNode()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertFalse("the label is cut", results.single().hasVisualOverflow)
    }
}
