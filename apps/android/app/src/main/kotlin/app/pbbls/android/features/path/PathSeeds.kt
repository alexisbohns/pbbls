package app.pbbls.android.features.path

import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.features.path.objects.logic.MomentObjects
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
 * its own.
 */
@Singleton
class PathSeeds
    @Inject
    constructor() {
        private var seed: PathMoment? = null

        /** Keeps [moment] for the page about to open on it. Only a pebble's. */
        @Synchronized
        fun put(moment: PathMoment) {
            seed = moment.takeIf { it.pebble?.emotion != null }
        }

        /** The seed for [id], once; null when the last press was another moment's or nothing was pressed. */
        @Synchronized
        fun take(id: String): PathMoment? = seed?.takeIf { it.id.equals(id, ignoreCase = true) }?.also { seed = null }
    }

/**
 * The detail as far as the Path knew it: the pebble with its souls and card model, the first photo, the moment's name and
 * day. No words, domains, collections or voice (they fill in when the load lands), except that a model that reads words
 * keeps the Path's excerpt, so the loaded page resolves the same model: [MomentObjects.CLASSIC] needs none. Null for a
 * moment that is no pebble (a bare page holds no object yet).
 */
internal fun PathMoment.toSeedDetail(): MomentDetail? {
    val pebble = pebble ?: return null
    val emotion = pebble.emotion ?: return null
    return MomentDetail(
        id = id,
        name = name,
        description = excerpt.takeIf { pebble.skin != MomentObjects.CLASSIC.slug },
        happenedAt = happenedAt,
        createdAt = createdAt,
        snaps = firstSnapPath?.let { listOf(MomentSnap("seed-$id", it, 0)) } ?: emptyList(),
        pebble =
            MomentPebble(
                id = pebble.id,
                intensity = pebble.intensity,
                positiveness = pebble.positiveness,
                visibility = pebble.visibility,
                emotion = emotion,
                glyph = pebble.glyph,
                souls = pebble.souls.map { SoulRef(it.id, it.name) },
                skin = pebble.skin,
            ),
        voice = null,
    )
}
