package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.stones.SignStroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The cases of `packages/cloth/src/plan.test.ts`. A band here always says its names: where the package's fixtures
 * leave them all to the font, [UNSEWABLE] stands for one.
 */
class ClothPlannerTest {
    private val lines = clothLines()
    private val planner = ClothPlanner(lines)
    private val people = GoldenCloth.drawings("people").values.toList()
    private val hard = GoldenCloth.drawings("hard")
    private val month =
        GoldenCloth.pebbles(
            GoldenCloth.ringMonths.single { it.getValue("name").toString() == "\"type\"" }.getValue("pebbles"),
        )

    private fun drawing(i: Int) = people[i % people.size]

    private fun people(
        count: Int,
        side: Double = 54.0,
        apart: Double = 94.0,
    ) = List(count) { ClothMark(x = 60 + it * apart, side = side, strokes = drawing(it)) }

    private fun strip(
        vararg texts: ClothName,
        top: Double = 114.0,
        height: Double = 26.0,
    ) = ClothStrip(top, height, texts.toList())

    private fun name(
        text: String,
        x: Double,
        size: Double = ClothData.Name.SIZE,
    ) = ClothName(text, x, size)

    private fun band(
        width: Double = 393.0,
        height: Double = 146.0,
        centre: Double = 76.0,
        ends: Boolean = false,
        marks: List<ClothMark> = people(4),
        names: ClothStrip? = strip(name(UNSEWABLE, 60.0), top = 108.0, height = 24.0),
    ) = ClothBand(width, height, centre, ends, marks, names)

    private fun patch(
        radius: Double = 60.0,
        shape: PatchShape = PatchShape.PENTAGON,
        stitching: Int = 4,
        scallop: List<List<Int>>? = null,
        strokes: List<SignStroke>? = people[1],
    ) = ClothPatch(radius, shape, PatchThreads.GARANCE, PatchGround.RAYS, stitching, scallop, strokes)

    private fun sand(
        side: Double,
        pebbles: List<RingPebble> = month,
    ) = ClothSand(side, pebbles)

    private val twelve = band(width = 1130.0, marks = people(12, 54.0, 92.0))

    // So low that the pixels alone would let a column hold more marks than its uniforms.
    private val low = band(width = 1130.0, height = 40.0, centre = 20.0, marks = people(30, 20.0, 34.0), names = null)

    private val pieces: Map<String, ClothPiece> =
        mapOf(
            "a band" to band(),
            "twelve people" to twelve,
            "a band 40 points high" to low,
            "the cover" to band(width = 369.0, height = 112.0, ends = true, marks = people(3, 52.0, 104.0)),
            "the round tongue" to ClothTongue(TongueEnd.ROUND),
            "the split tongue" to ClothTongue(TongueEnd.SPLIT),
            "a patch" to patch(),
            "a patch too large for one column" to patch(radius = 84.0),
        )

    private fun plan(
        piece: ClothPiece,
        density: Double = 3.0,
        night: Boolean = false,
    ) = planner.of(piece, density, night)

    private fun ClothColumn.values(name: String): List<Double> = uniforms.single { it.name == name }.values.toList()

    private fun ClothColumn.value(name: String) = values(name).single()

    /** An array of four numbers each, one a mark. */
    private fun ClothColumn.fours(name: String): List<List<Double>> = values(name).chunked(4).take(value("uMarkN").toInt())

    private fun ClothPlan.uniform(name: String) = columns.first().values(name)

    /** Every mark sewn as a name, once: its place, then its pen. */
    private fun namesOf(plan: ClothPlan): List<Pair<List<Double>, List<Double>>> =
        plan.columns
            .flatMap { column -> column.fours("uPens").zip(column.fours("uMarks")) }
            .associateBy { (pen, _) -> pen[0] }
            .values
            .filter { (pen, _) -> pen[3] == ClothData.NAME_STITCH_CODE.toDouble() }
            .map { (pen, mark) -> mark to pen }

    // ── The picture ──

