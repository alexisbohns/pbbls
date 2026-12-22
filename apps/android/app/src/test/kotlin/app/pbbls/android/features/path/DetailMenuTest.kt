package app.pbbls.android.features.path

import app.pbbls.android.features.path.DetailMenuItem.CHANGE_CARD
import app.pbbls.android.features.path.DetailMenuItem.DELETE
import app.pbbls.android.features.path.DetailMenuItem.EDIT_MOMENT
import app.pbbls.android.features.path.DetailMenuItem.EDIT_PEBBLE
import app.pbbls.android.features.path.DetailMenuItem.SHARE
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the opened page's ⋮ holds, in order (iOS `HeldCardMenuTests`). */
class DetailMenuTest {
    @Test
    fun pebble() {
        assertEquals(
            listOf(EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE),
            DetailMenu.items(hasPebble = true, canShare = false),
        )
    }

    @Test
    fun bare() {
        assertEquals(listOf(EDIT_MOMENT, DELETE), DetailMenu.items(hasPebble = false, canShare = false))
    }

    @Test
    fun publicPebbleSharesFirst() {
        assertEquals(
            listOf(SHARE, EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE),
            DetailMenu.items(hasPebble = true, canShare = true),
        )
    }

    @Test
    fun privatePebbleHasNoShare() {
        assertEquals(false, SHARE in DetailMenu.items(hasPebble = true, canShare = false))
    }
}
