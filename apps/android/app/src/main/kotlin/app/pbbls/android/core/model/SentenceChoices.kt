package app.pbbls.android.core.model

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/*
 * What the sentence's last two questions offer (F18 to F20): ten emotions, ten domains, and the full lists behind "All".
 * By slug, the same tables as the web's `sentence-choices.ts` and iOS. An emotion or a domain this build does not know is
 * in the full lists only, by name.
 */

/** Each family's emotions in the order the grid uses (the spec's appendix), not by translated name. */
val emotionFamilies: Map<String, List<String>> =
    mapOf(
        "joy" to listOf("joyful", "happy", "amused", "amazed", "excited", "passionate"),
        "pride" to listOf("proud", "confident", "brave"),
        "peace" to listOf("grateful", "calm", "peaceful", "surprised", "hopeful", "relieved", "satisfied", "content"),
        "fear" to listOf("worried", "scared", "stressed", "anxious", "overwhelmed"),
        "anger" to listOf("angry", "frustrated", "annoyed", "irritated", "jealous", "disgusted"),
        "shame" to listOf("ashamed", "guilty", "embarrassed", "indifferent"),
        "sadness" to listOf("sad", "lonely", "disappointed", "discouraged", "drained", "hopeless"),
    )

/** How many of each of the four nearest families. */
private val quotas = listOf(4, 3, 2, 1)

private const val CELLS = 10

/** The cells a small family leaves empty come last, filled from the same four in order. */
fun tenEmotions(
    intensity: Int,
    positiveness: Int,
): List<String> {
    val families = familyOrder(intensity, positiveness).take(quotas.size).map { emotionFamilies.getValue(it) }
    val first = families.zip(quotas).flatMap { (slugs, quota) -> slugs.take(quota) }
    val spare = families.zip(quotas).flatMap { (slugs, quota) -> slugs.drop(quota) }
    return (first + spare).take(CELLS)
}

private fun familyOrder(
    intensity: Int?,
    positiveness: Int?,
): List<String> = EmotionCategoryOrdering.order(Valence.orNull(positiveness, intensity))

private val domainsWithPeople =
    listOf("friends", "family", "partner", "dating", "community", "hobbies", "travel", "work", "health", "selfcare")
private val domainsWithNobody =
    listOf("work", "hobbies", "health", "selfcare", "fitness", "travel", "tasks", "identity", "friends", "family")

fun tenDomains(withPeople: Boolean): List<String> = if (withPeople) domainsWithPeople else domainsWithNobody

/** The full list's groups; what no group holds is [otherDomains]. */
enum class DomainGroup(
    val slugs: List<String>,
) {
    PEOPLE(listOf("friends", "family", "partner", "dating", "community")),
    ME(listOf("health", "selfcare", "fitness", "identity", "spirituality")),
    DAYS(listOf("work", "hobbies", "education", "tasks", "money")),
    WORLD(listOf("travel", "weather", "currentevents")),
}

/** "My people" first when someone is noted, last otherwise. */
fun domainGroups(withPeople: Boolean): List<DomainGroup> =
    if (withPeople) DomainGroup.entries else DomainGroup.entries - DomainGroup.PEOPLE + DomainGroup.PEOPLE

/** The domains no group holds, by the name shown: the list's last group. */
fun otherDomains(
    rows: List<Domain>,
    locale: Locale,
    nameOf: (Domain) -> String,
): List<Domain> {
    val grouped = DomainGroup.entries.flatMap { it.slugs }.toSet()
    val collator = Collator.getInstance(locale)
    return rows.filter { it.slug !in grouped }.sortedWith { a, b -> collator.compare(nameOf(a), nameOf(b)) }
}

/** The ten as shown: a pick that is not among them takes one of the last unpicked cells. */
fun cellsWith(
    ten: List<String>,
    picked: List<String>,
): List<String> {
    val outsiders = picked.filter { it !in ten }
    val cells = ten.toMutableList()
    val taken = ten.indices.filter { ten[it] !in picked }.takeLast(outsiders.size)
    taken.zip(outsiders).forEach { (cell, slug) -> cells[cell] = slug }
    return cells
}

/** The cells on screen, with the ten they started from. */
data class ShownCells(
    val ten: List<String>,
    val cells: List<String>,
)

/**
 * The cells to show next: those on screen stay where they are, one just cleared included, until the ten themselves
 * change. The same object when nothing moves.
 */
fun shownCells(
    shown: ShownCells?,
    ten: List<String>,
    picked: List<String>,
): ShownCells {
    val held = shown?.takeIf { it.ten == ten }
    val cells = cellsWith(held?.cells ?: ten, picked)
    return held?.takeIf { it.cells == cells } ?: ShownCells(ten, cells)
}

/** One family of the full list; [family] is its slug. */
data class EmotionSection(
    val family: String,
    val rows: List<EmotionWithPalette>,
)

/**
 * The full list: families in the order for these answers, emotions in the appendix's. An unknown emotion ends its family,
 * an unknown family the list.
 */
fun emotionSections(
    rows: List<EmotionWithPalette>,
    intensity: Int?,
    positiveness: Int?,
    locale: Locale,
    nameOf: (EmotionWithPalette) -> String,
): List<EmotionSection> {
    val collator = Collator.getInstance(locale)
    val byFamily = rows.groupBy { it.categorySlug }
    val known = familyOrder(intensity, positiveness).filter { it in byFamily }
    val unknown =
        (byFamily.keys - known.toSet()).sortedWith { a, b ->
            collator.compare(byFamily.getValue(a).first().categoryName, byFamily.getValue(b).first().categoryName)
        }
    return (known + unknown).map { family ->
        val slugs = emotionFamilies[family].orEmpty()
        val byRank = compareBy<EmotionWithPalette> { slugs.indexOf(it.slug).takeIf { rank -> rank >= 0 } ?: slugs.size }
        EmotionSection(family, byFamily.getValue(family).sortedWith(byRank.then { a, b -> collator.compare(nameOf(a), nameOf(b)) }))
    }
}

/** The list's search, on the names shown, ignoring case and accents. */
fun searchEmotions(
    sections: List<EmotionSection>,
    query: String,
    nameOf: (EmotionWithPalette) -> String,
): List<EmotionSection> {
    val wanted = folded(query.trim())
    return sections
        .map { section -> section.copy(rows = section.rows.filter { wanted in folded(nameOf(it)) }) }
        .filter { it.rows.isNotEmpty() }
}

private val accents = Regex("\\p{Mn}+")

private fun folded(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "").lowercase(Locale.ROOT)
