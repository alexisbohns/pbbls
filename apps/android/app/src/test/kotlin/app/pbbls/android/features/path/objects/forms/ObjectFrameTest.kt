package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectFrameTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `an object keeps its text size at font scale two`() {
        var framedAtTwo = 0
        var unframedAtTwo = 0
        var atOne = 0
        compose.setContent {
            val density = LocalDensity.current
            Column {
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    ObjectFrame { Text("Abc", fontSize = 10.sp, modifier = Modifier.onSizeChanged { framedAtTwo = it.height }) }
                    Text("Abc", fontSize = 10.sp, modifier = Modifier.onSizeChanged { unframedAtTwo = it.height })
                }
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                    Text("Abc", fontSize = 10.sp, modifier = Modifier.onSizeChanged { atOne = it.height })
                }
            }
        }
        compose.waitForIdle()
        assertTrue(atOne > 0)
        assertEquals(atOne, framedAtTwo)
        assertTrue("the frame must be what pins the scale", unframedAtTwo > atOne)
    }

    @Test
    fun `room grows the layer and never the layout`() {
        compose.setContent {
            Box(
                Modifier
                    .testTag(
                        "object",
                    ).size(100.dp, 60.dp)
                    .objectRaster(ObjectInsets(top = 10.2f, leading = 4f, bottom = 12f, trailing = 7f)),
            ) {
                Box(Modifier.size(100.dp, 60.dp))
            }
        }
        compose.onNodeWithTag("object").assertWidthIsEqualTo(100.dp).assertHeightIsEqualTo(60.dp)
    }

    @Test
    fun `an object reads as one image with its label`() {
        compose.setContent {
            Box(Modifier.testTag("object").size(40.dp).objectImage("A photo")) {
                Text("hidden part")
            }
        }
        val config = compose.onNodeWithTag("object").fetchSemanticsNode().config
        assertEquals(listOf("A photo"), config[SemanticsProperties.ContentDescription])
        assertEquals(Role.Image, config[SemanticsProperties.Role])
        compose
            .onNodeWithTag("object")
            .fetchSemanticsNode()
            .children
            .let { assertTrue(it.isEmpty()) }
    }
}
