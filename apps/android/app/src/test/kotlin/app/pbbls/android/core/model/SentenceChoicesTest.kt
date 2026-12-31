package app.pbbls.android.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File
import java.util.Locale

/** The cases of the web's `sentence-choices.test.ts`, one for one. */
class SentenceChoicesTest {
    private fun words(text: String) = text.split(" ")

    /** Spec F18, cell by cell, keyed `intensity/positiveness`: the values the three clients share. */
    private val ten =
        mapOf(
            (3 to 1) to "proud confident brave joyful happy amused grateful calm worried amazed",
            (2 to 1) to "joyful happy amused amazed proud confident brave grateful calm worried",
            (1 to 1) to "grateful calm peaceful surprised joyful happy amused proud confident ashamed",
            (3 to 0) to "grateful calm peaceful surprised joyful happy amused proud confident worried",
            (2 to 0) to "grateful calm peaceful surprised worried scared stressed joyful happy angry",
            (1 to 0) to "grateful calm peaceful surprised angry frustrated annoyed joyful happy worried",
            (3 to -1) to "sad lonely disappointed discouraged worried scared stressed angry frustrated ashamed",
            (2 to -1) to "angry frustrated annoyed irritated worried scared stressed ashamed guilty sad",
            (1 to -1) to "ashamed guilty embarrassed indifferent sad lonely disappointed worried scared angry",
        )

    @Test
    fun tenEmotionsMatchTheSharedTable() {
        assertEquals(9, ten.size)
        for ((answers, slugs) in ten) {
            assertEquals("${answers.first}/${answers.second}", words(slugs), tenEmotions(answers.first, answers.second))
        }
    }

    @Test
    fun `the families hold the appendix's order, and every slug of the reference once, in its family`() {
        val expected =
            mapOf(
                "joy" to "joyful happy amused amazed excited passionate",
                "pride" to "proud confident brave",
                "peace" to "grateful calm peaceful surprised hopeful relieved satisfied content",
                "fear" to "worried scared stressed anxious overwhelmed",
                "anger" to "angry frustrated annoyed irritated jealous disgusted",
                "shame" to "ashamed guilty embarrassed indifferent",
                "sadness" to "sad lonely disappointed discouraged drained hopeless",
            ).mapValues { words(it.value) }
        assertEquals(expected, emotionFamilies)
        val held = emotionFamilies.flatMap { (family, slugs) -> slugs.map { "$family/$it" } }
        assertEquals(38, held.size)
        // The working directory is the module's root.
        val reference = Json.parseToJsonElement(File("../../../packages/supabase/reference/emotions.json").readText()).jsonArray
        assertEquals(
            reference
                .map { it.jsonObject }
                .map { "${it.getValue("category_slug").jsonPrimitive.content}/${it.getValue("slug").jsonPrimitive.content}" }
                .sorted(),
            held.sorted(),
        )
    }

    @Test
    fun `friends come first with someone there, work first with nobody`() {
        assertEquals(words("friends family partner dating community hobbies travel work health selfcare"), tenDomains(withPeople = true))
        assertEquals(words("work hobbies health selfcare fitness travel tasks identity friends family"), tenDomains(withPeople = false))
    }

    @Test
    fun `My people is the first group with someone there, the last otherwise`() {
        assertEquals(
            listOf(DomainGroup.PEOPLE, DomainGroup.ME, DomainGroup.DAYS, DomainGroup.WORLD),
            domainGroups(withPeople = true),
        )
        assertEquals(
            listOf(DomainGroup.ME, DomainGroup.DAYS, DomainGroup.WORLD, DomainGroup.PEOPLE),
            domainGroups(withPeople = false),
        )
    }

    @Test
    fun `the groups hold the 18 slugs in the appendix's order, once`() {
        assertEquals(
            listOf(
                words("friends family partner dating community"),
                words("health selfcare fitness identity spirituality"),
                words("work hobbies education tasks money"),
                words("travel weather currentevents"),
            ),
            DomainGroup.entries.map { it.slugs },
        )
        val slugs = DomainGroup.entries.flatMap { it.slugs }
        assertEquals(18, slugs.size)
        assertEquals(18, slugs.toSet().size)
    }

