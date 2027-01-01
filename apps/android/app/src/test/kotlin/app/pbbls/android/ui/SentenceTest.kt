package app.pbbls.android.ui

import android.app.Application
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.designsystem.DarkScheme
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.firstQuestion
import app.pbbls.android.features.path.sentence.Sentence
import app.pbbls.android.features.path.sentence.SentenceEnd
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sentence.SentenceState
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServices
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UnhurriedTime
import app.pbbls.android.testing.afterAnnouncement
import app.pbbls.android.testing.announced
import app.pbbls.android.testing.cell
import app.pbbls.android.testing.contrastRatio
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.figure
import app.pbbls.android.testing.liveTexts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sentence's four questions and its two full lists, by tap, by swipe and by ear (F17 to F22). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-port-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SentenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun str(id: Int): String = context.getString(id)

    private val emotionRows = EmotionRows("joy", "peace", "fear")
    private val palettes = fakeEmotionPaletteService(emotionRows.engine)
    private val refs =
        FakeReferenceDataService(
            domains = listOf("work", "family", "friends", "health", "travel", "weather").map { Domain("d-$it", it, it, "About $it") },
            hasLoaded = true,
        )
    private val stones = FakeStonePictures()
    private val buzzes = mutableListOf<TapHaptic>()
    private lateinit var model: SentenceModel
    private lateinit var input: InputModeManager
    private var left = 0
    private var sent = 0

    private val state get() = model.state.value
    private val work get() = str(R.string.domain_work_name)

    private fun open(
        draft: SentenceDraft = SentenceDraft(),
        fontScale: Float = 1f,
        withPeople: Boolean = false,
        name: String? = "Swim",
        openedAt: SentenceQuestion = SentenceQuestion.DURATION,
        error: String? = null,
        loads: Boolean = true,
    ) {
        if (loads) runBlocking { palettes.load() }
        model = SentenceModel(buzzes::add, SentenceState(draft, firstQuestion(draft)), UnhurriedTime())
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PebblesTestHarness(graph = FakeServices(referenceData = refs), palettes = palettes, stones = stones) {
                    PebblesTheme {
                        input = LocalInputModeManager.current
                        val shown by model.state.collectAsState()
                        Sentence(
                            state = shown,
                            model = model,
                            withPeople = withPeople,
                            title = str(R.string.complete_page_name),
                            name = name,
                            onBack = { if (!model.back(first = openedAt)) left++ },
                            onClose = { left++ },
                            openedAt = openedAt,
                            end =
                                SentenceEnd(str(R.string.sentence_see_my_pebble), shown.phase == SentencePhase.SENDING, error) {
                                    if (model.beginSending()) sent++
                                },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int): SemanticsNodeInteraction = compose.onNodeWithText(str(id))

    private fun named(id: Int): SemanticsNodeInteraction = compose.onNodeWithContentDescription(str(id))

    /** The question before, whose press says where it leads. */
    private val isPrevious =
        SemanticsMatcher("leads to the previous question") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == str(R.string.sentence_previous)
        }

    /** The question asked, with its answer: the one heading on the page beside the moment's name. */
    private fun heading(stem: Int): SemanticsNodeInteraction = compose.onNode(isHeading() and hasText(str(stem)))

    private fun swipe(
        from: SemanticsNodeInteraction,
        dy: Float,
        dx: Float = 0f,
    ) {
        from.performTouchInput {
            down(center)
            repeat(STEPS) { moveBy(Offset(dx.dp.toPx() / STEPS, dy.dp.toPx() / STEPS)) }
            up()
        }
        compose.waitForIdle()
    }

    private val answered = SentenceDraft(intensity = 2, positiveness = 1)
    private val almostDone = answered.copy(emotionIds = listOf("emotion-joy"))

    // --- the questions ---

    @Test
    fun `the first question shows a pale answer that is not one`() {
        open()
        heading(R.string.sentence_stem_duration).assertIsDisplayed().assert(hasText(str(R.string.sentence_duration_day)))
        compose.figure(R.string.sentence_duration_day).assertIsNotSelected()
        named(R.string.record_back_a11y).assertIsDisplayed()
        // Back already leaves.
        named(R.string.action_close).assertDoesNotExist()
    }

    @Test
    fun `an answer leads to the next question, and stands above it`() {
        open()
        compose.figure(R.string.sentence_duration_month).performClick()
        heading(R.string.sentence_stem_polarity).assertIsDisplayed()
        val previous = compose.onNode(isPrevious)
        // Two texts, as on the page: joining them is each language's business.
        previous.assert(hasText(str(R.string.sentence_stem_duration)) and hasText(str(R.string.sentence_duration_month)))
        previous.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        assertTrue(previous.getBoundsInRoot().bottom <= heading(R.string.sentence_stem_polarity).getBoundsInRoot().top)
        named(R.string.action_close).assertIsDisplayed()

        previous.performClick()
        compose.waitForIdle()
        compose.figure(R.string.sentence_duration_month).assertIsSelected()
        compose.figure(R.string.sentence_duration_day).assertIsNotSelected()
    }

    @Test
    fun `the hint of a second emotion stays until there is one`() {
        open(answered)
        text(R.string.sentence_hint_emotion).assertIsDisplayed()
        heading(R.string.sentence_stem_open_emotion).assertIsDisplayed()
        text(R.string.sentence_validate).assertIsNotEnabled()
        text(R.string.sentence_all_emotion).performClick()
        compose.cell("joy").performClick()
        text(R.string.sentence_validate).assertIsEnabled()
        named(R.string.record_back_a11y).performClick()
        text(R.string.sentence_hint_emotion).assertIsDisplayed()
        text(R.string.sentence_all_emotion).performClick()
        compose.cell("fear").performScrollTo().performClick()
        compose
            .cell("peace")
            .performScrollTo()
            .assertIsNotEnabled()
            .assertIsOff()
        named(R.string.record_back_a11y).performClick()
        text(R.string.sentence_hint_emotion).assertDoesNotExist()
        heading(R.string.sentence_stem_emotion).assert(hasText("joy and fear"))
        assertEquals(listOf("emotion-joy", "emotion-fear"), state.draft.emotionIds)
    }

    @Test
    fun `a fourth domain changes nothing, and one cleared leaves its place`() {
        open(almostDone)
        text(R.string.sentence_hint_domain).assertIsDisplayed()
        text(R.string.sentence_see_my_pebble).assertIsNotEnabled()
        listOf(R.string.domain_work_name, R.string.domain_family_name, R.string.domain_friends_name).forEach {
            compose.cell(str(it)).performClick().assertIsOn()
        }
        text(R.string.sentence_hint_domain).assertDoesNotExist()
        compose.cell(str(R.string.domain_health_name)).assertIsNotEnabled().performClick()
        assertEquals(listOf("d-work", "d-family", "d-friends"), state.draft.domainIds)
        compose.cell(work).performClick().assertIsOff()
        compose.cell(str(R.string.domain_health_name)).assertIsEnabled()
        text(R.string.sentence_see_my_pebble).performClick()
        assertEquals(1, sent)
    }

    @Test
    fun `an answer from the full list takes a cell`() {
        open(almostDone)
        val weather = str(R.string.domain_weather_name)
        val stay = listOf(work, str(R.string.domain_health_name), str(R.string.domain_travel_name))
        val places = { stay.map { compose.cell(it).getBoundsInRoot() } }
        val before = places()
        compose.cell(weather).assertDoesNotExist()
        text(R.string.sentence_all_domain).performClick()
        compose.onNode(hasText(weather) and isToggleable()).performScrollTo().performClick()
        text(R.string.sentence_validate).performClick()
        compose.waitForIdle()
        compose.cell(weather).assertIsDisplayed().assertIsOn()
        assertEquals("cells stay where they are", before, places())
    }

    @Test
    fun `opened on a later question, nothing is shown before it and Back leaves`() {
        open(answered, openedAt = SentenceQuestion.EMOTION)
        compose.onNode(isPrevious).assertDoesNotExist()
        named(R.string.action_close).assertDoesNotExist()
        swipe(compose.onRoot(), dy = 90f)
        assertEquals("nor by swipe", SentenceQuestion.EMOTION, state.question)
        named(R.string.record_back_a11y).performClick()
        assertEquals(1, left)
        assertEquals(SentenceQuestion.EMOTION, state.question)
    }

    /** Canvas page 6: the eye finds the question where it left it. */
    @Test
    fun `the four questions stand at one place, and the figures leave room under them`() {
        open()
        val centres = mutableListOf<Float>()

        fun note(stem: Int) = heading(stem).getBoundsInRoot().let { centres += (it.top + it.bottom).value / 2 }
        note(R.string.sentence_stem_duration)
        val figure = compose.figure(R.string.sentence_duration_day).getBoundsInRoot()
        assertTrue("${figure.bottom}", figure.bottom <= compose.onRoot().getBoundsInRoot().bottom - 24.dp)
        compose.figure(R.string.sentence_duration_day).performClick()
        note(R.string.sentence_stem_polarity)
        compose.figure(R.string.sentence_polarity_neutral).performClick()
        note(R.string.sentence_stem_open_emotion)
        compose.runOnIdle { model.toggleEmotion("emotion-joy") }
        text(R.string.sentence_validate).performClick()
        note(R.string.sentence_stem_open_domain)
        assertTrue("$centres", centres.max() - centres.min() < 1f)
    }

    /** A short page keeps what it has for the question itself. */
    @Test
    @Config(qualifiers = "w320dp-h400dp-port-420dpi")
    fun `on a short page the figures take no more than their own height`() {
        open()
        compose.figure(R.string.sentence_duration_day).assertIsDisplayed()
        heading(R.string.sentence_stem_duration).assertIsDisplayed()
    }

    @Test
    fun `without a name the header still says what the page is`() {
        open(name = null)
        // Of no size, a screen reader would pass over it.
        named(R.string.complete_page_name).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
    }

    /** The page stands on a bare ground: what names no colour of its own must still read at night. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-port-night-420dpi")
    fun `at night every word is light`() {
        open()
        val shown = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        val words =
            shown.fetchSemanticsNodes().flatMap { node ->
                mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }
            }
        assertTrue(words.size >= 6)
        words.forEach {
            val ratio = contrastRatio(it.layoutInput.style.color, DarkScheme.surface)
            assertTrue("${it.layoutInput.text}: $ratio", ratio >= 4.5)
        }
    }

    // --- by swipe ---

    @Test
    fun `a swipe up takes the pale answer, a swipe down goes back`() {
        open()
        swipe(compose.onRoot(), dy = -90f)
        assertEquals(1, state.draft.intensity)
        assertEquals(SentenceQuestion.POLARITY, state.question)
        swipe(compose.onRoot(), dy = -90f)
        assertEquals(0, state.draft.positiveness)
        assertEquals(SentenceQuestion.EMOTION, state.question)
        swipe(compose.onRoot(), dy = 90f)
        assertEquals(SentenceQuestion.POLARITY, state.question)
        assertEquals("nothing is erased", 0, state.draft.positiveness)
    }

    @Test
    fun `a swipe down on the first question leaves nothing`() {
        open()
        swipe(compose.onRoot(), dy = 200f)
        assertEquals(0, left)
        assertEquals(SentenceState(), state)
    }

    @Test
    fun `a short move and a sideways one are no swipe`() {
        open()
        swipe(compose.onRoot(), dy = -30f)
        swipe(compose.onRoot(), dy = -10f, dx = 150f)
        assertEquals(SentenceState(), state)
        assertTrue(buzzes.isEmpty())
    }

    /** The finger lifts on an answer it did not mean to give. */
    @Test
    fun aTapThatEndsASwipePicksNothing() {
        open()
        swipe(compose.figure(R.string.sentence_duration_month), dy = -30f)
        assertEquals("not a swipe, and no longer a tap", SentenceState(), state)
        swipe(compose.figure(R.string.sentence_duration_month), dy = -90f)
        assertEquals("the pale answer, not the one under the finger", 1, state.draft.intensity)
        assertEquals("one gesture, one answer", null, state.draft.positiveness)

        model.pickPolarity(1)
        compose.waitForIdle()
        text(R.string.sentence_all_emotion).performClick()
        compose.cell("joy").performClick()
        named(R.string.record_back_a11y).performClick()
        text(R.string.sentence_validate).performClick()
        compose.waitForIdle()
        swipe(compose.cell(work), dy = -90f)
        assertTrue(state.isListOpen)
        assertTrue("the domain under the finger is not picked", state.draft.domainIds.isEmpty())
    }

    @Test
    fun `a swipe up opens the list, and its header pulled down closes it`() {
        open(answered)
        swipe(compose.onRoot(), dy = -90f)
        assertTrue(state.isListOpen)
        swipe(compose.cell("joy"), dy = 90f)
        assertTrue("the list keeps its own finger", state.isListOpen)
        swipe(heading(R.string.sentence_stem_open_emotion), dy = 90f)
        assertEquals(false, state.isListOpen)
        assertEquals(SentenceQuestion.EMOTION, state.question)
    }

    // --- by ear, and with a keyboard ---

    @Test
    fun `each question is a heading that receives the focus, and All takes it back from its list`() {
        val reader = shadowOf(context.getSystemService(AccessibilityManager::class.java))
        reader.setTouchExplorationEnabled(true)
        open()
        heading(R.string.sentence_stem_duration).assertIsFocused()
        compose.figure(R.string.sentence_duration_week).performClick()
        heading(R.string.sentence_stem_polarity).assertIsFocused()
        compose.figure(R.string.sentence_polarity_negative).performClick()
        heading(R.string.sentence_stem_open_emotion).assertIsFocused()
        text(R.string.sentence_all_emotion).performClick()
        heading(R.string.sentence_stem_open_emotion).assertIsFocused()
        named(R.string.record_back_a11y).performClick()
        text(R.string.sentence_all_emotion).assertIsFocused()
    }

    private fun withKeyboard() = compose.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }

    /** Its button leaves with the line, and the focus with it. */
    @Test
    fun `once a retry brings the cells the question has the focus`() {
        emotionRows.isUp = false
        open(answered)
        withKeyboard()
        text(R.string.action_retry).requestFocus()
        text(R.string.action_retry).assertIsFocused()
        emotionRows.isUp = true
        text(R.string.action_retry).performClick()
        compose.waitUntil(5_000) { palettes.byEmotionId.isNotEmpty() }
        heading(R.string.sentence_stem_open_emotion).assertIsFocused()
    }

    /** What is next is to validate; only a search left without a pick goes back to its button. */
    @Test
    fun `after a search the focus is on Validate when something was picked, else on the search`() {
        shadowOf(context.getSystemService(AccessibilityManager::class.java)).setTouchExplorationEnabled(true)
        open(answered)
        text(R.string.sentence_all_emotion).performClick()
        named(R.string.sentence_search).performClick()
        named(R.string.sentence_search_close).performClick()
        named(R.string.sentence_search).assertIsFocused().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("PEA")
        compose.cell("peace").performClick()
        text(R.string.sentence_validate).assertIsFocused()

        named(R.string.sentence_search).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("PEA")
        compose.cell("peace").performClick()
        text(R.string.sentence_validate).assertIsNotEnabled()
        named(R.string.sentence_search).assertIsFocused()
    }

    /** What a screen reader walks, top to bottom: every question can be answered from it alone. */
    @Test
    fun `the page is read from its way back to its last button`() {
        open(almostDone)
        val order =
            listOf(
                named(R.string.record_back_a11y),
                compose.onNode(isHeading() and hasText("Swim")),
                compose.onNode(isPrevious),
                heading(R.string.sentence_stem_open_domain),
                text(R.string.sentence_hint_domain),
                compose.cell(work),
                text(R.string.sentence_all_domain),
            ).map { it.getBoundsInRoot().top }
        assertEquals(order.sorted(), order)
        text(R.string.sentence_see_my_pebble).assertExists()
    }

    @Test
    fun `everything to press is 48 dp at least`() {
        open(almostDone)
        listOf(
            named(R.string.record_back_a11y),
            named(R.string.action_close),
            compose.onNode(isPrevious),
            compose.cell(work),
            text(R.string.sentence_all_domain),
            text(R.string.sentence_see_my_pebble),
        ).forEach { it.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp) }
    }

    @Test
    @Config(qualifiers = "w412dp-h732dp-port-420dpi")
    fun atALargeTextTheCellsAreOneColumnAndTheButtonStaysPinned() {
        refs.domains = "family friends work health travel tasks sport weather".split(" ").map { Domain("d-$it", it, it, "") }
        open(almostDone, fontScale = 2f)
        val first = compose.cell(work).getBoundsInRoot()
        val second = compose.cell(str(R.string.domain_health_name)).getBoundsInRoot()
        assertEquals(first.left, second.left)
        text(R.string.sentence_see_my_pebble).assertIsDisplayed()
        val pinned = text(R.string.sentence_see_my_pebble).getBoundsInRoot()
        compose
            .cell(str(R.string.domain_family_name))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(pinned, text(R.string.sentence_see_my_pebble).getBoundsInRoot())
        assertEquals(listOf("d-family"), state.draft.domainIds)
    }

    @Test
    fun `with reduced motion the question is in its place at once`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        open()
        compose.mainClock.autoAdvance = false
        model.pickDuration(2)
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        val arriving = heading(R.string.sentence_stem_polarity).getBoundsInRoot()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(heading(R.string.sentence_stem_polarity).getBoundsInRoot(), arriving)
    }

    // --- the full lists ---

    @Test
    fun `the emotions' list has its families as shortcuts, and its Validate leads on`() {
        open(answered)
        text(R.string.sentence_all_emotion).performClick()
        listOf("joy", "peace", "fear").forEach { family ->
            val name = str(context.resources.getIdentifier("emotionCategory_${family}_name", "string", context.packageName))
            compose.onNode(hasText(name) and hasClickAction() and !isToggleable()).assertExists()
        }
        compose.cell("fear").performScrollTo().performClick()
        text(R.string.sentence_validate).performClick()
        assertEquals(SentenceQuestion.DOMAIN, state.question)
        assertEquals(false, state.isListOpen)
    }

    @Test
    fun `the search finds by name, picks and closes`() {
        open(answered)
        text(R.string.sentence_all_emotion).performClick()
        named(R.string.sentence_search).performClick()
        val field = compose.onNode(hasSetTextAction())
        field.assertIsFocused()
        heading(R.string.sentence_stem_open_emotion).assertIsDisplayed()
        compose.cell("joy").assertDoesNotExist()
        named(R.string.sentence_search_close).assertIsDisplayed()
        field.performTextInput("zzz")
        text(R.string.sentence_search_none).assertIsDisplayed()
        named(R.string.sentence_search_clear).performClick()
        text(R.string.sentence_search_none).assertDoesNotExist()
        field.performTextInput("PEA")
        compose.cell("joy").assertDoesNotExist()
        compose.cell("peace").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(listOf("emotion-peace"), state.draft.emotionIds)
        assertTrue("back on the list, to validate", state.isListOpen)
    }

    @Test
    fun `the domains' list is in groups, my people first when someone is noted`() {
        open(almostDone, withPeople = true)
        text(R.string.sentence_all_domain).performClick()
        val people = text(R.string.sentence_group_people).assertIsDisplayed().getBoundsInRoot().top
        assertTrue(people < text(R.string.sentence_group_me).getBoundsInRoot().top)
        compose.onNode(hasText(str(R.string.domain_family_name)) and isToggleable()).performClick().assertIsOn()
        text(R.string.sentence_validate).performClick()
        assertEquals("back to the sentence, which has its own button", SentenceQuestion.DOMAIN, state.question)
        assertEquals(false, state.isListOpen)
    }

    // --- without the reference data ---

    @Test
    fun questionsThreeAndFourOfferRetryWithoutReferenceData() {
        refs.domains = emptyList()
        refs.hasLoaded = false
        refs.loadFailed = true
        emotionRows.isUp = false
        open(answered)
        text(R.string.sentence_emotions_failed).assertIsDisplayed()
        text(R.string.sentence_all_emotion).assertIsNotEnabled()
        // Nothing to open, by swipe either.
        swipe(compose.onRoot(), dy = -90f)
        assertEquals(false, state.isListOpen)

        // One press asks for both.
        emotionRows.isUp = true
        text(R.string.action_retry).performClick()
        compose.waitUntil(5_000) { palettes.byEmotionId.isNotEmpty() }
        compose.waitForIdle()
        assertEquals("once as it opened, once for the press", 2, refs.loadCount)
        text(R.string.sentence_emotions_failed).assertDoesNotExist()
        text(R.string.sentence_all_emotion).assertIsEnabled()

        model.toggleEmotion("emotion-joy")
        model.validate()
        compose.waitForIdle()
        text(R.string.sentence_domains_failed).assertIsDisplayed()
        text(R.string.action_retry).performClick()
        compose.runOnIdle { refs.domains = listOf(Domain("d-work", "work", "Work", "")) }
        compose.cell(work).assertIsDisplayed()
    }

    @Test
    fun `rows that cannot be read are said, and again after a retry that brought none`() {
        refs.domains = emptyList()
        refs.hasLoaded = false
        refs.loadFailed = true
        refs.loadFails = true
        emotionRows.isUp = false
        open(answered)
        assertEquals(listOf(str(R.string.sentence_emotions_failed)), compose.announced())
        compose.afterAnnouncement()
        text(R.string.action_retry).performClick()
        compose.waitUntil(5_000) { compose.announced().isNotEmpty() }
        assertEquals(listOf(str(R.string.sentence_emotions_failed)), compose.liveTexts())
    }

    /** The launch's load may have ended with nothing said: the sentence does not wait for a load nobody is doing. */
    @Test
    fun `it opens on lists that nobody is loading, and loads them`() {
        val domains = refs.domains
        refs.domains = emptyList()
        refs.hasLoaded = false
        refs.domainsOnLoad = domains
        open(answered, loads = false)
        compose.waitUntil(5_000) { palettes.byEmotionId.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(1, emotionRows.requests)
        assertEquals(1, refs.loadCount)
        text(R.string.sentence_loading).assertDoesNotExist()
        model.toggleEmotion("emotion-joy")
        model.validate()
        compose.waitForIdle()
        compose.cell(work).assertIsDisplayed()
    }

    @Test
    fun `it opens on lists that nobody is loading and that cannot be, and Retry brings them`() {
        val domains = refs.domains
        refs.domains = emptyList()
        refs.hasLoaded = false
        refs.loadFails = true
        emotionRows.isUp = false
        open(answered, loads = false)
        compose.waitUntil(5_000) { palettes.loadFailed && !palettes.isLoading }
        compose.waitForIdle()
        text(R.string.sentence_emotions_failed).assertIsDisplayed()

        emotionRows.isUp = true
        refs.loadFails = false
        refs.domainsOnLoad = domains
        text(R.string.action_retry).performClick()
        compose.waitUntil(5_000) { palettes.byEmotionId.isNotEmpty() }
        compose.waitForIdle()
        text(R.string.sentence_emotions_failed).assertDoesNotExist()
        assertEquals(domains, refs.domains)
    }

    /** The Path loads them too: a press meanwhile waits for that, and nothing has failed yet. */
    @Test
    fun `a retry during another page's load waits for its answer`() {
        emotionRows.isUp = false
        open(answered)
        compose.announced()
        compose.afterAnnouncement()
        val gate = CompletableDeferred<Boolean>()
        emotionRows.gate = gate
        val before = emotionRows.requests
        val path = CoroutineScope(Dispatchers.Default).launch { palettes.load() }
        compose.waitUntil(5_000) { emotionRows.requests > before }
        text(R.string.action_retry).performClick()
        assertEquals("nothing has failed yet", emptyList<String>(), compose.announced())
        gate.complete(true)
        compose.waitUntil(5_000) { palettes.byEmotionId.isNotEmpty() }
        assertEquals(emptyList<String>(), compose.announced())
        assertEquals("one load for both", before + 1, emotionRows.requests)
        runBlocking { path.join() }
    }

    @Test
    fun `while they load nothing is said to have failed`() {
        emotionRows.gate = CompletableDeferred()
        open(answered, loads = false)
        text(R.string.sentence_loading).assertIsDisplayed()
        text(R.string.action_retry).assertDoesNotExist()
    }

    @Test
    fun `a failure stays by the button, whose words do not change`() {
        open(almostDone.copy(domainIds = listOf("d-work")), error = "Not made yet")
        compose.onNodeWithText("Not made yet").assertIsDisplayed()
        text(R.string.action_retry).performClick()
        assertEquals(1, sent)
    }

    // --- the stone ---

    /** The stone is what the sentence is for: nothing of it is drawn, asked for or said before the end. */
    @Test
    fun noStoneBeforeTheEnd() {
        open()
        model.pickDuration(3)
        compose.waitForIdle()
        model.pickPolarity(1)
        compose.waitForIdle()
        model.toggleEmotion("emotion-joy")
        model.openList()
        compose.waitForIdle()
        model.validate()
        compose.waitForIdle()
        model.toggleDomain("d-work")
        model.openList()
        compose.waitForIdle()
        model.closeList()
        compose.waitForIdle()
        assertEquals(emptyList<Any>(), stones.asked)
        assertEquals(emptyList<Any>(), stones.warmed)
    }

    private companion object {
        const val STEPS = 10
    }
}
