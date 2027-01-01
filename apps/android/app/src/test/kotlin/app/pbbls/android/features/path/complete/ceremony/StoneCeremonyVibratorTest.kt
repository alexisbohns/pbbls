package app.pbbls.android.features.path.complete.ceremony

import android.app.Application
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.data.ANIMATION_VIBRATION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The ceremony asks Pebbles' own switch at every score, and cuts no vibration but its own. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class StoneCeremonyVibratorTest {
    private val vibrator: Vibrator =
        ApplicationProvider
            .getApplicationContext<Application>()
            .getSystemService(VibratorManager::class.java)
            .defaultVibrator
    private var on = true
    private var now = 10.0
    private val player = StoneCeremonyVibrator(vibrator, { on }, { now })
    private val score = StoneBirthFeel(listOf(StoneBirthFeel.Tap(at = 0.5, force = 1.0, edge = 1.0)), emptyList())

    @Test
    fun `a score plays from where the frames are`() {
        now = 10.2
        player.play(score, begin = 10.0)
        assertTrue(shadowOf(vibrator).isVibrating)
        assertEquals(listOf(300L, 10L), shadowOf(vibrator).pattern.toList())
    }

    @Test
    fun `a phone with small blows plays them, piece after piece`() {
        val blows = listOf(Composition.PRIMITIVE_LOW_TICK, Composition.PRIMITIVE_TICK, Composition.PRIMITIVE_CLICK)
        shadowOf(vibrator).setSupportedPrimitives(blows)
        val taps = listOf(StoneBirthFeel.Tap(at = 0.5, force = 1.0, edge = 1.0), StoneBirthFeel.Tap(at = 2.0, force = 0.3, edge = 1.0))

        fun played() = shadowOf(vibrator).primitiveSegmentsInPrimitiveEffects.map { it.id }
        player.play(StoneBirthFeel(taps, emptyList()), begin = 10.0)
        assertEquals(listOf(Composition.PRIMITIVE_CLICK), played())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(Composition.PRIMITIVE_TICK, played().last())
    }

    @Test
    fun `stopped, the pieces still to come never play`() {
        shadowOf(vibrator).setSupportedPrimitives(
            listOf(Composition.PRIMITIVE_LOW_TICK, Composition.PRIMITIVE_TICK, Composition.PRIMITIVE_CLICK),
        )
        player.play(StoneBirthFeel(listOf(StoneBirthFeel.Tap(at = 2.0, force = 1.0, edge = 1.0)), emptyList()), begin = 10.0)
        player.stop()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertTrue(shadowOf(vibrator).primitiveSegmentsInPrimitiveEffects.isEmpty())
    }

    /** Touch feedback is often off for the keyboard's sake: an animation does not follow it. */
    @Test
    fun `it is an animation's vibration, not a tap's`() {
        player.play(score, begin = 10.0)
        assertEquals(VibrationAttributes.USAGE_MEDIA, ANIMATION_VIBRATION.usage)
        assertEquals(ANIMATION_VIBRATION, shadowOf(vibrator).vibrationAttributesFromLastVibration)
    }

    @Test
    fun `switched off, nothing plays`() {
        on = false
        player.play(score, begin = 10.0)
        assertFalse(shadowOf(vibrator).isVibrating)
    }

    @Test
    fun `it stops what it plays, and leaves alone what came after`() {
        player.play(score, begin = 10.0)
        now = 11.0
        player.stop()
        assertFalse(shadowOf(vibrator).isCancelled)
        player.play(score, begin = 11.0)
        player.stop()
        assertTrue(shadowOf(vibrator).isCancelled)
    }
}
