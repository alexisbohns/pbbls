package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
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
                                context = MomentObjectContext(palette = null, families = null),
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
     * iOS counts each mark whole in its line's ascent (measured on its renders: the names' baseline is one mark side under
     * the line's top) and lowers it by `baselineOffset(-0.18 × side)`: the line takes the taller of the mark's side and the
     * font's own ascent above the baseline, and the font's descent under it. [ObjectPeopleLine] gives the same line box.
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
                                    context = MomentObjectContext(palette = null, families = null),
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
        val expected = max(ascent, side.value) + descent
        assertEquals("a ${side.value} dp mark", expected, (bounds.bottom - bounds.top).value, 0.6f)
        // Where the names sit in that line: their baseline is as far from its top as the taller of the type's ascent
        // and the mark. Centring the mark on the type would put the names higher.
        val baseline = requireNotNull(people).getLineBaseline(0) / density
        assertEquals("a ${side.value} dp mark: the baseline", max(ascent, side.value), baseline, 0.6f)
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
                            context = MomentObjectContext(palette = null, families = null),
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
                                context = MomentObjectContext(palette = null, families = null),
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

    /**
     * The gap between a mark and its name, as iOS sets it: its thin space (U+2009) measures 0 to 0.1 em of the names' size
     * there (mark + en space + thin space come to 1.85 em per soul), where Android's fallback font made it about 0.3 em
     * (3.3 dp at 11 sp). The name starts the mark's side plus 0.07 em (measured on iOS's renders: JULES ends at 61.77u there) from the mark's
     * start, whatever the tracking; the en space between souls is the font's own. Read on the first soul: the cursor of a
     * later mark carries half the tracking of the en space before it.
     */
    @Test
    fun `a name starts a thin 0 point 07 em after its mark, as iOS sets it`() {
        val em = 11f
        val side = 14f
        val trackings = listOf(0f, 0.12f, 0.3f)
        val layouts = HashMap<Float, TextLayoutResult>()
        var density = 1f
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    density = LocalDensity.current.density
                    ObjectFrame {
                        Column(Modifier.width(300.dp)) {
                            trackings.forEach { tracking ->
                                ObjectPeopleLine(
                                    snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 1),
                                    context = MomentObjectContext(palette = null, families = null),
                                    namedInFull = 8,
                                    markSide = side.dp,
                                    nameStyle = ObjectType.caps(em.sp, tracking),
                                    ink = Color.Black,
                                    uppercase = true,
                                    onTextLayout = { layouts[tracking] = it },
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        for (tracking in trackings) {
            val text = requireNotNull(layouts[tracking])
            val string = text.layoutInput.text.text
            val mark = string.indexOf('\u200B')
            val name = (mark + 1 until string.length).first { string[it].isLetter() }
            val gap = (text.getHorizontalPosition(name, true) - text.getHorizontalPosition(mark, true)) / density - side
            assertTrue("tracking $tracking: the gap after a mark is $gap dp: 0 to 0.1 em (${0.1f * em} dp)", gap in 0f..(0.1f * em))
            // The placeholder lays out on the pixel grid (half a dp at xhdpi): 0.07 em (0.77 dp) reads 1.0 dp.
            assertEquals("tracking $tracking: about 0.07 em", 0.07f * em, gap, 0.04f * em)
        }
    }

    @Test
    fun `the others phrase is drawn with no-break spaces after the ampersand, the ampersand's own space kept`() {
        assertEquals("& two\u00A0others", unbroken("& two others"))
        assertEquals("& one\u00A0other", unbroken("& one other"))
        // French: "& deux autres".
        assertEquals("& deux\u00A0autres", unbroken("& deux autres"))
        assertEquals("& trois\u00A0autres", unbroken("& trois autres"))
        // A phrase that does not start with the ampersand has every space bound.
        assertEquals("two\u00A0others", unbroken("two others"))
    }

    @Test
    fun `the drawn line keeps two others whole and breaks after the ampersand, and the souls are set a touch tighter`() {
        var layout: TextLayoutResult? = null
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.width(300.dp)) {
                        ObjectPeopleLine(
                            snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = 8),
                            context = MomentObjectContext(palette = null, families = null),
                            namedInFull = 3,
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
        compose.waitForIdle()
        val text = requireNotNull(layout).layoutInput.text
        assertTrue(text.text, text.text.contains("& six\u00A0others"))
        assertTrue("the en space between souls is tighter", text.spanStyles.any { it.item.letterSpacing == (-0.02f).em })
    }

    @Test
    fun `the souls-only context stays the same instance while the landing moves, and keeps the count named in full and the form`() {
        val snapshot = ObjectFixtures.photo(ObjectFixtures.Photo.LANDSCAPE)
        val whole = ObjectFixtures.context(snapshot, MomentObjectForm.OPENED).copy(namedInFull = 8)
        var landing by mutableFloatStateOf(0f)
        val seen = ArrayList<MomentObjectContext>()
        compose.setContent { seen += rememberSoulsOnly(whole.copy(markLanding = landing)) }
        compose.waitForIdle()
        for (frame in 1..5) {
            landing = frame / 5f
            compose.waitForIdle()
        }
        assertTrue("it composed for each frame", seen.size > 1)
        assertTrue("one instance across the landing", seen.all { it === seen.first() })
        with(seen.first()) {
            assertEquals(whole.soulsById, soulsById)
            assertEquals(whole.soulOrder, soulOrder)
            assertEquals("the people count survives", 8, namedInFull)
            assertEquals(MomentObjectForm.OPENED, form)
            assertEquals(null, palette)
            assertEquals(1f, markLanding, 0f)
        }
    }

    @Test
    fun `the souls-only context follows the souls, the order, the count and the form`() {
        val snapshot = ObjectFixtures.photo(ObjectFixtures.Photo.LANDSCAPE)
        val whole = ObjectFixtures.context(snapshot)
        var current by mutableStateOf(whole)
        val seen = ArrayList<MomentObjectContext>()
        compose.setContent { seen += rememberSoulsOnly(current) }
        compose.waitForIdle()
        for (
        next in
        listOf(
            whole.copy(soulOrder = whole.soulsById.keys.reversed()),
            whole.copy(soulOrder = whole.soulsById.keys.reversed(), namedInFull = 8),
            whole.copy(soulOrder = whole.soulsById.keys.reversed(), namedInFull = 8, form = MomentObjectForm.OPENED),
            whole.copy(soulsById = emptyMap()),
        )
        ) {
            current = next
            compose.waitForIdle()
        }
        assertEquals("one new context for each change", 5, seen.distinct().size)
    }
}
