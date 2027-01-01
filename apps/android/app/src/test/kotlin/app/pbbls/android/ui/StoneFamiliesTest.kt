package app.pbbls.android.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.data.PathPreferences
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeCollectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServicesModule
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.cell
import app.pbbls.android.testing.figure
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import javax.inject.Inject

/**
 * Each screen that shows a pebble's stone hands it the families of its emotions, through the real screen and the real
 * emotions service: with none, its stones would stay grey for ever, and ask for nothing.
 */
@HiltAndroidTest
class StoneFamiliesTest : AppUiTest() {
    @Inject lateinit var stones: FakeStonePictures

    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var souls: FakeSoulsService

    @Inject lateinit var collections: FakeCollectionsService

    @Inject lateinit var refs: FakeReferenceDataService

    @Inject lateinit var pathPreferences: PathPreferences

    private val fear = EmotionRef(id = "emotion-fear", slug = "test-fear", name = "Fearish")

    @Before
    fun armEmotions() {
        FakeServicesModule.cannedResponses["/v_emotions_with_palette"] = "[${emotion("joy")},${emotion("fear")}]"
    }

    /** Slugs the app does not know, so that the tiles read these names; the families are real ones. */
    private fun emotion(family: String) =
        """
        {"id":"emotion-$family","slug":"test-$family","name":"${family}ish","emoji":"🙂","category_id":"cat-$family",
         "category_slug":"$family","category_name":"$family","primary_color":"#6B8F71FF","secondary_color":"#A3C4A8FF",
         "light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF","dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}
        """.trimIndent()

    private fun signedInOn(tab: Int) {
        skipOnboarding()
        launch()
        signIn()
        compose.onNode(hasText(string(tab)) and isSelectable()).performClick()
    }

    /**
     * Holds the test until [isSo]. The emotions are answered on the client's own threads, then handed to the main thread's
     * queue, which only runs here when it is told to.
     */
    private fun await(isSo: () -> Boolean) {
        val end = System.nanoTime() + TIMEOUT_NS
        while (!isSo()) {
            check(System.nanoTime() < end) { "waited too long" }
            Thread.sleep(5)
            idleMainLooperFor(5)
        }
    }

    private fun assertAsked(
        pebbleId: String,
        families: List<String>,
    ) {
        await { stones.asked.isNotEmpty() }
        assertEquals(setOf(pebbleId to families), stones.asked.map { it.inputs.pebbleId to it.inputs.families }.toSet())
    }

    /** The rail shows every pebble's stone; the open Path, those of the tags alone. */
    @Test
    fun `the Path's, on the rail`() {
        pathPreferences.setLayout(PathLayout.RAIL)
        val pebble = UiFixtures.pathPebble().copy(secondaryEmotion = fear)
        moments.path = listOf(UiFixtures.pathMoment(pebble = pebble, happenedAt = UiFixtures.thisWeek()))
        signedInOn(R.string.tab_path)

        assertAsked("pebble-1", listOf("joy", "fear"))
    }

    @Test
    fun `the Path's, on an open day`() {
        pathPreferences.setLayout(PathLayout.OPEN)
        val pebble = UiFixtures.pathPebble().copy(secondaryEmotion = fear, skin = MomentObjects.TAG.slug)
        moments.path = listOf(UiFixtures.pathMoment(pebble = pebble, happenedAt = UiFixtures.thisWeek()))
        signedInOn(R.string.tab_path)

        assertAsked("pebble-1", listOf("joy", "fear"))
    }

    @Test
    fun `a soul's list`() {
        souls.souls = listOf(UiFixtures.soul(id = "soul-1", name = "Mo"))
        moments.withSoul = listOf(UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(secondaryEmotion = fear)))
        signedInOn(R.string.tab_people)
        compose.onAllNodesWithText("Mo")[0].performClick()

        assertAsked("pebble-1", listOf("joy", "fear"))
    }

    @Test
    fun `a collection's list`() {
        collections.collections = listOf(UiFixtures.collection(name = "Summer"))
        moments.inCollection = listOf(UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(secondaryEmotion = fear)))
        signedInOn(R.string.tab_collections)
        compose.onNodeWithText("Summer").performClick()

        assertAsked("pebble-1", listOf("joy", "fear"))
    }

    @Test
    fun `the Complete flow's end`() {
        refs.domains = listOf(Domain(id = "domain-1", slug = "work", name = "Work", label = "Where tests live"))
        refs.hasLoaded = true
        moments.path = listOf(UiFixtures.pathMoment(name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "Swim", pebble = null))
        signedInOn(R.string.tab_path)
        await { compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        onText(R.string.complete_cta).performScrollTo().performClick()
        compose.figure(R.string.sentence_duration_week).performClick()
        compose.figure(R.string.sentence_polarity_negative).performClick()
        // Known by name alone, so in the full list.
        await { compose.onAllNodes(hasText(string(R.string.sentence_all_emotion)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        onText(R.string.sentence_all_emotion).performClick()
        listOf("fearish", "joyish").forEach { compose.cell(it).performScrollTo().performClick() }
        onText(R.string.sentence_validate).performClick()
        compose.cell(string(R.string.domain_work_name)).performClick()
        assertEquals(emptyList<Any>(), stones.asked)
        onText(R.string.sentence_see_my_pebble).performClick()
        await { stones.asked.isNotEmpty() }

        assertEquals(setOf(listOf("fear", "joy")), stones.asked.map { it.inputs.families }.toSet())
    }

    private companion object {
        const val TIMEOUT_NS = 30_000_000_000L
    }
}
