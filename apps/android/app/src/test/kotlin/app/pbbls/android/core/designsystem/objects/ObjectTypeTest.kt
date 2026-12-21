package app.pbbls.android.core.designsystem.objects

import android.app.Application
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

/** The moment objects' ranks (iOS `ObjectTypeTests`): fixed-size, so a font scale never reflows an object. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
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
}
