package app.pbbls.android.features.path.wrap.month.cover

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.wrap.CoverDay
import app.pbbls.android.core.model.wrap.CoverPebble
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.OffsetDateTime
import java.time.YearMonth

private const val FRAME = "frame"
private const val SPOKEN = "October 2026. Two pebbles, two people."
private const val WITH = "With Mara and Alexandre"
private val GROUND = Color(0xFF00FF00)

private fun flat(
    colour: Color,
    width: Int,
    height: Int,
) = ImageBitmap(width, height).also {
    Canvas(it).drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = colour })
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w600dp-h900dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MonthCoverCardTest {
    @get:Rule
    val compose = createComposeRule()

    /** Every band is red at once; the sand is never drawn. Seats are what [seating] says, once [gate] opens. */
    private class Cloths : ClothPicturing by FakeClothPictures() {
        var seating: (List<RingPebble>) -> List<ClothSeat> = { emptyList() }
        var gate: CompletableDeferred<Unit>? = null
        override var era = 0

        override fun peek(job: ClothJob): ClothPicture {
            val band = job.piece as? ClothBand ?: return ClothPicture.Waiting
            val width = ((band.width + 24) * job.density).toInt()
            return ClothPicture.Ready(flat(Color.Red, width, ((band.height + 24) * job.density).toInt()))
        }

        override fun ask(job: ClothJob): Flow<ClothPicture> = flowOf(peek(job))

        override suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat> {
            gate?.await()
            return seating(pebbles)
        }
    }

    /** Every stone gets [picture]; [asked] is each ask with how far it said it was. */
    private class Stones : StonePicturing by FakeStonePictures() {
        var picture: StonePicture = StonePicture.Waiting
        val asked = mutableListOf<Pair<StonePictureJob, Float>>()

        override fun peek(job: StonePictureJob): StonePicture = picture

        override fun ask(
            job: StonePictureJob,
            away: () -> Float,
        ): Flow<StonePicture> =
            flow {
                asked += job to runCatching(away).getOrDefault(Float.NaN)
                emit(picture)
            }
    }

    private val cloths = Cloths()
    private val stones = Stones()

    private fun id(number: Int) = "00000000-0000-4000-8000-00000000000$number"

    private fun cover(
        days: List<Int>,
        people: List<String> = listOf("a", "b"),
    ) = MonthCover(
        days.mapIndexed { i, day -> CoverDay(day, listOf(CoverPebble(id(i), null, 2, ValencePolarity.NEUTRAL))) },
        people,
        people,
        emptyList(),
        emptyList(),
    )

    private fun wrapOf(
        cover: MonthCover,
        month: Int = 10,
    ) = MonthWrap(
        month = YearMonth.of(2026, month),
        daysInMonth = 31,
        firstWeekday = DayOfWeek.THURSDAY,
        pebbles = cover.days.size,
        people = cover.soulsByPresence.size,
        sections = emptyList(),
        cover = cover,
        weeks = null,
        milestones = null,
        persons = null,
        previousMonth = null,
        gem = null,
        fineEmotions = null,
        domains = null,
        tone = null,
        hours = null,
    )

    private val lookups =
        WrapLookups(
            moment = { id ->
                PathMoment(
                    id = id,
                    happenedAt = OffsetDateTime.MIN,
                    createdAt = OffsetDateTime.MIN,
                    pebble = PathPebble(id = id, intensity = 2, positiveness = 0),
                )
            },
            soul = { id ->
                val name = mapOf("a" to "Mara", "b" to "Alexandre")[id] ?: return@WrapLookups null
                SoulWithGlyph(id, name, "g", Glyph("g", strokes = emptyList(), viewBox = "0 0 200 200"))
            },
            family = { null },
            domain = { null },
            paletteFor = { null },
            familiesFor = { listOf("joy") },
        )

    private var wrap by mutableStateOf(wrapOf(cover(listOf(3, 20))))
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var fontScale by mutableStateOf(1f)

    /** A card of 300 by 420 in the middle of a [GROUND] frame 20 dp larger on each side. */
    private fun show() {
        compose.setContent {
            PebblesTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(2f, fontScale),
                    LocalLayoutDirection provides direction,
                    LocalClothPictures provides cloths,
                    LocalStonePictures provides stones,
                ) {
                    Box(Modifier.size(340.dp, 460.dp).background(GROUND).testTag(FRAME), contentAlignment = Alignment.Center) {
                        MonthCoverCard(wrap, lookups, Modifier.size(300.dp, 420.dp))
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pixels(): PixelMap = compose.onNodeWithTag(FRAME).captureToImage().toPixelMap()

    /** At [x], [y] dp of the card. */
    private fun PixelMap.at(
        x: Int,
        y: Int,
    ) = this[(20 + x) * 2, (20 + y) * 2]

    private fun bandTop(): Int =
        (
            compose
                .onNodeWithContentDescription(WITH)
                .getUnclippedBoundsInRoot()
                .top.value - 20
        ).toInt()

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test
    fun `the band is the card's width and 6, and the card does not clip it`() {
        show()

        val band = compose.onNodeWithContentDescription(WITH).getUnclippedBoundsInRoot()
        assertEquals(306.dp, band.right - band.left)
        assertEquals(17.dp, band.left)
        val middle = bandTop() + 20
        assertEquals(Color.Red, pixels().at(-2, middle))
        assertEquals(Color.Red, pixels().at(301, middle))
    }

    @Test
    fun `the ring's stones are clipped to the card`() {
        cloths.seating = { pebbles -> pebbles.map { ClothSeat(2.0, 180.0, 90.0) } }
        stones.picture = StonePicture.Ready(flat(Color.Blue, 300, 300), exact = true)
        show()

        val seen = pixels()
        // The ring is the card's width, and the card is taller than it: its middle is above the card's.
        val y = (1..420).first { seen.at(20, it) == Color.Blue } + 10
        assertTrue(seen.at(-4, y) != Color.Blue)
    }

    @Test
    fun `the card says one heading, and the band its people`() {
        show()

        compose.onNodeWithContentDescription(SPOKEN).assert(isHeading)
        compose.onAllNodes(isHeading, useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithContentDescription(WITH).assertExists()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).assertCountEquals(0)
    }

    @Test
    fun `a month with nobody has no band, and its ring in the middle`() {
        wrap = wrapOf(cover(listOf(3, 20), people = emptyList()))
        show()

        compose.onAllNodesWithContentDescription("With", substring = true).assertCountEquals(0)
        val ring = compose.onNodeWithContentDescription("October 2026. Two pebbles.").getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag(FRAME).getUnclippedBoundsInRoot()
        assertEquals((card.top + card.bottom).value, (ring.top + ring.bottom).value, 1f)
    }

    @Test
    fun `right to left, the ring does not turn over`() {
        direction = LayoutDirection.Rtl
        cloths.seating = { pebbles -> pebbles.map { ClothSeat(60.0, 180.0, 40.0) } }
        stones.picture = StonePicture.Ready(flat(Color.Blue, 120, 120), exact = true)
        show()

        val seen = pixels()
        assertTrue((1..300).any { seen.at(50, it) == Color.Blue })
        assertTrue((1..300).none { seen.at(250, it) == Color.Blue })
    }

    @Test
    fun `nothing stands for a stone that is not drawn`() {
        show()
        val empty = pixels()

        cloths.seating = { pebbles -> pebbles.map { ClothSeat(60.0, 180.0, 40.0) } }
        wrap = wrapOf(cover(listOf(4, 20)))
        compose.waitForIdle()
        val waiting = pixels()

        for (y in 1..300) assertEquals(empty.at(50, y), waiting.at(50, y))
    }

    @Test
    fun `the stones are asked for in the order of the days, before any other on screen`() {
        wrap = wrapOf(cover(listOf(3, 12, 20)))
        // The lowest first on the sand: the days are the other way.
        cloths.seating = { pebbles -> pebbles.mapIndexed { i, _ -> ClothSeat(180.0, 300.0 - 100 * i, 40.0) } }
        show()

        val ahead = stones.asked.filter { it.second < 0 }.sortedBy { it.second }
        assertEquals(listOf(id(0), id(1), id(2)), ahead.map { it.first.inputs.pebbleId })
    }

    @Test
    fun `the title grows no further than the default text size`() {
        wrap = wrapOf(cover(emptyList(), people = emptyList()))
        show()
        val usual = pixels()

        fontScale = 2f
        compose.waitForIdle()
        val larger = pixels()

        for (x in 0 until usual.width step 3) for (y in 0 until usual.height step 3) assertEquals(usual[x, y], larger[x, y])
    }

    @Test
    fun `when the month changes, the former ring stays until the new seats are known`() {
        cloths.seating = { pebbles -> pebbles.map { ClothSeat(60.0, 180.0, 40.0) } }
        stones.picture = StonePicture.Ready(flat(Color.Blue, 120, 120), exact = true)
        show()

        cloths.gate = CompletableDeferred()
        cloths.seating = { pebbles -> pebbles.map { ClothSeat(300.0, 180.0, 40.0) } }
        wrap = wrapOf(cover(listOf(7)), month = 9)
        compose.waitForIdle()
        assertTrue((1..300).any { pixels().at(50, it) == Color.Blue })

        cloths.gate!!.complete(Unit)
        compose.waitForIdle()
        assertTrue((1..300).none { pixels().at(50, it) == Color.Blue })
        assertTrue((1..300).any { pixels().at(250, it) == Color.Blue })
    }
}
