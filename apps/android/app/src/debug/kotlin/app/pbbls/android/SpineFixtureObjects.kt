package app.pbbls.android

import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.WeekRollEntry
import java.time.OffsetDateTime

/**
 * The fixture week with its moments dressed for the objects (#1813): every card model on the Path, a bare moment of each
 * proposal, a stored `classic` with no photo (the text line), a stored `classic` with its photo, a tall portrait at
 * intensity 3 and the fourteen-person picnic on a telegram. Derived from [SpineFixtureWeek], whose moments the previews and
 * the renders keep as they are; the ids are the same.
 */
internal object SpineFixtureObjects {
    private const val WORDS = "Elio wobbled it all through dinner, then it came out in the apple."

    private fun PathMoment.skin(slug: String?): PathMoment = copy(pebble = pebble?.copy(skin = slug))

    private fun PathMoment.intensity(value: Int): PathMoment = copy(pebble = pebble?.copy(intensity = value))

    val entry: WeekRollEntry =
        SpineFixtureWeek.entry.let { week ->
            week.copy(
                moments =
                    week.moments.map { moment ->
                        when (moment.id.removePrefix("spine-fixture-").toInt()) {
                            1 -> moment.skin("instant")
                            2 -> moment.copy(excerpt = WORDS)
                            3 -> moment.skin("classic")
                            4 -> moment.skin("old-print")
                            5 -> moment.copy(hasVoice = true)
                            6 -> moment.skin("tag")
                            7 -> moment.skin("classic")
                            // A tall portrait at intensity 3: the cap is its height, never the column.
                            9 -> moment.intensity(3)
                            10 -> moment.copy(hasVoice = true, excerpt = WORDS)
                            11 -> moment.copy(excerpt = WORDS)
                            12 -> moment.copy(excerpt = WORDS)
                            // Not pebbles yet: a bare moment of words, a bare photo.
                            14 -> moment.copy(excerpt = WORDS)
                            else -> moment
                        }
                    },
            )
        }
}

/**
 * A dense week for the open Path (#1813): eight moments on one Thursday, models mixed, so a day runs long and the lab, the
 * renders and the scroll measures have a crowd to move through (iOS `crowdedDay`). Every model on the Path appears: an instant,
 * a telegram, a stored classic with no photo (the text line), an old print, a cassette, a tag, a stored classic with its photo
 * and a tall portrait at intensity 3. Derived from [SpineFixtureObjects], moved onto 8 October at one moment an hour.
 */
internal object SpineFixtureDense {
    private val picks = listOf(1, 2, 3, 4, 5, 6, 7, 9)

    val entry: WeekRollEntry =
        SpineFixtureObjects.entry.let { week ->
            week.copy(
                moments =
                    picks.mapIndexed { place, number ->
                        val moment = week.moments.first { it.id == "spine-fixture-%02d".format(number) }
                        moment.copy(happenedAt = OffsetDateTime.parse("2026-10-08T%02d:30:00+02:00".format(8 + place)))
                    },
            )
        }
}
