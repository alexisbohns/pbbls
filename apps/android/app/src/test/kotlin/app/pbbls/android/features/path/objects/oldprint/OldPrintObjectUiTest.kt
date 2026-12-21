package app.pbbls.android.features.path.objects.oldprint

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.features.path.objects.assertObjectStable
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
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

/**
 * `old-print` drawn through the contract: Review Focus 4 for every fixture the board shows, what mirrors (the margin, the
 * stamp) and what does not (the film edge, the photo, the frame), and the narrowest print with a twelve-hour edge. A
 * guard, not a proof of HWUI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OldPrintObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun label(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
    ): String =
        ObjectSpeech.label(
            modelName = resources.getString(OldPrintObject.spec.displayName),
            snapshot = snapshot,
            soulNames = context.soulsById.mapValues { it.value.name },
            soulOrder = context.soulOrder,
            resources = resources,
            locale = Locale.getDefault(),
            carries = false,
            namedInFull = OldPrintLayout.NAMED_IN_FULL,
        )

    private fun stable(snapshot: MomentObjectSnapshot) {
        val context = ObjectFixtures.context(snapshot)
        compose.assertObjectStable(OldPrintObject, snapshot, expectsLabel = label(snapshot, context), context = context)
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
    fun `a stone without a glyph is stable`() = stable(ObjectFixtures.noGlyph)

    @Test
    fun `an unsealed print is stable and reads as the print`() = stable(ObjectFixtures.photo(Photo.PORTRAIT, pebble = false))

    @Test
    fun `the label names the print first and the moment second`() {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE)
        val text = label(snapshot, ObjectFixtures.context(snapshot))
        assertTrue(text, text.startsWith("Old print. The last evening."))
    }

    // ---- Pixels ----

    private fun draw(
        snapshot: MomentObjectSnapshot,
        direction: () -> LayoutDirection,
        width: Dp,
    ) {
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction()) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            OldPrintObject.Draw(snapshot, width, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(): PixelMap = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()

    private fun render(
        snapshot: MomentObjectSnapshot,
        direction: LayoutDirection = LayoutDirection.Ltr,
        width: Dp = 300.dp,
    ): PixelMap {
        draw(snapshot, { direction }, width)
        return capture()
    }

    /** The same print read left to right, then right to left, in one composition. */
    private fun bothWays(snapshot: MomentObjectSnapshot): Pair<PixelMap, PixelMap> {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        draw(snapshot, { direction }, 300.dp)
        val ltr = capture()
        direction = LayoutDirection.Rtl
        compose.waitForIdle()
        return ltr to capture()
    }

    /** Columns where [hit] holds for some pixel in rows [fromU]..[toU] and columns [fromX]..[toX], all in print units. */
    private fun columns(
        map: PixelMap,
        rows: ClosedFloatingPointRange<Float>,
        across: ClosedFloatingPointRange<Float>,
        hit: (Color) -> Boolean,
    ): List<Int> {
        val unit = map.width / 100f
        val found = sortedSetOf<Int>()
        for (y in (rows.start * unit).toInt() until (rows.endInclusive * unit).toInt().coerceAtMost(map.height)) {
            for (x in (across.start * unit).toInt() until (across.endInclusive * unit).toInt().coerceAtMost(map.width)) {
                if (hit(map[x, y])) found.add(x)
            }
        }
        return found.toList()
    }

    private fun light(c: Color) = c.red > 0.45f && c.green > 0.45f && c.blue > 0.4f

    private fun dark(c: Color) = c.red < 0.45f && c.green < 0.45f && c.blue < 0.45f

    /** The runs of [cols] separated by more than [gap] pixels, as first to last column. */
    private fun runs(
        cols: List<Int>,
        gap: Float,
    ): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        for (x in cols) {
            val last = out.lastOrNull()
            if (last != null && x - last.second <= gap) out[out.size - 1] = last.first to x else out.add(x to x)
        }
        return out
    }

    // The square print: the frame's foot lies between 95.3u and 99.7u, the margin under it.
    private val square = ObjectFixtures.photo(Photo.SQUARE)
    private val footRows = 95.7f..99.3f
    private val frameSides = 4f..96f

    private fun assertEdgeSpansTheFoot(map: PixelMap) {
        val unit = map.width / 100f
        val ink = columns(map, footRows, frameSides, ::light)
        assertTrue("the film edge is printed", ink.isNotEmpty())
        // "▸ 11" starts at the frame's 2.6u inset (5.8u), "11A" ends at its other (94.2u).
        assertTrue("starts at the left inset (${ink.first() / unit}u)", ink.first() in (5.4f * unit).toInt()..(7.2f * unit).toInt())
        assertTrue("ends at the right inset (${ink.last() / unit}u)", ink.last() in (92.8f * unit).toInt()..(94.6f * unit).toInt())
    }

    @Test
    fun `the film edge is printed across the foot of the frame`() = assertEdgeSpansTheFoot(render(square))

    @Test
    fun `read right to left, the film edge is still printed from the left`() = assertEdgeSpansTheFoot(render(square, LayoutDirection.Rtl))

    @Test
    fun `nothing above the margin moves when the layout reads right to left - the photo, the frame, the film edge, the paper`() {
        val (ltr, rtl) = bothWays(square)
        val rows = (99.5f * ltr.width / 100f).toInt()
        var moved = 0
        for (y in 0 until rows) for (x in 0 until ltr.width) if (ltr[x, y] != rtl[x, y]) moved++
        assertEquals("pixels above the margin that move", 0, moved)
    }

    /** [snapshot] drawn as a pebble, then as the moment before it was one, in one composition. */
    private fun sealedAndBare(
        snapshot: MomentObjectSnapshot,
        direction: LayoutDirection,
        width: Dp = 300.dp,
    ): Pair<PixelMap, PixelMap> {
        var current by mutableStateOf(snapshot)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            OldPrintObject.Draw(current, width, ObjectFixtures.context(current), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val with = capture()
        // The people stay (the souls are kept); only the pebble is gone.
        current = snapshot.copy(pebbleId = null)
        compose.waitForIdle()
        val without = capture()
        assertEquals(with.width, without.width)
        assertEquals(with.height, without.height)
        return with to without
    }

    @Test
    fun `the stamp trails the margin - on the right read left to right`() {
        val (with, without) = sealedAndBare(square, LayoutDirection.Ltr)
        val half = with.width / 2
        assertEquals("nothing changes on the left", 0, differing(with, without, 0, half))
        assertTrue("the stamp is on the right", differing(with, without, half, with.width) > 200)
    }

    @Test
    fun `the stamp trails the margin - on the left read right to left`() {
        val (with, without) = sealedAndBare(square, LayoutDirection.Rtl)
        val half = with.width / 2
        assertEquals("nothing changes on the right", 0, differing(with, without, half, with.width))
        assertTrue("the stamp is on the left", differing(with, without, 0, half) > 200)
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

    /** What the margin's text must clear, on the print before it is a pebble (its stamp's room kept, nothing drawn in it). */
    private fun assertMarginKeepsToItself(
        snapshot: MomentObjectSnapshot,
        width: Dp,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        val (_, bare) = sealedAndBare(snapshot, direction, width)
        val unit = bare.width / 100f
        val ratio = ObjectSizes.clampedRatio(snapshot.photoRatio)
        val marginTop = 3.2f + 1.5f + 90.6f / ratio + 4.4f
        val marginRows = (marginTop + 0.3f)..(marginTop + 17f - 0.3f)
        // The stamp holds the trailing 13u (96u down to 83u LTR, mirrored RTL): no dark ink of the text enters it.
        val stamp = if (direction == LayoutDirection.Ltr) 83f..96f else 4f..17f
        assertEquals("writing in the stamp's room", emptyList<Int>(), columns(bare, marginRows, stamp, ::dark))
        // And nothing is cut at the margin's foot: the last unit of the print is blank paper.
        val foot = (marginTop + 16f)..(marginTop + 17f)
        assertEquals("writing cut by the margin's foot", emptyList<Int>(), columns(bare, foot, 4f..96f, ::dark))
    }

    @Test
    fun `the longest title with eight people keeps clear of the stamp and inside the margin`() =
        assertMarginKeepsToItself(ObjectFixtures.longest, 300.dp)

    @Test
    fun `the longest title with eight people keeps clear of the stamp and inside the margin read right to left`() =
        assertMarginKeepsToItself(ObjectFixtures.longest, 300.dp, LayoutDirection.Rtl)

    @Test
    fun `the narrowest print keeps its margin to itself`() {
        val portrait = ObjectFixtures.photo(Photo.PORTRAIT, intensity = 1)
        assertMarginKeepsToItself(portrait, ObjectSizes.pathWidth(OldPrintObject.aspect(portrait), 1, 358f).dp)
    }

    @Test
    fun `the narrowest print with a twelve hour edge sets three runs inside the foot, none cut or overlapping`() {
        val portrait = ObjectFixtures.photo(Photo.PORTRAIT, intensity = 1)
        val width = ObjectSizes.pathWidth(OldPrintObject.aspect(portrait), 1, 358f).dp
        val map = render(portrait, width = width)
        val unit = map.width / 100f
        val ratio = ObjectSizes.clampedRatio(portrait.photoRatio)
        val footTop = 3.2f + 1.5f + 90.6f / ratio
        val ink = columns(map, (footTop + 0.4f)..(footTop + 4.0f), frameSides, ::light)
        // Words in a run are a space (1.4u) apart; the runs are tens of units apart.
        val edge = runs(ink, gap = 2.2f * unit)
        // "▸ 11" and "11A" are one word each, the middle run "07/11/2026 · 10:40 PM" has four spaces: still one run per three
        // runs once gaps up to a space are bridged.
        val bridged = runs(ink, gap = 4f * unit)
        assertEquals("three runs, as printed: $edge", 3, bridged.size)
        assertTrue("the first run starts inside the frame's inset (${bridged.first().first / unit}u)", bridged.first().first >= 5.4f * unit)
        assertTrue("the last run ends inside the frame's inset (${bridged.last().second / unit}u)", bridged.last().second <= 94.6f * unit)
        // A twelve-hour clock: the middle run holds "PM", so it is wider than the 24-hour one would be.
        val middle = bridged[1]
        assertTrue("the runs do not touch", bridged[0].second < middle.first && middle.second < bridged[2].first)
    }

    /** The emotion's runs, left to right, on the landscape print's people row: the stamp is on the left read right to left, so start after it. */
    private fun emotionRuns(direction: LayoutDirection): List<Pair<Int, Int>> {
        val map = render(ObjectFixtures.photo(Photo.LANDSCAPE), direction)
        val unit = map.width / 100f
        // The people row of the landscape print: 79u to 83u under its top.
        val cols = columns(map, 79f..83f, 18f..96f) { c -> c.red < 0.6f && c.green < 0.6f && c.blue < 0.6f }
        // A space in mono is 1.8u: runs are words, and the dot is a word of its own.
        return runs(cols, gap = 2.2f * unit)
    }

    @Test
    fun `read right to left, the emotion still reads with its dot first - the dot, then the word, as iOS sets it`() {
        val unit = 300f * 2f / 100f
        val all = emotionRuns(LayoutDirection.Rtl)
        val emotion = all.take(2)
        assertEquals("the emotion's dot and word are the first two runs from the left", 2, emotion.size)
        assertTrue("the dot first, narrow (${emotion[0]})", (emotion[0].second - emotion[0].first) < 1.2f * unit)
        assertTrue("then the word (${emotion[1]})", (emotion[1].second - emotion[1].first) > 2.5f * unit)
    }

    /** The title's words as runs left to right (in px), read right to left, for a landscape print named [title]. */
    private fun titleRuns(title: String): List<Pair<Int, Int>> {
        val snapshot = ObjectFixtures.photo(Photo.LANDSCAPE).copy(name = title)
        val map = render(snapshot, LayoutDirection.Rtl)
        val unit = map.width / 100f
        // The title's first line lies 73.5u to 77.5u under the landscape print's top, right of the stamp.
        val cols = columns(map, 73.5f..77.5f, 18f..96f, ::dark)
        // A glyph is 2.2u in mono at this size and letters are under 1u apart: words are the runs 1.4u apart.
        return runs(cols, gap = 1.4f * unit)
    }

    // SwiftUI reads a title's direction from its first strong letter: a title that starts with a digit or a quote is a
    // left to right title, so its digit or quote stays at its left in a right to left layout.
    @Test
    fun `read right to left, a title that starts with a digit keeps its digit first`() {
        val unit = 300f * 2f / 100f
        val words = titleRuns("3 days at sea")
        assertTrue(
            "the digit is the leftmost run, one glyph wide (${words.first()})",
            words.first().let { it.second - it.first } < 2.8f * unit,
        )
        assertTrue("and the title ends at the right margin (${words.last()})", words.last().second > 90f * unit)
    }

    @Test
    fun `read right to left, a title that starts with a quote keeps its quote on the left of its word`() {
        val unit = 300f * 2f / 100f
        val words = titleRuns("\u201Ca\u201D glass jar")
        // “a” is three glyphs (about 6.5u), where the same word set right to left would leave a lone quote at the far right.
        val first = words.first()
        assertTrue(
            "the quoted letter is the leftmost run ($first)",
            (first.second - first.first) in (4f * unit).toInt()..(8f * unit).toInt(),
        )
        assertTrue("no lone quote at the right (${words.last()})", (words.last().second - words.last().first) > 3f * unit)
    }
}
