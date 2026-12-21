package app.pbbls.android.features.path.objects.cassette

import android.app.Application
import androidx.compose.ui.geometry.Rect
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * Port of the pure half of iOS `CassetteObjectTests`: the shell's geometry (the Path bounds run under Robolectric, R-C12),
 * the band's two inks and which one a band takes, and the label's date line.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class CassetteLayoutTest {
    private val rect = Rect(0f, 0f, 100f, 100f / 1.58f)

    @Test
    fun `the shell - 3u corners, the foot 60u at its base, 46u at its top, 13u tall`() {
        val foot = CassetteShell.foot(rect)
        assertEquals(CassetteShell.Foot(base = 60f, top = 46f, height = 13f), foot)
        val bounds = CassetteShell.shellPath(rect).getBounds()
        assertEquals(100f, bounds.width, 0.01f)
        assertEquals(rect.height, bounds.height, 0.01f)
        val footBounds = CassetteShell.footPath(rect).getBounds()
        assertEquals(60f, footBounds.width, 0.01f)
        assertEquals(rect.height - 13f, footBounds.top, 0.01f)
        assertEquals(rect.height, footBounds.bottom, 0.01f)
    }

    @Test
    fun `the foot is centred on the shell and narrows toward its top`() {
        val footBounds = CassetteShell.footPath(Rect(10f, 20f, 210f, 20f + 200f / 1.58f)).getBounds()
        assertEquals(120f, footBounds.width, 0.01f)
        assertEquals(110f, footBounds.center.x, 0.01f)
    }

    @Test
    fun `the aspect and the named count are a compact cassette's`() {
        assertEquals(1.58f, CassetteLayout.ASPECT, 0f)
        assertEquals(3, CassetteLayout.NAMED_IN_FULL)
    }

    @Test
    fun `the band's ink - light on a dark band, dark on a pale one`() {
        val dark = CassetteLayout.DARK_INK_LUMINANCE
        val light = CassetteLayout.LIGHT_INK_LUMINANCE
        assertTrue("dark $dark", dark < 0.05f)
        assertTrue("light $light", light > 0.8f)
        var band = 0f
        while (band <= 1.0001f) {
            val picked = if (CassetteLayout.bandTakesDarkInk(band)) dark else light
            val other = if (picked == dark) light else dark
            assertTrue(
                "at $band",
                CassetteLayout.contrast(band, picked) >= CassetteLayout.contrast(band, other),
            )
            band += 0.05f
        }
        assertEquals(21f, CassetteLayout.contrast(1f, 0f), 0.0001f)
        assertFalse(CassetteLayout.bandTakesDarkInk(0.05f))
        assertFalse(CassetteLayout.bandTakesDarkInk(0.15f))
        assertTrue(CassetteLayout.bandTakesDarkInk(0.3f))
        assertTrue(CassetteLayout.bandTakesDarkInk(0.8f))
        assertEquals(1f, CassetteLayout.luminance(1f, 1f, 1f), 0.0001f)
        assertEquals(0f, CassetteLayout.luminance(0f, 0f, 0f), 0f)
        // The board's berry band (#8E4955) takes the light ink.
        val berry = CassetteLayout.luminance(0x8E / 255f, 0x49 / 255f, 0x55 / 255f)
        assertFalse(CassetteLayout.bandTakesDarkInk(berry))
    }

    @Test
    fun `the inks are the light scheme's roles, not literals`() {
        // onSurface #1D1B16 and onPrimary white, as the day resolves them.
        assertTrue(abs(CassetteLayout.DARK_INK_LUMINANCE - 0.0111f) < 0.002f)
        assertEquals(1f, CassetteLayout.LIGHT_INK_LUMINANCE, 0.0001f)
    }

    @Test
    fun `the label's date - short weekday, the locale's numeric date and its time`() {
        val at = OffsetDateTime.parse("2026-11-22T16:05:00+01:00").toInstant()
        val paris = ZoneId.of("Europe/Paris")
        assertEquals("DIM 22/11/2026 · 16:05", CassetteLayout.dateLine(at, paris, Locale.FRENCH))
        assertEquals("DIM 22/11/2026 · 16:05", CassetteLayout.dateLine(at, paris, Locale.FRANCE))
        assertEquals("SUN 11/22/2026 · 4:05\u202FPM", CassetteLayout.dateLine(at, paris, Locale.US))
    }

    @Test
    fun `a region-less language prints its date line`() {
        val at = OffsetDateTime.parse("2026-11-22T16:05:00+01:00").toInstant()
        val line = CassetteLayout.dateLine(at, ZoneId.of("Europe/Paris"), Locale.ENGLISH)
        assertTrue(line, line.startsWith("SUN 11/22/2026 · "))
    }
}
