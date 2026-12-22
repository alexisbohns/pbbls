package app.pbbls.android.features.path.card.logic

/**
 * When a card flies between its slot on the Spine and the held card (#1135, pebble card
 * spec §Behaviour): the predicates both ends of `sharedCardBounds` enable it on, so the
 * Spine, the held card and the loading page agree on one flight.
 */
internal object CardFlight {
    /**
     * A slot that draws an object flies to its page (every moment but a stored `classic` with no photo); the text entry
     * has no object to land and opens with the page's fade-through. A bare moment's object flies too: its page draws the
     * same object at its top.
     */
    fun spineCardFlies(drawsObject: Boolean): Boolean = drawsObject

    /**
     * The held card flies, on the open and on the close. Never while it prints (the bare object under the print holds
     * the other end of its key), nor once its moment is deleted ([leaving]), whose slot has gone from the Path.
     */
    fun heldCardFlies(
        printing: Boolean,
        leaving: Boolean,
    ): Boolean = !printing && !leaving

    /**
     * The moment the loading page holds a blank card for, for a flight to land on when there is no seed to draw: every
     * open, as every press on the Spine, the stone's too, opens the page the same way.
     */
    fun placeholderFor(momentId: String): String = momentId
}
