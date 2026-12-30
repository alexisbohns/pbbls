package app.pbbls.android.features.path.complete.ceremony

import android.app.Application
import android.os.Vibrator
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.common.stones.StoneBirthFeel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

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
