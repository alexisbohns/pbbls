package app.pbbls.android.features.path.spine.logic

import app.pbbls.android.features.path.objects.forms.ObjectSizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The open Path's measures (iOS `SpineLayoutTests`: `openColumn`, `openMeasures`, `objectFrameIsCentred`, `tallPortraitCapped`). */
class OpenLayoutTest {
    @Test
    fun `open column`() {
        assertEquals(330f, OpenLayout.column(393f), 0f)
        assertEquals(330f, OpenLayout.column(440f), 0f)
        assertEquals(330f, OpenLayout.column(375f), 0f)
        assertEquals(280f, OpenLayout.column(320f), 0f)
    }

    @Test
    fun `the open measures are 20, 330, 12, 40, 14, 28, 34`() {
        assertEquals(20f, OpenLayout.MARGIN, 0f)
        assertEquals(330f, OpenLayout.MAX_COLUMN, 0f)
        assertEquals(12f, OpenLayout.FEED_TOP, 0f)
        assertEquals(40f, OpenLayout.DAY_TOP, 0f)
        assertEquals(14f, OpenLayout.LABEL_GAP, 0f)
        assertEquals(28f, OpenLayout.OBJECT_GAP, 0f)
        assertEquals(34f, OpenLayout.DAY_BOTTOM, 0f)
    }

    @Test
    fun `the object frame is centred`() {
        assertEquals(71.5f, OpenLayout.objectX(393f, 250f), 0f)
        assertEquals(31.5f, OpenLayout.objectX(393f, 330f), 0f)
        assertEquals(20f, OpenLayout.objectX(393f, 380f), 0f)
        assertEquals(20f, OpenLayout.objectX(320f, 330f), 0f)
    }

    /** Review Focus 2: a 9:21 portrait at intensity 3 on a 320 dp phone. */
    @Test
    fun `a tall portrait is capped`() {
        val aspect = 9f / 21f
        val column = OpenLayout.column(320f)
        val width = ObjectSizes.pathWidth(aspect, 3, column)
        assertTrue("$width is wider than the column", width <= 280f)
        assertTrue("${width / aspect} is taller than 400", width / aspect <= 400.001f)
    }

    /** iOS `openPads`: under an object 28, 40 after a day's last, 34 under the week's last; under a line 14, or 40 / 34 when the day is still. */
    @Test
    fun `an object's pad is 28 inside a day, 40 before the next, 34 under the last`() {
        assertEquals(28f, OpenLayout.objectPadBottom(lastOfDay = false, lastDay = false), 0f)
        assertEquals(28f, OpenLayout.objectPadBottom(lastOfDay = false, lastDay = true), 0f)
        assertEquals(40f, OpenLayout.objectPadBottom(lastOfDay = true, lastDay = false), 0f)
        assertEquals(34f, OpenLayout.objectPadBottom(lastOfDay = true, lastDay = true), 0f)
    }

    @Test
    fun `a day line's pad is 14 to its first object, 40 or 34 when the day is still`() {
        assertEquals(14f, OpenLayout.linePadBottom(hasMoments = true, lastDay = false), 0f)
        assertEquals(14f, OpenLayout.linePadBottom(hasMoments = true, lastDay = true), 0f)
        assertEquals(40f, OpenLayout.linePadBottom(hasMoments = false, lastDay = false), 0f)
        assertEquals(34f, OpenLayout.linePadBottom(hasMoments = false, lastDay = true), 0f)
    }
}
