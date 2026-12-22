package app.pbbls.android.features.path.card.block.logic

import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.features.path.card.CardLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PebbleBlockLayoutTest {
    private val pages = listOf(320.dp, 393.dp, 440.dp)

    private fun columnAt(width: Int) = PebbleBlockLayout.column(PebbleBlockLayout.boxWidth(width.dp))

    @Test
    fun columns() = assertEquals(160.5.dp, PebbleBlockLayout.column(342.dp))

    @Test
    fun stoneCell() = assertEquals(179.dp, PebbleBlockLayout.STONE_CELL_HEIGHT)

    @Test
    fun boxTakesThePageColumn() = assertEquals(CardLayout.cardWidth(393.dp), PebbleBlockLayout.boxWidth(393.dp))

    @Test
    fun stoneFitsItsOval() {
        for (size in ValenceSizeGroup.entries) {
            for (page in pages) {
                val column = PebbleBlockLayout.column(PebbleBlockLayout.boxWidth(page))
                val stone = PebbleBlockLayout.stoneSize(size, column)
                val oval = PebbleBlockLayout.oval(column)
                assertTrue("$size at $page: too wide", stone.width <= oval.width)
                assertTrue("$size at $page: too tall", stone.height <= oval.height + 0.001.dp)
            }
        }
    }

    @Test
    fun ovalIsWiderThanTallAndFitsItsCell() {
        val column = PebbleBlockLayout.column(342.dp)
        val oval = PebbleBlockLayout.oval(column)
        assertEquals(0.92f * column.value, oval.width.value, 0.001f)
        assertEquals(0.84f * oval.width.value, oval.height.value, 0.001f)
        assertTrue(oval.width < column)
        assertTrue(oval.height <= PebbleBlockLayout.STONE_CELL_HEIGHT - PebbleBlockLayout.CELL_PADDING * 2)
    }

    @Test
    fun mockMetrics() {
        assertEquals(12.dp, PebbleBlockLayout.HOLLOW_RADIUS)
        assertEquals(16.dp, PebbleBlockLayout.BOX_RADIUS)
        assertEquals(64.dp, PebbleBlockLayout.BAND_HEIGHT)
    }

    @Test
    fun sizesKeepTheirOrder() {
        val column = columnAt(393)
        val (small, medium, large) = ValenceSizeGroup.entries.map { PebbleBlockLayout.stoneSize(it, column).height }
        assertTrue(small < medium)
        assertTrue(medium < large)
    }

    /** On the mock's box the oval binds before the column share: the large stone fills its rest height. */
    @Test
    fun largeStoneOnTheMocksBox() {
        val column = PebbleBlockLayout.column(342.dp)
        val stone = PebbleBlockLayout.stoneSize(ValenceSizeGroup.LARGE, column)
        assertTrue(stone.width <= column * PebbleBlockLayout.LARGE_STONE_SHARE)
        val rest = PebbleBlockLayout.oval(column).height.value * PebbleBlockLayout.STONE_IN_OVAL
        assertEquals(rest, stone.height.value, 0.001f)
    }
}
