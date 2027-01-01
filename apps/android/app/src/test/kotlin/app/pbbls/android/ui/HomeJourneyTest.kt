package app.pbbls.android.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.AchievementRecord
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.home.GuideIllustration
import app.pbbls.android.core.model.home.HomeWrapMonth
import app.pbbls.android.core.model.wrap.DayWeight
import app.pbbls.android.core.model.wrap.MonthWeek
import app.pbbls.android.core.model.wrap.MonthWrapDto
import app.pbbls.android.core.model.wrap.WrapJson
import app.pbbls.android.core.model.wrap.toModel
import app.pbbls.android.features.home.checklist.ChecklistTask
import app.pbbls.android.features.home.checklist.HomeChecklist
import app.pbbls.android.features.path.WeekRollBuilder
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeHomeService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakePathWrapService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServicesModule
import app.pbbls.android.testing.TestGuides
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.answerUpToTheDomain
import app.pbbls.android.testing.cell
import app.pbbls.android.testing.passTheCeremony
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/**
 * Home through the real app (#1383): a tap on a week of the grid opens the Path on that week (D8–D10),
 * the quick moment opens the moment page and New pebble chains Capture into Complete (D7), a first-five task opens its tab's create flow
 * (D11), a wrap unfolds in its sheet (D12), and a guide opens its page (D13).
 */
@HiltAndroidTest
class HomeJourneyTest : AppUiTest() {
    @Inject lateinit var path: FakeMomentReadService

    @Inject lateinit var wraps: FakePathWrapService

    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var achievements: FakeAchievementsService

    @Inject lateinit var home: FakeHomeService

    @Inject lateinit var refs: FakeReferenceDataService

    private fun onTab(id: Int): SemanticsNodeInteraction = compose.onNode(hasText(string(id)) and isSelectable())

    /** A moment's row on the Spine (as `PathScreenTest` finds it). */
    private fun onMoment(name: String): SemanticsNodeInteraction =
        compose.onNode(hasTestTag(JourneyTags.PATH_PEBBLE_ROW) and hasAnyDescendant(hasContentDescription(name, substring = true)))

    @Test
    fun `a week of Home's grid opens the Path on that week`() {
        val monday = WeekRollBuilder.weekStart(LocalDate.now())
        val earlier = monday.minusWeeks(3)
        val coffee = UiFixtures.pathMoment(id = "moment-now", name = "Coffee with Mo", happenedAt = UiFixtures.thisWeek())
        val swim = UiFixtures.pathMoment(id = "moment-old", name = "Lake swim", happenedAt = UiFixtures.thisWeek(3))
        path.path = listOf(swim, coffee)
        // The live month as the server sends it, its columns set to the two weeks the feed holds: the earlier one
        // reads "1–7 …", the live one "8–14 …" (a column names its days by their place in the month).
        wraps.months[YearMonth.now()] =
            WrapJson
                .decodeFromString<MonthWrapDto>(requireNotNull(javaClass.getResource("/month-full.json")).readText())
                .toModel()
                .copy(
                    month = YearMonth.now(),
                    cover = null,
                    weeks =
                        listOf(
                            MonthWeek(earlier, 0, 6, 1, emptyList(), List(7) { DayWeight(0, 0) }),
                            MonthWeek(monday, 7, 13, 1, emptyList(), List(7) { DayWeight(0, 0) }),
                        ),
                )
        skipOnboarding()
        launch()
        signIn()
        onTab(R.string.tab_home).assertIsSelected()

        compose
            .onNode(
                hasAnyAncestor(hasTestTag(JourneyTags.HOME)) and
                    SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
                    hasContentDescription("1–7 ", substring = true),
            ).performClick()
        compose.waitForIdle()

        onTab(R.string.tab_path).assertIsSelected()
        compose.onNodeWithText(weekHeader(earlier)).assertIsDisplayed()
        onMoment("Lake swim").assertIsDisplayed()
        onMoment("Coffee with Mo").assertDoesNotExist()
    }

    @Test
    fun `Quick moment opens the moment page, whose button keeps the moment and opens its page`() {
        writes.nextMomentId = "moment-quick"
        path.moments = mapOf("moment-quick" to UiFixtures.momentDetail(id = "moment-quick", name = "Coffee with Mo", pebble = null))
        skipOnboarding()
        launch()
        signIn()

        onText(R.string.home_shortcut_quick).performClick()
        // The page itself: no start page, and one button that keeps it as a moment.
        onText(R.string.capture_moment_title).assertIsDisplayed()
        onText(R.string.capture_just_write).assertDoesNotExist()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Coffee with Mo")
        onText(R.string.sharing_keep_me).performClick()
        compose.waitForIdle()

        assertEquals("Coffee with Mo", writes.saved.single().name)
        onText(R.string.kept_more).assertIsDisplayed()
        onText(R.string.kept_done).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(JourneyTags.HOME).assertIsDisplayed()
        onText(R.string.kept_more).assertDoesNotExist()
    }

