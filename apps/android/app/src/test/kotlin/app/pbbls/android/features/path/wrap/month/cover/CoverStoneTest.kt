package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.model.wrap.CoverDay
import app.pbbls.android.core.model.wrap.CoverPebble
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.core.model.wrap.MonthWrapDto
import app.pbbls.android.core.model.wrap.WrapJson
import app.pbbls.android.core.model.wrap.toModel
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.features.path.wrap.WrapLookups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime
import kotlin.math.max
import kotlin.math.roundToInt

private val DRAWING = listOf(GlyphStroke("M10 10 L190 190", 6.0))
private val IDS = List(3) { "00000000-0000-4000-8000-00000000000$it" }
private const val PEBBLE_ID = "10000000-0000-4000-8000-000000000000"

/** The cover's stones (iOS `CoverStoneTests`). */
class CoverStoneTest {
    private fun pebble(
        at: Int,
        intensity: Int,
        polarity: ValencePolarity,
    ) = CoverPebble(IDS[at], "emotion-$at", intensity, polarity)

    private fun cover(days: List<CoverDay>) = MonthCover(days, emptyList(), emptyList(), emptyList(), emptyList())

    /** A small stone on day 3, then a medium and a large one on day 9. */
    private val month =
        cover(
            listOf(
                CoverDay(3, listOf(pebble(0, 1, ValencePolarity.LOWLIGHT))),
                CoverDay(9, listOf(pebble(1, 2, ValencePolarity.NEUTRAL), pebble(2, 3, ValencePolarity.HIGHLIGHT))),
            ),
        )

    private val seats = listOf(ClothSeat(100.0, 300.0, 19.14), ClothSeat(200.0, 50.0, 27.84), ClothSeat(300.0, 180.0, 40.02))

    /** The moment as the phone holds it once loaded. Its pebble has an id of its own. */
    private fun moment(id: String): PathMoment =
        PathMoment(
            id = id,
            happenedAt = OffsetDateTime.MIN,
            createdAt = OffsetDateTime.MIN,
            pebble =
                PathPebble(
                    id = PEBBLE_ID,
                    intensity = 2,
                    positiveness = 1,
                    glyph = PebbleGlyph(id = PEBBLE_ID, strokes = DRAWING, viewBox = "0 0 200 200"),
                ),
        )

    private fun lookups(
        moment: (String) -> PathMoment? = ::moment,
        families: List<String>? = listOf("joy"),
        coverMoment: ((String) -> PathMoment?)? = null,
    ) = WrapLookups(moment, { null }, { null }, { null }, { null }, { families }, coverMoment = coverMoment)

    private fun stones(
        lookups: WrapLookups = lookups(),
        seats: List<ClothSeat> = this.seats,
        side: Double = 361.0,
    ) = CoverStone.of(month, seats, lookups, side)

    /** By day, then by place in the day. */
    private fun inOrder(stones: List<CoverStone>) = stones.sortedBy { it.rank }

    private fun CoverStone.height(): Double = StoneGeometry.outlineBox(size).let { width * it.height / it.width }

    private fun CoverStone.longest(): Double = max(width, height())

    @Test
    fun `the sand is raked for the same pebbles, in the same order, on days counted from the 1st`() {
        assertEquals(listOf(RingPebble(4, 1), RingPebble(10, 2), RingPebble(10, 3)), CoverStone.pebbles(month))
    }

    @Test
    fun `the harness's October runs from the 1st to the 31st at most`() {
        val payload = javaClass.getResource("/month-full.json")!!.readText()
        val cover = WrapJson.decodeFromString<MonthWrapDto>(payload).toModel().cover!!
        val days = CoverStone.pebbles(cover).map { it.day }
        assertEquals(1, days.first())
        assertTrue(days.all { it in 1..31 })
    }

    @Test
    fun `the 31st asks for the ring's 31, and an intensity the script has no size for is held to it`() {
        val cover =
            cover(listOf(CoverDay(30, listOf(pebble(0, 0, ValencePolarity.NEUTRAL), pebble(1, 4, ValencePolarity.NEUTRAL)))))
        assertEquals(listOf(RingPebble(31, 1), RingPebble(31, 3)), CoverStone.pebbles(cover))
    }