    @Test
    fun `the picture is the cloth and the room around it, at the density`() {
        assertPicture(plan(band()), ClothMaterial.COTTON, 1251, 510, 12.0)
        assertPicture(plan(patch()), ClothMaterial.PATCH, 420, 420, 10.0)
        assertPicture(plan(sand(361.0)), ClothMaterial.SAND, 1083, 1083, 0.0)
        val split = ClothData.TONGUES.getValue(TongueEnd.SPLIT)
        assertPicture(
            plan(ClothTongue(TongueEnd.SPLIT), density = 2.0, night = true),
            ClothMaterial.COTTON,
            ((split.width + 24) * 2).toInt(),
            ((split.height + 24) * 2).toInt(),
            12.0,
        )
    }

    private fun assertPicture(
        plan: ClothPlan,
        material: ClothMaterial,
        width: Int,
        height: Int,
        pad: Double,
    ) {
        assertEquals(material, plan.material)
        assertEquals(width, plan.width)
        assertEquals(height, plan.height)
        assertEquals(pad, plan.pad, 0.0)
    }

    @Test
    fun `a length between two pixels is never cut`() {
        assertEquals(1253, plan(band(width = 393.4)).width)
        assertEquals(1095, plan(band(), density = 2.625).width)
    }

    @Test
    fun `a density not above 0, or above 3, is refused`() {
        for (density in listOf(0.0, -1.0, Double.NaN, 3.01, 4.0)) {
            assertThrows(IllegalArgumentException::class.java) { plan(band(), density) }
        }
    }

    // ── The columns ──

    @Test
    fun `the columns join without a gap or an overlap`() {
        for ((name, piece) in pieces) {
            for (density in listOf(2.0, 2.625, 3.0)) {
                val plan = plan(piece, density)
                var x = 0
                for (column in plan.columns) {
                    val path = "$name at $density, column at ${column.x}"
                    assertEquals(path, x, column.x)
                    assertTrue(path, column.width > 0)
                    x += column.width
                    assertEquals(path, plan.height * 2, column.drawnHeight)
                    assertTrue(path, column.drawnWidth * column.drawnHeight <= 500_000)
                    // What it shares with its neighbours, or up to the picture's edge.
                    val shared = 4 * density
                    assertTrue(path, column.drawnX >= 0)
                    assertTrue(path, column.drawnX <= maxOf(0.0, 2 * (column.x - shared)))
                    assertTrue(path, column.drawnX + column.drawnWidth <= plan.width * 2)
                    assertTrue(path, column.drawnX + column.drawnWidth >= minOf(plan.width * 2.0, 2 * (x + shared)))
                }
                assertEquals("$name at $density", plan.width, x)
            }
        }
    }

    @Test
    fun `each column tells the shader which points it shows`() {
        val plan = plan(twelve)
        assertTrue(plan.columns.size > 1)
        for (column in plan.columns) {
            assertEquals(6.0, column.value("uPerPoint"), 0.0)
            assertEquals(listOf(column.drawnWidth.toDouble(), column.drawnHeight.toDouble()), column.values("uDrawn"))
            assertEquals(listOf(column.drawnX.toDouble(), 0.0), column.values("uOrigin"))
            val (extX, extY) = column.values("uExt")
            val (cenX, cenY) = column.values("uCen")
            assertEquals(column.drawnX / 6.0, cenX - extX, 1e-6)
            assertEquals((column.drawnX + column.drawnWidth) / 6.0, cenX + extX, 1e-6)
            assertEquals(column.drawnHeight / 6.0, cenY + extY, 1e-6)
        }
    }

    @Test
    fun `each column holds every mark whose cloth it touches, at most 8`() {
        for (piece in listOf(band(), twelve, low)) {
            for (column in plan(piece).columns) {
                val touching =
                    piece.marks.filter { mark ->
                        val xs =
                            threadOf(mark.strokes, mark.side)!!
                                .ends
                                .filterIndexed { i, _ -> i % 2 == 0 }
                                .map { it + 12 + mark.x }
                        xs.max() + DENT > column.drawnX / 6.0 && xs.min() - DENT < (column.drawnX + column.drawnWidth) / 6.0
                    }
                val held = column.fours("uMarks").map { it[0] }
                assertTrue(held.size <= 8)
                for (mark in touching) assertTrue("${mark.x} in $held", held.any { abs(it - mark.x - 12) < 1e-9 })
            }
        }
    }

