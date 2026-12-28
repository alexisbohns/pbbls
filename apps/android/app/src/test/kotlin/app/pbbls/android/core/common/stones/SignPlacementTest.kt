package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * `packages/stones/src/glyph-layout.ts`, and the floor of `sign-floor.test.ts`. The engine's numbers come from running
 * it with tsx, on the drawings of that test.
 */
class SignPlacementTest {
    private val fields = StoneFields(::stoneAsset)

    private val shapes = StoneIntensity.entries.flatMap { size -> StonePolarity.entries.map { fields.of(size, it) } }

    /** The drawings of `sign-floor.test.ts`, in its order: the domains' signs, a face and three that fill their box. */
    private val drawings: Map<String, StoneSign> =
        (
            DOMAINS.associateWith { GoldenStones.drawings.getValue(it) } +
                mapOf(
                    "face" to GoldenStones.drawings.getValue("face"),
                    "square" to line("M0 0H100V100H0Z"),
                    "cross" to line("M0 0L99 99M99 0L0 99"),
                    "peak" to line("M0 0L50 90L100 0Z"),
                )
        ).mapValues { (_, strokes) -> signFrom(strokes)!! }

    @Test
    fun `a sign keeps the floor on every outline`() {
        assertEquals(0.32, SIGN_FLOOR, 0.0)
        val small =
            listOf(PlacementOptions(), PlacementOptions(margin = 0.3)).flatMap { options ->
                drawings.flatMap { (name, sign) ->
                    shapes.mapIndexedNotNull { i, field ->
                        val s = placeSign(field, sign, options).s
                        if (s < SIGN_FLOOR * 0.99) "$name, shape $i, margin ${options.margin}: $s" else null
                    }
                }
            }
        assertEquals(emptyList<String>(), small)
    }

    @Test
    fun `places the engine's cases`() {
        for (case in CASES) {
            val name = "${case.drawing} on ${case.size} ${case.polarity} (${case.options})"
            val field = fields.of(case.size, case.polarity)
            val found = placeSign(field, drawings.getValue(case.drawing), VARIANTS.getValue(case.options))
            val numbers = listOf(found.c.x, found.c.y, found.s, found.half, found.mx, found.my, found.ex, found.ey)
            case.expected.zip(numbers).forEachIndexed { i, (a, b) -> assertEquals("$name $i", a, b, GoldenStones.tolerance) }
        }
    }

    /** Every drawing on every outline under each set of options, to the bit. */
    @Test
    fun `places every drawing as the engine does`() {
        for ((options, expected) in DIGESTS) {
            val numbers =
                drawings.values.flatMap { sign ->
                    shapes.flatMap { field ->
                        val q = placeSign(field, sign, VARIANTS.getValue(options))
                        listOf(q.c.x, q.c.y, q.s, q.half, q.mx, q.my, q.ex, q.ey)
                    }
                }
            assertEquals(options, expected, digest(numbers))
        }
    }

    @Test
    fun `samples a drawing as the engine does`() {
        fun samples(
            name: String,
            n: Int,
        ) = samplesOf(drawings.getValue(name), n)

        fun points(vararg xy: Int) = List(xy.size / 2) { Pt(xy[2 * it].toDouble(), xy[2 * it + 1].toDouble()) }

        assertEquals(points(0, 0, 160, 0, 160, 160, 0, 160, 0, 0), samples("square", 4))
        assertEquals(points(0, 0, 80, 144, 160, 0, 0, 0), samples("peak", 4))
        assertEquals(points(0, 0, 160, 160, 160, 0, 0, 160), samples("cross", 4))
        for ((n, size, sum) in SAMPLED) {
            val found = samples("face", n)
            assertEquals("every $n", size, found.size)
            assertEquals("every $n", sum, digest(found.flatMap { listOf(it.x, it.y) }))
        }
    }

    @Test
    fun `moves a point of the drawing onto the stone`() {
        val field = fields.of(StoneIntensity.MEDIUM, StonePolarity.NEUTRAL)
        val placement = placeSign(field, drawings.getValue("face"), PlacementOptions())
        assertEquals(Pt(-0.5777280741020422, 0.5530116128867866), placedPoint(placement, Pt(0.0, 0.0)))
        assertEquals(Pt(0.5400844258979579, 0.2735584878867866), placedPoint(placement, Pt(160.0, 40.0)))
    }

    @Test
    fun `packs points two per row, the last one padded far outside`() {
        val rows = pairRows(listOf(Pt(1.0, 2.0), Pt(3.0, 4.0), Pt(5.0, 6.0)))
        assertEquals(listOf(listOf(1.0, 2.0, 3.0, 4.0), listOf(5.0, 6.0, 9.0, 9.0)), rows.map { it.toList() })
        assertTrue(pairRows(emptyList()).isEmpty())
    }

    private class Case(
        val drawing: String,
        val size: StoneIntensity,
        val polarity: StonePolarity,
        val options: String,
        /** Centre, scale, half, middle of the drawing, half extents. */
        val expected: List<Double>,
    )

    private fun line(d: String) = listOf(SignStroke(d, 6.0))

