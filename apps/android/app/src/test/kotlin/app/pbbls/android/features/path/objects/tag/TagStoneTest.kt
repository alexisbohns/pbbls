package app.pbbls.android.features.path.objects.tag

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePictures
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.data.stones.StoneStudio
import app.pbbls.android.core.data.stones.StoneStudios
import app.pbbls.android.core.data.stones.StudioBirth
import app.pbbls.android.core.data.stones.StudioLight
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.testing.FakeStonePictureStore
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** The stone a tag lays, as the queue hears of it: on the Path, then on the page the tag opens. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TagStoneTest {
    @get:Rule
    val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lone by mutableStateOf(ObjectFixtures.noPhotoWords())
    private var width by mutableStateOf(PATH)
    private var shown by mutableStateOf(true)

    /** Null before the emotions are loaded. */
    private var families by mutableStateOf<List<String>?>(listOf("pride"))

    @After
    fun stop() = scope.cancel()

    private fun show(stones: StonePicturing) {
        compose.setContent {
            PebblesTestHarness(stones = stones) {
                PebblesTheme {
                    Box(Modifier.fillMaxSize()) {
                        if (shown) {
                            Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                                TagObject.Draw(lone, width, ObjectFixtures.context(lone).copy(families = families), Modifier)
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The colour at the middle of the lone tag's stone: the tag begins 22u down, its stone 20u under that, 44u tall. */
    private fun stoneColour(): Color {
        val map = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        return map[map.width / 2, map.width * 64 / 100]
    }

    /** Draws the first stone red, and never ends the next. */
    private inner class OneStoneStudio : StoneStudio {
        val drawn = mutableListOf<StonePictureJob>()
        override val doubtful = emptySet<StoneMaterial>()

        override suspend fun paint(job: StonePictureJob): Bitmap? {
            drawn += job
            if (drawn.size > 1) awaitCancellation()
            return createBitmap(60, 60).apply { eraseColor(RED.toArgb()) }
        }

        override suspend fun light(job: StonePictureJob): StudioLight? = null

        override suspend fun birth(job: StonePictureJob): StudioBirth? = null

        override suspend fun prepareBirth(like: StoneInputs) = Unit

        override suspend fun prepare(material: StoneMaterial) = Unit

        override suspend fun close() = Unit
    }

    @Test
    fun `a tag that opens lays its Path stone, larger, from the first frame until its own is drawn`() {
        val studio = OneStoneStudio()
        val pictures = StonePictures(StoneStudios { studio }, FakeStonePictureStore(), scope, Dispatchers.Main.immediate)
        show(pictures)
        compose.waitUntil { studio.drawn.size == 1 && stoneColour() == RED }

        shown = false
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            width = OPENED
            shown = true
            Snapshot.sendApplyNotifications()
        }
        // One to compose, one to draw.
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        assertEquals("the first frame", RED, stoneColour())

        compose.mainClock.autoAdvance = true
        compose.waitUntil { studio.drawn.size == 2 }
        assertEquals("while its own is drawn", RED, stoneColour())
        val (path, opened) = studio.drawn.map { it.inputs.displayed }
        assertEquals("44 tag units of each", (PATH.value * 0.44f).toInt() to (OPENED.value * 0.44f).toInt(), path to opened)
    }

    @Test
    fun `without the emotions it waits, and asks for nothing`() {
        families = null
        val stones = FakeStonePictures()
        show(stones)
        assertEquals(emptyList<Any>(), stones.asked)

        families = listOf("pride")
        compose.waitForIdle()
        assertEquals(listOf(lone.pebbleId to listOf("pride")), stones.asked.map { it.inputs.pebbleId to it.inputs.families })
    }

    @Test
    fun `a tag that narrows as its photo's shape is learnt asks once more, when it rests`() {
        val stones = FakeStonePictures()
        show(stones)
        val first =
            stones.asked
                .single()
                .inputs.displayed

        compose.mainClock.autoAdvance = false
        repeat(12) {
            compose.runOnUiThread {
                width -= 5.dp
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
        }
        assertEquals("while it moves", listOf(first), stones.asked.map { it.inputs.displayed })

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(listOf(first, ((PATH.value - 60) * 0.44f).toInt()), stones.asked.map { it.inputs.displayed })
    }

    @Test
    fun `a pebble that changes size is never asked for at the size it had`() {
        val stones = FakeStonePictures()
        lone = lone.copy(positiveness = 1, intensity = 3)
        show(stones)
        for (valence in listOf(Valence.HIGHLIGHT_SMALL, Valence.HIGHLIGHT_MEDIUM, Valence.HIGHLIGHT_LARGE)) {
            stones.asked.clear()
            lone = lone.copy(positiveness = valence.positiveness, intensity = valence.intensity)
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            val width = TagCard.stoneWidth(PATH.value / 100f, valence)
            val own = StoneGeometry.longestSide(valence.sizeGroup, width.dp).value.roundToInt()
            assertEquals("$valence", listOf(valence.intensity to own), stones.asked.map { it.inputs.intensity to it.inputs.displayed })
        }
    }

    private companion object {
        val RED = Color(0xFFCC2020)
        val PATH: Dp = 252.dp
        val OPENED: Dp = 352.dp
    }
}