    @Test
    fun `the columns are one when there is no limit to their pixels`() {
        val plan = planner.of(band(width = 643.0, marks = people(6)), 3.0, false, Double.POSITIVE_INFINITY)
        val column = plan.columns.single()
        assertEquals(listOf(0, 2001, 0, 4002, 1020), listOf(column.x, column.width, column.drawnX, column.drawnWidth, column.drawnHeight))
        val letters = column.letters!!
        assertEquals(listOf(0, 720, 4002, 144), listOf(letters.x, letters.y, letters.width, letters.height))
        assertEquals(6.0, column.value("uMarkN"), 0.0)
    }

    @Test
    fun `more drawings in one place than a column can hold are refused`() {
        val failure = assertThrows(IllegalStateException::class.java) { plan(band(marks = people(9, 54.0, 0.0))) }
        assertTrue(failure.message, "8" in failure.message!!)
    }

    // ── The letters ──

    @Test
    fun `the letters are cut with the columns, in slices a phone can hold`() {
        val long =
            mapOf(
                "six people" to band(width = 619.0, marks = people(6)),
                "twelve people" to twelve,
                "3000 points" to band(width = 3000.0, marks = people(31)),
                "3000 points, 30 high" to
                    band(
                        width = 3000.0,
                        height = 30.0,
                        centre = 10.0,
                        marks = emptyList(),
                        names = strip(name(UNSEWABLE, 60.0), top = 4.3, height = 22.0),
                    ),
            )
        for ((piece, cloth) in long) {
            for (density in listOf(2.0, 2.625, 3.0)) {
                val plan = plan(cloth, density)
                val finer = density * 2
                val names = cloth.names!!
                for (column in plan.columns) {
                    val path = "$piece at $density, column at ${column.x}"
                    val letters = checkNotNull(column.letters) { path }
                    assertTrue(path, letters.width <= 4096)
                    // How far around a pixel the shader looks for the edge of a letter: one point.
                    assertTrue(path, letters.x <= maxOf(0.0, column.drawnX - finer))
                    assertTrue(path, letters.x + letters.width >= minOf(plan.width * 2.0, column.drawnX + column.drawnWidth + finer))
                    assertTrue(path, letters.y <= (12 + names.top) * finer)
                    assertTrue(path, letters.y + letters.height >= (12 + names.top + names.height) * finer - 1e-6)
                    val said = listOf(letters.x, letters.y, letters.width, letters.height).map { it.toDouble() }
                    assertEquals(path, said, column.values("uNames"))
                }
            }
        }
    }

    @Test
    fun `there is no slice where no name is written`() {
        for (piece in listOf(band(names = null), patch(), sand(361.0))) assertNull(plan(piece).columns.first().letters)
    }

    // ── The names ──

    private fun named(vararg texts: String) =
        band(marks = people(texts.size), names = strip(*texts.mapIndexed { i, text -> name(text, 60.0 + i * 94) }.toTypedArray()))

    @Test
    fun `names are sewn along their letters, in the middle of their place, on their line`() {
        val plan = plan(named("Mara", "Zoé"))
        assertTrue(plan.unsewn.isEmpty())
        val (first, second) = namesOf(plan)
        val (at, pen) = first
        val mara = threadOfName(lines, "Mara", ClothData.Name.SIZE) as NameThreading.Sewn
        assertEquals(12 + 60 + mara.x, at[0], 1e-6)
        // Its feet stand half a thread over the line.
        assertEquals(12 + 114 + ClothData.Lettering.BASELINE - ClothData.Name.PEN, at[1] + at[3], 0.5)
        assertEquals(listOf(4.0, mara.thread.count.toDouble(), ClothData.Name.PEN, 3.0), pen)
        assertEquals(6.0, second.second[0], 0.0)
    }

    @Test
    fun `names stand on their strip's own line, however high the strip is`() {
        val high = band(marks = people(1), names = strip(name("Mara", 60.0), top = 114.0, height = 39.0))
        val (at, _) = namesOf(plan(high)).single()
        val line = 12 + 114 + (39 * ClothData.Lettering.BASELINE) / ClothData.Lettering.STRIP
        assertEquals(line - ClothData.Name.PEN, at[1] + at[3], 0.5)
    }

    @Test
    fun `no strip is read once all are sewn, and it stays whole for those a sign is missing from`() {
        assertTrue(plan(named("Mara", "Zoé")).columns.all { it.letters == null })
        val mixed = plan(named("Mara", "李娜", "Zoé 李"))
        assertEquals(listOf(1, 2), mixed.unsewn)
        assertTrue(mixed.columns.all { it.letters != null })
        assertEquals(1, namesOf(mixed).size)
    }