    private fun digest(values: List<Double>): String {
        val bytes = ByteBuffer.allocate(values.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (value in values) bytes.putDouble(value)
        return MessageDigest.getInstance("SHA-256").digest(bytes.array()).joinToString("") { "%02x".format(it) }
    }

    private companion object {
        val DOMAINS =
            listOf(
                "identity",
                "travel",
                "health",
                "fitness",
                "selfcare",
                "spirituality",
                "work",
                "money",
                "tasks",
                "education",
                "hobbies",
                "currentevents",
                "weather",
                "friends",
                "family",
                "partner",
                "dating",
                "community",
            )

        val VARIANTS =
            mapOf(
                "default" to PlacementOptions(),
                "tight" to PlacementOptions(margin = 0.3),
                "trying" to PlacementOptions(margin = 0.15, max = 0.26),
                "zoned" to PlacementOptions(margin = 0.17, max = 0.5, centre = Pt(0.08, -0.12)),
                "ringed" to PlacementOptions(radius = 0.3),
                "noring" to PlacementOptions(radius = 0.0),
                "both" to PlacementOptions(margin = 0.23, max = 0.48, centre = Pt(-0.05, 0.07), radius = 0.45),
            )

        val DIGESTS =
            mapOf(
                "default" to "2d7563f9165b4ddff84f641adcc813efcb861f26ccff61bc59683253ba6d6744",
                "tight" to "d8e6304e7a35676910dff7b2bbe357e93c3eac8ac1517d46f46efdebe5227744",
                "trying" to "9d05fd8dbecd5aa6e08c3bfc9e8b81f5484b1c43290e6339aef93a55d00c4a3a",
                "zoned" to "60770de4adaa528b1e89f721ff9efe97f4a233398f762c46f7dd9ac2a185f8c5",
                "ringed" to "fc98d83384ea11a68077ddb700e66040ca27207d8702084072a6cde527f2dc48",
                "noring" to "2d7563f9165b4ddff84f641adcc813efcb861f26ccff61bc59683253ba6d6744",
                "both" to "34aab5f49ba56b59f4b5371e7084dbae3db3e519f65e1613d6491ebc11fa54fb",
            )

        /** Every nth point of the face: n, how many, SHA-256. */
        val SAMPLED =
            listOf(
                Triple(3, 53, "f0d649f92465be7f77c5bf40c0fc310d1435af77e345808652d55ff9a3b1626f"),
                Triple(4, 43, "b90be68b6c3d3a6e4c3c3a266ff4b4630143df6b5e95c63e23b78aed0698f6b3"),
            )

        val CASES =
            listOf(
                Case(
                    "square",
                    StoneIntensity.SMALL,
                    StonePolarity.LOWLIGHT,
                    "default",
                    listOf(
                        -0.04993097561093076,
                        -0.035145609420386026,
                        0.39703125000000006,
                        80.0,
                        80.0,
                        80.0,
                        0.39703125000000006,
                        0.39703125000000006,
                    ),
                ),
                Case(
                    "square",
                    StoneIntensity.LARGE,
                    StonePolarity.HIGHLIGHT,
                    "tight",
                    listOf(
                        0.004730628351570265,
                        0.002058961773050585,
                        0.35109375,
                        80.0,
                        80.0,
                        80.0,
                        0.35109375,
                        0.35109375,
                    ),
                ),
                Case(
                    "face",
                    StoneIntensity.MEDIUM,
                    StonePolarity.NEUTRAL,
                    "default",
                    listOf(
                        -0.0188218241020421,
                        -0.003936020023369691,
                        0.55890625,
                        80.0,
                        80.0,
                        79.71965,
                        0.55890625,
                        0.5569476329101563,
                    ),
                ),
                Case(
                    "cross",
                    StoneIntensity.SMALL,
                    StonePolarity.NEUTRAL,
                    "trying",
                    listOf(
                        -0.04002514827001828,
                        -0.02467648563246728,
                        0.2594921875,
                        80.0,
                        80.0,
                        80.0,
                        0.2594921875,
                        0.2594921875,
                    ),
                ),
                Case(
                    "peak",
                    StoneIntensity.LARGE,
                    StonePolarity.LOWLIGHT,
                    "zoned",
                    listOf(
                        0.08,
                        -0.12,
                        0.4521484375,
                        80.0,
                        80.0,
                        72.0,
                        0.4521484375,
                        0.40693359375,
                    ),
                ),
                Case(
                    "identity",
                    StoneIntensity.MEDIUM,
                    StonePolarity.HIGHLIGHT,
                    "ringed",
                    listOf(
                        -0.02249561264935347,
                        -0.06102621434160251,
                        0.25312500000000004,
                        80.0,
                        62.83035,
                        80.0,
                        0.19879915429687503,
                        0.25312500000000004,
                    ),
                ),
                Case(
                    "face",
                    StoneIntensity.SMALL,
                    StonePolarity.HIGHLIGHT,
                    "both",
                    listOf(
                        -0.05,
                        0.07,
                        0.4490624999999999,
                        80.0,
                        80.0,
                        79.71965,
                        0.4490624999999999,
                        0.4474888166015624,
                    ),
                ),
                Case(
                    "square",
                    StoneIntensity.MEDIUM,
                    StonePolarity.LOWLIGHT,
                    "noring",
                    listOf(
                        -0.056934718813318484,
                        0.09101413932356232,
                        0.39046875000000003,
                        80.0,
                        80.0,
                        80.0,
                        0.39046875000000003,
                        0.39046875000000003,
                    ),
                ),
            )
    }
}