    @Test
    fun `a domain this build does not know is listed apart, by name`() {
        val rows = listOf("work" to "Work", "pets" to "Pets", "art" to "Art").map { (slug, name) -> Domain("id-$slug", slug, name, "") }
        assertEquals(listOf("art", "pets"), otherDomains(rows, Locale.ENGLISH) { it.name }.map { it.slug })
    }

    private val cells = words("a b c d e f g h i j")

    @Test
    fun `picks among the ten leave them alone`() {
        assertEquals(cells, cellsWith(cells, emptyList()))
        assertEquals(cells, cellsWith(cells, listOf("c", "j")))
    }

    @Test
    fun `an outsider takes the last cell`() {
        assertEquals(tenEmotions(2, 1).take(9) + "guilty", cellsWith(tenEmotions(2, 1), listOf("guilty")))
    }

    @Test
    fun `two outsiders take the last two unpicked cells, in the order picked`() {
        assertEquals(words("a b c d e f g h x y"), cellsWith(cells, listOf("x", "y")))
        assertEquals(words("a b c d e f g x y j"), cellsWith(cells, listOf("x", "j", "y")))
    }

    @Test
    fun `the shown cells start from the ten, with the picks a draft brings`() {
        assertEquals(cells, shownCells(null, cells, emptyList()).cells)
        assertEquals(words("a b c d e f g h i x"), shownCells(null, cells, listOf("x")).cells)
    }

    @Test
    fun `every cell stays in place when a pick from the list is cleared`() {
        val shown = shownCells(null, cells, listOf("x"))
        assertSame(shown, shownCells(shown, cells, emptyList()))
    }

    @Test
    fun `a pick from the list does not move when another cell is tapped`() {
        val two = shownCells(shownCells(null, cells, listOf("x")), cells, listOf("x", "y"))
        assertEquals(words("a b c d e f g h y x"), two.cells)
        assertSame(two, shownCells(two, cells.toList(), listOf("y", "a")))
    }

    @Test
    fun `the shown cells start again only when the ten change`() {
        val other = words("k l m n o p q r s t")
        assertEquals(words("k l m n o p q r s x"), shownCells(shownCells(null, cells, listOf("x")), other, listOf("x")).cells)
    }

    private fun row(
        slug: String,
        family: String,
        name: String = slug,
    ) = EmotionWithPalette("id-$slug", slug, name, "", "id-$family", family, family, BlankPalette)

    private val rows =
        listOf(
            row("amused", "joy"),
            row("zest", "joy"),
            row("joyful", "joy"),
            row("bliss", "joy"),
            row("proud", "pride"),
            row("sad", "sadness"),
            row("wonder", "vertigo"),
            row("awe2", "vertigo"),
            row("lust", "desire"),
        )

    @Test
    fun `families follow the answers, emotions the appendix, and the unknown come last`() {
        assertEquals(
            listOf(
                "pride" to listOf("proud"),
                "joy" to listOf("joyful", "amused", "bliss", "zest"),
                "sadness" to listOf("sad"),
                "desire" to listOf("lust"),
                "vertigo" to listOf("awe2", "wonder"),
            ),
            emotionSections(rows, 3, 1, Locale.ENGLISH) { it.name }.map { s -> s.family to s.rows.map { it.slug } },
        )
        assertEquals(
            listOf("sadness", "joy", "pride"),
            emotionSections(rows, 3, -1, Locale.ENGLISH) { it.name }.map { it.family }.take(3),
        )
    }

    @Test
    fun `the search reads the shown names, ignoring case and accents, and drops empty families`() {
        val named = listOf(row("joyful", "joy", "Joie"), row("amazed", "joy", "Émerveillement"), row("sad", "sadness", "Tristesse"))
        val sections = emotionSections(named, 2, 0, Locale.FRENCH) { it.name }
        assertEquals(listOf(listOf("amazed")), searchEmotions(sections, " EMER ") { it.name }.map { s -> s.rows.map { it.slug } })
        assertEquals(sections, searchEmotions(sections, "  ") { it.name })
        assertEquals(emptyList<EmotionSection>(), searchEmotions(sections, "zzz") { it.name })
    }
}