    @Test
    fun `a strip without a name has nothing to read`() {
        val plan = plan(band(names = strip()))
        assertTrue(plan.columns.all { it.letters == null })
        assertTrue(plan.unsewn.isEmpty())
    }

    @Test
    fun `names follow the size they are given, thread and all`() {
        val texts = strip(name("Ana", 60.0), name("Ana", 200.0, size = 25.5))
        val (small, large) = namesOf(plan(band(marks = emptyList(), names = texts)))
        assertEquals(1.5, large.first[3] / small.first[3], 1e-6)
        assertEquals(ClothData.Name.PEN * 1.5, large.second[2], 1e-6)
    }

    @Test
    fun `names count among the 8 marks a column can hold`() {
        val texts = Array(30) { name("Ana", 60.0 + it * 34) }
        val plan = plan(low.copy(names = strip(*texts, top = 8.0)))
        assertTrue(plan.columns.all { it.value("uMarkN") <= 8 })
        assertEquals(30, namesOf(plan).size)
    }

    @Test
    fun `bare cloth is left where there is nothing to sew`() {
        val plan = plan(named("", " "))
        assertTrue(namesOf(plan).isEmpty())
        assertTrue(plan.unsewn.isEmpty())
    }

    // ── The thread ──

    @Test
    fun `the thread has two rows a mark, its segments then the way along them`() {
        val marks = people(3)
        val plan = plan(band(marks = marks, names = null))
        val thread = plan.thread!!
        val sewn = marks.map { threadOf(it.strokes, it.side)!! }
        assertEquals(sewn.maxOf { it.count }, thread.width)
        assertEquals(6, thread.height)
        assertEquals(thread.width * thread.height * 4, thread.floats.size)
        val pens = plan.columns.flatMap { it.fours("uPens") }
        sewn.forEachIndexed { i, mark ->
            fun row(n: Int) = thread.floats.copyOfRange(n * thread.width * 4, n * thread.width * 4 + mark.count * 4)
            assertArrayEquals(mark.ends, row(i * 2), 0f)
            assertArrayEquals(mark.along, row(i * 2 + 1), 0f)
            val pen = listOf(i * 2.0, mark.count.toDouble(), threadRadius(54.0) * 0.95, 0.0)
            assertTrue("$pen in $pens", pen in pens)
        }
    }

    @Test
    fun `bare cloth is left where nothing is drawn`() {
        for (strokes in listOf(null, emptyList(), listOf(SignStroke("M nonsense", 6.0)))) {
            val mark = ClothMark(x = 100.0, side = 54.0, strokes = strokes, stitch = ClothStitch.SATIN)
            val plan = plan(band(marks = listOf(mark)))
            assertNull(plan.thread)
            assertEquals(0.0, plan.columns.first().value("uMarkN"), 0.0)
            assertNull(plan(patch(strokes = strokes)).thread)
        }
        assertNull(plan(ClothTongue(TongueEnd.ROUND)).thread)
    }

    @Test
    fun `every difficult drawing gives finite numbers`() {
        for ((name, strokes) in hard) {
            val mark = ClothMark(x = 100.0, side = 54.0, strokes = strokes, stitch = ClothStitch.STEM)
            for (piece in listOf(band(marks = listOf(mark)), patch(strokes = strokes))) {
                val plan = plan(piece)
                assertNotNull(name, plan.thread)
                assertTrue(name, plan.thread!!.floats.all { it.isFinite() })
                assertTrue(
                    name,
                    plan.columns
                        .first()
                        .uniforms
                        .all { uniform -> uniform.values.all { it.isFinite() } },
                )
            }
        }
    }

    // ── The stitches ──

    @Test
    fun `each stitch reaches its mark's uniform, with its own width of thread`() {
        val three = ClothStitch.entries.mapIndexed { i, stitch -> ClothMark(60.0 + i * 94, 48.0, drawing(i), stitch) }
        val plan = plan(band(marks = three, names = null))
        val pens = plan.columns.flatMap { it.fours("uPens") }.associate { it[0] to (it[2] to it[3]) }
        val radius = threadRadius(48.0)
        assertEquals(
            listOf(radius * 0.95 to 0.0, radius * 1.05 to 1.0, radius * 1.35 to 2.0),
            listOf(0.0, 2.0, 4.0).map { pens[it] },
        )
    }

