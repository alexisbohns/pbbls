package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.features.path.objects.MomentObjectContext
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectPeopleTest {
    @get:Rule
    val compose = createComposeRule()

    // iOS `namesAndOrder`
    @Test
    fun `the page's name wins over the snapshot's, and the persons order reorders`() {
        val snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit")
        val ana = snapshot.soulIds.first()
        val elio = snapshot.soulIds.last()
        val people = ObjectPeople.line(snapshot, mapOf(ana to "Anaïs"), listOf(elio, ana), Locale.ENGLISH, 3)
        assertEquals(listOf(elio, ana), people.line.named)
        assertEquals("Anaïs", people.names[ana])
        assertEquals("Elio", people.names[elio])
    }

    // iOS `unnamedSoulSkipped`
    @Test
    fun `a soul with no name is left off the picture`() {
        val snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 3, soulNames = listOf("Ana", "", "Nour"))
        val people = ObjectPeople.line(snapshot, emptyMap(), emptyList(), Locale.ENGLISH, 3)
        assertEquals(listOf("Ana", "Nour"), people.line.named.mapNotNull { people.names[it] })
    }

    @Test
    fun `eight souls fold past the named ones`() {
        val snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 8)
        val people = ObjectPeople.line(snapshot, emptyMap(), emptyList(), Locale.ENGLISH, 3)
        assertEquals(2, people.line.named.size)
        assertEquals(6, people.line.others)
        assertEquals("six", people.line.othersWords)
    }

    @Test
    fun `a soul with no glyph keeps its slot in the object's ink at half alpha`() {
        assertEquals(Color(0.2f, 0.4f, 0.6f, 0.4f), placeholderInk(Color(0.2f, 0.4f, 0.6f, 0.8f)))
    }

    private fun sameHeightAtBothScales(souls: Int) {
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            val base = LocalDensity.current
            PebblesTestHarness {
                CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                    PebblesTheme {
                        Box(Modifier.width(240.dp).testTag("people")) {
                            ObjectPeopleLine(
                                snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = souls),
                                context = MomentObjectContext(palette = null),
                                namedInFull = 8,
                                markSide = 14.dp,
                                nameStyle = ObjectType.caps(11.sp, 0.12f),
                                ink = Color.Black,
                                uppercase = true,
                            )
                        }
                    }
                }
            }
        }

        fun height(): Float {
            compose.waitForIdle()
            val bounds = compose.onNodeWithTag("people").getBoundsInRoot()
            return (bounds.bottom - bounds.top).value
        }
        val small = height()
        assertTrue("$souls souls: the line has a height", small > 0f)
        scale = 2f
        assertEquals("$souls souls", small, height(), 0.01f)
    }

    @Test
    fun `two souls are the same size at font scale 2 as at 1`() = sameHeightAtBothScales(2)

    @Test
    fun `eight souls are the same size at font scale 2 as at 1`() = sameHeightAtBothScales(8)
}
