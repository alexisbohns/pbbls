package app.pbbls.android

import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentExcerpt
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.PathSoul
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import java.time.OffsetDateTime

/**
 * The moments every model's lab rows and previews draw: iOS's `ObjectReferenceFixtures`, ported with the same titles,
 * ids (`00000000-0000-4000-f0b2-…`) and date (Saturday 11 July 2026, 22:40 in Paris). Three photos at 2:3, 1:1 and
 * 3:2, two photo-less moments (words, a voice), the longest case, an emoji-only title and a pebble without a glyph.
 * People, glyphs, emotions and palettes come from [SpineFixtureWeek]: the souls are the first N of its picnic, the
 * emotions are its own by slug, and a pebble's glyph is the one of the week's moment with the same title (every title
 * this file names exists in the Android week, so none falls back to "Said no to the extra project"'s).
 *
 * Data only; the photos are the lab's drawn scene ([ObjectLabPhotos]), served by path through the context.
 */
internal object ObjectFixtures {
    /** The three photo shapes, by the lab's fake storage path and the ratio a primed probe would give. */
    enum class Photo(
        val path: String,
        val ratio: Float,
    ) {
        PORTRAIT("lab/portrait", 2f / 3),
        SQUARE("lab/square", 1f),
        LANDSCAPE("lab/landscape", 1.5f),
    }

    const val NOTE: String =
        "We walked until the path ran out, then sat on the rocks and shared the last of the bread. " +
            "Nobody said much, and that was the best part of the day."

    val LONG_TITLE: String = "We took the long way round the harbour and ".repeat(3).take(120).trim()

    private const val SAID_NO = "Said no to the extra project"
    private const val GRANDMA = "Grandma’s call went quiet"
    private const val FOREST = "Forest walk, all of us"

    private val date: OffsetDateTime = OffsetDateTime.parse("2026-07-11T22:40:00+02:00")

    // Declared before the vals below that build snapshots: object properties initialise in order.
    private val picnicSouls: List<PathSoul> by lazy {
        SpineFixtureWeek.picnic.pebble
            ?.souls
            .orEmpty()
    }

    private fun Photo.title() =
        when (this) {
            Photo.PORTRAIT -> "Mara on the seawall"
            Photo.SQUARE -> "The last evening"
            Photo.LANDSCAPE -> FOREST
        }

    private fun Photo.positiveness() =
        when (this) {
            Photo.PORTRAIT -> 0
            Photo.SQUARE -> -1
            Photo.LANDSCAPE -> 1
        }

    private fun Photo.emotion() =
        when (this) {
            Photo.PORTRAIT -> "peaceful"
            Photo.SQUARE -> "sad"
            Photo.LANDSCAPE -> "joyful"
        }

    private fun Photo.souls() =
        when (this) {
            Photo.PORTRAIT -> 1
            Photo.SQUARE -> 2
            Photo.LANDSCAPE -> 4
        }

    private fun Photo.glyphFrom() =
        when (this) {
            Photo.PORTRAIT -> "Mara on the seawall"
            Photo.SQUARE -> GRANDMA
            Photo.LANDSCAPE -> FOREST
        }

    /** One of the three photos at [intensity]; with [pebble] false, the same moment before it became a pebble. Ids 1 to 3. */
    fun photo(
        photo: Photo,
        intensity: Int = 2,
        pebble: Boolean = true,
    ): MomentObjectSnapshot =
        snapshot(
            id = 1 + photo.ordinal,
            name = photo.title(),
            photo = photo,
            positiveness = photo.positiveness(),
            intensity = intensity,
            emotion = photo.emotion(),
            glyphFrom = photo.glyphFrom(),
            souls = photo.souls(),
            pebble = pebble,
        )

    /** A moment of words and no photo, its note cut as the database cuts it. Id 10. */
    fun noPhotoWords(pebble: Boolean = true): MomentObjectSnapshot =
        snapshot(10, SAID_NO, null, 0, 2, "proud", SAID_NO, 0, excerpt = MomentExcerpt.make(NOTE), pebble = pebble)

    /** A moment with a voice and no photo. Id 11. */
    fun noPhotoVoice(pebble: Boolean = true): MomentObjectSnapshot =
        snapshot(11, GRANDMA, null, -1, 2, "sad", GRANDMA, 0, hasVoice = true, pebble = pebble)

    /** The three photos, then words, then a voice, in a fixed order: the sealed and unsealed lists pair up moment by moment. */
    fun coverage(pebble: Boolean): List<MomentObjectSnapshot> =
        Photo.entries.map { photo(it, pebble = pebble) } + noPhotoWords(pebble) + noPhotoVoice(pebble)

    /** A 120-character title and eight souls, on the landscape photo. Id 12. */
    val longest: MomentObjectSnapshot =
        snapshot(12, LONG_TITLE, Photo.LANDSCAPE, 1, 3, "joyful", FOREST, 8, excerpt = MomentExcerpt.make(NOTE))

