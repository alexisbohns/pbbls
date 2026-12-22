package app.pbbls.android.features.path.objects.forms

import android.content.res.Resources
import app.pbbls.android.R
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import java.time.ZoneId
import java.util.Locale

/**
 * The one TalkBack label a moment object carries: the object is a picture, so it reads as one sentence run.
 * "Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy." An untitled moment stands under its
 * emotion's name (then the emotion is not read twice); people fold as the object prints them ("With Ana, Elio & six
 * others."), from [ObjectPeople.line], so the model passes its own `namedInFull`; the excerpt closes the label when the
 * model prints it. Port of iOS `ObjectSpeech`.
 *
 * Memoised by everything the sentence reads (a small bounded memo, under a lock), so a host recomposing a model on every
 * pass does not format the sentence again.
 */
object ObjectSpeech {
    /** A screen of objects is a few dozen labels; the memo is cleared whole when full. */
    const val MEMO_LIMIT = 128

    private val lock = Any()
    private val memo = HashMap<Key, String>()

    val memoCount: Int get() = synchronized(lock) { memo.size }

    /**
     * Everything the sentence reads: the snapshot carries the title, the date, the souls, the emotion and the excerpt;
     * [names] the page's names for its souls, in the snapshot's order.
     */
    private data class Key(
        val model: String,
        val snapshot: MomentObjectSnapshot,
        val names: List<String>,
        val order: List<String>,
        val locale: String,
        val dateLocale: String,
        val zone: String,
        val carries: Boolean,
        val namedInFull: Int,
    )

    /**
     * @param modelName the model's name, as the catalog gives it ("Instant print").
     * @param locale the label's language; [dateLocale] the app's date locale (its region and hour cycle), [zone] the
     *   device's, as the object prints its dates.
     * @param carries whether the model prints the excerpt.
     */
    fun label(
        modelName: String,
        snapshot: MomentObjectSnapshot,
        soulNames: Map<String, String>,
        soulOrder: List<String>,
        resources: Resources,
        locale: Locale,
        carries: Boolean,
        namedInFull: Int,
        dateLocale: Locale = locale,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val key =
            Key(
                model = modelName,
                snapshot = snapshot,
                names = snapshot.souls.map { soulNames[it.id.lowercase()] ?: it.name },
                order = soulOrder,
                locale = locale.toLanguageTag(),
                dateLocale = dateLocale.toLanguageTag(),
                zone = zone.id,
                carries = carries,
                namedInFull = namedInFull,
            )
        synchronized(lock) { memo[key] }?.let { return it }
        val label = make(modelName, snapshot, soulNames, soulOrder, resources, locale, carries, namedInFull, dateLocale, zone)
        synchronized(lock) {
            if (memo.size >= MEMO_LIMIT) memo.clear()
            memo[key] = label
        }
        return label
    }

    private fun make(
        modelName: String,
        snapshot: MomentObjectSnapshot,
        soulNames: Map<String, String>,
        soulOrder: List<String>,
        resources: Resources,
        locale: Locale,
        carries: Boolean,
        namedInFull: Int,
        dateLocale: Locale,
        zone: ZoneId,
    ): String {
        val emotion = snapshot.emotion?.let { ObjectWords.emotionName(it, resources) }
        val title = ObjectWords.trimmedName(snapshot)
        val sentences = mutableListOf(modelName)
        sentences += title ?: emotion ?: ObjectWords.untitled(resources, locale)
        sentences += dateTime(snapshot, resources, dateLocale, zone)
        withPeople(snapshot, soulNames, soulOrder, resources, locale, namedInFull).takeIf { it.isNotEmpty() }?.let(sentences::add)
        if (emotion != null && title != null) sentences += emotion
        if (carries) {
            snapshot.excerpt
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(sentences::add)
        }
        return sentences.joinToString(" ", transform = ::closed)
    }

    /** "Sunday 12 July 2026, 22:40", "dimanche 12 juillet 2026 à 22:40". */
    private fun dateTime(
        snapshot: MomentObjectSnapshot,
        resources: Resources,
        dateLocale: Locale,
        zone: ZoneId,
    ): String =
        resources.getString(
            R.string.path_objects_speech_date_time,
            ObjectDates.fullDate(snapshot.happenedAt, zone, dateLocale),
            ObjectDates.time(snapshot.happenedAt, zone, dateLocale),
        )

    /**
     * "With Ana, Elio." or "With Ana, Elio & six others."; "" for a solitary pebble. The same line [ObjectPeople] prints,
     * names and skipped souls included.
     */
    private fun withPeople(
        snapshot: MomentObjectSnapshot,
        soulNames: Map<String, String>,
        order: List<String>,
        resources: Resources,
        locale: Locale,
        namedInFull: Int,
    ): String {
        val people = ObjectPeople.line(snapshot, soulNames, order, locale, namedInFull)
        var listed =
            people.line.named
                .mapNotNull { people.names[it] }
                .joinToString(", ")
        if (people.line.others > 0) {
            listed += " " + resources.getQuantityString(R.plurals.path_spine_others, people.line.others, people.line.othersWords)
        }
        return if (listed.isEmpty()) "" else resources.getString(R.string.path_spine_with_names, listed)
    }

    /**
     * A sentence ends once: a title that already ends in ".", "!", "?" or "…" takes no period; one that ends in ":", ";"
     * or "," has it replaced by one, with the space before it dropped ("Le toit :" reads "Le toit.").
     */
    fun closed(sentence: String): String {
        val last = sentence.lastOrNull() ?: return sentence
        if (last in ".!?…") return sentence
        if (last in ":;,") return sentence.dropLast(1).trimEnd() + "."
        return "$sentence."
    }
}
