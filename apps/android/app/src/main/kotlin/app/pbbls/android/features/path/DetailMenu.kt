package app.pbbls.android.features.path

/** An entry of the opened page's ⋮ menu. */
enum class DetailMenuItem { SHARE, WHO_CAN_SEE, EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE }

/** What the opened page's ⋮ menu holds, top to bottom (iOS `HeldCardMenu`). */
object DetailMenu {
    /**
     * [canShare] is a public moment, the only one with a link to hand out. Editing the pebble and changing its card
     * need a pebble: a bare moment has nothing to store a skin on.
     */
    fun items(
        hasPebble: Boolean,
        canShare: Boolean,
    ): List<DetailMenuItem> =
        listOfNotNull(
            DetailMenuItem.SHARE.takeIf { canShare },
            DetailMenuItem.WHO_CAN_SEE,
            DetailMenuItem.EDIT_MOMENT,
            DetailMenuItem.EDIT_PEBBLE.takeIf { hasPebble },
            DetailMenuItem.CHANGE_CARD.takeIf { hasPebble },
            DetailMenuItem.DELETE,
        )
}
