package app.pbbls.android.features.path

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.Visibility
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The moment the Path just pressed, handed to the page it opens (iOS's `HeldCardRequest.seed`): while the page loads
 * it draws that moment's object from what the Path knew ([toSeedDetail]), at the opened width, in the place the loaded
 * card takes, so the object that left the Path lands on an object, never a blank card. Memory only (never in the
 * navigation key, never saved): a deep link, a restored process or a soul's or a collection's row has no seed, and the
 * page shows today's blank card.
 *
 * One slot, written by the press and read once by id ([take]): a page that finds another moment's seed leaves it for
 * its own. A page open on a moment takes no seed for it ([opened]): in two panes, pressing the moment already open
 * must not leave a seed behind for a later page.
 */
@Singleton
class PathSeeds
    @Inject
    constructor() {
        private var seed: PathMoment? = null
        private val open = mutableMapOf<String, Int>()

        /** Keeps [moment] for the page about to open on it. Not a pebble with no emotion (no object), nor a moment whose page is open. */
        @Synchronized
        fun put(moment: PathMoment) {
            val drawable = moment.pebble == null || moment.pebble.emotion != null
            seed = moment.takeIf { drawable && open[it.id.lowercase()] == null }
        }

        /** The seed for [id], once; null when the last press was another moment's or nothing was pressed. */
        @Synchronized
        fun take(id: String): PathMoment? = seed?.takeIf { it.id.equals(id, ignoreCase = true) }?.also { seed = null }

        /** A page for [id] is open (and its seed, if it had one, taken): presses of it leave no seed. */
        @Synchronized
        fun opened(id: String) {
            open.merge(id.lowercase(), 1, Int::plus)
            seed = seed?.takeUnless { it.id.equals(id, ignoreCase = true) }
        }

        /** A page for [id] is gone; the moment is free again only when every page of it is. */
        @Synchronized
        fun closed(id: String) {
            open.computeIfPresent(id.lowercase()) { _, pages -> (pages - 1).takeIf { it > 0 } }
        }
    }

/**
 * The detail as far as the Path knew it: the pebble with its souls and card model (none for a bare moment), the first photo,
 * the moment's name and day. No words, domains, collections or voice (they fill in when the load lands, and no `VoiceNote`
 * is made up: the page's player would show). It stands for the page's facts only: the object is resolved and drawn from the
 * Path's own row (the `seed` of `PebbleCard` and `BareObject`), which this detail cannot be, since a row flags a voice note
 * and a detail holds one. Null for a pebble with no emotion.
 */
internal fun PathMoment.toSeedDetail(): MomentDetail? {
    val seedPebble =
        pebble?.let { pebble ->
            MomentPebble(
                id = pebble.id,
                intensity = pebble.intensity,
                positiveness = pebble.positiveness,
                visibility = pebble.visibility,
                emotion = pebble.emotion ?: return null,
                secondaryEmotion = pebble.secondaryEmotion,
                glyph = pebble.glyph,
                souls = pebble.souls.map { SoulRef(it.id, it.name) },
                skin = pebble.skin,
            )
        }
    return MomentDetail(
        id = id,
        name = name,
        description = null,
        happenedAt = happenedAt,
        createdAt = createdAt,
        snaps = firstSnapPath?.let { listOf(MomentSnap("seed-$id", it, 0)) } ?: emptyList(),
        pebble = seedPebble,
        voice = null,
        // A secret pebble's moment is Only you for certain, so its row is there from the first frame; the other
        // grades wait for the load.
        audience = MomentAudience.SECRET.wire.takeIf { pebble?.visibility == Visibility.SECRET },
    )
}
