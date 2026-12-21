package app.pbbls.android.features.path

import app.pbbls.android.core.model.PathMoment
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The moment the Path just pressed, handed to the page it opens (iOS's `HeldCardRequest.seed`): while the page loads
 * it draws that moment's object at the opened width, with the flight's shared bounds on it, so the object that left
 * the Path lands on an object rather than a blank card. Memory only (never in the navigation key, never saved): a
 * deep link, a restored process or a soul's or a collection's row has no seed, and the page shows today's blank card.
 *
 * One slot, written by the press and read once by id ([take]): a page that finds another moment's seed leaves it for
 * its own.
 */
@Singleton
class PathSeeds
    @Inject
    constructor() {
        private var seed: PathMoment? = null

        /** Keeps [moment] for the page about to open on it. Only a pebble's: a bare moment's page holds no object yet. */
        @Synchronized
        fun put(moment: PathMoment) {
            seed = moment.takeIf { it.pebble != null }
        }

        /** The seed for [id], once; null when the last press was another moment's or nothing was pressed. */
        @Synchronized
        fun take(id: String): PathMoment? = seed?.takeIf { it.id.equals(id, ignoreCase = true) }?.also { seed = null }
    }