    @Test
    fun `a patch's thread is left as it was`() {
        val pens = plan(patch(radius = 60.0)).columns.first().fours("uPens")
        assertEquals(listOf(listOf(0.0, threadOf(people[1], 60.0)!!.count.toDouble(), 3.0, 0.0)), pens)
    }

    // ── The cotton ──

    private fun unit(colour: List<Int>) = colour.map { it / 255.0 }

    @Test
    fun `the cotton takes the colours of the day or the night`() {
        for ((night, colours) in listOf(false to ClothData.DAY, true to ClothData.NIGHT)) {
            val plan = plan(band(), night = night)
            assertEquals(listOf(if (night) 1.0 else 0.0), plan.uniform("uNight"))
            assertEquals(unit(colours.dark), plan.uniform("uDark"))
            assertEquals(unit(colours.light), plan.uniform("uLight"))
            assertEquals(unit(colours.thread), plan.uniform("uYarn"))
            assertEquals(unit(colours.hem), plan.uniform("uHem"))
            assertEquals(listOf(colours.names), plan.uniform("uInk"))
        }
    }

    @Test
    fun `the cloth, its middle and its names are placed in the picture`() {
        val ends = plan(band(ends = true))
        assertEquals(listOf(12.0, 12.0, 405.0, 158.0), ends.uniform("uCloth"))
        assertEquals(listOf(208.5, 88.0), ends.uniform("uCentre"))
        assertEquals(listOf(1.0), ends.uniform("uEnds"))
        assertEquals(listOf(0.0, 0.0), ends.uniform("uTongue"))
        val bare = plan(band(names = null))
        assertEquals(listOf(0.0), bare.uniform("uEnds"))
        assertEquals(listOf(0.0, 0.0, 0.0, 0.0), bare.uniform("uNames"))
    }

    @Test
    fun `the cotton reaches as far around its drawings as the thread pulls it down`() {
        assertEquals(listOf(DENT), plan(band()).uniform("uReach"))
    }

    @Test
    fun `a tongue hangs`() {
        val round = plan(ClothTongue(TongueEnd.ROUND))
        assertEquals(listOf(86.0, 0.0), round.uniform("uTongue"))
        assertEquals(listOf(12.0, 12.0, 184.0, 262.0), round.uniform("uCloth"))
        assertEquals(listOf(98.0, 174.0), round.uniform("uCentre"))
        assertEquals(listOf(82.0, 36.0), plan(ClothTongue(TongueEnd.SPLIT)).uniform("uTongue"))
    }

    // ── The patch ──

    @Test
    fun `a patch fits its drawing by the stitching, and moves it for two shapes`() {
        val line = listOf(SignStroke("M0,100 L200,100", 6.0))

        fun place(
            shape: PatchShape,
            stitching: Int = 4,
        ) = plan(patch(shape = shape, stitching = stitching, strokes = line))
            .columns
            .first()
            .fours("uMarks")
            .first()
            .map { (it * 1000).roundToInt() / 1000.0 }

        assertEquals(listOf(70.0, 70.0, 30.0, 0.0), place(PatchShape.ROUND))
        assertEquals(listOf(70.0, 70.0, 32.4, 0.0), place(PatchShape.ROUND, stitching = 2))
        assertEquals(listOf(70.0, 71.8, 30.0, 0.0), place(PatchShape.PENTAGON))
        assertEquals(listOf(70.0, 66.4, 30.0, 0.0), place(PatchShape.SHIELD))
    }

    @Test
    fun `a patch reaches as far around its drawing as the ground clears for it`() {
        // 1.3 half widths of thread (.05 of the radius, 1.15 at least), then .16 of the radius.
        assertEquals(1.3 * 3 + 9.6, plan(patch(radius = 60.0)).uniform("uReach").single(), 1e-6)
        assertEquals(1.3 * 1.15 + 3.2, plan(patch(radius = 20.0)).uniform("uReach").single(), 1e-6)
    }

