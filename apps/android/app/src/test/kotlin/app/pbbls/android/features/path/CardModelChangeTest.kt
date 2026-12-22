package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.features.path.card.MODEL_SWAP_MS
import app.pbbls.android.features.path.card.PEBBLE_CARD_TAG
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * The held card changing model on its page (a card changed elsewhere, or picked here): any pair fades, classic included; the
 * height eases over the same time so the words below never jump; the shadow stays through the fade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w900dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardModelChangeTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun fullMotion() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** A model of a given aspect that casts a black shadow past its frame. */
    private class Shape(
        override val spec: MomentObjectSpec,
        private val tag: String,
        private val aspect: Float,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = aspect

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            Box(
                modifier
                    .size(width, width / aspect)
                    .drawBehind { drawRect(Color.Black, Offset(0f, size.height), Size(size.width, 12.dp.toPx())) }
                    .testTag(tag),
            )
        }
    }

    private val words = "Coffee with Ana before the train."
    private val loaded = UiFixtures.momentDetail(description = words, voice = VoiceNote("voice-1", "user/voice-1.m4a", 42_000))
    private var skin by mutableStateOf("tag")

    @Composable
    private fun Page(drawing: (MomentObjectSpec) -> MomentObject?) {
        Box(Modifier.size(390.dp, 900.dp)) {
            PebbleDetailContent(
                uiState = PebbleDetailUiState.Content(loaded.copy(pebble = loaded.pebble?.copy(skin = skin))),
                palette = null,
                onEditMoment = {},
                onEditPebble = {},
                onDelete = {},
                onShare = null,
                onRetry = {},
                photo = null,
                ratio = null,
                soulsById = emptyMap(),
                domains = emptyList(),
                showBack = true,
                onBack = {},
                voice = { Box(Modifier.size(50.dp).testTag("below").focusable()) },
                drawing = drawing,
            )
        }
    }

    private fun page(drawing: (MomentObjectSpec) -> MomentObject?) {
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(drawing) } } }
        compose.waitForIdle()
    }

    private fun changeTo(slug: String) {
        compose.runOnUiThread {
            skin = slug
            Snapshot.sendApplyNotifications()
        }
    }

    private val tall = Shape(MomentObjects.TAG, "tag", 0.6f)
    private val wide = Shape(MomentObjects.TELEGRAM, "telegram", 2.2f)

    @Test
    fun `a bare model fades into the classic card, both there part way`() {
        page { spec -> if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else tall }
        compose.mainClock.autoAdvance = false

        changeTo("classic")
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)

        // Part way: the tag's object and the classic card are both on the page, the classic one the card's tagged shell.
        compose.onNodeWithTag("tag", useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(2)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("tag", useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `the classic card fades into a bare model, both there part way`() {
        skin = "classic"
        page { spec -> if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else wide }
        compose.mainClock.autoAdvance = false

        changeTo("telegram")
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)

        compose.onNodeWithTag("telegram", useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(2)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `what lies below the card eases from one place to the other over the fade, never jumps`() {
        page { spec -> if (spec == MomentObjects.TELEGRAM) wide else tall }
        val before =
            compose
                .onNodeWithTag("below", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
                .top.value
        compose.mainClock.autoAdvance = false

        changeTo("telegram")
        val seen = mutableListOf<Float>()
        compose.mainClock.advanceTimeByFrame()
        repeat((MODEL_SWAP_MS / 16) + 4) {
            compose.mainClock.advanceTimeBy(16)
            seen +=
                compose
                    .onNodeWithTag("below", useUnmergedTree = true)
                    .getUnclippedBoundsInRoot()
                    .top.value
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after =
            compose
                .onNodeWithTag("below", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
                .top.value

        assertTrue("the telegram is shorter than the tag: $before -> $after", after < before - 100f)
        // Monotonic, in steps well below the whole way (no single jump of the 100+ dp between the two).
        val steps = (listOf(before) + seen + after).zipWithNext { a, b -> a - b }
        assertTrue("never goes back: $steps", steps.all { it >= -0.5f })
        assertTrue("no jump of more than a third of the way: ${steps.max()} of ${before - after}", steps.max() < (before - after) / 3f)
        val mid = seen[seen.size / 2]
        assertTrue("it is on its way half way through: $mid between $after and $before", mid < before - 10f && mid > after + 10f)
    }

    @Test
    fun `the shadow stays under the card while it fades`() {
        page { spec -> if (spec == MomentObjects.TELEGRAM) wide else tall }
        compose.mainClock.autoAdvance = false

        changeTo("telegram")
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)
        val frame = compose.onNodeWithTag("telegram", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // The shadow is a 12 dp band right under the incoming telegram's frame: darker than anything else around it.
        val pixel = pixelAt((frame.left + frame.right) / 2f, frame.bottom + 4.dp)
        assertTrue("a shadow pixel under the fading card, got $pixel", pixel.red < 0.9f)
    }

    @Test
    fun `a model change leaves keyboard focus where it was on the page`() {
        page { spec -> if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else tall }
        val below = compose.onNodeWithTag("below", useUnmergedTree = true)
        below.performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitForIdle()
        below.assertIsFocused()

        listOf("classic", "telegram", "tag").forEach { slug ->
            changeTo(slug)
            compose.waitForIdle()
            below.assertIsFocused()
        }
    }

    /** White paper over a dark shadow that reaches under it: what a card faded drawing by drawing lets through. */
    private class Paper(
        override val spec: MomentObjectSpec,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = 1f

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            Box(
                modifier
                    .size(width)
                    .drawBehind {
                        drawRect(Color.Black, Offset(0f, 12.dp.toPx()), size)
                        drawRect(Color.White)
                    },
            )
        }
    }

    @Test
    fun `the paper stays white while the classic card fades into a bare one`() = paperStaysWhite("classic", "tag")

    @Test
    fun `the paper stays white while a bare card fades into the classic one`() = paperStaysWhite("tag", "classic")

    /**
     * A card fades as one picture: every sampled pixel that is paper at rest on both sides of the change is paper part way
     * too, so nothing of a dark shadow shows through half-faded paper.
     */
    private fun paperStaysWhite(
        from: String,
        to: String,
    ) {
        skin = from
        page { spec -> if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else Paper(MomentObjects.TAG) }
        val card = compose.onNodeWithTag(PEBBLE_CARD_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()

        fun whites(): List<Float> {
            val image = compose.onRoot().captureToImage().toPixelMap()
            val density = compose.density.density
            val rows = (card.top.value * density).toInt() until (card.bottom.value * density).toInt() step 8
            val columns = (card.left.value * density).toInt() until (card.right.value * density).toInt() step 8
            return rows.flatMap { y -> columns.map { x -> image[x, y].run { minOf(red, green, blue) } } }
        }
        val before = whites()
        compose.mainClock.autoAdvance = false
        changeTo(to)
        compose.mainClock.advanceTimeByFrame()
        val fading =
            List(MODEL_SWAP_MS / 16 + 4) {
                compose.mainClock.advanceTimeBy(16)
                whites()
            }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = whites()

        val paper = before.indices.filter { before[it] > PAPER_WHITE && after[it] > PAPER_WHITE }
        assertTrue("there is paper to look at: ${paper.size} of ${before.size}", paper.size > before.size / 4)
        val darkest = fading.map { frame -> paper.minOf { frame[it] } }
        assertTrue("the paper keeps its white in every frame of the fade: $darkest", darkest.all { it > PAPER_WHITE - 0.02f })
    }

    private fun pixelAt(
        x: Dp,
        y: Dp,
    ): Color {
        val density = compose.density.density
        return compose.onRoot().captureToImage().toPixelMap()[(x.value * density).toInt(), (y.value * density).toInt()]
    }

    // The change landing while the card flies in from the Path.

    private var pageShown by mutableStateOf(false)
    private var flight: SharedTransitionScope? = null

    /** The page behind a flight from a small card on the Path, as `RootScreen` sets it up on one pane. */
    private fun flying(drawing: (MomentObjectSpec) -> MomentObject?) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    SharedTransitionLayout {
                        flight = this
                        AnimatedContent(targetState = pageShown, label = "flight") { isOpen ->
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides this@SharedTransitionLayout,
                                LocalNavAnimatedContentScope provides this,
                            ) {
                                if (isOpen) {
                                    Page(drawing)
                                } else {
                                    Box(Modifier.size(390.dp, 900.dp)) {
                                        Box(
                                            Modifier
                                                .offset(150.dp, 500.dp)
                                                .then(sharedCardBounds(loaded.id, 180.dp))
                                                .size(180.dp, 300.dp)
                                                .testTag("path"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun show(value: Boolean) {
        compose.runOnUiThread {
            pageShown = value
            Snapshot.sendApplyNotifications()
        }
    }

    private fun bounds(tag: String): DpRect = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun cards(): Int = compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).fetchSemanticsNodes().size

    /** The page's object [tag] at each frame of the open, the model changing to [to] at frame [changeAt]; one card throughout. */
    private fun openFrames(
        tag: String,
        to: String? = null,
        changeAt: Int = 0,
    ): List<DpRect> {
        show(true)
        compose.mainClock.advanceTimeByFrame()
        val frames = mutableListOf<DpRect>()
        var flew = false
        while (frames.size < 200) {
            if (to != null && frames.size == changeAt) changeTo(to)
            compose.mainClock.advanceTimeByFrame()
            val active = flight?.isTransitionActive == true
            if (flew && !active) return frames
            flew = flew || active
            assertEquals("one card at frame ${frames.size} of the flight", 1, cards())
            frames += bounds(tag)
        }
        error("the flight never ended")
    }

    private fun changeInFlight(
        from: String,
        to: String,
        old: String,
        new: String,
        drawing: (MomentObjectSpec) -> MomentObject?,
    ) {
        skin = from
        flying(drawing)
        val undisturbed = openFrames(old)
        assertTrue("the card flew for a while: ${undisturbed.size} frames", undisturbed.size > 10)
        for (changeAt in listOf(0, 1, 6)) {
            compose.mainClock.autoAdvance = true
            show(false)
            changeTo(from)
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false

            val disturbed = openFrames(old, to, changeAt)

            assertEquals("the old card flies in as if nothing had changed (change at frame $changeAt)", undisturbed, disturbed)
            // Then the fade, at rest, from where the old card landed.
            compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)
            assertEquals("both are there part way through the fade", 2, cards())
            val landed = undisturbed.last()
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertEquals("the new card alone at the end", 1, cards())
            assertEquals("in the old one's place", landed.top.value, bounds(new).top.value, 1f)
        }
    }

    @Test
    fun `a tag that turns classic mid-flight lands first, then fades`() =
        changeInFlight("tag", "classic", old = "tag", new = PEBBLE_CARD_TAG) { spec ->
            if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else tall
        }

    @Test
    fun `a classic card that turns tag mid-flight lands first, then fades`() =
        changeInFlight("classic", "tag", old = PEBBLE_CARD_TAG, new = "tag") { spec ->
            if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else tall
        }

    @Test
    fun `a cassette that turns telegram mid-flight lands first, then fades`() =
        changeInFlight("cassette", "telegram", old = "tag", new = "telegram") { spec ->
            if (spec == MomentObjects.TELEGRAM) wide else tall
        }

    @Test
    fun `a page closed before the flight ends sends the old card home, whole`() {
        flying { spec -> if (spec == MomentObjects.TELEGRAM) wide else tall }
        show(true)
        repeat(6) { compose.mainClock.advanceTimeByFrame() }
        changeTo("telegram")
        repeat(3) { compose.mainClock.advanceTimeByFrame() }

        val steps = mutableListOf(bounds("tag"))
        show(false)
        var frames = 0
        while (cards() > 0 && frames++ < 200) {
            compose.mainClock.advanceTimeByFrame()
            if (cards() == 0) break
            assertEquals("one card at frame $frames of the close", 1, cards())
            steps += bounds("tag")
        }

        assertEquals("the page is gone", 0, cards())
        val jumps = steps.zipWithNext { a, b -> abs((b.top - a.top).value) }
        assertTrue("the old card never jumps on its way home: $jumps", jumps.max() < 60f)
        assertEquals("it lands on the Path's card", bounds("path").left.value, steps.last().left.value, 2f)
        assertEquals("it lands on the Path's card", bounds("path").top.value, steps.last().top.value, 2f)
    }

    @Test
    fun `under reduced motion the change still waits for the flight, then is at once`() {
        flying { spec -> if (spec == MomentObjects.TELEGRAM) wide else tall }
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        openFrames("tag", "telegram", changeAt = 6)

        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        assertEquals("no fade", 1, cards())
        bounds("telegram")
    }

    private companion object {
        /** The least channel of a pixel of the card's paper, in light. */
        const val PAPER_WHITE = 0.94f
    }
}
