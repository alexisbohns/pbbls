package app.pbbls.android.features.path.objects.tag

import android.app.Application
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectNeeds
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.objects.logic.PhotoNeed
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Port of iOS `TagAssemblyTests` (the bounds test) and the tag's own: what it needs, its grains, its aspect, the struck
 * date, the stone's width, and that nothing it draws falls outside the raster's room. Robolectric for ICU's date data and
 * the string's paths.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TagObjectTest {
    @Test
    fun `needs a photo or none, words or none, a voice or none - the model that fits every moment`() {
        assertEquals(MomentObjectNeeds(PhotoNeed.EITHER, words = false, voice = false), TagObject.spec.needs)
        assertEquals("tag", TagObject.spec.slug)
        assertTrue(TagObject.spec.needs.metBy(ObjectFixtures.noPhotoWords()))
        assertTrue(TagObject.spec.needs.metBy(ObjectFixtures.noPhotoVoice()))
        assertTrue(TagObject.spec.needs.metBy(ObjectFixtures.photo(Photo.SQUARE)))
        assertSame(MomentObjects.TAG, MomentObjects.resolve("tag", ObjectFixtures.noPhotoWords()))
    }

    @Test
    fun `draws kraft, fibre and the print's paper grain`() {
        assertEquals(setOf(ObjectGrain.KRAFT, ObjectGrain.FIBRE, ObjectGrain.PAPER), TagObject.spec.grains)
    }

    @Test
    fun `the aspect is the assembly's - the lone tag, or the print and the tag at the photo's ratio`() {
        assertEquals(TagAssembly.aspect(1.5f, true), TagObject.aspect(ObjectFixtures.photo(Photo.LANDSCAPE)), 0f)
        assertEquals(TagAssembly.aspect(null, false), TagObject.aspect(ObjectFixtures.noPhotoWords()), 0f)
    }

    @Test
    fun `registered`() {
        assertSame(TagObject, MomentObjectDrawings.of(MomentObjects.TAG))
    }

    @Test
    fun `the struck date is the date locale's, in its capitals`() {
        val at = OffsetDateTime.parse("2026-10-08T21:00:00+02:00").toInstant()
        val paris = ZoneId.of("Europe/Paris")
        assertEquals("8 OCT. 2026" to "21:00", TagObject.stamp(at, paris, Locale.FRENCH))
        assertEquals("OCT 8, 2026" to "9:00\u202FPM", TagObject.stamp(at, paris, Locale.US))
    }

    @Test
    fun `the stone is narrowed to stay above the words, and its longest side a whole number of dp`() {
        for (valence in Valence.entries) {
            for (t in listOf(0.7f, 1.37f, 2f, 3.1f)) {
                val width = TagCard.stoneWidth(t, valence)
                val longest = StoneGeometry.longestSide(valence.sizeGroup, width.dp).value
                assertEquals("$valence at $t", longest.roundToInt().toFloat(), longest, 0.001f)
                assertTrue("$valence at $t: $longest fits the 44 tag units", longest >= 2f && longest <= TagAssembly.STONE_WIDTH * t)
                assertTrue("$valence at $t: $longest gives up less than a dp", longest > TagAssembly.STONE_WIDTH * t - 1f)
            }
        }
        val least = TagCard.stoneWidth(0.01f, Valence.NEUTRAL_MEDIUM)
        assertEquals(2f, StoneGeometry.longestSide(Valence.NEUTRAL_MEDIUM.sizeGroup, least.dp).value, 0.001f)
    }

    // ---- Nothing is cut ----

    private val ratios: List<Float?> = (0..15).map { 0.5f + it * 0.1f } + listOf(null)

    private fun Rect.holds(other: Rect) =
        other.left >= left - EPS && other.top >= top - EPS && other.right <= right + EPS && other.bottom <= bottom + EPS

    /** The frame grown by the raster's room at three dp a unit, in object units. */
    private fun grown(layout: TagAssembly.Layout): Rect {
        val u = 3f
        val room = TagObject.room(layout, u)
        return Rect(-room.leading / u, -room.top / u, layout.size.width + room.trailing / u, layout.size.height + room.bottom / u)
    }

    @Test
    fun `the print and the tag stay inside the object, and every corner turned as drawn, either way round, inside the raster's room`() {
        for (ratio in ratios) {
            val layout = TagAssembly.layout(hasPhoto = ratio != null, ratio = ratio)
            val frame = Rect(0f, 0f, layout.size.width, layout.size.height)
            assertTrue("tag at $ratio", frame.holds(layout.tag))
            layout.print?.let { assertTrue("print at $ratio", frame.holds(it)) }
            val room = grown(layout)
            for ((placed, sign) in listOf(layout to 1f, layout.mirrored to -1f)) {
                val tilted = mutableListOf(placed.tag to (if (placed.print == null) 0f else sign * TagAssembly.TAG_TILT))
                placed.print?.let { tilted += it to sign * TagAssembly.PRINT_TILT }
                for ((rect, tilt) in tilted) {
                    for (corner in TagAssembly.corners(rect)) {
                        val turned = TagAssembly.rotate(corner, rect.center, tilt)
                        assertTrue("a corner at $turned is outside $room, ratio $ratio, sign $sign", room.contains(turned))
                    }
                }
            }
        }
    }

    private fun Rect.contains(p: androidx.compose.ui.geometry.Offset) =
        p.x >= left - EPS && p.x <= right + EPS && p.y >= top - EPS && p.y <= bottom + EPS

    private fun Path.bounds(): Rect = getBounds()

    @Test
    fun `the string's strokes - the loop's rise included - and their soft shadows stay inside the raster's room`() {
        for (ratio in ratios) {
            val layout = TagAssembly.layout(hasPhoto = ratio != null, ratio = ratio)
            val tagUnit = layout.tag.width / 100f
            val line = TagAssembly.STRING * tagUnit
            // The soft shadow of a strand reaches two sigma past it, moved by its offset (the string's own, in tag units).
            val reach = 2f * 0.34f * tagUnit
            for ((placed, mirrored) in listOf(layout to false, layout.mirrored to true)) {
                val room = grown(layout)
                val geometry = TagString.geometry(placed, mirrored)
                val strands =
                    listOf(
                        geometry.under,
                        geometry.over,
                        geometry.knot,
                        geometry.lead,
                        geometry.core,
                        geometry.overTwist,
                        geometry.leadTwist,
                    )
                for (path in strands) {
                    if (path.isEmpty) continue
                    val b = path.bounds()
                    val stroke = Rect(b.left - line / 2f, b.top - line / 2f, b.right + line / 2f, b.bottom + line / 2f)
                    assertTrue("a stroke at $stroke leaves $room, ratio $ratio, mirrored $mirrored", room.holds(stroke))
                    val shadow =
                        Rect(
                            stroke.left - reach,
                            stroke.top - reach + 0.74f * tagUnit,
                            stroke.right + reach + 0.45f * tagUnit,
                            stroke.bottom + reach + 0.74f * tagUnit,
                        )
                    assertTrue(
                        "a shadow at $shadow leaves $room, ratio $ratio, mirrored $mirrored",
                        room.holds(
                            shadow.copy(
                                left =
                                    shadow.left - 0.45f * tagUnit,
                            ),
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun `the room holds the card's deepest shadow under a lone tag, and the loop's apex lies in the frame the room grows`() {
        val layout = TagAssembly.layout(hasPhoto = false, ratio = null)
        val room = TagObject.room(layout, 3f)
        // The card's deep fall: 2 x 4 blur + 7 down - 2 inset, in tag units (the lone tag is 100 wide: one tag unit is one object unit).
        assertTrue("bottom ${room.bottom}", room.bottom >= (2 * 4f + 7f - 2f) * 3f)
        val apex = TagString.geometry(layout, mirrored = false).loopApex
        assertTrue("the loop's apex ${apex.y} is above the tag's top (${layout.tag.top})", apex.y < layout.tag.top)
        assertTrue("and inside the grown frame (${-room.top / 3f})", apex.y - TagAssembly.STRING / 2f >= -room.top / 3f)
    }

    private companion object {
        const val EPS = 0.001f
    }
}
