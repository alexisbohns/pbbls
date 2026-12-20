package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.ui.unit.dp
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.spine.logic.CardSizes
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ports of iOS `ObjectSizesTests` (column 361). Robolectric: a bad aspect logs through `android.util.Log`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class ObjectSizesTest {
    private val column = 361f

    @Test
    fun `ratios are clamped and unusable ones hold the pending square`() {
        assertEquals(1f, ObjectSizes.clampedRatio(null), 0f)
        assertEquals(2f, ObjectSizes.clampedRatio(4f), 0f)
        assertEquals(0.5f, ObjectSizes.clampedRatio(0.2f), 0f)
        assertEquals(1f, ObjectSizes.clampedRatio(Float.NaN), 0f)
        assertEquals(1f, ObjectSizes.clampedRatio(Float.POSITIVE_INFINITY), 0f)
        assertEquals(1f, ObjectSizes.clampedRatio(0f), 0f)
        assertEquals(1f, ObjectSizes.clampedRatio(-2f), 0f)
        assertEquals(1.5f, ObjectSizes.clampedRatio(1.5f), 0f)
    }

    @Test
    fun `path width never exceeds the column`() {
        for (aspect in listOf(0.5f, 0.75f, 1f, 1.3f, 1.5f, 2f, 3f)) {
            for (intensity in 1..3) {
                assertTrue(ObjectSizes.pathWidth(aspect, intensity, column) <= column)
            }
        }
    }

    @Test
    fun `path height is capped`() {
        for (intensity in 1..3) {
            val width = ObjectSizes.pathWidth(0.5f, intensity, column)
            assertTrue(width / 0.5f <= CardSizes.cap(intensity) + 0.001f)
        }
    }

    @Test
    fun `path width grows with intensity`() {
        val w1 = ObjectSizes.pathWidth(1.3f, 1, column)
        val w2 = ObjectSizes.pathWidth(1.3f, 2, column)
        val w3 = ObjectSizes.pathWidth(1.3f, 3, column)
        assertTrue(w1 < w2)
        assertTrue(w2 <= w3)
    }

    @Test
    fun `opened width is the held card's`() {
        for (available in listOf(320f, 393f, 440f, 1024f)) {
            assertEquals(CardLayout.cardWidth(available.dp), ObjectSizes.openedWidth(available.dp))
        }
    }

    @Test
    fun `an unusable aspect is drawn as the pending square`() {
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            for (intensity in 1..3) {
                val width = ObjectSizes.pathWidth(bad, intensity, column)
                assertTrue(width.isFinite() && width > 0f)
                assertEquals(ObjectSizes.pathWidth(CardSizes.PENDING_RATIO, intensity, column), width, 0f)
            }
        }
    }

    @Test
    fun `a tall object keeps a width under its height cap`() {
        for (aspect in listOf(0.01f, 0.1f, 0.3f)) {
            for (intensity in 1..3) {
                val cap = CardSizes.cap(intensity)
                val width = ObjectSizes.pathWidth(aspect, intensity, column)
                assertTrue(width >= 120f - 0.001f)
                assertTrue(width / maxOf(aspect, 120f / cap) <= cap + 0.001f)
                assertTrue(ObjectSizes.pathWidth(aspect, intensity, 100f) <= 100f)
            }
        }
    }

    @Test
    fun `a bad aspect is logged once per model`() {
        val slug = "sizes-test-model"
        assertTrue(ObjectSizes.firstBadAspect(slug))
        assertFalse(ObjectSizes.firstBadAspect(slug))
        ObjectSizes.pathWidth(Float.NaN, 2, column, slug)
        assertFalse(ObjectSizes.firstBadAspect(slug))
    }
}
