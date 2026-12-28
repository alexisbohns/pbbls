package app.pbbls.android.core.ui.stones

import android.app.Application
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.data.stones.LightSession
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StoneTilt
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val STONE = "stone"

/** When the opened pebble's stone listens to the phone, and what it then shows. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpenedStoneTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Leans once, when told; [listeners] are those it has now. */
    private class ToldTilt(
        private val lean: Pair<Float, Float>?,
    ) : StoneTilt {
        var listeners = 0

        override fun leans() =
            flow {
                listeners++
                try {
                    lean?.let { emit(it) }
                    awaitCancellation()
                } finally {
                    listeners--
                }
            }
    }

    private class RedLight : LightSession {
        var draws = 0
        var lasts = 0
        var closes = 0

        override suspend fun draw(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ): ImageBitmap {
            draws++
            if (!isMoving) lasts++
            return flat(if (isMoving) Color.Red else Color.Green)
        }

        override fun close() {
            closes++
        }
    }

    private class Owner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private val lights = mutableListOf<RedLight>()
    private val stones =
        FakeStonePictures().apply {
            picture = StonePicture.Ready(flat(Color.Blue), exact = true)
            light = { RedLight().also(lights::add) }
        }
    private val owner = Owner()
    private val scroll = ScrollState(0)
    private var isThere by mutableStateOf(true)
    private var pebble by mutableStateOf("pebble-1")
    private var families by mutableStateOf<List<String>?>(listOf("joy"))

    private var isFocused by mutableStateOf(true)

    private fun show(tilt: StoneTilt) {
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            PebblesTheme {
                val real = LocalWindowInfo.current
                val window =
                    remember(real) {
                        object : WindowInfo by real {
                            override val isWindowFocused get() = isFocused
                        }
                    }
                CompositionLocalProvider(
                    LocalStonePictures provides stones,
                    LocalLifecycleOwner provides owner,
                    LocalWindowInfo provides window,
                ) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        if (isThere) {
                            OpenedStone(Valence.HIGHLIGHT_MEDIUM, pebble, families, null, 100.dp, Modifier.testTag(STONE), tilt)
                        }
                        Spacer(Modifier.height(3000.dp))
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun middle(): Color =
        compose
            .onNodeWithTag(STONE)
            .captureToImage()
            .toPixelMap()
            .run { this[width / 2, height / 2] }

    /** What [change] does to who listens, there and back. */
    private fun assertListensOnlyWithout(
        change: () -> Unit,
        back: () -> Unit,
    ) {
        val tilt = ToldTilt(1f to 0f)
        show(tilt)
        assertEquals(1, tilt.listeners)
        assertEquals(1, lights.size)
        compose.runOnUiThread(change)
        compose.waitForIdle()
        assertEquals(0, tilt.listeners)
        compose.mainClock.advanceTimeBy(500)
        assertEquals("its light is given back", 1, lights.single().closes)
        compose.runOnUiThread(back)
        compose.waitForIdle()
        assertEquals(1, tilt.listeners)
    }

    @Test
    fun `it shows its picture until the phone leans, and asks for no light`() {
        show(ToldTilt(null))
        assertEquals(Color.Blue, middle())
        assertEquals(0, stones.lit.size)
    }

    @Test
    fun `as the phone leans its light takes the picture's place, for the same picture`() {
        compose.mainClock.autoAdvance = false
        show(ToldTilt(1f to 0f))
        compose.mainClock.advanceTimeBy(100)
        assertEquals("leaning", Color.Red, middle())
        compose.mainClock.advanceTimeBy(3000)
        assertEquals("still, at its best", Color.Green, middle())
        assertEquals(stones.asked, stones.lit)
        assertTrue(lights.single().draws > 5)
    }

    @Test
    fun `a stone that no longer listens is left at its best, not as it was moving`() {
        compose.mainClock.autoAdvance = false
        show(ToldTilt(1f to 0f))
        compose.mainClock.advanceTimeBy(100)
        assertEquals(Color.Red, middle())
        compose.runOnUiThread { isFocused = false }
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(Color.Green, middle())
        assertEquals(1, lights.single().closes)
    }

    @Test
    fun `without a light the picture stays`() {
        stones.light = { null }
        show(ToldTilt(1f to 0f))
        assertEquals(Color.Blue, middle())
    }

    @Test
    fun `it listens only while the stone is on screen`() =
        assertListensOnlyWithout({ scroll.dispatchRawDelta(1000f) }, { scroll.dispatchRawDelta(-1000f) })

    @Test
    fun `it listens only while the app is in front`() =
        assertListensOnlyWithout(
            { owner.lifecycle.currentState = Lifecycle.State.STARTED },
            { owner.lifecycle.currentState = Lifecycle.State.RESUMED },
        )

    @Test
    fun `it listens only while nothing is open over its window`() = assertListensOnlyWithout({ isFocused = false }, { isFocused = true })

    @Test
    fun `it does not listen while motion is reduced, whenever that changes`() =
        assertListensOnlyWithout({ setAnimations(0f) }, { setAnimations(1f) })

    @Test
    fun `it does not listen in battery saver, whenever it comes on`() =
        assertListensOnlyWithout({ setBatterySaver(true) }, { setBatterySaver(false) })

    @Test
    fun `it does not listen when battery saver is on from the start`() {
        setBatterySaver(true)
        val tilt = ToldTilt(1f to 0f)
        show(tilt)
        assertEquals(0, tilt.listeners)
        assertEquals(Color.Blue, middle())
    }

    /** As the system's settings do it: the value, then the word to whoever watches it. */
    private fun setAnimations(scale: Float) {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        app.contentResolver.notifyChange(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), null)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun setBatterySaver(on: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsPowerSaveMode(on)
        app.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun `it does not listen when motion is reduced`() {
        setAnimations(0f)
        val tilt = ToldTilt(1f to 0f)
        show(tilt)
        assertEquals(0, tilt.listeners)
        assertEquals(Color.Blue, middle())
    }

    @Test
    fun `it does not listen before its own picture is there`() {
        for (picture in listOf(StonePicture.Waiting, StonePicture.Failed, StonePicture.Ready(flat(Color.Blue), exact = false))) {
            stones.picture = picture
            pebble += "'"
            val tilt = ToldTilt(1f to 0f)
            if (stones.asked.isEmpty()) show(tilt)
            compose.waitForIdle()
            assertEquals("$picture", 0, stones.lit.size)
        }
    }

    @Test
    fun `without its families it is a silhouette that never leans`() {
        families = null
        val tilt = ToldTilt(1f to 0f)
        show(tilt)
        assertEquals(0, tilt.listeners)
        assertEquals(0, stones.asked.size)
    }

    @Test
    fun `another pebble starts from its own picture, and the light before it is closed`() {
        show(ToldTilt(1f to 0f))
        compose.mainClock.advanceTimeBy(500)
        assertEquals(Color.Green, middle())
        stones.light = { null }
        pebble = "pebble-2"
        assertEquals(Color.Blue, middle())
        assertEquals(1, lights.single().closes)
    }

    @Test
    fun `another pebble while the light moves closes it, with no last image for a stone that is gone`() {
        compose.mainClock.autoAdvance = false
        show(ToldTilt(1f to 0f))
        compose.mainClock.advanceTimeBy(100)
        assertEquals(Color.Red, middle())
        compose.runOnUiThread { pebble = "pebble-2" }
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(1, lights.first().closes)
        assertEquals(0, lights.first().lasts)
        assertEquals("the new one has its own", 1, lights.last().lasts)
    }

    @Test
    fun `leaving stops listening and closes the light`() {
        val tilt = ToldTilt(1f to 0f)
        show(tilt)
        isThere = false
        compose.waitForIdle()
        assertEquals(0, tilt.listeners)
        assertEquals(1, lights.single().closes)
    }

    private companion object {
        fun flat(colour: Color) = ImageBitmap(300, 300).also { Canvas(it).drawRect(0f, 0f, 300f, 300f, Paint().apply { color = colour }) }
    }
}
