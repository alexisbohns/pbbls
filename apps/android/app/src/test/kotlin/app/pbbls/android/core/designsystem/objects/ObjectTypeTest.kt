package app.pbbls.android.core.designsystem.objects

import android.app.Application
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pbbls.android.R
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The moment objects' ranks (iOS `ObjectTypeTests`): fixed-size, so a font scale never reflows an object. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectTypeTest {
    private fun resources(family: FontFamily?): List<Int> = (family as FontListFontFamily).fonts.map { (it as ResourceFont).resId }

    @Test
    fun `mono is the system monospace`() {
        val style = ObjectType.mono(11.sp, 500)
        assertEquals(FontFamily.Monospace, style.fontFamily)
        assertEquals(FontWeight(500), style.fontWeight)
        assertEquals(11.sp, style.fontSize)
        assertEquals(FontWeight(800), ObjectType.mono(11.sp, 900).fontWeight)
        assertEquals(FontWeight(300), ObjectType.mono(11.sp, 300).fontWeight)
        assertTrue("tabular figures", style.fontFeatureSettings.orEmpty().contains("tnum"))
    }

    @Test
    fun `hand is Caveat 600`() {
        val style = ObjectType.hand(18.sp)
        assertEquals(FontWeight(600), style.fontWeight)
        assertEquals(18.sp, style.fontSize)
        assertEquals(listOf(R.font.caveat), resources(style.fontFamily))
    }

    @Test
    fun `caps is Inclusive Sans 600 with its tracking in em`() {
        val style = ObjectType.caps(10.sp, 0.12f)
        assertEquals(FontWeight(600), style.fontWeight)
        assertEquals(0.12f.em, style.letterSpacing)
        assertTrue(R.font.inclusive_sans in resources(style.fontFamily))
    }

    @Test
    fun `print is Ysabeau 400, italic when asked`() {
        val upright = ObjectType.print(14.sp, italic = false)
        val italic = ObjectType.print(14.sp, italic = true)
        assertEquals(FontWeight(400), upright.fontWeight)
        assertEquals(FontStyle.Normal, upright.fontStyle)
        assertEquals(FontStyle.Italic, italic.fontStyle)
        assertTrue(R.font.ysabeau in resources(upright.fontFamily))
    }

    @Test
    fun `every rank is sized in sp`() {
        // An object pins its font scale to 1 (ObjectFrame), so an sp size never grows; no rank names a dp.
        val ranks =
            listOf(ObjectType.hand(18.sp), ObjectType.mono(11.sp, 500), ObjectType.caps(10.sp, 0.12f), ObjectType.print(14.sp, false))
        assertTrue(ranks.all { it.fontSize.isSp })
    }

    @Test
    fun `every rank sets its glyphs between pixels, as iOS does`() {
        val ranks =
            listOf(ObjectType.hand(18.sp), ObjectType.mono(11.sp, 500), ObjectType.caps(10.sp, 0.12f), ObjectType.print(14.sp, false))
        assertTrue(ranks.all { it.textMotion == TextMotion.Animated })
    }

    // The font file: DroidSansMono.ttf has an hhea ascender of 1900 over 2048 units per em; the paint reads it at run time.
    @Test
    fun `the mono ascent is the system monospace's`() {
        val paint =
            Paint().apply {
                typeface = Typeface.MONOSPACE
                textSize = 2048f
            }
        assertEquals(-paint.fontMetrics.ascent / 2048f, ObjectType.MONO_ASCENT, 0.003f)
        assertEquals(1900f / 2048f, ObjectType.MONO_ASCENT, 0.0005f)
    }

    @Test
    fun `a mono line is the paint's ascent and descent in whole pixels, and grows with the size`() {
        val paint = Paint().apply { typeface = Typeface.MONOSPACE }
        var last = 0
        for (tenths in 60..400 step 7) {
            val size = tenths / 10f
            paint.textSize = size
            val metrics = paint.fontMetricsInt
            assertEquals("at $size px", metrics.descent - metrics.ascent, ObjectType.monoLine(size))
            assertTrue("at $size px", ObjectType.monoLine(size) >= last)
            last = ObjectType.monoLine(size)
        }
    }
}