    /** One tap and one photo: the moment is kept, for the person alone, and its page opens over Home (F5). */
    @Test
    fun `Camera from Home keeps the photo and opens its page, whose Done lands back on Home`() {
        writes.nextMomentId = "moment-shot"
        path.moments = mapOf("moment-shot" to UiFixtures.momentDetail(id = "moment-shot", name = null, pebble = null))
        skipOnboarding()
        launch()
        signIn()

        onText(R.string.home_shortcut_camera).performClick()
        answerCamera()
        assertEquals(
            1,
            writes.saved
                .single()
                .snaps
                ?.size,
        )
        compose.onNodeWithContentDescription(string(R.string.capture_field_name)).assertIsDisplayed()
        onText(R.string.kept_done).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(JourneyTags.HOME).assertIsDisplayed()
    }

    @Test
    fun `Quick moment asks before back throws a typed name away`() {
        skipOnboarding()
        launch()
        signIn()

        onText(R.string.home_shortcut_quick).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Coffee with Mo")
        pressBack()
        compose.waitForIdle()
        onText(R.string.capture_close_title).assertIsDisplayed()
        onText(R.string.record_close_discard).performClick()
        compose.waitForIdle()

        assertTrue(writes.saved.isEmpty())
        onText(R.string.capture_moment_title).assertDoesNotExist()
        compose.onNodeWithTag(JourneyTags.HOME).assertIsDisplayed()
    }

    @Test
    fun `New pebble from Home opens the kept moment's page, whose Done lands back on Home`() {
        writes.nextMomentId = "moment-new"
        skipOnboarding()
        launch()
        signIn()

        onText(R.string.home_shortcut_pebble).performClick()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        path.moments = mapOf("moment-new" to UiFixtures.momentDetail(id = "moment-new", name = "Walk", pebble = null))
        onText(R.string.sharing_keep_me).performClick()
        assertEquals("Walk", writes.saved.single().name)

        // Its pebble's flow opens over the page, and comes back to it.
        onText(R.string.complete_cta).performClick()
        onText(R.string.sentence_stem_duration).assertIsDisplayed()
        pressBack()
        onText(R.string.kept_done).performClick()
        compose.onNodeWithTag(JourneyTags.HOME).assertIsDisplayed()
    }

    @Test
    fun `a pebble begun from Home and left once made ends on Home`() {
        FakeServicesModule.cannedResponses["/v_emotions_with_palette"] =
            """
            [{"id":"emotion-happy","slug":"happy","name":"Happy","emoji":"🙂","category_id":"cat-1",
              "category_slug":"joy","category_name":"Joy","primary_color":"#6B8F71FF",
              "secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF",
              "dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}]
            """.trimIndent()
        refs.domains = listOf(Domain(id = "domain-1", slug = "work", name = "Work", label = "Where tests live"))
        refs.hasLoaded = true
        writes.nextMomentId = "moment-new"
        skipOnboarding()
        launch()
        signIn()
        onText(R.string.home_shortcut_pebble).performClick()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        path.moments = mapOf("moment-new" to UiFixtures.momentDetail(id = "moment-new", name = "Walk", pebble = null))
        onText(R.string.sharing_keep_me).performClick()
        onText(R.string.complete_cta).performClick()
        compose.answerUpToTheDomain(string(R.string.emotion_happy_name))
        compose.cell(string(R.string.domain_work_name)).performClick()
        onText(R.string.sentence_see_my_pebble).performClick()
        compose.passTheCeremony(string(R.string.record_action_continue))

        pressBack()
        compose.waitForIdle()

        onText(R.string.kept_done).assertDoesNotExist()
        compose.onNodeWithTag(JourneyTags.HOME).assertIsDisplayed()
    }

