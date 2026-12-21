package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import kotlin.math.max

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

    /**
     * iOS sets each mark with `baselineOffset(-0.18 × side)`: the mark's bottom hangs 0.18 of its side under the baseline,
     * so it stands 0.82 of its side above it, and the line takes the taller of that and the font's own ascent, and of
     * 0.18 of the side and the font's descent. [ObjectPeopleLine] gives the same line box.
     */
    private fun lineBoxAgainstIos(side: Dp) {
        val style = ObjectType.caps(11.sp, 0.12f)
        var plain: TextLayoutResult? = null
        var people: TextLayoutResult? = null
        var density = 1f
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    density = LocalDensity.current.density
                    ObjectFrame {
                        Column(Modifier.width(240.dp)) {
                            Text("ANA", style = style, onTextLayout = { plain = it })
                            Box(Modifier.testTag("people")) {
                                ObjectPeopleLine(
                                    snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 1),
                                    context = MomentObjectContext(palette = null),
                                    namedInFull = 8,
                                    markSide = side,
                                    nameStyle = style,
                                    ink = Color.Black,
                                    uppercase = true,
                                    onTextLayout = { people = it },
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val layout = requireNotNull(plain)
        val ascent = layout.getLineBaseline(0) / density
        val descent = layout.size.height / density - ascent
        val bounds = compose.onNodeWithTag("people").getBoundsInRoot()
        val expected = max(ascent, side.value * 0.82f) + max(descent, side.value * 0.18f)
        assertEquals("a ${side.value} dp mark", expected, (bounds.bottom - bounds.top).value, 0.6f)
        // Where the names sit in that line: their baseline is as far from its top as the taller of the type's ascent
        // and the part of the mark above it. Centring the mark on the type would drop the names by half the difference.
        val baseline = requireNotNull(people).getLineBaseline(0) / density
        assertEquals("a ${side.value} dp mark: the baseline", max(ascent, side.value * 0.82f), baseline, 0.6f)
    }

    @Test
    fun `a mark smaller than the type leaves the line as the type sets it`() = lineBoxAgainstIos(6.dp)

    @Test
    fun `a mark the size of the type's line grows the line as iOS's baseline offset does`() = lineBoxAgainstIos(13.dp)

    // The Path's own ratio: a 5u mark against 3.1u type is about 1.6 times the type.
    @Test
    fun `a mark one and a half times the type, as the instant's, grows the line above the baseline`() = lineBoxAgainstIos(18.dp)

    @Test
    fun `a people line that does not fit ends in an ellipsis, as iOS truncates it`() {
        var layout: TextLayoutResult? = null
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.width(50.dp)) {
                        ObjectPeopleLine(
                            snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 2),
                            context = MomentObjectContext(palette = null),
                            namedInFull = 8,
                            markSide = 14.dp,
                            nameStyle = ObjectType.caps(11.sp, 0.12f),
                            ink = Color.Black,
                            uppercase = true,
                            maxLines = 1,
                            onTextLayout = { layout = it },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        assertTrue("the line is cut", requireNotNull(layout).isLineEllipsized(0))
    }

    // iOS sets "mark NAME  mark NAME" in the order of the names' own language: Latin names read left to right, the marks
    // before their names, in a right-to-left layout as in a left-to-right one.
    @Test
    fun `latin names keep their own order in a right-to-left layout`() {
        var layout: TextLayoutResult? = null
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    PebblesTheme {
                        Box(Modifier.width(240.dp)) {
                            ObjectPeopleLine(
                                snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 2),
                                context = MomentObjectContext(palette = null),
                                namedInFull = 8,
                                markSide = 14.dp,
                                nameStyle = ObjectType.caps(11.sp, 0.12f),
                                ink = Color.Black,
                                uppercase = true,
                                onTextLayout = { layout = it },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(ResolvedTextDirection.Ltr, requireNotNull(layout).getParagraphDirection(0))
    }
}
