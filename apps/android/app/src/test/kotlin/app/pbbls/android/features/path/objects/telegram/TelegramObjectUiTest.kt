package app.pbbls.android.features.path.objects.telegram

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

/**
 * `telegram` drawn through the contract: Review Focus 4 for every fixture the board shows and the hard ones (three long
 * first names, a one-letter title, a title with no note, one very long word), what mirrors (the form, its boxes, its people,
 * its strips and the postmark) and the pebble as the postmark, which an unsealed moment does not have and whose room it keeps.
 * A guard, not a proof of HWUI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TelegramObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun label(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
    ): String =
        ObjectSpeech.label(
            modelName = resources.getString(TelegramObject.spec.displayName),
            snapshot = snapshot,
            soulNames = context.soulsById.mapValues { it.value.name },
            soulOrder = context.soulOrder,
            resources = resources,
            locale = Locale.getDefault(),
            carries = true,
            namedInFull = TelegramObject.NAMED_IN_FULL,
        )

    private fun stable(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext = ObjectFixtures.context(snapshot),
    ) = compose.assertObjectStable(TelegramObject, snapshot, expectsLabel = label(snapshot, context), context = context)

    private val picnic = ObjectFixtures.words(1, "Il a dit oui", "Rendez-vous dimanche. Ça stop!", souls = 3)

    /** Three souls whose first names are each longer than the people's row: the line cannot name them side by side. */
    private val longNames: MomentObjectSnapshot =
        picnic.copy(
            souls =
                listOf("Maximiliana-Bartholomea", "Konstantinopolitanos", "Wolfeschlegelsteinhausenbergerdorff").mapIndexed { i, name ->
                    picnic.souls[i].copy(name = name)
                },
        )

    @Test
    fun sameBoundsAtFontScaleTwoAndRtl() = stable(ObjectFixtures.noPhotoWords())

    @Test
    fun `the longest title, eight people and a full note are stable`() = stable(ObjectFixtures.longest(photo = null))

    @Test
    fun `a title, a note and three people are stable`() = stable(picnic)

    @Test
    fun `a telegram before it is a pebble is stable and reads as the telegram`() = stable(ObjectFixtures.noPhotoWords(pebble = false))

    @Test
    fun `three long first names are stable`() {
        val context = ObjectFixtures.context(longNames).copy(soulsById = emptyMap())
        stable(longNames, context)
    }

    @Test
    fun `a one-letter title is stable`() = stable(ObjectFixtures.words(2, "A", "Rendez-vous dimanche.", souls = 1))

    @Test
    fun `a title with no note is stable`() = stable(ObjectFixtures.words(3, "Une nuit sans sommeil", null, souls = 2))

    @Test
    fun `one very long word is stable`() = stable(ObjectFixtures.words(4, "W".repeat(60), "Z".repeat(160), souls = 0))

    @Test
    fun `a hebrew message is stable`() {
        stable(ObjectFixtures.words(5, "לילה בלי שינה", "עדיין ער. ספרתי נשימות", souls = 2))
    }

    @Test
    fun `an arabic message is stable`() {
        stable(ObjectFixtures.words(6, "هل أنت مستيقظ", "نعم، أنا مستيقظ. عددت أنفاسي ثلاث مرات", souls = 2))
    }

    @Test
    fun `the label carries the plain title and words, never the strips or the stop`() {
        val text = label(picnic, ObjectFixtures.context(picnic))
        assertTrue(text, text.startsWith("Telegram. Il a dit oui."))
        assertTrue(text, text.endsWith("Rendez-vous dimanche. Ça stop!"))
        assertTrue(text, !text.contains("STOP") && !text.contains("DIT OUI"))
    }

    // ---- Pixels ----

    private fun draw(
        snapshot: MomentObjectSnapshot,
        direction: () -> LayoutDirection,
        width: Dp,
        context: MomentObjectContext = ObjectFixtures.context(snapshot),
    ) {
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction()) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) { TelegramObject.Draw(snapshot, width, context, Modifier) }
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

    /** The same form read left to right, then right to left, in one composition. */
    private fun bothWays(snapshot: MomentObjectSnapshot): Pair<PixelMap, PixelMap> {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        draw(snapshot, { direction }, 300.dp)
        val ltr = capture()
        direction = LayoutDirection.Rtl
        compose.waitForIdle()
        return ltr to capture()
    }

    /** [snapshot] drawn as a pebble, then as the moment before it was one, in one composition. */
    private fun sealedAndBare(
        snapshot: MomentObjectSnapshot,
        direction: LayoutDirection,
    ): Pair<PixelMap, PixelMap> {
        var current by mutableStateOf(snapshot)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            TelegramObject.Draw(current, 300.dp, ObjectFixtures.context(current), Modifier)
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

    /** Columns where [hit] holds for some pixel in rows [rows] and columns [across], both in form units. */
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

    /** The printed form's blue-grey ink. */
    private fun form(c: Color) = c.red < 0.4f && c.green < 0.5f && c.blue < 0.6f && c.blue > c.red + 0.08f

    /** The tape's black capitals and the office's entries. */
    private fun black(c: Color) = c.red < 0.3f && c.green < 0.3f && c.blue < 0.3f

    @Test
    fun `the header starts at the leading edge, read either way, and the people's row mirrors with it`() {
        val (ltr, rtl) = bothWays(picnic)
        val unit = ltr.width / 100f
        val rows = 5.5f..9f
        val left = columns(ltr, rows, 3f..97f, ::form)
        val right = columns(rtl, rows, 3f..97f, ::form)
        assertTrue("left to right it starts at the left (${left.first() / unit}u)", left.first() < 10f * unit)
        assertTrue("left to right it stops well short of the right (${left.last() / unit}u)", left.last() < 70f * unit)
        assertTrue("right to left it ends at the right (${right.last() / unit}u)", right.last() > 90f * unit)
        assertTrue("right to left it starts well short of the left (${right.first() / unit}u)", right.first() > 30f * unit)
    }

    /** The pixels inside the postmark's room, [across] units, that are inked: the paper is light, the postmark's ink is not. */
    private fun ink(
        map: PixelMap,
        across: ClosedFloatingPointRange<Float>,
    ): Int {
        val unit = map.width / 100f
        var count = 0
        for (y in (47f * unit).toInt() until (70f * unit).toInt()) {
            for (x in (across.start * unit).toInt() until (across.endInclusive * unit).toInt()) {
                val c = map[x, y]
                if ((c.red + c.green + c.blue) / 3f < 0.62f) count++
            }
        }
        return count
    }

    @Test
    fun `the postmark trails the form - on the right read left to right, and a form that is not a pebble draws none`() {
        val (with, without) = sealedAndBare(picnic, LayoutDirection.Ltr)
        assertEquals("nothing changes on the left", 0, differing(with, without, 0, with.width / 2))
        assertTrue("the stamp is inked on the right (${ink(with, 74f..96f)})", ink(with, 74f..96f) > 200)
        assertEquals("and nothing is inked before it is a pebble", 0, ink(without, 74f..96f))
    }

    @Test
    fun `the postmark trails the form - on the left read right to left, and a form that is not a pebble draws none`() {
        val (with, without) = sealedAndBare(picnic, LayoutDirection.Rtl)
        assertEquals("nothing changes on the right", 0, differing(with, without, with.width / 2, with.width))
        assertTrue("the stamp is inked on the left (${ink(with, 4f..26f)})", ink(with, 4f..26f) > 200)
        assertEquals("and nothing is inked before it is a pebble", 0, ink(without, 4f..26f))
    }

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
    fun `no strip ink passes the form's inner rule, in the longest message, read either way`() {
        val (ltr, rtl) = bothWays(ObjectFixtures.longest(photo = null))
        for ((direction, map) in listOf(LayoutDirection.Ltr to ltr, LayoutDirection.Rtl to rtl)) {
            // The inner rule is at 1.8u; the tape's capitals stay inside the 4.2u margin and the 1.2u body margin.
            val sides = columns(map, 33f..45f, 0f..5.4f, ::black) + columns(map, 33f..45f, 94.6f..100f, ::black)
            assertEquals("ink in the margins, $direction", emptyList<Int>(), sides)
        }
    }

    /**
     * The ink of the strips, as drawn, stays on its tape: strip 1 and 2 may take 84u from the form's inner margin (4.2u + 1.2u),
     * 3 and 4 58u, less the tape's padding (1.8u) each side, plus a strip's hand (a shift of 0.6u and a tilt of 0.5u at most).
     */
    private fun assertInkStaysOnItsTape(snapshot: MomentObjectSnapshot) {
        val (ltr, rtl) = bothWays(snapshot)
        val side = 5.4f
        val slack = 1.1f
        val pad = 1.8f
        for ((direction, map) in listOf(LayoutDirection.Ltr to ltr, LayoutDirection.Rtl to rtl)) {
            // Strips 1 and 2 (rows 33 to 46u), strips 3 and 4 (rows 46 to 62u, clear of the postmark's disc).
            val wide = columns(map, 33f..46f, 3f..97f, ::black)
            val short = columns(map, 47f..62f, if (direction == LayoutDirection.Ltr) 3f..72f else 28f..97f, ::black)
            val unit = map.width / 100f
            val (wideFrom, wideTo) = (side + pad - slack) to (side + 84f - pad + slack)
            val (shortFrom, shortTo) = (side + pad - slack) to (side + 58f - pad + slack)

            fun span(
                cols: List<Int>,
                from: Float,
                to: Float,
                name: String,
            ) {
                assertTrue("$direction $name has text", cols.isNotEmpty())
                val lo = if (direction == LayoutDirection.Ltr) from else 100f - to
                val hi = if (direction == LayoutDirection.Ltr) to else 100f - from
                assertTrue("$direction $name starts at ${cols.first() / unit}u, its tape allows ${lo}u", cols.first() >= lo * unit)
                assertTrue("$direction $name ends at ${cols.last() / unit}u, its tape allows ${hi}u", cols.last() <= hi * unit)
            }
            span(wide, wideFrom, wideTo, "strips 1 and 2")
            span(short, shortFrom, shortTo, "strips 3 and 4")
        }
    }

    @Test
    fun `the longest message stays on its tapes, read either way`() = assertInkStaysOnItsTape(ObjectFixtures.longest(photo = null))

    @Test
    fun `one very long word stays on its tapes, read either way`() =
        assertInkStaysOnItsTape(ObjectFixtures.words(4, null, "Z".repeat(160), souls = 0))

    @Test
    fun `a second telegram of the same message does not measure it again`() {
        TelegramLayout.forgetStrips()
        var shown by mutableStateOf(true)
        var cuts = -1
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null) {
                    PebblesTheme {
                        if (shown) {
                            Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                                TelegramObject.Draw(picnic, 300.dp, ObjectFixtures.context(picnic), Modifier)
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        cuts = TelegramLayout.cutCount
        assertTrue("the first telegram was cut", TelegramLayout.memoCount == 1)
        // Out of view, then back: the text is not measured again.
        shown = false
        compose.waitForIdle()
        shown = true
        compose.waitForIdle()
        assertEquals("a telegram coming back into view measures nothing", cuts, TelegramLayout.cutCount)
        assertEquals(1, TelegramLayout.memoCount)
    }

    @Test
    fun `an unsealed telegram keeps the postmark's room and its message where it was`() {
        val (sealed, bare) = sealedAndBare(picnic, LayoutDirection.Ltr)
        // The header, the grid, the addressee and the strips above the postmark's disc do not move.
        val rows = (45f * sealed.width / 100f).toInt()
        var moved = 0
        for (y in 0 until rows) for (x in 0 until sealed.width) if (sealed[x, y] != bare[x, y]) moved++
        assertEquals("pixels above the postmark that move", 0, moved)
    }

    @Test
    fun `a title and names in another script keep the strips in place`() {
        val maps = compose.renderScripts(TelegramObject, ObjectFixtures.words(1, "x", "Rendez-vous dimanche. Ça stop!", souls = 3))
        // The strips under the addressee's rule, left of the postmark: the first two lines of tape.
        val lines = maps.map { it.textBands(rows = 31f..46f, across = 6f..62f) }
        val control = lines.first()
        assertEquals("the control has two strips", 2, control.size)
        for ((case, bands) in SCRIPT_CASES.zip(lines)) {
            assertEquals("${case.name}: two strips", 2, bands.size)
            assertEquals("${case.name}: the first strip", control[0].start, bands[0].start, 0.8f)
            assertEquals("${case.name}: the second strip", control[1].start, bands[1].start, 0.8f)
        }
    }

    @Test
    fun `a date in Arabic or Burmese digits keeps the grid's height and what is under it`() {
        val base = ObjectFixtures.words(1, "Rendez-vous dimanche", ObjectFixtures.NOTE, souls = 3)
        val lines = compose.renderLocales(TelegramObject, base).map { it.textBands(rows = 0f..100f, across = 3f..96f) }
        val control = lines.first()
        assertEquals("the English control's lines ($control)", 9, control.size)
        for ((tag, bands) in DATE_LOCALES.zip(lines)) {
            assertEquals("$tag: the same lines ($bands)", control.size, bands.size)
            // The grid's boxes hold the digits (the first lines); the rule under them and everything after it sit where English's do.
            for (line in 3 until bands.size) {
                assertEquals("$tag: line $line starts where English's does", control[line].start, bands[line].start, 0.6f)
                assertEquals("$tag: line $line ends where English's does", control[line].endInclusive, bands[line].endInclusive, 0.6f)
            }
        }
    }
}
