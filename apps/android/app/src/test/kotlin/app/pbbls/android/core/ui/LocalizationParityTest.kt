package app.pbbls.android.core.ui

import app.pbbls.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Mirrors `apps/ios/PebblesTests/LocalizationTests.swift`'s coverage suite:
 * every `ReferenceSlugs` entry must have an en AND fr string-resource entry,
 * and an unmapped slug must fall back to the DB name rather than crash.
 *
 * JVM unit tests here can't load Android resources through the framework (no
 * Robolectric, per `apps/android/CLAUDE.md`), so parity is checked by parsing
 * the `strings.xml` files directly — the Gradle test task's working directory
 * is the module root (`apps/android/app`), so paths are relative to that.
 */
class LocalizationParityTest {
    private fun stringElements(relativePath: String): List<Element> {
        val file = File(relativePath)
        check(file.exists()) { "Missing resource file: ${file.absolutePath}" }
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun stringKeys(relativePath: String): Set<String> = stringElements(relativePath).map { it.getAttribute("name") }.toSet()

    /** Keys excluding `translatable="false"` entries (brand strings live only in en). */
    private fun translatableKeys(relativePath: String): Set<String> =
        stringElements(relativePath)
            .filter { it.getAttribute("translatable") != "false" }
            .map { it.getAttribute("name") }
            .toSet()

    private val enKeys by lazy { stringKeys("src/main/res/values/strings.xml") }
    private val frKeys by lazy { stringKeys("src/main/res/values-fr/strings.xml") }

    private fun referenceKeys(): List<String> =
        ReferenceSlugs.emotions.map { "emotion_${it}_name" } +
            ReferenceSlugs.domains.map { "domain_${it}_name" } +
            ReferenceSlugs.emotionCategories.map { "emotionCategory_${it}_name" }

    @Test
    fun everyReferenceSlugHasAnEnglishStringEntry() {
        referenceKeys().forEach { key ->
            assertTrue("values/strings.xml missing key: $key", enKeys.contains(key))
        }
    }

    @Test
    fun everyReferenceSlugHasAFrenchStringEntry() {
        referenceKeys().forEach { key ->
            assertTrue("values-fr/strings.xml missing key: $key", frKeys.contains(key))
        }
    }

    /**
     * Full en/fr key-set equality (added with the Path timeline, #531) — any
     * UI string landing in one locale but not the other fails here, not on a
     * device in the wrong language.
     */
    @Test
    fun enAndFrTranslatableKeySetsAreIdentical() {
        val en = translatableKeys("src/main/res/values/strings.xml")
        val fr = translatableKeys("src/main/res/values-fr/strings.xml")
        assertEquals(
            "en/fr key sets diverge — missing in fr: ${en - fr}; extra in fr: ${fr - en}",
            en,
            fr,
        )
    }

    /**
     * The record flow's domain step renders each domain's description (M58 D6),
     * so every domain slug needs a `domain_<slug>_label` in both locales — the
     * same coverage the `_name` entries have, in the other dimension.
     */
    @Test
    fun everyDomainSlugHasALabelEntryInBothLocales() {
        ReferenceSlugs.domains.forEach { slug ->
            val key = "domain_${slug}_label"
            assertTrue("values/strings.xml missing key: $key", enKeys.contains(key))
            assertTrue("values-fr/strings.xml missing key: $key", frKeys.contains(key))
        }
    }

    @Test
    fun everyDomainSlugMapsToALabelResourceId() {
        ReferenceSlugs.domains.forEach { slug ->
            assertTrue("domain.$slug label unmapped", ReferenceStrings.domainLabelResourceId(slug) != null)
        }
    }

    @Test
    fun labelResourceIdIsNullForAnUnmappedSlug() {
        assertNull(ReferenceStrings.domainLabelResourceId("not-a-real-slug-xyz"))
    }

    @Test
    fun resourceIdIsNullForAnUnmappedSlug() {
        assertNull(ReferenceStrings.resourceId(ReferenceType.EMOTION, "not-a-real-slug-xyz"))
        assertNull(ReferenceStrings.resourceId(ReferenceType.DOMAIN, "not-a-real-slug-xyz"))
        assertNull(ReferenceStrings.resourceId(ReferenceType.EMOTION_CATEGORY, "not-a-real-slug-xyz"))
    }

    @Test
    fun everyMappedSlugResolvesToAResourceId() {
        ReferenceSlugs.emotions.forEach {
            assertTrue("emotion.$it unmapped", ReferenceStrings.resourceId(ReferenceType.EMOTION, it) != null)
        }
        ReferenceSlugs.domains.forEach {
            assertTrue("domain.$it unmapped", ReferenceStrings.resourceId(ReferenceType.DOMAIN, it) != null)
        }
        ReferenceSlugs.emotionCategories.forEach {
            val resolved = ReferenceStrings.resourceId(ReferenceType.EMOTION_CATEGORY, it)
            assertTrue("emotionCategory.$it unmapped", resolved != null)
        }
    }

    /** The sentence's forms, as the spec's appendix writes them ("From moment to pebble", F27). */
    private val frenchEmotionForms =
        mapOf(
            "joyful" to "de la joie",
            "happy" to "du bonheur",
            "amused" to "de l’amusement",
            "amazed" to "de l’émerveillement",
            "excited" to "de l’excitation",
            "passionate" to "de la passion",
            "proud" to "de la fierté",
            "confident" to "de la confiance",
            "brave" to "du courage",
            "grateful" to "de la gratitude",
            "calm" to "du calme",
            "peaceful" to "de la sérénité",
            "surprised" to "de la surprise",
            "hopeful" to "de l’espoir",
            "relieved" to "du soulagement",
            "satisfied" to "de la satisfaction",
            "content" to "du contentement",
            "worried" to "de l’inquiétude",
            "scared" to "de la peur",
            "stressed" to "du stress",
            "anxious" to "de l’anxiété",
            "overwhelmed" to "de l’accablement",
            "angry" to "de la colère",
            "frustrated" to "de la frustration",
            "annoyed" to "de l’agacement",
            "irritated" to "de l’irritation",
            "jealous" to "de la jalousie",
            "disgusted" to "du dégoût",
            "ashamed" to "de la honte",
            "guilty" to "de la culpabilité",
            "embarrassed" to "de l’embarras",
            "indifferent" to "de l’indifférence",
            "sad" to "de la tristesse",
            "lonely" to "de la solitude",
            "disappointed" to "de la déception",
            "discouraged" to "du découragement",
            "drained" to "de l’épuisement",
            "hopeless" to "du désespoir",
        )

    /** Slug, French form, English form. */
    private val domainForms =
        listOf(
            Triple("friends", "mes amis", "my friends"),
            Triple("family", "ma famille", "my family"),
            Triple("partner", "ma moitié", "my partner"),
            Triple("dating", "mes rencontres", "my dating life"),
            Triple("community", "ma communauté", "my community"),
            Triple("health", "ma santé", "my health"),
            Triple("selfcare", "mon bien-être", "my self care"),
            Triple("fitness", "le sport", "sport"),
            Triple("identity", "mon identité", "my identity"),
            Triple("spirituality", "ma spiritualité", "my spirituality"),
            Triple("work", "mon travail", "my work"),
            Triple("hobbies", "mes passions", "my passions"),
            Triple("education", "mon éducation", "my education"),
            Triple("tasks", "mes tâches", "my tasks"),
            Triple("money", "mes finances", "my finances"),
            Triple("travel", "mes voyages", "my travels"),
            Triple("weather", "la météo", "the weather"),
            Triple("currentevents", "l’actualité", "world events"),
        )

    private fun texts(relativePath: String): Map<String, String> =
        stringElements(relativePath).associate { it.getAttribute("name") to it.textContent.replace("\\'", "'") }

    private val en by lazy { texts("src/main/res/values/strings.xml") }
    private val fr by lazy { texts("src/main/res/values-fr/strings.xml") }

    @Test
    fun everyEmotionHasItsSentenceFormInBothLanguages() {
        assertEquals(ReferenceSlugs.emotions.toSet(), frenchEmotionForms.keys)
        for ((slug, form) in frenchEmotionForms) {
            assertEquals(form, fr["sentence_emotion_$slug"])
            // In English the form is the existing name, in lower case.
            assertEquals(en.getValue("emotion_${slug}_name").lowercase(), en["sentence_emotion_$slug"])
        }
    }

    @Test
    fun everyDomainHasItsSentenceFormInBothLanguages() {
        assertEquals(ReferenceSlugs.domains.toSet(), domainForms.map { it.first }.toSet())
        for ((slug, french, english) in domainForms) {
            assertEquals(french, fr["sentence_domain_$slug"])
            assertEquals(english, en["sentence_domain_$slug"])
        }
    }

    @Test
    fun theSentenceHasItsStemsAnswersAndGroupsInBothLanguages() {
        val expected =
            mapOf(
                "sentence_stem_duration" to ("Ce moment a marqué" to "This moment marked"),
                "sentence_stem_polarity" to ("de façon" to "It was"),
                "sentence_stem_emotion" to ("J’ai ressenti" to "I felt"),
                "sentence_stem_domain" to ("Ça touche" to "It's about"),
                "sentence_duration_day" to ("ma journée" to "my day"),
                "sentence_duration_week" to ("ma semaine" to "my week"),
                "sentence_duration_month" to ("mon mois" to "my month"),
                "sentence_polarity_negative" to ("négative" to "negative"),
                "sentence_polarity_neutral" to ("neutre" to "neutral"),
                "sentence_polarity_positive" to ("positive" to "positive"),
                "sentence_group_people" to ("Mes proches" to "My people"),
                "sentence_group_me" to ("Moi" to "Me"),
                "sentence_group_days" to ("Mes journées" to "My days"),
                "sentence_group_world" to ("Le monde" to "The world"),
            )
        for ((key, forms) in expected) assertEquals(key, forms, fr[key] to en[key])
    }

    /** A mapped slug pointing at another slug's string would read as a wrong feeling, so the id is checked by name. */
    @Test
    fun everySlugIsMappedToItsOwnSentenceForm() {
        fun id(name: String) = R.string::class.java.getField(name).getInt(null)
        for (slug in ReferenceSlugs.emotions) {
            assertEquals(slug, id("sentence_emotion_$slug"), SentenceStrings.formResourceId(ReferenceType.EMOTION, slug))
        }
        for (slug in ReferenceSlugs.domains) {
            assertEquals(slug, id("sentence_domain_$slug"), SentenceStrings.formResourceId(ReferenceType.DOMAIN, slug))
        }
    }

    @Test
    fun aSlugThisBuildDoesNotKnowHasNoForm() {
        assertNull(SentenceStrings.formResourceId(ReferenceType.EMOTION, "not-a-real-slug-xyz"))
        assertNull(SentenceStrings.formResourceId(ReferenceType.DOMAIN, "not-a-real-slug-xyz"))
    }
}
