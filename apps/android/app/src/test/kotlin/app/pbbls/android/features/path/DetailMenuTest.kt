package app.pbbls.android.features.path

import app.pbbls.android.features.path.DetailMenuItem.CHANGE_CARD
import app.pbbls.android.features.path.DetailMenuItem.DELETE
import app.pbbls.android.features.path.DetailMenuItem.EDIT_MOMENT
import app.pbbls.android.features.path.DetailMenuItem.EDIT_PEBBLE
import app.pbbls.android.features.path.DetailMenuItem.SHARE
import app.pbbls.android.features.path.DetailMenuItem.WHO_CAN_SEE
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the opened page's ⋮ holds, in order (iOS `HeldCardMenuTests`). */
class DetailMenuTest {
    @Test
    fun pebble() {
        assertEquals(
            listOf(WHO_CAN_SEE, EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE),
            DetailMenu.items(hasPebble = true, canShare = false),
        )
    }

    @Test
    fun bare() {
        assertEquals(listOf(WHO_CAN_SEE, EDIT_MOMENT, DELETE), DetailMenu.items(hasPebble = false, canShare = false))
    }

    @Test
    fun publicMomentSharesFirst() {
        assertEquals(
            listOf(SHARE, WHO_CAN_SEE, EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE),
            DetailMenu.items(hasPebble = true, canShare = true),
        )
    }

    @Test
    fun anyOtherMomentHasNoShare() {
        assertEquals(false, SHARE in DetailMenu.items(hasPebble = true, canShare = false))
    }
}
