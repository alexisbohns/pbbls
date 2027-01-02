package app.pbbls.android.core.ui.stones

import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.StoneFields
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.detailClass
import app.pbbls.android.core.common.stones.polarityOf
import app.pbbls.android.core.common.stones.sizeOf
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePictureSize
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w600dp-h900dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StonePictureImageTest {
    @get:Rule
    val compose = createComposeRule()

    /** Pictures given by hand. */
    private class ShownPictures : StonePicturing by FakeStonePictures() {
        val shown = MutableStateFlow<Map<StonePictureJob, StonePicture>>(emptyMap())
        val asked = mutableListOf<StonePictureJob>()
        val left = mutableListOf<StonePictureJob>()
        var away: () -> Float = { error("nobody asked") }

        /** Those asked for now, each with its distance. */
        val asking = mutableListOf<Pair<StonePictureJob, () -> Float>>()

        /** Holds the flow, so that only what composition peeked at is on screen. */
        var isSilent = false

        override fun peek(job: StonePictureJob): StonePicture = shown.value[job] ?: StonePicture.Waiting

        override fun ask(
            job: StonePictureJob,
            away: () -> Float,
        ): Flow<StonePicture> {
            asked += job
            this.away = away
            val pictures = MutableStateFlow(peek(job)).also { flows[job] = it }
            val asker = job to away
            return flow {
                asking += asker
                if (isSilent) awaitCancellation()
                emitAll(pictures)
            }.onCompletion {
                left += job
                asking -= asker
            }
        }

        private val flows = mutableMapOf<StonePictureJob, MutableStateFlow<StonePicture>>()

        fun show(
            job: StonePictureJob,
            picture: StonePicture,
        ) {
            shown.value += job to picture
            flows[job]?.value = picture
        }
    }

    private val pictures = ShownPictures()
    private val fields by lazy {
        val assets = ApplicationProvider.getApplicationContext<Application>().assets
        StoneFields { assets.open("stones/$it") }
    }

    /** Setting equal inputs composes again too, as a list row does. */
    private var inputs by mutableStateOf(inputsOf(displayed = 56), neverEqualPolicy())
    private var size by mutableStateOf(ValenceSizeGroup.MEDIUM)
    private var polarity by mutableStateOf(ValencePolarity.HIGHLIGHT)
    private var width by mutableStateOf(56.dp)
    private var density by mutableFloatStateOf(2f)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private var isNight by mutableStateOf(false)
    private var isThere by mutableStateOf(true)
    private var hiddenUntilDrawn = false
    private var scale by mutableFloatStateOf(1f)
    private var place by mutableStateOf(IntOffset.Zero)
    private var isPlaced by mutableStateOf(true)
    private var modifier: Modifier = Modifier
    private var window = IntSize.Zero
    private var compositions = 0

    /** A composable adds to its modifier once each time it is composed. */
    private inner class CountingModifier(
        private val counted: Modifier,
    ) : Modifier by counted {
        // An override cannot be the extension this check wants.
        @Suppress("ModifierFactoryExtensionFunction")
        override fun then(other: Modifier): Modifier {
            compositions++
            return counted.then(other)
        }
    }

    private fun inputsOf(
        displayed: Int,
        families: List<String> = listOf("peace", "joy"),
        strokes: List<SignStroke> = listOf(SignStroke("M 40 100 L 160 100", 6.0)),
        positiveness: Int = 1,
        intensity: Int = 2,
    ) = StoneInputs(positiveness, intensity, families, strokes, "421bf91a-431b-4aad-801b-f5f4411bf787", displayed)

    /** The stone in the middle of a [GROUND] square twice as large, so that what overflows its box is seen. */
    private fun show(stones: StonePicturing? = pictures) {
        compose.setContent {
            val uiMode = if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val configuration = Configuration(LocalConfiguration.current).also { it.uiMode = uiMode }
            Themed(configuration) {
                window = LocalWindowInfo.current.containerSize
                CompositionLocalProvider(
                    LocalDensity provides Density(density),
                    LocalLayoutDirection provides direction,
                    LocalStonePictures provides (stones ?: LocalStonePictures.current),
                ) {
                    Box(
                        Modifier.size(width * 2f).background(GROUND).testTag(FRAME),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isThere) {
                            StonePictureImage(
                                inputs = inputs,
                                size = size,
                                polarity = polarity,
                                width = width,
                                modifier = CountingModifier(Modifier.offset { place }.testTag(STONE).then(modifier)),
                                scale = { scale },
                                hiddenUntilDrawn = hiddenUntilDrawn,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun Themed(
        configuration: Configuration,
        content: @Composable () -> Unit,
    ) = CompositionLocalProvider(LocalConfiguration provides configuration) { PebblesTheme(content = content) }

    private fun job() = StonePictureJob(inputs, density, isNight)

    private fun pixels(): PixelMap {
        compose.waitForIdle()
        return compose.onNodeWithTag(FRAME).captureToImage().toPixelMap()
    }

    private fun PixelMap.middle() = this[width / 2, height / 2]

    /** A corner of the picture, well out of the stone's box. */
    private fun PixelMap.outOfTheBox() = this[(width * 0.15f).roundToInt(), (height * 0.15f).roundToInt()]

    private fun flat(
        colour: Color,
        side: Int = 168,
    ) = ImageBitmap(side, side).also {
        Canvas(it).drawRect(0f, 0f, side.toFloat(), side.toFloat(), Paint().apply { color = colour })
    }

    private fun ready(
        image: ImageBitmap,
        exact: Boolean = true,
    ) = StonePicture.Ready(image, exact)

    /** What the renderer would make of a stone all in one colour: the engine's own outline, y up, in a square of three units. */
    private fun engineOutline(
        inputs: StoneInputs,
        density: Float,
        colour: Color,
    ): ImageBitmap {
        val side = StonePictureSize(detailClass(inputs.displayed), inputs.displayed, density).side
        val unit = side / 3f
        val path = Path()
        fields.of(sizeOf(inputs.intensity), polarityOf(inputs.positiveness)).points.forEachIndexed { i, point ->
            val x = side / 2f + point.x.toFloat() * unit
            val y = side / 2f - point.y.toFloat() * unit
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return ImageBitmap(side, side).also {
            Canvas(it).drawPath(
                path,
                Paint().apply {
                    color = colour
                    isAntiAlias = true
                },
            )
        }
    }

    /** How much of each pixel a shape of this [colour] covers, over [GROUND]. */
    private fun PixelMap.coverage(colour: Color): FloatArray {
        val whole = colour.red + colour.green + colour.blue
        return FloatArray(width * height) { i -> this[i % width, i / width].let { (it.red + it.green + it.blue) / whole } }
    }

    /** How far apart two shapes' edges are, on average, in pixels: the area they do not share, along their contour. */
    private fun edgesApart(
        a: FloatArray,
        b: FloatArray,
        contour: Float,
    ): Float = a.indices.sumOf { abs(a[it] - b[it]).toDouble() }.toFloat() / contour

    @Test
    fun `hidden until drawn, nothing stands for the picture, which then fades in`() {
        hiddenUntilDrawn = true
        show()
        assertColour(GROUND, pixels().middle())

        compose.mainClock.autoAdvance = false
        pictures.show(job(), ready(flat(Color.Red)))
        compose.mainClock.advanceTimeBy(180)
        val halfway =
            compose
                .onNodeWithTag(FRAME)
                .captureToImage()
                .toPixelMap()
                .middle()
        assertTrue("$halfway", halfway != GROUND && halfway != Color.Red)
        compose.mainClock.autoAdvance = true

        assertColour(Color.Red, pixels().middle())
    }

    @Test
    fun `hidden until drawn, a picture in memory is there at the first frame`() {
        hiddenUntilDrawn = true
        pictures.show(job(), ready(flat(Color.Red)))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PebblesTheme {
                CompositionLocalProvider(LocalDensity provides Density(2f), LocalStonePictures provides pictures) {
                    Box(Modifier.size(width * 2f).background(GROUND).testTag(FRAME), contentAlignment = Alignment.Center) {
                        StonePictureImage(inputs, size, polarity, width, hiddenUntilDrawn = true)
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame()

        assertColour(
            Color.Red,
            compose
                .onNodeWithTag(FRAME)
                .captureToImage()
                .toPixelMap()
                .middle(),
        )
    }

    @Test
    fun `while waiting, the outline is filled with the main family's first colour`() {
        show()
        assertColour(PEACE, pixels().middle())
    }

    @Test
    fun `without a family it knows, the silhouette is grey`() {
        inputs = inputs.copy(families = listOf("wonder"))
        show()
        assertColour(Color(0xFF868686), pixels().middle())
    }

    @Test
    fun `without a provider the silhouette stays`() {
        show(stones = null)
        assertColour(PEACE, pixels().middle())
    }

    @Test
    fun `the picture's stone falls on the outline, whatever the valence, size and density`() {
        show()
        for (at in listOf(1f, 2f, 2.625f, 3.5f)) {
            for (sizeGroup in ValenceSizeGroup.entries) {
                for (sign in listOf(-1, 0, 1)) {
                    for (wide in listOf(34, 54, 240)) {
                        assertOnTheOutline(at, sizeGroup, sign, wide.dp)
                    }
                }
            }
        }
    }

    private fun assertOnTheOutline(
        at: Float,
        sizeGroup: ValenceSizeGroup,
        positiveness: Int,
        wide: Dp,
        displayed: Int = longestSide(sizeGroup, wide).value.roundToInt(),
        pictureOf: Int = displayed,
        within: Float = 0.6f,
    ) {
        density = at
        size = sizeGroup
        polarity = POLARITIES.getValue(positiveness)
        width = wide
        inputs = inputsOf(displayed, positiveness = positiveness, intensity = sizeGroup.ordinal + 1)
        val outline = pixels().coverage(PEACE)
        assertTrue("no silhouette", outline.sum() > 0)

        val image = engineOutline(inputs.copy(displayed = pictureOf), minOf(at, 3f), Color.White)
        pictures.show(job(), ready(image, exact = pictureOf == displayed))
        val stone = pixels().coverage(Color.White)

        val side = longestSide(sizeGroup, wide).value * at
        val apart = edgesApart(outline, stone, contour = side * 2.8f)
        assertTrue("$sizeGroup $positiveness at $wide x $at: $apart px apart", apart < within)
    }

    @Test
    fun `another size of the stone is scaled onto the outline`() {
        show()
        assertOnTheOutline(2f, ValenceSizeGroup.LARGE, positiveness = 1, wide = 67.dp, pictureOf = 240)
        // Grown twice, its edge is softer, which counts as distance.
        assertOnTheOutline(2f, ValenceSizeGroup.SMALL, positiveness = -1, wide = 112.dp, pictureOf = 56, within = 0.8f)
    }

    @Test
    fun `the width decides where a picture named for another size is drawn`() {
        show()
        assertOnTheOutline(2f, ValenceSizeGroup.LARGE, positiveness = 0, wide = 100.dp, displayed = 80)
    }

    @Test
    fun `the picture leaves its box without moving anything`() {
        show()
        val before = compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot()
        assertColour(GROUND, pixels().outOfTheBox())

        pictures.show(job(), ready(flat(Color.White)))

        assertColour(Color.White, pixels().outOfTheBox())
        assertEquals(before, compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot())

        pictures.show(job(), StonePicture.Failed)
        assertColour(GROUND, pixels().outOfTheBox())
        assertEquals(before, compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot())
    }

    @Test
    fun `only the box is touched, not the picture around it`() {
        var clicks = 0
        modifier = Modifier.clickable { clicks++ }
        pictures.show(job(), ready(flat(Color.White)))
        show()
        val frame = compose.onNodeWithTag(FRAME)

        frame.performTouchInput { click(Offset(width * 0.15f, height * 0.5f)) }
        assertEquals(0, clicks)

        frame.performTouchInput { click(center) }
        assertEquals(1, clicks)
    }

    @Test
    fun `it says nothing to TalkBack by itself`() {
        show()
        val said = compose.onNodeWithTag(STONE).fetchSemanticsNode().config
        assertNull(said.getOrNull(SemanticsProperties.ContentDescription))
        assertNull(said.getOrNull(SemanticsProperties.Role))
    }

    @Test
    fun `a stone that failed keeps its silhouette, with its sign in white`() {
        show()
        assertColour(PEACE, pixels().middle())

        pictures.show(job(), StonePicture.Failed)

        val map = pixels()
        assertColour(Color.White, map.middle())
        // The stroke ends at 160 of the drawing's 200, which take 0.84 of half the box: 0.252 from the middle.
        val half = 56f
        assertColour(Color.White, map[map.width / 2 + (0.24f * half).roundToInt(), map.height / 2])
        assertColour(PEACE, map[map.width / 2 + (0.34f * half).roundToInt(), map.height / 2])
        assertColour(PEACE, map[map.width / 2, map.height / 2 + (0.1f * half).roundToInt()])
    }

    @Test
    fun `a stone that failed without a sign, or with one that cannot be read, is its silhouette`() {
        inputs = inputs.copy(strokes = emptyList())
        pictures.show(job(), StonePicture.Failed)
        show()
        assertColour(PEACE, pixels().middle())

        inputs = inputs.copy(strokes = listOf(SignStroke("nonsense", 6.0)))
        pictures.show(job(), StonePicture.Failed)
        assertColour(PEACE, pixels().middle())
    }

    @Test
    fun `a stone that failed may still get its picture`() {
        pictures.show(job(), StonePicture.Failed)
        show()
        pictures.show(job(), ready(flat(Color.Red)))
        assertColour(Color.Red, pixels().middle())
    }

    @Test
    fun `a picture already there is on the first frame`() {
        pictures.isSilent = true
        pictures.show(job(), ready(flat(Color.Red)))
        show()
        assertColour(Color.Red, pixels().middle())
    }

    @Test
    fun `another stone never wears the picture of the one before`() {
        pictures.show(job(), ready(flat(Color.Red)))
        show()
        assertColour(Color.Red, pixels().middle())

        pictures.isSilent = true
        inputs = inputs.copy(families = listOf("anger"))
        assertColour(Color(0xFF8E4242), pixels().middle())
        assertEquals(1, pictures.left.size)
    }

    @Test
    fun `the theme and the density ask for their own picture`() {
        show()
        isNight = true
        compose.waitForIdle()
        density = 3f
        compose.waitForIdle()

        val expected = listOf(2f to false, 2f to true, 3f to true).map { (at, night) -> StonePictureJob(inputs, at, night) }
        assertEquals(expected, pictures.asked)
        assertEquals(expected.dropLast(1), pictures.left)
    }

    @Test
    fun `the same stone composed again asks for nothing, and leaving stops asking`() {
        show()

        inputs = inputs.copy(families = inputs.families.toList(), strokes = inputs.strokes.map { it.copy() })
        compose.waitForIdle()

        assertEquals(2, compositions)
        assertEquals(1, pictures.asked.size)
        assertEquals(0, pictures.left.size)

        isThere = false
        compose.waitForIdle()
        assertEquals(1, pictures.left.size)
    }

    @Test
    fun `neither the silhouette, its sign nor the picture is mirrored from right to left`() {
        inputs = inputs.copy(strokes = listOf(SignStroke("M 40 40 L 100 100", 6.0)))
        val states = listOf(StonePicture.Waiting, StonePicture.Failed, ready(engineOutline(inputs, density, Color.Red)))
        show()
        for (state in states) {
            direction = LayoutDirection.Ltr
            pictures.show(job(), state)
            val leftToRight =
                pixels().run {
                    assertTrue(
                        "$state looks the same mirrored",
                        (0 until width).any { this[it, height / 3] != this[width - 1 - it, height / 3] },
                    )
                    buffer.copyOf()
                }
            direction = LayoutDirection.Rtl
            assertTrue("$state is mirrored", leftToRight.contentEquals(pixels().buffer))
        }
    }

    @Test
    fun `it grows without being composed again`() {
        show()
        val before = pixels().coverage(PEACE).sum()
        assertEquals(1, compositions)

        scale = 1.2f

        assertEquals(1.44f, pixels().coverage(PEACE).sum() / before, 0.03f)
        assertEquals(1, compositions)
    }

    @Test
    fun `it says how far it is from the middle of the window, as it moves, without being composed again`() {
        show()

        fun expected() = hypot(112f + place.x - window.width / 2f, 112f + place.y - window.height / 2f)
        assertTrue(window.width > 0)
        assertEquals(expected(), pictures.away(), 1f)

        place = IntOffset(30, 400)
        compose.waitForIdle()
        assertEquals(expected(), pictures.away(), 1f)
        assertEquals(1, compositions)
    }

    private fun awayAt(at: IntOffset): Float {
        place = at
        compose.waitForIdle()
        return pictures.away()
    }

    @Test
    fun `a stone out of the window comes after those in it, the nearest first`() {
        show()
        val halfway = window.height / 2 - 112
        val inACorner = awayAt(IntOffset.Zero)
        val offTheSide = awayAt(IntOffset(-300, halfway))
        val furtherOff = awayAt(IntOffset(-400, halfway))
        assertTrue("$offTheSide comes before $inACorner", offTheSide > inACorner)
        assertTrue("$furtherOff comes before $offTheSide", furtherOff > offTheSide)
    }

    @Test
    fun `a stone partly in the window is in it`() {
        show()
        val halfway = window.height / 2 - 112
        // Its box starts 56 px into the frame and is 112 px wide: 1 px of it is left, then none.
        assertEquals(window.width / 2f + 55, awayAt(IntOffset(-167, halfway)), 1f)
        assertTrue(awayAt(IntOffset(-168, halfway)) > 100_000)
    }

    @Test
    fun `in a list, only the rows on screen ask, and each knows where it is`() {
        val rows = List(50) { inputs.copy(pebbleId = "pebble-$it") }
        lateinit var list: LazyListState
        compose.setContent {
            PebblesTheme {
                window = LocalWindowInfo.current.containerSize
                list = rememberLazyListState()
                CompositionLocalProvider(LocalStonePictures provides pictures) {
                    LazyColumn(Modifier.fillMaxSize(), list) {
                        items(rows, key = { it.pebbleId }) { StonePictureImage(it, size, polarity, 100.dp) }
                    }
                }
            }
        }
        for (row in listOf(0, 30, 12, 49, 3)) {
            compose.runOnIdle { runBlocking { list.scrollToItem(row) } }
            compose.waitForIdle()

            val visible = list.layoutInfo.visibleItemsInfo
            assertTrue("the list did not move to $row", visible.any { it.index == row })
            val expected =
                visible.associate {
                    rows[it.index].pebbleId to hypot(100f - window.width / 2f, it.offset + it.size / 2f - window.height / 2f)
                }
            assertEquals(expected.keys.sorted(), pictures.asking.map { it.first.inputs.pebbleId }.sorted())
            for ((job, away) in pictures.asking) assertEquals(expected.getValue(job.inputs.pebbleId), away(), 1f)
        }
    }

    private val rows = List(100) { inputs.copy(pebbleId = "pebble-$it") }
    private val scroll = ScrollState(0)

    /** Rows of 100 dp all composed at once, as in a soul's or a collection's list, in a window of 900 dp. */
    private fun showColumn() {
        compose.setContent {
            PebblesTheme {
                window = LocalWindowInfo.current.containerSize
                CompositionLocalProvider(LocalStonePictures provides pictures) {
                    Column(
                        Modifier
                            .testTag(FRAME)
                            .background(GROUND)
                            .fillMaxSize()
                            .verticalScroll(scroll),
                    ) {
                        rows.forEach { StonePictureImage(it, size, polarity, 100.dp, CountingModifier(Modifier)) }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(IntSize(1200, 1800), window)
    }

    private fun scrollTo(dp: Int) {
        compose.runOnIdle { runBlocking { scroll.scrollTo(dp * 2) } }
        compose.waitForIdle()
        assertEquals(dp * 2, scroll.value)
    }

    private fun askingRows() =
        pictures.asking
            .map {
                it.first.inputs.pebbleId
                    .removePrefix("pebble-")
                    .toInt()
            }.sorted()

    @Test
    fun `in a column that composes all its rows, only those within 800 dp of the window ask`() {
        showColumn()
        assertEquals((0..16).toList(), askingRows())

        scrollTo(950)
        assertEquals((1..26).toList(), askingRows())

        scrollTo(5000)
        assertEquals((42..66).toList(), askingRows())
        assertEquals("those that left have stopped", (0..26).toList(), pictures.left.map { rows.indexOf(it.inputs) }.sorted())

        scrollTo(0)
        assertEquals((0..16).toList(), askingRows())
        assertEquals("scrolling composes nothing", rows.size, compositions)
    }

    @Test
    fun `a stone that comes back shows the picture kept in memory, from its first frame`() {
        val job = StonePictureJob(rows[0], 2f, false)
        pictures.show(job, ready(flat(Color.Red, side = 300)))
        showColumn()
        assertColour(Color.Red, pixels()[100, 100])
        scrollTo(5000)

        // Whatever the queue says comes too late: only what is in memory can be there.
        pictures.isSilent = true
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { scroll.dispatchRawDelta(-10_000f) }
        compose.mainClock.advanceTimeByFrame()
        assertColour(Color.Red, compose.onNodeWithTag(FRAME).captureToImage().toPixelMap()[100, 100])
    }

    @Test
    fun `a stone that leaves lets go of its picture`() {
        val job = StonePictureJob(rows[0], 2f, false)
        pictures.show(job, ready(flat(Color.Red, side = 300)))
        showColumn()
        scrollTo(5000)

        pictures.isSilent = true
        pictures.shown.value = emptyMap()
        scrollTo(0)
        assertColour(PEACE, pixels()[100, 100])
    }

    @Test
    fun `a pager's next page asks before it is seen`() {
        compose.setContent {
            PebblesTheme {
                CompositionLocalProvider(LocalStonePictures provides pictures) {
                    HorizontalPager(rememberPagerState { 5 }, beyondViewportPageCount = 1) {
                        Box(Modifier.fillMaxSize()) { StonePictureImage(rows[it], size, polarity, 100.dp) }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(listOf(0, 1), askingRows())
    }

    /** Beside the window, above it and below: the margin is the same on every side. */
    @Test
    fun `it asks within 800 dp on every side, and never before it is placed`() {
        isPlaced = false
        modifier =
            Modifier.layout { measurable, constraints ->
                val stone = measurable.measure(constraints)
                layout(stone.width, stone.height) { if (isPlaced) stone.place(0, 0) }
            }
        show()
        assertEquals(emptyList<Any>(), pictures.asked)
        isPlaced = true
        compose.waitForIdle()
        assertEquals(1, pictures.asking.size)

        // Its box is 112 px wide and starts at 56; the margin is 1600.
        val sides =
            listOf(
                IntOffset(-1600 - 112 - 56, 0) to IntOffset(-1, 0),
                IntOffset(window.width + 1600 - 56, 0) to IntOffset(1, 0),
                IntOffset(0, -1600 - 112 - 56) to IntOffset(0, -1),
                IntOffset(0, window.height + 1600 - 56) to IntOffset(0, 1),
            )
        for ((edge, out) in sides) {
            place = edge
            compose.waitForIdle()
            assertEquals("$edge", 0, pictures.asking.size)
            place = edge - out
            compose.waitForIdle()
            assertEquals("just inside $edge", 1, pictures.asking.size)
        }
    }

    @Test
    fun `it waits for a window with a size, and looks again when the window grows`() {
        var room by mutableStateOf(IntSize.Zero)
        val given =
            object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize get() = room
            }
        compose.setContent {
            PebblesTheme {
                CompositionLocalProvider(LocalStonePictures provides pictures, LocalWindowInfo provides given) {
                    Box(Modifier.offset { IntOffset(0, 1700) }) { StonePictureImage(inputs, size, polarity, 56.dp) }
                }
            }
        }
        for ((height, askers) in listOf(0 to 0, 100 to 0, 101 to 1, 0 to 1, 100 to 0)) {
            room = IntSize(if (height == 0) 0 else 1200, height)
            compose.waitForIdle()
            assertEquals("a window $height high", askers, pictures.asking.size)
        }
    }

    private fun assertColour(
        expected: Color,
        actual: Color,
    ) {
        val apart = maxOf(abs(expected.red - actual.red), abs(expected.green - actual.green), abs(expected.blue - actual.blue))
        assertTrue("expected $expected, was $actual", apart < 0.02f)
    }

    private fun longestSide(
        sizeGroup: ValenceSizeGroup,
        wide: Dp,
    ): Dp = wide * BOXES.getValue(sizeGroup).let { max(it.width, it.height).toFloat() / it.width }

    private companion object {
        const val FRAME = "frame"
        const val STONE = "stone"
        val GROUND = Color.Black
        val PEACE = Color(0xFF487C5A)
        val POLARITIES = mapOf(-1 to ValencePolarity.LOWLIGHT, 0 to ValencePolarity.NEUTRAL, 1 to ValencePolarity.HIGHLIGHT)

        /** The outline files' own sizes. */
        val BOXES =
            mapOf(
                ValenceSizeGroup.SMALL to IntSize(337, 270),
                ValenceSizeGroup.MEDIUM to IntSize(350, 350),
                ValenceSizeGroup.LARGE to IntSize(335, 400),
            )
    }
}
