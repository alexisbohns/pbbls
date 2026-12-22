package app.pbbls.android

import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.WeekRollEntry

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
