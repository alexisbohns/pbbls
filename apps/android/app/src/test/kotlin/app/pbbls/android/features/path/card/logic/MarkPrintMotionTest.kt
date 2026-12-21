package app.pbbls.android.features.path.card.logic

import app.pbbls.android.features.path.objects.forms.PebbleMarkLanding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One 1.2 s timeline (iOS `MarkPrintMotionTests`): the unsealed object swaps to the chosen
 * model over 0–0.3, the mark lands over 0.3–0.8 (pressed at 0.6), and the bare blocks give
 * way to the pebble's over 0.6–1.
 */
class MarkPrintMotionTest {
    @Test
    fun `the swap, the landing and the blocks run in turn on one clock`() {
        assertEquals(0f, MarkPrintMotion.swap(0f), 0f)
        assertEquals(0f, MarkPrintMotion.mark(0f), 0f)
        assertEquals(0f, MarkPrintMotion.blocks(0f), 0f)
        // The sealed object is whole before its mark starts to land.
        assertEquals(1f, MarkPrintMotion.swap(.3f), 0f)
        assertEquals(0f, MarkPrintMotion.mark(.3f), 0f)
        assertEquals(PebbleMarkLanding.PRESS_AT, MarkPrintMotion.mark(MarkPrintMotion.PRESS_AT), EPS)
        assertEquals(0f, MarkPrintMotion.blocks(MarkPrintMotion.PRESS_AT), 0f)
        assertEquals(0f, MarkPrintMotion.blocks(.6f), 0f)
        assertEquals(1f, MarkPrintMotion.swap(1f), 0f)
        assertEquals(1f, MarkPrintMotion.mark(1f), 0f)
        assertEquals(1f, MarkPrintMotion.blocks(1f), 0f)
        assertEquals(1f, MarkPrintMotion.mark(.8f), 0f)
    }

    @Test
    fun `the bare blocks leave before the pebble's arrive, never both at once`() {
        assertEquals(0f, MarkPrintMotion.bareBlocksOut(.6f), 0f)
        assertEquals(0f, MarkPrintMotion.pebbleBlocksIn(.6f), 0f)
        assertEquals(1f, MarkPrintMotion.bareBlocksOut(.8f), 0f)
        assertEquals(0f, MarkPrintMotion.pebbleBlocksIn(.8f), 0f)
        assertEquals(1f, MarkPrintMotion.pebbleBlocksIn(1f), 0f)
        for (step in 0..100) {
            val t = step / 100f
            // Whenever the pebble's blocks show, the bare ones are gone.
            assertTrue("both at $t", !(MarkPrintMotion.bareBlocksOut(t) < 1f && MarkPrintMotion.pebbleBlocksIn(t) > 0f))
        }
        assertEquals(1f, MarkPrintMotion.firstHalf(.5f), 0f)
        assertEquals(0f, MarkPrintMotion.secondHalf(.5f), 0f)
    }

    @Test
    fun `the timeline clamps to 0 and 1`() {
        assertEquals(1200, MarkPrintMotion.DURATION_MS)
        assertEquals(250, MarkPrintMotion.CROSSFADE_MS)
        assertEquals(0f, MarkPrintMotion.timeline(-1, MarkPrintMotion.DURATION_MS), 0f)
        assertEquals(.5f, MarkPrintMotion.timeline(600, MarkPrintMotion.DURATION_MS), EPS)
        assertEquals(1f, MarkPrintMotion.timeline(3000, MarkPrintMotion.DURATION_MS), 0f)
    }

    private companion object {
        const val EPS = 1e-4f
    }
}