    /** The longest case on a model that takes no photo, or takes one optionally: a full 160-character excerpt. Id 15. */
    fun longest(photo: Photo?): MomentObjectSnapshot =
        snapshot(15, LONG_TITLE, photo, 1, 3, "joyful", FOREST, 8, excerpt = MomentExcerpt.make("$NOTE $NOTE"))

    /** A moment of words alone (the telegram's): its title, its note cut as the database cuts it, the first [souls] of the picnic. Ids from 20. */
    fun words(
        id: Int,
        name: String?,
        note: String?,
        souls: Int = 0,
        positiveness: Int = 0,
        emotion: String = "peaceful",
    ): MomentObjectSnapshot = snapshot(20 + id, name, null, positiveness, 2, emotion, SAID_NO, souls, excerpt = MomentExcerpt.make(note))

    /**
     * A moment with a voice (the cassette's), and a photo when given (a cassette refuses it). Ids from 30. [glyphFrom] is the
     * title of the fixture week's moment whose glyph this one wears; null leaves the pebble without a glyph.
     */
    fun voice(
        id: Int,
        name: String?,
        souls: Int = 0,
        photo: Photo? = null,
        positiveness: Int = -1,
        emotion: String = "sad",
        glyphFrom: String? = GRANDMA,
    ): MomentObjectSnapshot = snapshot(30 + id, name, photo, positiveness, 2, emotion, glyphFrom, souls, hasVoice = true)

    /** An emoji-only title. Id 13. */
    val emojiTitle: MomentObjectSnapshot = snapshot(13, "🎉🎉🎉", Photo.LANDSCAPE, 1, 2, "joyful", FOREST, 2)

    /** "Bruno asleep on my feet": a pebble the week leaves without a glyph. Id 14. */
    val noGlyph: MomentObjectSnapshot = snapshot(14, "Bruno asleep on my feet", Photo.PORTRAIT, 0, 1, "peaceful", null, 1)

    /** The fixtures the lab draws every model over: the coverage in both states, then the three odd ones. */
    val all: List<MomentObjectSnapshot> by lazy { coverage(true) + coverage(false) + listOf(longest, emojiTitle, noGlyph) }

    /** What a model takes beyond its snapshot, as the lab hands it: the week's palette and people, the lab's photos. */
    fun context(
        snapshot: MomentObjectSnapshot,
        form: MomentObjectForm = MomentObjectForm.PATH,
        markLanding: Float = 1f,
    ): MomentObjectContext =
        MomentObjectContext(
            palette = SpineFixtureWeek.palettes(card(snapshot)),
            families = SpineFixtureWeek.stoneFamilies(card(snapshot)),
            soulsById = SpineFixtureWeek.soulsById,
            form = form,
            markLanding = markLanding,
            photos = ObjectLabPhotos,
        )

    private fun card(snapshot: MomentObjectSnapshot): PathMoment =
        PathMoment(id = snapshot.momentId, happenedAt = date, createdAt = date, pebble = pebbleOf(snapshot))

    private fun pebbleOf(snapshot: MomentObjectSnapshot): PathPebble? =
        snapshot.pebbleId?.let {
            PathPebble(
                id = it,
                intensity = snapshot.intensity,
                positiveness = snapshot.positiveness,
                emotion = snapshot.emotion,
                secondaryEmotion = snapshot.secondaryEmotion,
            )
        }

    private fun emotion(slug: String): EmotionRef =
        SpineFixtureWeek.emotionsById.values
            .first { it.slug == slug }
            .let { EmotionRef(id = it.id, slug = it.slug, name = it.name) }

    @Suppress("LongParameterList")
    private fun snapshot(
        id: Int,
        name: String?,
        photo: Photo?,
        positiveness: Int,
        intensity: Int,
        emotion: String,
        glyphFrom: String?,
        souls: Int,
        excerpt: String? = null,
        hasVoice: Boolean = false,
        pebble: Boolean = true,
    ): MomentObjectSnapshot {
        val momentId = "00000000-0000-4000-f0b2-%012d".format(id)
        val glyph =
            glyphFrom?.let { title ->
                SpineFixtureWeek.entry.moments
                    .firstOrNull { it.name == title }
                    ?.pebble
                    ?.glyph
            }
        val moment =
            PathMoment(
                id = momentId,
                name = name,
                happenedAt = date,
                createdAt = date,
                firstSnapPath = photo?.path,
                pebble =
                    if (pebble) {
                        PathPebble(
                            id = momentId,
                            intensity = intensity,
                            positiveness = positiveness,
                            emotion = emotion(emotion),
                            glyph = glyph,
                            souls = picnicSouls.take(souls),
                        )
                    } else {
                        null
                    },
                hasVoice = hasVoice,
                excerpt = excerpt,
            )
        return MomentObjectSnapshot.from(moment, photo?.ratio)
    }
}