    @Test
    fun `Complete a pebble from Home's task lands on the moment's page on the Path`() {
        FakeServicesModule.cannedResponses["/v_emotions_with_palette"] =
            """
            [{"id":"emotion-happy","slug":"happy","name":"Happy","emoji":"🙂","category_id":"cat-1",
              "category_slug":"joy","category_name":"Joy","primary_color":"#6B8F71FF",
              "secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF",
              "dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}]
            """.trimIndent()
        refs.domains = listOf(Domain(id = "domain-1", slug = "work", name = "Work", label = "Where tests live"))
        refs.hasLoaded = true
        achievements.catalog =
            (ChecklistTask.entries.map { it.slug } + HomeChecklist.BLUE_SLUG).mapIndexed { k, slug ->
                AchievementRecord(id = "id-$slug", slug = slug, family = "first", sortOrder = k, karmaReward = 0, isActive = true)
            }
        path.path = listOf(UiFixtures.pathMoment(id = "moment-1", name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()))
        path.moments = mapOf("moment-1" to UiFixtures.momentDetail(id = "moment-1", name = "Swim", pebble = null))
        skipOnboarding()
        launch()
        signIn()

        scrollHomeTo(hasText(string(R.string.home_task_pebble_title)))
        onText(R.string.home_task_pebble_title).performClick()
        onText(R.string.home_task_pebble_cta).performClick()
        compose.waitForIdle()
        onText(R.string.sentence_stem_duration).assertIsDisplayed()
        compose.answerUpToTheDomain(string(R.string.emotion_happy_name))
        compose.cell(string(R.string.domain_work_name)).performClick()
        onText(R.string.sentence_see_my_pebble).performClick()
        compose.passTheCeremony(string(R.string.record_action_continue))
        onText(R.string.record_action_continue).performClick()
        onText(R.string.path_objects_looks_good).performScrollTo().performClick()
        compose.waitForIdle()

        // From the held card this would go back to Home: Home's task lands on the Path, on the moment's page.
        onTab(R.string.tab_path).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `Add your first soul opens People's create sheet`() {
        // The six rows of the first five, nothing unlocked: the box shows, every task open.
        achievements.catalog =
            (ChecklistTask.entries.map { it.slug } + HomeChecklist.BLUE_SLUG).mapIndexed { k, slug ->
                AchievementRecord(id = "id-$slug", slug = slug, family = "first", sortOrder = k, karmaReward = 0, isActive = true)
            }
        skipOnboarding()
        launch()
        signIn()

        scrollHomeTo(hasText(string(R.string.home_task_soul_title)))
        onText(R.string.home_task_soul_title).performClick()
        onText(R.string.home_task_soul_body).assertIsDisplayed()
        onText(R.string.home_task_soul_cta).performClick()
        compose.waitForIdle()

        onTab(R.string.tab_people).assertIsSelected()
        // The ask opens People's search field, where a name adds the soul.
        onText(R.string.souls_search).assertIsDisplayed()

        // Taken once: closing the field leaves People's list, and it does not open again.
        pressBack()
        compose.waitForIdle()
        onText(R.string.souls_search).assertDoesNotExist()
    }

    @Test
    fun `a folded wrap unfolds in its sheet, and Home's card unfolds with it`() {
        val month = YearMonth.now().minusMonths(1)
        home.months = listOf(HomeWrapMonth(month, count = 23, revealedAt = null, cover = null))
        wraps.months[month] =
            WrapJson
                .decodeFromString<MonthWrapDto>(requireNotNull(javaClass.getResource("/month-full.json")).readText())
                .toModel()
                .copy(month = month)
        drawPlainMonthPages()
        skipOnboarding()
        launch()
        signIn()

        val folded = hasContentDescription(", folded", substring = true)
        scrollHomeTo(folded)
        compose.onNode(folded).performClick()
        compose.waitForIdle()

        onText(R.string.home_wrap_unfold).performClick()
        compose.waitForIdle()

        assertEquals(listOf(month), home.reveals)
        onText(R.string.home_wrap_unfold).assertDoesNotExist()

        onText(R.string.action_done).performClick()
        compose.waitForIdle()

        val open = hasContentDescription(", 23 pebbles", substring = true)
        scrollHomeTo(open)
        compose.onNode(open).assertIsDisplayed()
        compose.onNode(folded).assertDoesNotExist()
    }

    @Test
    fun `a tap on a guide opens its page`() {
        home.guideRows = listOf(TestGuides.guide("stones", 1, GuideIllustration.STONES), TestGuides.guide("souls", 2))
        skipOnboarding()
        launch()
        signIn()

        val row = hasText("Title of souls")
        scrollHomeTo(row)
        compose.onNode(row).performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Body of souls.").assertIsDisplayed()
        compose.onNodeWithText("Body of stones.").assertDoesNotExist()
    }

    /** Scrolls Home's page (the outer list, not the wraps' row) until [matcher] is composed. */
    private fun scrollHomeTo(matcher: SemanticsMatcher) {
        compose
            .onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag(JourneyTags.HOME)) and !hasAnyAncestor(hasScrollToNodeAction()))
            .performScrollToNode(matcher)
        compose.waitForIdle()
    }

    /** The week line's "week 41" (#1207, D3): what names the page a moment is on. */
    private fun weekHeader(monday: LocalDate): String = string(R.string.path_wrap_week, WeekRollBuilder.isoWeekNumber(monday))
}