    @Test
    fun `a patch carries its threads and its edge`() {
        val plan = plan(patch())
        val colours = ClothData.THREAD_SETS.getValue(PatchThreads.GARANCE)
        assertEquals(listOf(60.0), plan.uniform("uRadius"))
        assertEquals(listOf(4.0), plan.uniform("uStitching"))
        assertEquals(listOf(0.0), plan.uniform("uGround"))
        assertEquals(listOf(0.0), plan.uniform("uScallopN"))
        assertEquals(unit(colours.cloth), plan.uniform("uBase"))
        assertEquals(unit(colours.border), plan.uniform("uEdge"))
        assertEquals(unit(colours.drawing), plan.uniform("uYarn"))
        assertEquals(1441 * 4, plan.outline!!.size)
        assertNull(plan(band()).outline)
    }

    @Test
    fun `a patch's border closes on itself, in whole numbers of threads and an even number of lobes`() {
        val plan = plan(patch(scallop = listOf(listOf(1, 2, 3), listOf(4, 5, 6))))
        val (round, lobes, top) = plan.uniform("uRound")
        assertEquals(0.0, lobes % 2, 0.0)
        assertEquals(lobesOf(round, 60.0).toDouble(), lobes, 0.0)
        assertTrue(top > round / 2)
        val (coarse, fine, thread, step) = plan.uniform("uTurns")
        for (turns in listOf(coarse * round, fine * round, thread * round, round / step)) {
            assertEquals(turns.roundToInt().toDouble(), turns, 1e-6)
        }
        assertEquals(listOf(2.0), plan.uniform("uScallopN"))
        assertEquals(unit(listOf(1, 2, 3, 4, 5, 6)), plan.uniform("uScallop"))
    }

    @Test
    fun `a patch has no scallop without a colour, and refuses more than it can hold`() {
        val none = plan(patch(scallop = emptyList()))
        val plain = plan(patch())
        assertArrayEquals(plain.outline, none.outline, 0f)
        assertEquals(
            plain.columns
                .first()
                .uniforms
                .map { it.name to it.values.toList() },
            none.columns
                .first()
                .uniforms
                .map { it.name to it.values.toList() },
        )
        val five = List(5) { listOf(0, 0, 0) }
        val failure = assertThrows(IllegalArgumentException::class.java) { plan(patch(scallop = five)) }
        assertTrue(failure.message, "scallop" in failure.message!!)
    }

    // ── The sand ──

    @Test
    fun `the sand is one column at the density itself`() {
        val column = plan(sand(361.0)).columns.single()
        assertEquals(listOf(0, 1083, 0, 1083, 1083), listOf(column.x, column.width, column.drawnX, column.drawnWidth, column.drawnHeight))
        assertNull(column.letters)
        assertEquals(3.0, plan(sand(361.0)).perPoint, 0.0)
    }

    @Test
    fun `a smaller side is the same sand`() {
        val large = plan(sand(361.0))
        val small = plan(sand(300.0))
        assertEquals(900, small.width)
        assertEquals(
            large.columns
                .first()
                .uniforms
                .map { it.name to it.values.toList() },
            small.columns
                .first()
                .uniforms
                .map { it.name to it.values.toList() },
        )
        assertArrayEquals(large.thread!!.floats, small.thread!!.floats, 0f)
    }

    @Test
    fun `the sand has one texel a stone, however many there are`() {
        val crowd = List(70) { RingPebble(day = 1 + it % 31, intensity = it % 3 + 1) }
        val plan = plan(sand(361.0, crowd))
        val thread = plan.thread!!
        assertEquals(listOf(70.0), plan.uniform("uStoneN"))
        assertEquals(64, thread.width)
        assertEquals(2, thread.height)
        ringOf(crowd).forEachIndexed { i, seat ->
            val texel = floatArrayOf(seat.x.toFloat(), seat.y.toFloat(), (seat.width / 2).toFloat(), crowd[i].intensity.toFloat())
            assertArrayEquals(texel, thread.floats.copyOfRange(i * 4, i * 4 + 4), 0f)
        }
    }

    @Test
    fun `the sand can be empty`() {
        val plan = plan(sand(361.0, emptyList()))
        assertNull(plan.thread)
        assertEquals(listOf(0.0), plan.uniform("uStoneN"))
    }

    private companion object {
        /** A name the alphabet lacks a sign of: it keeps the strip, and sews nothing. */
        const val UNSEWABLE = "李"

        /** How far from a drawing its thread still changes the cloth. */
        const val DENT = 7.0
    }
}