    @Test
    fun `a light month's three sizes are those of the approved picture`() {
        val longest = inOrder(stones()).map { it.longest() }
        assertEquals(3, longest.size)
        longest.zip(listOf(19.14, 27.84, 40.02)).forEach { (side, expected) -> assertEquals(expected, side, 0.001) }
    }

    @Test
    fun `a stone keeps its outline's proportions and scales with the sand`() {
        for (side in listOf(361.0, 180.5)) {
            val stones = inOrder(stones(side = side))
            stones.zip(seats).forEach { (stone, seat) ->
                assertEquals(seat.width * side / 361, stone.longest(), 0.001)
                assertEquals(seat.x * side / 361, stone.x, 0.001)
                assertEquals(seat.y * side / 361, stone.y, 0.001)
            }
            assertEquals(listOf(ValenceSizeGroup.SMALL, ValenceSizeGroup.MEDIUM, ValenceSizeGroup.LARGE), stones.map { it.size })
            assertEquals(stones.map { it.longest().roundToInt() }, stones.map { it.inputs.displayed })
        }
    }

    @Test
    fun `a stone comes with its moment, drawn from its pebble, and only then`() {
        assertTrue(stones(lookups(moment = { null })).isEmpty())
        val moment = moment(IDS[1])
        val stones = stones(lookups(moment = { if (it == IDS[1]) moment else null }, families = listOf("peace", "joy")))
        val stone = stones.single()
        // Its own place, whatever the others wait for.
        assertEquals(200.0, stone.x, 0.0)
        assertEquals(50.0, stone.y, 0.0)
        assertEquals(1, stone.rank)
        assertEquals(moment.pebble!!.id, stone.inputs.pebbleId)
        assertNotEquals(moment.id, stone.inputs.pebbleId)
        assertEquals(listOf(SignStroke("M10 10 L190 190", 6.0)), stone.inputs.strokes)
        assertEquals(listOf("peace", "joy"), stone.inputs.families)
        assertEquals(1, stone.inputs.positiveness)
        assertEquals(ValencePolarity.HIGHLIGHT, stone.polarity)
    }

    /** Android's own: no picture is asked for while the emotions are not loaded, as `MomentStone` asks none. */
    @Test
    fun `a stone waits for its families`() {
        assertTrue(stones(lookups(families = null)).isEmpty())
    }

    @Test
    fun `opened from Home, which has moments for the cover alone, the stones are there`() {
        assertTrue(stones(lookups(moment = { null })).isEmpty())
        assertEquals(3, stones(lookups(moment = { null }, coverMoment = ::moment)).size)
    }

    @Test
    fun `every pebble of the month is a stone of the score, by its turn, its size and whether it can be shown`() {
        val beats = CoverStone.beats(month, seats, lookups(moment = { if (it == IDS[1]) moment(it) else null }))
        assertEquals(CoverStone.turns(month, seats), beats.map { it.turn })
        assertEquals(listOf(1, 2, 3), beats.map { it.intensity })
        assertEquals(listOf(false, true, false), beats.map { it.isSeen })
        assertTrue(CoverStone.beats(month, seats, lookups(families = null)).none { it.isSeen })
        assertTrue(CoverStone.beats(month, seats.drop(1), lookups()).isEmpty())
    }

    @Test
    fun `the lowest stones are drawn last`() {
        assertEquals(listOf(50.0, 180.0, 300.0), stones().map { it.y })
    }

    @Test
    fun `seats that are not this month's place no stone`() {
        assertTrue(stones(seats = emptyList()).isEmpty())
        assertTrue(stones(seats = seats.take(2)).isEmpty())
    }

    /** Android's own: by day, then by place in the day, whatever lies lowest. */
    @Test
    fun `the stones are asked for in the order of the month's days`() {
        val jobs = CoverStone.jobs(stones(), density = 2f, night = false)
        assertEquals(inOrder(stones()).map { it.inputs }, jobs.map { it.inputs })
    }
}
