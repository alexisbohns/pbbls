package app.pbbls.android.features.path.objects.instant

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.DATE_LOCALES
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.features.path.objects.SCRIPT_CASES
import app.pbbls.android.features.path.objects.assertObjectStable
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.renderLocales
import app.pbbls.android.features.path.objects.renderScripts
import app.pbbls.android.features.path.objects.textBands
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

/** `instant` drawn through the contract: Review Focus 4 for every fixture the board shows, and the stamp's corner. A guard, not a proof of HWUI. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InstantObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    /** The one sentence TalkBack reads for [snapshot], as [ObjectSpeech] makes it for the lab's context. */
    private fun label(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
    ): String =
        ObjectSpeech.label(
            modelName = resources.getString(InstantObject.spec.displayName),
            snapshot = snapshot,
            soulNames = context.soulsById.mapValues { it.value.name },
            soulOrder = context.soulOrder,
            resources = resources,
            locale = Locale.getDefault(),
            carries = false,
            namedInFull = InstantLayout.NAMED_IN_FULL,
        )

    private fun stable(snapshot: MomentObjectSnapshot) {
        val context = ObjectFixtures.context(snapshot)
        compose.assertObjectStable(InstantObject, snapshot, expectsLabel = label(snapshot, context), context = context)
    }

    @Test
    fun sameBoundsAtFontScaleTwoAndRtl() = stable(ObjectFixtures.photo(Photo.SQUARE))

    @Test
    fun `a portrait print is stable`() = stable(ObjectFixtures.photo(Photo.PORTRAIT))

    @Test
    fun `a landscape print is stable`() = stable(ObjectFixtures.photo(Photo.LANDSCAPE))

    @Test
    fun `the longest title and eight people stay inside the print`() = stable(ObjectFixtures.longest)

    @Test
    fun `an emoji title is stable`() = stable(ObjectFixtures.emojiTitle)

    @Test
    fun `a stone without a glyph is stable`() = stable(ObjectFixtures.noGlyph)

    @Test
    fun `an unsealed print is stable and reads as the print`() = stable(ObjectFixtures.photo(Photo.SQUARE, pebble = false))

    @Test
    fun `the label names the print first and the moment second`() {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE)
        val text = label(snapshot, ObjectFixtures.context(snapshot))
        assertTrue(text, text.startsWith("Instant print. The last evening."))
    }

    /** The print drawn for [sealed], then for the same moment before it was a pebble, in one composition: [direction]'s two pictures. */
    private fun sealedAndBare(direction: LayoutDirection): Pair<PixelMap, PixelMap> {
        val sealed = ObjectFixtures.photo(Photo.SQUARE)
        var snapshot by mutableStateOf(sealed)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            InstantObject.Draw(snapshot, 300.dp, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val with = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        // The people stay (the souls are kept); only the pebble is gone.
        snapshot = sealed.copy(pebbleId = null)
        compose.waitForIdle()
        val without = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        assertEquals(with.width, without.width)
        assertEquals(with.height, without.height)
        return with to without
    }

    /** How many pixels of columns [from] until [to] differ between [a] and [b]. */
    private fun differing(
        a: PixelMap,
        b: PixelMap,
        from: Int,
        to: Int,
    ): Int {
        var count = 0
        for (y in 0 until a.height) for (x in from until to) if (a[x, y] != b[x, y]) count++
        return count
    }

    @Test
    fun `the stamp sits in the bottom trailing corner - on the right when the layout reads left to right`() {
        val (with, without) = sealedAndBare(LayoutDirection.Ltr)
        val half = with.width / 2
        assertEquals("nothing changes on the left", 0, differing(with, without, 0, half))
        assertTrue("the stamp is on the right", differing(with, without, half, with.width) > 200)
    }

    @Test
    fun `the stamp sits in the bottom trailing corner - on the left when the layout reads right to left`() {
        val (with, without) = sealedAndBare(LayoutDirection.Rtl)
        val half = with.width / 2
        assertEquals("nothing changes on the right", 0, differing(with, without, half, with.width))
        assertTrue("the stamp is on the left", differing(with, without, 0, half) > 200)
    }

    private fun render(direction: LayoutDirection): PixelMap {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            InstantObject.Draw(snapshot, 300.dp, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        return compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
    }

    /** The first and last columns of dark ink in rows [fromU]..[toU] (in print units) and columns [fromX] until [toX]; null when there is none. */
    private fun inkColumns(
        map: PixelMap,
        fromU: Float,
        toU: Float,
        fromX: Int,
        toX: Int,
    ): Pair<Int, Int>? {
        val unit = map.width / 100f
        var first = -1
        var last = -1
        for (y in (fromU * unit).toInt() until (toU * unit).toInt()) {
            for (x in fromX until toX) {
                val c = map[x, y]
                if (c.red < 0.45f && c.green < 0.45f && c.blue < 0.45f) {
                    if (first < 0 || x < first) first = x
                    if (x > last) last = x
                }
            }
        }
        return if (first < 0) null else first to last
    }

    // Rows of the square print (u of the width): its title, then its people, both clear of the stamp's rows or columns.
    private val titleRows = 99.5f to 104f
    private val peopleRows = 114.5f to 118f

    @Test
    fun `read left to right, the margin's text starts at the left and the stamp stays right`() {
        val map = render(LayoutDirection.Ltr)
        val unit = map.width / 100f
        val title = requireNotNull(inkColumns(map, titleRows.first, titleRows.second, 0, map.width))
        val people = requireNotNull(inkColumns(map, peopleRows.first, peopleRows.second, 0, (80 * unit).toInt()))
        assertTrue("the title starts at the left margin (${title.first})", title.first < 9 * unit)
        assertTrue("the title stays off the right half (${title.second})", title.second < 80 * unit)
        assertTrue("the people start at the left margin (${people.first})", people.first < 9 * unit)
    }

    @Test
    fun `read right to left, the margin's text is flush right and the stamp is on the left`() {
        val map = render(LayoutDirection.Rtl)
        val unit = map.width / 100f
        val title = requireNotNull(inkColumns(map, titleRows.first, titleRows.second, 0, map.width))
        // The people row shares its rows with the stamp on the left: look right of it.
        val people = requireNotNull(inkColumns(map, peopleRows.first, peopleRows.second, (22 * unit).toInt(), map.width))
        assertTrue("the title ends at the right margin (${title.second})", title.second > 91 * unit)
        assertTrue("the title stays off the left margin (${title.first})", title.first > 20 * unit)
        assertTrue("the people end at the right margin (${people.second})", people.second > 91 * unit)
        // The left corner holds the stamp, and nothing of the text.
        assertTrue("the stamp is on the left", inkColumns(map, 105f, 119f, 0, (20 * unit).toInt()) != null)
    }

    // The window is cut 6u from the left, the top and the right: a print read right to left has the same window and paper.
    @Test
    fun `the photo window and the paper above the margin are the same read either way`() {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE)
        var direction by mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            InstantObject.Draw(snapshot, 300.dp, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val ltr = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        direction = LayoutDirection.Rtl
        compose.waitForIdle()
        val rtl = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        val rows = (94f * ltr.width / 100f).toInt()
        var moved = 0
        for (y in 0 until rows) for (x in 0 until ltr.width) if (ltr[x, y] != rtl[x, y]) moved++
        assertEquals("pixels above the margin that move", 0, moved)
    }

    /** The title's words as runs left to right (px), for a square print named [title], read right to left. */
    private fun titleRuns(title: String): List<Pair<Int, Int>> {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE).copy(name = title)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides LayoutDirection.Rtl) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            InstantObject.Draw(snapshot, 300.dp, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val map = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        val unit = map.width / 100f
        val columns = ArrayList<Int>()
        for (x in (20 * unit).toInt() until map.width) {
            val y0 = (titleRows.first * unit).toInt()
            val y1 = (titleRows.second * unit).toInt()
            if ((y0 until y1).any { y -> map[x, y].let { it.red < 0.45f && it.green < 0.45f && it.blue < 0.45f } }) columns.add(x)
        }
        val out = ArrayList<Pair<Int, Int>>()
        for (x in columns) {
            val last = out.lastOrNull()
            if (last != null && x - last.second <= 1.0f * unit) out[out.size - 1] = last.first to x else out.add(x to x)
        }
        return out
    }

    // SwiftUI reads a title's direction from its first strong letter: a title that starts with a digit is a left to right
    // title, so its digit stays at its left in a right to left layout (flush right as a whole).
    @Test
    fun `read right to left, a title that starts with a digit keeps its digit first`() {
        val unit = 300f * 2f / 100f
        val words = titleRuns("3 days at sea")
        assertTrue(
            "the digit is the leftmost run, one glyph wide (${words.first()})",
            words.first().let { it.second - it.first } < 6f * unit,
        )
        assertTrue("and the title ends at the right margin (${words.last()})", words.last().second > 91 * unit)
    }

    @Test
    fun `a title and names in another script keep the date and the people in place, inside the margin`() {
        val base = ObjectFixtures.photo(Photo.LANDSCAPE)
        val maps = compose.renderScripts(InstantObject, base)
        val cardHeight = 100f / InstantObject.aspect(base)
        // The date and the people lines, left of the stamp, under the photo (the Latin control's are the 2nd and 3rd lines).
        val lines = maps.map { it.textBands(rows = 65f..cardHeight, across = 4f..80f) }
        val control = lines.first()
        assertEquals("the control has a title, a date and a people line", 3, control.size)
        for ((case, bands) in SCRIPT_CASES.zip(lines)) {
            assertEquals("${case.name}: a title, a date and a people line", 3, bands.size)
            assertEquals("${case.name}: the date stays", control[1].start, bands[1].start, 0.8f)
            assertEquals("${case.name}: the people stay", control[2].start, bands[2].start, 0.8f)
            assertTrue(
                "${case.name}: the people are not cut by the margin (${bands[2]}, card $cardHeight)",
                bands[2].endInclusive < cardHeight - 1f,
            )
        }
    }

    @Test
    fun `a date in Arabic or Burmese digits keeps the people where English puts them, uncut`() {
        val base = ObjectFixtures.photo(Photo.LANDSCAPE)
        val cardHeight = 100f / InstantObject.aspect(base)
        val lines = compose.renderLocales(InstantObject, base).map { it.textBands(rows = 65f..cardHeight, across = 4f..80f) }
        val control = lines.first()
        assertEquals("the English control has a title, a date and a people line", 3, control.size)
        for ((tag, bands) in DATE_LOCALES.zip(lines)) {
            assertEquals("$tag: a title, a date and a people line", 3, bands.size)
            assertEquals("$tag: the people start where English's do", control[2].start, bands[2].start, 0.6f)
            assertEquals("$tag: and end where English's do, uncut", control[2].endInclusive, bands[2].endInclusive, 0.6f)
            assertTrue("$tag: inside the print (${bands[2]}, card $cardHeight)", bands[2].endInclusive < cardHeight - 1f)
        }
    }
}
