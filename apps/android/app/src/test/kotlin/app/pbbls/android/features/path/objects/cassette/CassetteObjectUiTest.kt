package app.pbbls.android.features.path.objects.cassette

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.compositeOver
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
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.CassettePalette
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.ui.render.stone.BLANK_STONE_PALETTE
import app.pbbls.android.features.path.objects.DATE_LOCALES
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.features.path.objects.assertObjectStable
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.renderLocales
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

/**
 * `cassette` drawn through the contract: Review Focus 4 for every fixture the boards show and the hard ones (three long
 * first names, a very long title, an emoji title, no title), what is pinned left to right and what follows the reader, and
 * the band's ink on every emotion palette. A guard, not a proof of HWUI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CassetteObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun label(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
    ): String =
        ObjectSpeech.label(
            modelName = resources.getString(CassetteObject.spec.displayName),
            snapshot = snapshot,
            soulNames = context.soulsById.mapValues { it.value.name },
            soulOrder = context.soulOrder,
            resources = resources,
            locale = Locale.getDefault(),
            carries = false,
            namedInFull = CassetteLayout.NAMED_IN_FULL,
        )

    private fun stable(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext = ObjectFixtures.context(snapshot),
    ) = compose.assertObjectStable(CassetteObject, snapshot, expectsLabel = label(snapshot, context), context = context)

    private val rehearsal = ObjectFixtures.voice(7, "Sunday rehearsal", souls = 3, positiveness = 1, emotion = "joyful", glyphFrom = FOREST)

    /** Three souls whose first names are each longer than the band: the line cannot name them side by side. */
    private val longNames: MomentObjectSnapshot =
        rehearsal.copy(
            souls =
                listOf("Maximiliana-Bartholomea", "Konstantinopolitanos", "Wolfeschlegelsteinhausenbergerdorff").mapIndexed { i, name ->
                    rehearsal.souls[i].copy(name = name)
                },
        )

    @Test
    fun sameBoundsAtFontScaleTwoAndRtl() = stable(ObjectFixtures.noPhotoVoice())

    @Test
    fun `a title, three people and a joyful pebble are stable`() = stable(rehearsal)

    @Test
    fun `eight people are stable`() = stable(ObjectFixtures.voice(2, "The whole choir at once", souls = 8, emotion = "peaceful"))

    @Test
    fun `a moment with no title is stable and reads its emotion once`() {
        val snapshot = ObjectFixtures.voice(3, null, souls = 8)
        stable(snapshot)
        val text = label(snapshot, ObjectFixtures.context(snapshot))
        assertTrue(text, text.startsWith("Cassette. Sadness."))
    }

    @Test
    fun `a cassette before it is a pebble is stable`() = stable(ObjectFixtures.noPhotoVoice(pebble = false))

    @Test
    fun `three long first names are stable`() {
        val context = ObjectFixtures.context(longNames).copy(soulsById = emptyMap())
        stable(longNames, context)
    }

    @Test
    fun `a very long title is stable`() =
        stable(ObjectFixtures.voice(8, ObjectFixtures.LONG_TITLE, souls = 8, positiveness = 1, emotion = "joyful"))

    @Test
    fun `an emoji title is stable`() = stable(ObjectFixtures.voice(9, "🎉🎉🎉", souls = 2, positiveness = 1, emotion = "joyful"))

    @Test
    fun `a pebble with no glyph is stable`() =
        stable(ObjectFixtures.voice(4, "Bruno snoring", souls = 1, emotion = "peaceful", glyphFrom = null))

    @Test
    fun `a hebrew title is stable`() = stable(ObjectFixtures.voice(5, "חזרה של יום ראשון", souls = 3, positiveness = 1, emotion = "joyful"))

    @Test
    fun `the label reads the title, the date and the people, and carries no excerpt`() {
        val text = label(rehearsal, ObjectFixtures.context(rehearsal))
        assertTrue(text, text.startsWith("Cassette. Sunday rehearsal."))
    }

    // ---- Pixels ----

    private fun draw(
        snapshot: MomentObjectSnapshot,
        direction: () -> LayoutDirection,
        width: Dp = 300.dp,
        context: MomentObjectContext = ObjectFixtures.context(snapshot),
    ) {
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction()) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) { CassetteObject.Draw(snapshot, width, context, Modifier) }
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
        context: MomentObjectContext = ObjectFixtures.context(snapshot),
    ): PixelMap {
        draw(snapshot, { direction }, context = context)
        return capture()
    }

    /** Each of [snapshots] drawn in turn, in one composition (a rule takes one `setContent`). */
    private fun renderEach(
        snapshots: List<MomentObjectSnapshot>,
        context: (MomentObjectSnapshot) -> MomentObjectContext = { ObjectFixtures.context(it) },
    ): List<PixelMap> {
        var current by mutableStateOf(snapshots.first())
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            CassetteObject.Draw(current, 300.dp, context(current), Modifier)
                        }
                    }
                }
            }
        }
        return snapshots.map {
            current = it
            compose.waitForIdle()
            capture()
        }
    }

    private fun bothWays(snapshot: MomentObjectSnapshot): Pair<PixelMap, PixelMap> {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        draw(snapshot, { direction })
        val ltr = capture()
        direction = LayoutDirection.Rtl
        compose.waitForIdle()
        return ltr to capture()
    }

    /** Pixels that differ between [a] and [b] over [rows] × [across], both in shell units. */
    private fun differing(
        a: PixelMap,
        b: PixelMap,
        rows: ClosedFloatingPointRange<Float>,
        across: ClosedFloatingPointRange<Float>,
    ): Int {
        val unit = a.width / 100f
        var count = 0
        for (y in (rows.start * unit).toInt() until (rows.endInclusive * unit).toInt()) {
            for (x in (across.start * unit).toInt() until (across.endInclusive * unit).toInt()) if (a[x, y] != b[x, y]) count++
        }
        return count
    }

    @Test
    fun `the shell, the window, the screws and the foot are pinned left to right`() {
        val (ltr, rtl) = bothWays(rehearsal)
        // Everything below the writing's rows: the window and the stamp column (4 to 52u of the label), the band's edge, the foot.
        assertEquals("the window, in the label's middle rows", 0, differing(ltr, rtl, 22f..32f, 25f..75f))
        assertEquals("the foot and its holes", 0, differing(ltr, rtl, 49f..63.3f, 0f..100f))
        assertEquals("the screws at the top", 0, differing(ltr, rtl, 0f..8f, 0f..12f))
        assertEquals("the screws at the top, trailing", 0, differing(ltr, rtl, 0f..8f, 88f..100f))
    }

    /** Columns holding a pixel where [hit] is true, across rows [rows] and columns [across], in shell units. */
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

    private fun dark(c: Color) = c.red < 0.35f && c.green < 0.35f && c.blue < 0.4f

    @Test
    fun `the title and the date follow the reader and the side letter does not`() {
        val (ltr, rtl) = bothWays(rehearsal)
        val unit = ltr.width / 100f
        // The date row (its ink lies between 18 and 21u, under the title's): left to right it ends at the trailing edge of the writing, right to left it starts at the leading.
        val dateLtr = columns(ltr, 16f..21f, 10f..94f, ::dark)
        val dateRtl = columns(rtl, 16f..21f, 10f..94f, ::dark)
        assertTrue("left to right the date ends on the right (${dateLtr.last() / unit}u)", dateLtr.last() > 80f * unit)
        assertTrue("right to left the date starts on the left (${dateRtl.first() / unit}u)", dateRtl.first() < 25f * unit)
        // The "A" stays at the left in both.
        val sideLtr = columns(ltr, 6.5f..13f, 9f..16f, ::dark)
        val sideRtl = columns(rtl, 6.5f..13f, 9f..16f, ::dark)
        assertEquals("the side letter's ink is the same", sideLtr, sideRtl)
    }

    /** Dark pixels (the date's ink, the glass) inside [rows] × [across], in shell units. */
    private fun inked(
        map: PixelMap,
        rows: ClosedFloatingPointRange<Float>,
        across: ClosedFloatingPointRange<Float>,
    ): Int {
        val unit = map.width / 100f
        var count = 0
        for (y in (rows.start * unit).toInt() until (rows.endInclusive * unit).toInt()) {
            for (x in (across.start * unit).toInt() until (across.endInclusive * unit).toInt()) if (dark(map[x, y])) count++
        }
        return count
    }

    /** The lowest row, in shell units, holding the date's ink right of the window. */
    private fun lowest(map: PixelMap): Float {
        val unit = map.width / 100f
        var row = 0
        for (y in (17f * unit).toInt() until (36f * unit).toInt()) {
            for (x in (76f * unit).toInt() until (90f * unit).toInt()) if (dark(map[x, y])) row = y
        }
        return row / unit
    }

    /** The row, in shell units, of the title's printed rule (its grey, over the paper) right of any title. */
    private fun ruleRow(map: PixelMap): Float {
        val unit = map.width / 100f
        var best = 0
        var bestLum = 1f
        for (y in (10f * unit).toInt() until (19f * unit).toInt()) {
            val l = luminance(map[(86f * unit).toInt(), y])
            if (l < bestLum) {
                bestLum = l
                best = y
            }
        }
        return best / unit
    }

    @Test
    fun `a title in another script leaves the date above the window`() {
        val titles =
            mapOf(
                "arabic" to "جلسة يوم الأحد",
                "hebrew" to "חזרה של יום ראשון",
                "japanese" to "日曜日のリハーサル",
                "thai" to "ซ้อมวันอาทิตย์",
                "latin" to "Sunday rehearsal",
            )
        val snapshots = titles.values.map { ObjectFixtures.voice(5, it, souls = 3, positiveness = 1, emotion = "joyful") }
        val maps = renderEach(snapshots)
        val latinDate = lowest(maps.last())
        val latinRule = ruleRow(maps.last())
        for ((name, map) in titles.keys.zip(maps)) {
            // The date sits right of the window's glass (28 to 72u), between the rule and the window's top (21.2u).
            assertTrue(
                "$name: the date is inked above the window (${inked(map, 17f..21.2f, 76f..90f)})",
                inked(map, 17f..21.2f, 76f..90f) > 20,
            )
            assertEquals("$name: nothing of it falls beside the window", 0, inked(map, 21.2f..36f, 76f..90f))
            assertEquals("$name: the date stays where the Latin title's puts it", latinDate, lowest(map), 0.1f)
            assertEquals("$name: the rule stays near where the Latin title's puts it", latinRule, ruleRow(map), 0.6f)
        }
    }

    @Test
    fun `a long Latin title shrinks, and the rule and the date rise with it`() {
        val short = ObjectFixtures.voice(5, "Sunday rehearsal", souls = 3, positiveness = 1, emotion = "joyful")
        val long = short.copy(name = ObjectFixtures.LONG_TITLE)
        val (a, b) = renderEach(listOf(short, long))
        assertTrue("the rule rises (${ruleRow(b)} under ${ruleRow(a)})", ruleRow(b) < ruleRow(a) - 0.3f)
        assertTrue("and the date with it (${lowest(b)} under ${lowest(a)})", lowest(b) < lowest(a) - 0.3f)
    }

    /** Dark pixels in [rows] × [across] (shell units): ink. */
    private fun ink(
        map: PixelMap,
        rows: ClosedFloatingPointRange<Float>,
        across: ClosedFloatingPointRange<Float>,
    ): Int = inked(map, rows, across)

    @Test
    fun `a title in a script with hanging marks keeps them under its rule`() {
        val map = renderEach(listOf(ObjectFixtures.voice(5, "ที่ปู่ฎู่ญ ปี้ผู้", souls = 3, positiveness = 1, emotion = "joyful"))).single()
        val rule = ruleRow(map)
        val under = ink(map, (rule + 0.5f)..(rule + 1.5f), 18f..60f)
        assertTrue("the marks hang under the rule ($under px at $rule)", under > 20)
    }

    @Test
    fun `a date in Arabic or Burmese digits stays above the window and leaves what is under it where English puts it`() {
        val base = ObjectFixtures.voice(5, "Sunday rehearsal", souls = 3)
        // The date's own ink (digits, and the marks some scripts hang under them) is above the window, which starts at 22u.
        val lines =
            compose.renderLocales(CassetteObject, base).map { map ->
                map.textBands(rows = 0f..100f, across = 3f..96f).filter {
                    it.start >=
                        22f
                }
            }
        val control = lines.first()
        assertEquals("the English control's lines under the date ($control)", 6, control.size)
        for ((tag, bands) in DATE_LOCALES.zip(lines)) {
            assertEquals("$tag: the same lines, the date apart from the window ($bands)", control.size, bands.size)
            for ((line, band) in bands.withIndex()) {
                assertEquals("$tag: line $line starts where English's does", control[line].start, band.start, 0.6f)
                assertEquals("$tag: line $line ends where English's does", control[line].endInclusive, band.endInclusive, 0.6f)
            }
        }
    }

    // ---- The band ----

    /** The emotions the fixture week has a pebble palette for. */
    private val emotions = listOf("proud", "joyful", "angry", "peaceful", "scared", "sad")

    private fun luminance(c: Color) = CassetteLayout.luminance(c.red, c.green, c.blue)

    /** The seven category palettes as the database carries them (the fixture week has no emotion for shame, which is grey). */
    private val palettes: Map<String, EmotionPalette> =
        listOf(
            "fear" to listOf("#7B5E99FF", "#AE91CCFF", "#F2EFF5FF", "#7B5E991A", "#56426BFF", "#19131FFF"),
            "sadness" to listOf("#59658AFF", "#8C98BDFF", "#EEF0F3FF", "#59658A1A", "#3E4761FF", "#12141CFF"),
            "pride" to listOf("#A9478AFF", "#EA91CEFF", "#F6EDF3FF", "#A9478A1A", "#763261FF", "#220E1CFF"),
            "joy" to listOf("#A15C08FF", "#CF8C39FF", "#FAF6EAFF", "#A15C081A", "#714006FF", "#201202FF"),
            "peace" to listOf("#487C5AFF", "#80BF96FF", "#EDF2EEFF", "#487C5A1A", "#32573FFF", "#0E1912FF"),
            "anger" to listOf("#8E4242FF", "#C17575FF", "#F4ECECFF", "#8E42421A", "#632E2EFF", "#1C0D0DFF"),
            "shame" to listOf("#868686FF", "#B9B9B9FF", "#F3F3F3FF", "#8686861A", "#5E5E5EFF", "#1B1B1BFF"),
        ).associate { (name, hex) ->
            name to checkNotNull(EmotionPalette.fromHex(hex[0], hex[1], hex[2], hex[3], hex[5], hex[4]))
        }

    @Test
    fun `on every category palette the band's ink contrasts at least 4_5 with the band`() {
        assertEquals(7, palettes.size)
        for ((name, palette) in palettes) {
            val band = band(palette)
            val ink =
                if (CassetteLayout.bandTakesDarkInk(
                        luminance(band),
                    )
                ) {
                    CassetteLayout.DARK_INK_LUMINANCE
                } else {
                    CassetteLayout.LIGHT_INK_LUMINANCE
                }
            val ratio = CassetteLayout.contrast(luminance(band), ink)
            assertTrue("$name: contrast $ratio", ratio >= 4.5f)
        }
    }

    /** The band as it is printed: the palette's shaded at 94 % over the label's foot paper, under the sheen's top. */
    private fun band(palette: EmotionPalette): Color = palette.shaded.copy(alpha = 0.94f).compositeOver(CassettePalette.PAPER_FOOT)

    @Test
    fun `the band is the pebble's colour and its names print in the ink picked for it, on every palette`() {
        val snapshots = emotions.map { ObjectFixtures.voice(10, "Band", souls = 3, emotion = it) }
        val maps = renderEach(snapshots)
        for ((snapshot, map) in snapshots.zip(maps)) {
            val slug = checkNotNull(snapshot.emotion).slug
            val palette = checkNotNull(ObjectFixtures.context(snapshot).palette)
            val unit = map.width / 100f
            // A pixel of the band clear of the names: its trailing end.
            val sample = map[(90f * unit).toInt(), (45f * unit).toInt()]
            val expected = band(palette)
            assertTrue("$slug: band $sample is not near $expected", near(sample, expected, 0.12f))
            // The names' ink is the extreme of the band's rows, inside the band, on the picked side.
            val wantsDark = CassetteLayout.bandTakesDarkInk(luminance(expected))
            var extreme = luminance(sample)
            for (y in (42.2f * unit).toInt() until (45f * unit).toInt()) {
                for (x in (10f * unit).toInt() until (50f * unit).toInt()) {
                    val l = luminance(map[x, y])
                    extreme = if (wantsDark) minOf(extreme, l) else maxOf(extreme, l)
                }
            }
            if (wantsDark) {
                assertTrue("$slug: dark names on a pale band ($extreme)", extreme < luminance(sample) - 0.1f)
            } else {
                assertTrue("$slug: light names on a dark band ($extreme)", extreme > luminance(sample) + 0.3f)
            }
        }
    }

    @Test
    fun `an unsealed moment's band is the blank stone's grey, and its ink is the one picked for it`() {
        val bare = rehearsal.copy(pebbleId = null)
        val context = ObjectFixtures.context(bare)
        assertEquals("a moment with no pebble has no palette", null, context.palette)
        val map = renderEach(listOf(bare)) { context }.single()
        val unit = map.width / 100f
        val shaded = BLANK_STONE_PALETTE.shaded
        val expected = shaded.copy(alpha = 0.94f).compositeOver(CassettePalette.PAPER_FOOT)
        val sample = map[(90f * unit).toInt(), (45f * unit).toInt()]
        assertTrue("the band $sample is not near the blank stone's $expected", near(sample, expected, 0.12f))
        assertTrue("it is grey ($sample)", kotlin.math.abs(sample.red - sample.blue) < 0.05f)
        val wantsDark = CassetteLayout.bandTakesDarkInk(luminance(expected))
        var extreme = luminance(sample)
        for (y in (42.2f * unit).toInt() until (45f * unit).toInt()) {
            for (x in (10f * unit).toInt() until (50f * unit).toInt()) {
                val l = luminance(map[x, y])
                extreme = if (wantsDark) minOf(extreme, l) else maxOf(extreme, l)
            }
        }
        if (wantsDark) {
            assertTrue("dark names on the grey band ($extreme)", extreme < luminance(sample) - 0.1f)
        } else {
            assertTrue("light names on the grey band ($extreme)", extreme > luminance(sample) + 0.3f)
        }
    }

    private fun near(
        a: Color,
        b: Color,
        tolerance: Float,
    ) = kotlin.math.abs(a.red - b.red) < tolerance &&
        kotlin.math.abs(a.green - b.green) < tolerance &&
        kotlin.math.abs(a.blue - b.blue) < tolerance

    @Test
    fun `an unsealed cassette draws no stamp and everything else stays where it was`() {
        val bare = rehearsal.copy(pebbleId = null)
        // The same context for both, so the band's colour and the hubs are the pebble's in each: only the pebble's mark differs.
        val context = ObjectFixtures.context(rehearsal)
        val (with, without) = renderEach(listOf(rehearsal, bare)) { context }
        assertEquals(with.width, without.width)
        assertEquals(with.height, without.height)
        val unit = with.width / 100f

        fun ink(map: PixelMap): Int {
            var count = 0
            for (y in (16f * unit).toInt() until (30f * unit).toInt()) {
                for (x in (8f * unit).toInt() until (22f * unit).toInt()) if (luminance(map[x, y]) < 0.55f) count++
            }
            return count
        }
        assertTrue("the pebble's stamp inks its column (${ink(with)})", ink(with) > 150)
        assertEquals("and nothing is inked before it is a pebble", 0, ink(without))
        // The writing, the window, the band and the foot: not a pixel moves outside the stamp's column.
        assertEquals("right of the stamp", 0, differing(with, without, 0f..63.3f, 27f..100f))
        assertEquals("above the stamp", 0, differing(with, without, 0f..16f, 0f..27f))
        assertEquals("under the label", 0, differing(with, without, 49f..63.3f, 0f..27f))
    }

    @Test
    fun `no reel moves - the object is a still`() {
        draw(rehearsal, { LayoutDirection.Ltr })
        val first = capture()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        val later = capture()
        assertEquals(0, differing(first, later, 0f..63.3f, 0f..100f))
    }

    companion object {
        private const val FOREST = "Forest walk, all of us"
    }
}
