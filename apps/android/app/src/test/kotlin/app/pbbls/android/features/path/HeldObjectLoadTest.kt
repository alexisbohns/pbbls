package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.features.path.card.PEBBLE_CARD_TAG
import app.pbbls.android.features.path.card.TURN_MS
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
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

/**
 * The opened page from its first loading frame to its loaded one: the object the Path pressed is one node that lives
 * through the load (it never blinks out, never changes size, keeps its shadow), the loading page says nothing of it, and a
 * card that turns keeps its band where the verso is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w900dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeldObjectLoadTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun fullMotion() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** A model that counts its comings and goings, and is as tall as its aspect says. */
    private class Counting(
        override val spec: MomentObjectSpec,
        private val tag: String = "object",
        private val aspect: (MomentObjectSnapshot) -> Float,
    ) : MomentObject {
        var enters = 0
        var leaves = 0

        override fun aspect(snapshot: MomentObjectSnapshot): Float = aspect.invoke(snapshot)

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            DisposableEffect(Unit) {
                enters++
                onDispose { leaves++ }
            }
            // A shadow past the frame, as the real models cast: an offscreen layer round the object would cut it.
            Box(
                modifier
                    .size(width, width / aspect(snapshot))
                    .drawBehind { drawRect(Color.Black, Offset(0f, size.height), Size(size.width, SHADOW_DP.dp.toPx())) }
                    .testTag(tag),
            )
        }
    }

    private val seed: PathMoment = UiFixtures.pathMoment()
    private val loaded = UiFixtures.momentDetail()

    private var ui by mutableStateOf<PebbleDetailUiState>(PebbleDetailUiState.Loading)

    private fun setPage(
        counting: Counting,
        size: Pair<Dp, Dp> = 390.dp to 800.dp,
        seeded: PathMoment? = seed,
        ratio: () -> Float? = { null },
    ) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.size(size.first, size.second)) {
                        PebbleDetailContent(
                            uiState = ui,
                            palette = null,
                            onEditMoment = {},
                            onEditPebble = {},
                            onDelete = {},
                            onShare = null,
                            onRetry = {},
                            photo = null,
                            ratio = ratio(),
                            soulsById = emptyMap(),
                            domains = emptyList(),
                            showBack = true,
                            onBack = {},
                            flightMomentId = seeded?.id,
                            seed = seeded,
                            drawing = { counting },
                        )
                    }
                }
            }
        }
    }

    private fun counting(aspect: Float = 1.5f) = Counting(MomentObjects.TAG, aspect = { aspect })

    @Test
    fun `the object is one node from the loading frame to the loaded page`() {
        val model = counting()
        setPage(model)
        compose.waitForIdle()
        assertEquals(1, model.enters)

        ui = PebbleDetailUiState.Content(loaded)
        compose.waitForIdle()

        assertEquals("one node lives through the load", 1, model.enters)
        assertEquals("and is never taken down", 0, model.leaves)
    }

    @Test
    fun `a bare moment's object is one node from the loading frame to the loaded page`() {
        val model = counting()
        val bare = seed.copy(pebble = null)
        setPage(model, seeded = bare)
        compose.waitForIdle()
        assertEquals("drawn on the first loading frame", 1, model.enters)

        ui = PebbleDetailUiState.Content(loaded.copy(pebble = null))
        compose.waitForIdle()

        assertEquals("one node lives through the load", 1, model.enters)
        assertEquals("and is never taken down", 0, model.leaves)
    }

    @Test
    fun `a load that lands in the middle of the flight leaves the same node in place`() {
        val model = counting()
        var open by mutableStateOf(false)
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    SharedTransitionLayout {
                        AnimatedContent(targetState = open, label = "flight") { isOpen ->
                            CompositionLocalProvider(
                                LocalSharedTransitionScope provides this@SharedTransitionLayout,
                                LocalNavAnimatedContentScope provides this,
                            ) {
                                if (isOpen) {
                                    PebbleDetailContent(
                                        uiState = ui,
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
                                        flightMomentId = seed.id,
                                        seed = seed,
                                        drawing = { model },
                                    )
                                } else {
                                    Box(Modifier.size(10.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            open = true
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(100)
        assertTrue("the flight is running", model.enters >= 1)

        compose.runOnUiThread {
            ui = PebbleDetailUiState.Content(loaded)
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(100)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertEquals("one node through the flight and the load", 1, model.enters)
        assertEquals(0, model.leaves)
    }

    /** The object's bounds with the page loading, then loaded. */
    private fun boundsBothWays(
        aspect: Float,
        size: Pair<Dp, Dp>,
    ): Pair<DpRect, DpRect> {
        val model = counting(aspect)
        setPage(model, size)
        compose.waitForIdle()
        val loading = compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()
        ui = PebbleDetailUiState.Content(loaded)
        compose.waitForIdle()
        return loading to compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()
    }

    private fun sameBounds(
        aspect: Float,
        size: Pair<Dp, Dp>,
    ) {
        val (loading, shown) = boundsBothWays(aspect, size)
        assertEquals("height", loading.bottom - loading.top, shown.bottom - shown.top)
        assertEquals("width", loading.right - loading.left, shown.right - shown.left)
        assertEquals("top", loading.top, shown.top)
    }

    private val phone = 390.dp to 800.dp
    private val small = 320.dp to 568.dp
    private val landscape = 780.dp to 360.dp

    @Test
    fun `a tall instant has the same bounds loading and loaded on a phone`() = sameBounds(0.5f, phone)

    @Test
    fun `a tall instant has the same bounds loading and loaded on a small phone`() = sameBounds(0.5f, small)

    @Test
    fun `a tall instant has the same bounds loading and loaded in landscape`() = sameBounds(0.5f, landscape)

    @Test
    fun `an old print has the same bounds loading and loaded on a small phone`() = sameBounds(0.75f, small)

    @Test
    fun `an old print has the same bounds loading and loaded in landscape`() = sameBounds(0.75f, landscape)

    @Test
    fun `a wide tag has the same bounds loading and loaded on a small phone`() = sameBounds(1.9f, small)

    @Test
    fun `a wide tag has the same bounds loading and loaded in landscape`() = sameBounds(1.9f, landscape)

    @Test
    fun `the loading page says nothing of the seeded object, and still announces the load`() {
        setPage(counting())
        compose.waitForIdle()

        compose.onAllNodes(isHeading()).assertCountEquals(0)
        // Only the top bar speaks and acts: back, the menu.
        compose.onAllNodes(hasContentDescription(context.getString(R.string.profile_back_a11y))).assertCountEquals(1)
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertCountEquals(1)
        // A node of no size is not returned to TalkBack: the progress bar is the card, which has one.
        val progress =
            compose
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))[0]
                .getUnclippedBoundsInRoot()
        assertTrue(
            "the progress node is ${progress.right - progress.left} x ${progress.bottom - progress.top}",
            progress.right - progress.left > 10.dp && progress.bottom - progress.top > 10.dp,
        )
        compose.onAllNodes(hasText("Morning walk")).assertCountEquals(0)
    }

    @Test
    fun `the seeded card's ratio eases as the loaded card's does`() {
        var ratio by mutableFloatStateOf(1f)
        val withPhoto = UiFixtures.pathMoment(firstSnapPath = "user/snap")
        val model = Counting(MomentObjects.TAG, aspect = { it.photoRatio ?: 1f })
        setPage(model, seeded = withPhoto, ratio = { ratio })
        compose.waitForIdle()
        val before = compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            ratio = 2f
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(100)
        val mid = compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()

        val h = { r: DpRect -> (r.bottom - r.top).value }
        assertTrue("eases: ${h(before)} > ${h(mid)} > ${h(after)}", h(before) > h(mid) && h(mid) > h(after))
    }

    @Test
    fun `the collections band stays at the verso's foot through a held turn and after it lands`() {
        val withBand =
            loaded.copy(
                pebble = loaded.pebble?.copy(collections = listOf(PebbleCollection("c1", "Birthdays"))),
            )
        val model = counting(aspect = 2.2f)
        ui = PebbleDetailUiState.Content(withBand)
        setPage(model, seeded = null)
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(context.getString(R.string.card_turn_action_to_pebble)).performClick()
        compose.mainClock.advanceTimeByFrame()
        // Past the half: the verso is in front and the band speaks; the card has not landed.
        compose.mainClock.advanceTimeBy(TURN_MS * 3L / 4)
        // The card's own: the page lists the collections under it too, until the turn goes.
        val band = hasContentDescription("Birthdays", substring = true) and hasAnyAncestor(hasTestTag(PEBBLE_CARD_TAG))
        val during = compose.onNode(band).getUnclippedBoundsInRoot().top
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val landed = compose.onNode(band).getUnclippedBoundsInRoot().top

        // The card is in perspective part way through a turn (its scale is the turn's own), so a few dp of slack; the old
        // answer was the foot of the short object, hundreds of dp above the verso's.
        assertEquals("the band's y, during the turn and landed", landed.value, during.value, 12f)
    }

    @Test
    fun `the shadow past a loaded object is the one the loading page drew`() {
        val model = counting()
        setPage(model)
        compose.waitForIdle()
        val loading = compose.onRoot().captureToImage().toPixelMap()
        ui = PebbleDetailUiState.Content(loaded)
        compose.waitForIdle()
        val shown = compose.onRoot().captureToImage().toPixelMap()

        // The strip just past the object's frame, below it: no words yet in either, so the same pixels.
        val frame = compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val density = compose.density.density
        val y0 = (frame.bottom.value * density).toInt() + 2
        val y1 = y0 + (20 * density).toInt()
        var differing = 0
        for (y in y0 until y1) for (x in 0 until loading.width step 3) if (loading[x, y] != shown[x, y]) differing++
        assertEquals("pixels that changed under the object when the load landed", 0, differing)
    }

    @Test
    fun `the shadow past the object is drawn, not cut at its frame`() {
        setPage(counting())
        compose.waitForIdle()
        ui = PebbleDetailUiState.Content(loaded)
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().toPixelMap()
        val frame = compose.onNodeWithTag("object", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val density = compose.density.density
        val y = (frame.bottom.value * density).toInt() + (SHADOW_DP / 2 * density).toInt()
        val x = (((frame.left + frame.right).value / 2) * density).toInt()
        assertEquals("a pixel inside the shadow is black", Color.Black, image[x, y])
    }

    @Test
    fun `a loading page with a real tag says nothing of it, and the loaded page says its one heading`() = silentWhileLoading("tag")

    @Test
    fun `a loading page with a real classic says nothing of it, and the loaded page says its one heading`() = silentWhileLoading("classic")

    private fun silentWhileLoading(skin: String) {
        run {
            val withSkin = seed.copy(pebble = seed.pebble?.copy(skin = skin))
            val page = loaded.copy(pebble = loaded.pebble?.copy(skin = skin))
            ui = PebbleDetailUiState.Loading
            compose.setContent {
                PebblesTestHarness {
                    PebblesTheme {
                        PebbleDetailContent(
                            uiState = ui,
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
                            flightMomentId = withSkin.id,
                            seed = withSkin,
                        )
                    }
                }
            }
            compose.waitForIdle()
            compose.onAllNodes(isHeading()).assertCountEquals(0)
            compose.onAllNodes(hasText("Morning walk")).assertCountEquals(0)
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(1)

            ui = PebbleDetailUiState.Content(page)
            compose.waitForIdle()
            compose.onAllNodes(isHeading()).assertCountEquals(1)
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
        }
    }

    /** A tag seeded, a telegram loaded: the card was changed on another device. */
    private fun changedElsewhere(): Triple<Counting, Counting, PathMoment> {
        val tag = Counting(MomentObjects.TAG, "tag") { 1.5f }
        val telegram = Counting(MomentObjects.TELEGRAM, "telegram") { 1.5f }
        val pressed = seed.copy(pebble = seed.pebble?.copy(skin = "tag"))
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.size(390.dp, 800.dp)) {
                        PebbleDetailContent(
                            uiState = ui,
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
                            flightMomentId = pressed.id,
                            seed = pressed,
                            drawing = { spec -> if (spec == MomentObjects.TELEGRAM) telegram else tag },
                        )
                    }
                }
            }
        }
        return Triple(tag, telegram, pressed)
    }

    private fun landsAsTelegram() {
        compose.runOnUiThread {
            ui =
                PebbleDetailUiState.Content(
                    loaded.copy(description = "Coffee with Ana before the train.", pebble = loaded.pebble?.copy(skin = "telegram")),
                )
            Snapshot.sendApplyNotifications()
        }
    }

    @Test
    fun `a load that brings another model cross-fades the object, never a blank frame`() {
        val (tag, telegram, _) = changedElsewhere()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false

        landsAsTelegram()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(100)
        // Part way: both are drawn, the old one has not left.
        compose.onNodeWithTag("tag", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("telegram", useUnmergedTree = true).assertExists()
        assertEquals(0, tag.leaves)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("tag", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("telegram", useUnmergedTree = true).assertExists()
        assertEquals(1, tag.leaves)
        assertEquals(1, telegram.enters)
    }

    @Test
    fun `under reduced motion another model replaces the object at once`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val (tag, _, _) = changedElsewhere()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false

        landsAsTelegram()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()

        compose.onNodeWithTag("tag", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("telegram", useUnmergedTree = true).assertExists()
        assertEquals(1, tag.leaves)
        compose.mainClock.autoAdvance = true
    }
}

private const val SHADOW_DP = 12
