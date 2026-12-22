package app.pbbls.android.core.designsystem.objects

import android.app.Application
import android.content.Context
import android.graphics.Paint
import android.graphics.text.TextRunShaper
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.security.MessageDigest

/** The day tags' faces, sizes and licences (iOS `DayTagTests`, "Faces"). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DayTagTypeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private companion object {
        const val FRENCH = "ÉÈÊÀÇÛÔŒéèêàçûôœ—"
    }

    @Test
    fun `faces are bundled and carry French`() {
        for (id in listOf(R.font.space_mono_bold, R.font.courier_prime)) {
            val face = ResourcesCompat.getFont(context, id)
            assertNotNull(face)
            val paint = Paint().apply { typeface = face }
            for (c in FRENCH) {
                assertTrue("$c is missing", paint.hasGlyph(c.toString()))
            }
        }
    }

    /** `hasGlyph` also answers for the system's fallback, so this asks which file the shaper took each letter from. */
    @Test
    fun `French is set in the bundled faces, not the fallback`() {
        for (id in listOf(R.font.space_mono_bold, R.font.courier_prime)) {
            val bytes = context.resources.openRawResource(id).use { it.readBytes().size }
            for (c in FRENCH) {
                assertEquals("$c fell back", bytes, shapedFrom(id, c))
            }
            // The control: the subsets carry no Greek.
            assertNotEquals(bytes, shapedFrom(id, 'Ω'))
        }
    }

    /** The size in bytes of the font file [c] is shaped from when set in [id]. */
    private fun shapedFrom(
        id: Int,
        c: Char,
    ): Int {
        val paint = Paint().apply { typeface = ResourcesCompat.getFont(context, id) }
        val glyphs = TextRunShaper.shapeTextRun(c.toString(), 0, 1, 0, 1, 0f, 0f, false, paint)
        return glyphs.getFont(0).buffer.capacity()
    }

    /** The other tests would still pass with two files under each other's name. */
    @Test
    fun `each day tag face is its own file`() {
        val expected =
            mapOf(
                R.font.space_mono_bold to "4411ff4998b2885485549b8e137ba63dac5a0e664d0cdc9b9ead791dec93b37f",
                R.font.courier_prime to "1fc9bb2ea0f89a2522d3c20255237cbf5acdc076922651d865a296a59c35d6e1",
                R.font.caveat to "2849e2b28ab6c60e7fe090c759285a5a823acda2abee69c762b419117568752a",
                R.font.reenie_beanie to "f3b0fc248a510101281bfc2f81815b9758ff9bcc7400c42827791a8d36d14698",
            )
        for ((id, sha) in expected) {
            val bytes = context.resources.openRawResource(id).use { it.readBytes() }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            assertEquals(context.resources.getResourceEntryName(id), sha, digest.joinToString("") { "%02x".format(it) })
        }
    }

    @Test
    fun `each material has its face, weight and pitch`() {
        val expected =
            mapOf(
                DayTagStyle.EMBOSSED to Triple(R.font.space_mono_bold, FontWeight.Bold, 0.06f),
                DayTagStyle.TYPED to Triple(R.font.courier_prime, FontWeight.Normal, 0.02f),
                DayTagStyle.CORNERS to Triple(R.font.caveat, FontWeight(600), 0f),
                DayTagStyle.MASKING to Triple(R.font.reenie_beanie, FontWeight.Normal, 0f),
            )
        for ((style, face) in expected) {
            val (resource, weight, tracking) = face
            val text = DayTagType.textStyle(style, 1f)
            val font = (text.fontFamily as FontListFontFamily).fonts.single() as ResourceFont
            assertEquals(style.name, resource, font.resId)
            assertEquals(style.name, weight, text.fontWeight)
            assertEquals(style.name, tracking.em, text.letterSpacing)
            assertEquals(style.name, DayTagType.size(style, 1f), text.fontSize)
        }
    }

    @Test
    fun `sizes are iOS's body sizes and ceilings`() {
        assertEquals(listOf(16f, 16f, 25f, 28f), DayTagStyle.entries.map { DayTagType.base(it) })
        assertEquals(listOf(27f, 26f, 40f, 44f), DayTagStyle.entries.map { DayTagType.max(it) })
    }

    @Test
    fun `sizes stop at their ceiling`() {
        for (style in DayTagStyle.entries) {
            assertEquals(DayTagType.base(style), DayTagType.size(style, 1f).value, 0f)
            assertTrue(DayTagType.size(style, 2f).value <= DayTagType.max(style))
            assertTrue(DayTagType.size(style, 0.85f).value <= DayTagType.base(style))
        }
    }

    @Test
    fun `a size is a whole sp`() {
        // 28 × 1.15 = 32.2; 25 × 1.3 = 32.5; 16 × 0.85 = 13.6.
        assertEquals(32.sp, DayTagType.size(DayTagStyle.MASKING, 1.15f))
        assertEquals(33.sp, DayTagType.size(DayTagStyle.CORNERS, 1.3f))
        assertEquals(14.sp, DayTagType.size(DayTagStyle.TYPED, 0.85f))
    }

    @Test
    fun `large font scales stop the tilt`() {
        assertFalse(DayTagType.accessible(1.3f))
        assertTrue(DayTagType.accessible(1.5f))
        assertTrue(DayTagType.accessible(2f))
    }

    @Test
    fun `the licences ship`() {
        val licences =
            mapOf(
                "SpaceMono-OFL.txt" to "Copyright 2016 The Space Mono Project Authors",
                "CourierPrime-OFL.txt" to "Copyright 2015 The Courier Prime Project Authors",
            )
        for ((file, start) in licences) {
            val first =
                context.assets
                    .open("licenses/$file")
                    .bufferedReader()
                    .use { it.readLine() }
            assertTrue(first, first.startsWith(start))
        }
    }
}
