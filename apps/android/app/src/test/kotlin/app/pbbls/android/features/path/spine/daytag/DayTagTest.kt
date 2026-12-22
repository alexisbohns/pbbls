package app.pbbls.android.features.path.spine.daytag

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.DayTagType
import app.pbbls.android.features.path.objects.forms.ObjectInsets
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.spine.DayLine
import app.pbbls.android.features.path.spine.logic.SpineDay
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
import java.time.LocalDate
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private const val HOST = "host"
private const val COLUMN = "column"

/** The side pads of the tags that set their letters apart, in ems of the face. */
private val PADS = mapOf(DayTagStyle.EMBOSSED to 0.8f, DayTagStyle.TYPED to 0.95f)

/** A Monday, and the longest French weekday with two digits. */
private val MONDAY: LocalDate = LocalDate.of(2026, 12, 14)
private val LONGEST: LocalDate = LocalDate.of(2026, 12, 30)

/** The day tags as drawn on the day line (#1813, iOS `DayTag`). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w393dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayTagTest {
    @get:Rule
    val compose = createComposeRule()

    private var style by mutableStateOf(DayTagStyle.EMBOSSED)
    private var fontScale by mutableStateOf(1f)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var draws = 0

    private fun showTag(date: LocalDate = MONDAY) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(base.density, fontScale),
                LocalLayoutDirection provides direction,
            ) {
                PebblesTheme {
                    PebblesTestHarness {
                        Box(
                            Modifier
                                .testTag(HOST)
                                .width(320.dp)
                                .background(Color.White)
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            // A tag remembers its measured letters: one per direction, so right to left is measured anew.
                            key(direction) { DayTag(date, style, onDraw = { draws++ }) }
                        }
                    }
                }
            }
        }
    }

    private fun bounds(): DpRect = compose.onNodeWithTag(DAY_TAG_TEST_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun image(): ImageBitmap {
        compose.waitForIdle()
        return compose.onNodeWithTag(HOST).captureToImage()
    }

    @Test
    fun `grains by material`() {
        assertEquals(setOf(ObjectGrain.PLASTIC), DayTagGrains.of(DayTagStyle.EMBOSSED))
        assertEquals(setOf(ObjectGrain.PAPER), DayTagGrains.of(DayTagStyle.TYPED))
        assertEquals(setOf(ObjectGrain.PAPER), DayTagGrains.of(DayTagStyle.CORNERS))
        assertEquals(setOf(ObjectGrain.FIBRE), DayTagGrains.of(DayTagStyle.MASKING))
    }

    @Test
    fun `the tag is silent, the line speaks`() {
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness {
                    DayLine(SpineDay(MONDAY, 0, emptyList(), still = false, isToday = false), first = true, last = false, dayTag = style)
                }
            }
        }
        for (each in DayTagStyle.entries) {
            style = each
            compose.waitForIdle()
            compose
                .onNodeWithTag(DAY_TAG_TEST_TAG, useUnmergedTree = true)
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Heading))
            compose.onAllNodes(hasContentDescription("Monday, December 14"), useUnmergedTree = true).assertCountEquals(1)
            val words = DayTagWords.words(each, MONDAY, Locale.US)
            compose.onAllNodesWithText(words, useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test
    fun `a tag stands askew by its day, and straight at a large font scale`() {
        val marks = DayTagMarks.of(MONDAY)
        assertEquals(marks.tilt(1.6).toFloat(), dayTagRotation(MONDAY, DayTagStyle.EMBOSSED, 1f))
        assertEquals(marks.tilt(1.2).toFloat(), dayTagRotation(MONDAY, DayTagStyle.TYPED, 1f))
        assertEquals(marks.tilt(2.0).toFloat(), dayTagRotation(MONDAY, DayTagStyle.MASKING, 1f))
        assertEquals(0f, dayTagRotation(MONDAY, DayTagStyle.CORNERS, 1f))
        for (each in DayTagStyle.entries) assertEquals(0f, dayTagRotation(MONDAY, each, 2f))
    }

    @Test
    fun `room covers the turn`() {
        val straight = DayTagRoom.room(100f, 20f, 0f, emptyList())
        assertTrue(with(straight) { listOf(top, leading, bottom, trailing).all { it <= 1f } })
        val turned: ObjectInsets = DayTagRoom.room(100f, 20f, -2f, emptyList())
        val rise = (100 * sin(2 * PI / 180) / 2).toFloat()
        assertTrue("${turned.top}", turned.top >= rise && turned.bottom >= rise)
    }

    @Test
    fun `nothing runs at rest`() {
        compose.mainClock.autoAdvance = false
        showTag()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag(HOST).captureToImage()
        val drawn = draws
        assertTrue("the tag was drawn", drawn > 0)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(HOST).captureToImage()
        assertEquals(drawn, draws)
    }

    @Test
    fun `a tag is sized in one place and grows to its ceiling`() {
        showTag()
        compose.waitForIdle()
        val one = bounds()
        // 16 sp Space Mono in its pads: about 34 dp high (iOS), not scaled twice.
        assertEquals(34f, one.height.value, 3f)
        fontScale = 2f
        compose.waitForIdle()
        val two = bounds()
        fontScale = 3f
        compose.waitForIdle()
        assertTrue(two.width > one.width)
        assertEquals(two.width.value, bounds().width.value, 0.5f)
    }

    @Test
    fun `the longest day stays in a narrow column at a large font`() {
        fontScale = 2f
        showTag(LONGEST)
        for (each in DayTagStyle.entries) {
            style = each
            compose.waitForIdle()
            val width = bounds().width.value
            // 320 dp less the page's margins.
            assertTrue("$each is $width dp", width in 100f..280f)
        }
    }

    @Test
    fun `each material draws itself`() {
        showTag()
        val expected =
            mapOf(
                DayTagStyle.EMBOSSED to { c: Color -> c.luminance() < 0.05f },
                DayTagStyle.TYPED to { c: Color -> c.luminance() > 0.7f && c != Color.White },
                DayTagStyle.CORNERS to { c: Color -> c.luminance() > 0.7f && c != Color.White },
                DayTagStyle.MASKING to { c: Color -> c.red > c.blue + 0.1f },
            )
        for ((each, isMaterial) in expected) {
            style = each
            val pixels = image().toPixelMap()
            val tag = bounds()
            // Inside the left pad, clear of the letters and of the corners.
            val x = ((tag.left.value + 5f) * 2).toInt()
            val y = ((tag.top.value + tag.height.value / 2) * 2).toInt()
            assertTrue("$each drew ${pixels[x, y]}", isMaterial(pixels[x, y]))
            // And its words, in the middle of it: the tape's whitened faces, or dark ink on the light materials.
            val letters =
                pixels.luminances(
                    across = tag.left + tag.width * 0.3f to tag.left + tag.width * 0.7f,
                    down = tag.top + tag.height * 0.3f to tag.top + tag.height * 0.7f,
                )
            if (each == DayTagStyle.EMBOSSED) {
                assertTrue("$each's whitest letter is ${letters.max()}", letters.max() > 0.75f)
            } else {
                assertTrue("$each's darkest ink is ${letters.min()}", letters.min() < 0.2f)
            }
        }
    }

    @Test
    fun `the tag's room keeps what stands outside its box`() {
        // A day whose tilt is near the end of each range, so a turned tape's end rises well out of its frame.
        val askew = (1..31).map { LocalDate.of(2026, 12, it) }.maxBy { abs(DayTagMarks.of(it).tilt(1.0)) }
        showTag(askew)
        for (each in DayTagStyle.entries) {
            style = each
            val pixels = image().toPixelMap()
            val tag = bounds()
            // The corners' card lies square and its corners stick out at the sides; the tapes rise above their frame.
            val outside =
                if (each == DayTagStyle.CORNERS) {
                    pixels.luminances(across = tag.left - 3.dp to tag.left - 1.dp, down = tag.top to tag.bottom)
                } else {
                    pixels.luminances(across = tag.left to tag.right, down = tag.top - 4.dp to tag.top - 0.5.dp)
                }
            assertTrue("$each drew nothing outside its box", outside.min() < 0.9f)
        }
    }

    @Test
    @Config(qualifiers = "de-w393dp-h800dp-xhdpi")
    fun `a long day name keeps its whole tag`() {
        var column by mutableStateOf(360.dp)
        fontScale = 2f
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                PebblesTheme {
                    PebblesTestHarness {
                        Box(Modifier.testTag(HOST).width(380.dp).background(Color.White), contentAlignment = Alignment.Center) {
                            // As wide as what it is told it holds, up to the column.
                            Box(Modifier.testTag(COLUMN).widthIn(max = column), contentAlignment = Alignment.Center) {
                                // Thursday the 10th: "Donnerstag, 10.".
                                key(column) { DayTag(LocalDate.of(2026, 12, 10), style) }
                            }
                        }
                    }
                }
            }
        }
        var longer = 0
        for (each in DayTagStyle.entries) {
            style = each
            column = 360.dp
            val whole = image().toPixelMap().inkAcross()
            // A column narrower than this tape: the tape does not change, and stays centred on the column.
            val narrow = (whole.endInclusive - whole.start) / 2 - 24
            column = narrow.dp
            val squeezed = image().toPixelMap().inkAcross()
            assertEquals("$each starts", whole.start.toFloat(), squeezed.start.toFloat(), 2f)
            assertEquals("$each ends", whole.endInclusive.toFloat(), squeezed.endInclusive.toFloat(), 2f)
            // The day line is told the column's width, not the tape's: nothing round the tag is pushed.
            val told = compose.onNodeWithTag(COLUMN).getUnclippedBoundsInRoot().width
            assertEquals("$each in its column", narrow.toFloat(), told.value, 1f)
            if (whole.endInclusive - whole.start > 560) longer++
        }
        assertTrue("some tape is longer than a 280 dp column", longer > 0)
    }

    @Test
    @Config(qualifiers = "ar-w393dp-h800dp-xhdpi")
    fun `an Arabic day is drawn whole, as one run`() = assertDrawnAsOneRun()

    @Test
    @Config(qualifiers = "iw-w393dp-h800dp-xhdpi")
    fun `a Hebrew day is drawn whole, as one run`() = assertDrawnAsOneRun()

    /** The two tags that set letters apart: as wide as the whole word and their pads, with the ink inside them. */
    private fun assertDrawnAsOneRun() {
        val advances = mutableMapOf<DayTagStyle, Float>()
        compose.setContent {
            val measurer = rememberTextMeasurer()
            val locale = LocalConfiguration.current.locales[0]
            PebblesTheme {
                PebblesTestHarness {
                    for (each in PADS.keys) {
                        val face = DayTagType.textStyle(each, 1f).copy(letterSpacing = 0.em)
                        advances[each] = measurer.line(DayTagWords.words(each, MONDAY, locale), face).advance
                    }
                    Box(
                        Modifier
                            .testTag(HOST)
                            .width(320.dp)
                            .background(Color.White)
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        key(style) { DayTag(MONDAY, style) }
                    }
                }
            }
        }
        for ((each, pad) in PADS) {
            style = each
            val pixels = image().toPixelMap()
            val tag = bounds()
            val em = DayTagType.size(each, 1f).value
            // One run: letters set apart would add the die's pitch between each two, and lose the joins.
            assertEquals("$each is as wide as its word", advances.getValue(each) / 2 + 2 * pad * em, tag.width.value, 1.5f)
            // Short of the ends, which are cut on a slant and show the white page.
            val cut = (em / 4).dp
            val inked =
                (px(tag.left + cut, pixels.width) until px(tag.right - cut, pixels.width)).filter { x ->
                    (px(tag.top + tag.height * 0.3f, pixels.height) until px(tag.top + tag.height * 0.7f, pixels.height)).any { y ->
                        val light = pixels[x, y].luminance()
                        if (each == DayTagStyle.EMBOSSED) light > 0.75f else light < 0.2f
                    }
                }
            assertTrue("$each drew no letters", inked.isNotEmpty())
            assertTrue("$each starts in its pad", inked.first() / 2f > tag.left.value + pad * em / 2)
            assertTrue("$each ends in its pad", inked.last() / 2f < tag.right.value - pad * em / 2)
        }
    }

    /** The luminance of every pixel between two places, in dp of the root, which the host starts at (xhdpi: two px each). */
    private fun PixelMap.luminances(
        across: Pair<Dp, Dp>,
        down: Pair<Dp, Dp>,
    ): List<Float> =
        (px(down.first, height) until px(down.second, height)).flatMap { y ->
            (px(across.first, width) until px(across.second, width)).map { x -> this[x, y].luminance() }
        }

    private fun px(
        at: Dp,
        end: Int,
    ): Int = (at.value * 2).toInt().coerceIn(0, end)

    /** From the first to the last column of pixels the tag darkens. */
    private fun PixelMap.inkAcross(): IntRange {
        val inked = (0 until width).filter { x -> (0 until height).any { y -> this[x, y].luminance() < 0.85f } }
        return inked.first()..inked.last()
    }

    @Test
    fun `a tag is a printed thing, the same right to left`() {
        showTag()
        for (each in DayTagStyle.entries) {
            style = each
            direction = LayoutDirection.Ltr
            val ltr = image().toPixelMap()
            direction = LayoutDirection.Rtl
            val rtl = image().toPixelMap()
            assertTrue("$each", ltr.buffer.contentEquals(rtl.buffer))
        }
    }
}
