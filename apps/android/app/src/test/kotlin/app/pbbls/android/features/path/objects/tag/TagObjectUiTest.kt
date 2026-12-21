package app.pbbls.android.features.path.objects.tag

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
import app.pbbls.android.features.path.objects.DATE_LOCALES
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.features.path.objects.SCRIPT_CASES
import app.pbbls.android.features.path.objects.assertObjectStable
import app.pbbls.android.features.path.objects.awaitLitStone
import app.pbbls.android.features.path.objects.clearLitStones
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.ObjectSoul
import app.pbbls.android.features.path.objects.renderLocales
import app.pbbls.android.features.path.objects.renderOne
import app.pbbls.android.features.path.objects.renderScripts
import app.pbbls.android.features.path.objects.textBands
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * `tag` drawn through the contract: Review Focus 4 for every fixture the board shows, what mirrors (the print, the tag,
 * the string, the words' side) and what does not (the stone), and that a moment before it is a pebble keeps its room. A
 * guard, not a proof of HWUI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TagObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    /** Every pixel test paints its stone afresh, then waits for it: see [awaitLitStone]. */
    @Before
    fun noStonesYet() = clearLitStones()

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun label(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
    ): String =
        ObjectSpeech.label(
            modelName = resources.getString(TagObject.spec.displayName),
            snapshot = snapshot,
            soulNames = context.soulsById.mapValues { it.value.name },
            soulOrder = context.soulOrder,
            resources = resources,
            locale = Locale.getDefault(),
            carries = true,
            namedInFull = TagAssembly.NAMED_IN_FULL,
        )

    private fun stable(snapshot: MomentObjectSnapshot) {
        val context = ObjectFixtures.context(snapshot)
        compose.assertObjectStable(TagObject, snapshot, expectsLabel = label(snapshot, context), context = context)
    }

    @Test
    fun sameBoundsAtFontScaleTwoAndRtl() = stable(ObjectFixtures.noPhotoWords())

    @Test
    fun `a tag with a voice and no photo is stable`() = stable(ObjectFixtures.noPhotoVoice())

    @Test
    fun `a portrait print is stable`() = stable(ObjectFixtures.photo(Photo.PORTRAIT))

    @Test
    fun `a square print is stable`() = stable(ObjectFixtures.photo(Photo.SQUARE))

    @Test
    fun `a landscape print is stable`() = stable(ObjectFixtures.photo(Photo.LANDSCAPE))

    @Test
    fun `the longest title, eight people and a full note stay on the lone tag`() = stable(ObjectFixtures.longest(null))

    @Test
    fun `an unsealed tag is stable and reads as the tag`() = stable(ObjectFixtures.noPhotoWords(pebble = false))

    @Test
    fun `the label names the tag first and the moment second`() {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE)
        val text = label(snapshot, ObjectFixtures.context(snapshot))
        assertTrue(text, text.startsWith("Tag. The last evening."))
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
                            TagObject.Draw(snapshot, width, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        if (snapshot.hasPebble) compose.awaitLitStone()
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

    private fun bothWays(snapshot: MomentObjectSnapshot): Pair<PixelMap, PixelMap> {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        draw(snapshot, { direction }, 300.dp)
        val ltr = capture()
        direction = LayoutDirection.Rtl
        compose.waitForIdle()
        return ltr to capture()
    }

    /** The columns where [hit] holds for some pixel in rows [rows] and columns [across], all in object units. */
    private fun columns(
        map: PixelMap,
        rows: ClosedFloatingPointRange<Float>,
        across: ClosedFloatingPointRange<Float> = 0f..100f,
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

    /** The lab's landscape photo: sky and water, bluer than anything else in the assembly. */
    private fun photo(c: Color) = c.blue - c.red > 0.08f

    /** Berry, the struck ink: red over green and blue, not dark. */
    private fun berry(c: Color) = c.alpha > 0.5f && c.red - c.green > 0.12f && c.red < 0.8f

    private val lone = ObjectFixtures.noPhotoWords()
    private val landscape = ObjectFixtures.photo(Photo.LANDSCAPE)

    @Test
    fun `the print leans left and the tag right - and read right to left, the assembly is its mirror`() {
        val (ltr, rtl) = bothWays(landscape)
        val unit = ltr.width / 100f
        // The print's rows only (the tag begins lower): its left edge is 6u in, or its right edge 94u.
        val rows = 12f..30f
        val first = columns(ltr, rows, hit = ::photo).first() / unit
        val last = columns(rtl, rows, hit = ::photo).last() / unit
        // The photo lies in the print's 2.4u border: 8.4u from the left, or 91.6u (the same from the right).
        assertTrue("the photo starts near 8.4u read left to right ($first)", first in 7f..10f)
        assertTrue("and ends near 91.6u read right to left ($last)", last in 90f..93f)
    }

    @Test
    fun `the stone is not mirrored - the same pixels either way round`() {
        val (ltr, rtl) = bothWays(lone)
        val unit = ltr.width / 100f
        // The lone tag's stone lies 20 to 64 tag units under the tag's top (22u); rows below the eyelet, above the words.
        var moved = 0
        for (y in (50f * unit).toInt() until (84f * unit).toInt()) {
            for (x in (30f * unit).toInt() until (70f * unit).toInt()) if (ltr[x, y] != rtl[x, y]) moved++
        }
        assertEquals("pixels of the stone that move", 0, moved)
    }

    @Test
    fun `the words follow the layout - the date stamp starts at the left read left to right and ends at the right read right to left`() {
        val (ltr, rtl) = bothWays(lone)
        val unit = ltr.width / 100f
        // The stamp lies under the stone, 68u into the tag (22u): 90u to 101u, a little askew.
        val rows = 90.5f..100f
        val first = columns(ltr, rows, hit = ::berry).first() / unit
        val last = columns(rtl, rows, hit = ::berry).last() / unit
        assertTrue("starts at the leading padding, 8.5u ($first)", first in 6.5f..11f)
        assertTrue("ends at the leading padding, 100 - 8.5u ($last)", last in 89f..93.5f)
    }

    /** [snapshot] drawn as a pebble, then as the moment before it was one. */
    private fun sealedAndBare(snapshot: MomentObjectSnapshot): Pair<PixelMap, PixelMap> {
        var current by mutableStateOf(snapshot)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            TagObject.Draw(current, 300.dp, ObjectFixtures.context(current), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        if (snapshot.hasPebble) compose.awaitLitStone()
        val with = capture()
        current = snapshot.copy(pebbleId = null)
        compose.waitForIdle()
        return with to capture()
    }

    @Test
    fun `a moment before it is a pebble has no stone and the same room - only the stone's place changes`() {
        val (with, without) = sealedAndBare(lone)
        assertEquals(with.width, without.width)
        assertEquals(with.height, without.height)
        val unit = with.width / 100f
        var inside = 0
        var outside = 0
        // The date stamp's wear is the moment's (its seed is the pebble's, else the moment's): leave the words out.
        for (y in 0 until (88f * unit).toInt()) {
            for (x in 0 until with.width) {
                if (with[x, y] == without[x, y]) continue
                val u = x / unit
                val v = y / unit
                // The stone, its shadow, and the stone's lit rim: 44 wide, centred, 42u down, its shadow falling right and below.
                if (u in 24f..88f && v in 38f..92f) inside++ else outside++
            }
        }
        assertEquals("pixels that change outside the stone's place", 0, outside)
        assertTrue("the stone is gone from its place ($inside)", inside > 1000)
    }

    @Test
    fun `the longest title keeps to the tag - nothing dark is written below the text block's foot`() {
        val map = render(ObjectFixtures.longest(null))
        val unit = map.width / 100f
        // The text block ends 6.8u above the tag's foot (179u): the last 5u of the card carry no written ink.
        val foot = columns(map, 174f..178f, 4f..96f) { c -> c.alpha > 0.5f && c.red < 0.35f && c.green < 0.35f && c.blue < 0.35f }
        assertEquals("written ink in the card's foot (${foot.firstOrNull()?.div(unit)}u)", emptyList<Int>(), foot)
    }

    // ---- Two-line people squeeze the title, never the other way round ----

    private val longSouls =
        listOf(ObjectSoul("s-1", "Alexandre"), ObjectSoul("s-2", "Marguerite"), ObjectSoul("s-3", "Clémence"))

    private fun crowded(
        title: String,
        note: Boolean,
        photo: Photo?,
    ): MomentObjectSnapshot {
        val base = if (photo == null) ObjectFixtures.noPhotoWords() else ObjectFixtures.photo(photo)
        return base.copy(
            name = title,
            excerpt = if (note) base.excerpt ?: ObjectFixtures.noPhotoWords().excerpt else null,
            souls = longSouls,
        )
    }

    private fun dark(c: Color) = c.alpha > 0.5f && c.red < 0.38f && c.green < 0.38f && c.blue < 0.38f

    /**
     * [snapshot] drawn: it does not throw, and on the lone tag (upright, so its rows are known) nothing written lies under the
     * text block's foot or in the emotion's band, and the title, the people and the note are all there (dark rows in each of
     * their bands, in order). The people never give way: whatever the title, they keep both lines.
     */
    private fun assertTextKeepsToItself(snapshot: MomentObjectSnapshot) {
        val map = render(snapshot)
        if (snapshot.hasPhoto) {
            assertTrue("something is written", columns(map, 60f..110f, hit = ::dark).isNotEmpty())
            return
        }
        val tagTop = 22f
        val textBottom = tagTop + 157f - 6.8f
        assertEquals("written ink under the text block", emptyList<Int>(), columns(map, textBottom..(tagTop + 156f), 4f..96f, ::dark))
        val titled = snapshot.emotion != null
        if (titled) {
            val band = (textBottom - 5.4f)..(textBottom - 0.2f)
            assertEquals("written ink over the emotion", emptyList<Int>(), columns(map, band, 4f..96f, ::dark))
        }
        // Rows of dark ink, by block: the title starts 87u down the tag at the latest, the note is last.
        val rows = darkRows(map, (tagTop + 80f)..(textBottom - 5f))
        assertTrue("the title, the people and the note are written (bands: $rows)", rows.size >= if (snapshot.excerpt != null) 3 else 2)
    }

    /** The bands of rows holding dark ink, in tag units, between [range]. */
    private fun darkRows(
        map: PixelMap,
        range: ClosedFloatingPointRange<Float>,
    ): List<Pair<Float, Float>> {
        val unit = map.width / 100f
        val bands = mutableListOf<Pair<Float, Float>>()
        for (y in (range.start * unit).toInt() until (range.endInclusive * unit).toInt().coerceAtMost(map.height)) {
            val hit = (0 until map.width).any { dark(map[it, y]) }
            val at = y / unit
            val last = bands.lastOrNull()
            if (hit) {
                if (last != null && at - last.second <= 0.6f) bands[bands.size - 1] = last.first to at else bands.add(at to at)
            }
        }
        return bands
    }

    @Test
    fun `two-line people, a short title, a note, lone`() = assertTextKeepsToItself(crowded("Said no to the extra project", true, null))

    @Test
    fun `two-line people, a long title, a note, lone`() =
        assertTextKeepsToItself(crowded("Dinner at the old harbour with everyone", true, null))

    @Test
    fun `two-line people, a long title, a note, with a landscape photo`() =
        assertTextKeepsToItself(crowded("Dinner at the old harbour with everyone", true, Photo.LANDSCAPE))

    @Test
    fun `two-line people, a long title, no note, lone`() =
        assertTextKeepsToItself(crowded("Dinner at the old harbour with everyone", false, null))

    @Test
    fun `two-line people, a one word title, a note, lone`() = assertTextKeepsToItself(crowded("Joy", true, null))

    @Test
    fun `two-line people, a one word title, no note, with a portrait photo`() =
        assertTextKeepsToItself(crowded("Joy", false, Photo.PORTRAIT))

    @Test
    fun `two-line people, a long french title, a note, lone`() = assertTextKeepsToItself(crowded(FRENCH, true, null))

    @Test
    fun `two-line people, a long french title, a note, with a square photo`() = assertTextKeepsToItself(crowded(FRENCH, true, Photo.SQUARE))

    @Test
    fun `a title in another script keeps the note in place, or wraps and leaves the emotion alone`() {
        val maps = compose.renderScripts(TagObject, lone)
        val lines = maps.map { it.textBands(rows = 104f..176f, across = 3f..95f) }
        val control = lines.first()
        assertEquals("the control has a title, two lines of note and the emotion", 4, control.size)
        for ((case, bands) in SCRIPT_CASES.zip(lines)) {
            val emotion = bands.last()
            val note = bands[bands.size - 2]
            assertTrue("${case.name}: the note ends clear of the emotion ($note, $emotion)", note.endInclusive < emotion.start - 0.5f)
            // A title that fits on one line leaves the note where a Latin one does; a longer one wraps (as any would).
            if (bands.size == control.size) assertEquals("${case.name}: the note stays", control[1].start, bands[1].start, 0.8f)
        }
    }

    @Test
    fun `a long Latin title on a tag with people and no note leaves a gap before the people`() {
        val base = ObjectFixtures.words(1, ObjectFixtures.LONG_TITLE, null, souls = 3)
        val map = compose.renderOne(TagObject, base)
        val bands = map.textBands(rows = 104f..176f, across = 3f..95f)
        assertEquals("three title lines, the people and the emotion", 5, bands.size)
        val people = bands[3]
        val thirdLine = bands[2]
        assertTrue("the people start below the title's third line ($thirdLine, $people)", people.start > thirdLine.endInclusive + 3f)
    }

    @Test
    fun `a date in Arabic or Burmese digits leaves the title, the people, the note and the emotion where English puts them`() {
        val base = ObjectFixtures.words(1, "Sunday rehearsal", ObjectFixtures.NOTE, souls = 3)
        // The first band is the date's own box, tilted and as wide as its digits: only what is under it is compared.
        val lines = compose.renderLocales(TagObject, base).map { it.textBands(rows = 86f..176f, across = 3f..95f).drop(1) }
        val control = lines.first()
        assertEquals("the English control: the title, the people, two lines of note and the emotion", 5, control.size)
        for ((tag, bands) in DATE_LOCALES.zip(lines)) {
            assertEquals("$tag: the same lines ($bands)", control.size, bands.size)
            for ((line, band) in bands.withIndex()) {
                assertEquals("$tag: line $line starts where English's does", control[line].start, band.start, 0.6f)
                assertEquals("$tag: line $line ends where English's does", control[line].endInclusive, band.endInclusive, 0.6f)
            }
        }
    }

    private companion object {
        const val FRENCH = "Le dîner chez les voisins au bord du port avec tout le monde et les enfants"
    }
}
