package app.pbbls.android.features.path.card

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleSkinFixtures
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.SpineShellKey
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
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
 * The held card draws the moment's object (stack 3): a model that brings its own ground is the card itself, bare, with
 * nothing under it; `classic` keeps its shell; the mark's landing reaches the model; and the page reads
 * one heading and its words once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleCardObjectTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val json = Json { ignoreUnknownKeys = true }

    private fun detail(
        skin: String,
        photo: Boolean = false,
    ): MomentDetail {
        val row = json.decodeFromString<MomentDetail>(PebbleSkinFixtures.detailRow("\"$skin\""))
        return if (photo) row.copy(snaps = listOf(MomentSnap("snap-1", "user-1/snap-1", 0))) else row
    }

    @Before
    fun fullMotion() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** A model that records what it is asked to draw; reads as one picture, as the real ones do. */
    private class Recording(
        override val spec: MomentObjectSpec,
        private val aspect: Float = 1.5f,
    ) : MomentObject {
        val landings = mutableListOf<Float>()
        val widths = mutableListOf<Dp>()
        val forms = mutableListOf<Any>()

        override fun aspect(snapshot: MomentObjectSnapshot): Float = aspect

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            landings += context.markLanding
            widths += width
            forms += context.form
            Box(modifier.testTag("drawn ${spec.slug}")) {
                Box(Modifier.size(width, width / aspect).objectImage("Fake ${spec.slug}. ${snapshot.name}."))
            }
        }
    }

    private fun setCard(
        detail: MomentDetail,
        markLanding: Float = 1f,
        drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
    ) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    PebbleCard(
                        detail = detail,
                        palette = null,
                        families = null,
                        ratio = null,
                        soulsById = emptyMap(),
                        markLanding = markLanding,
                        drawing = drawing,
                    )
                }
            }
        }
    }

    private val card = hasTestTag(PEBBLE_CARD_TAG)

    /** Well inside the 240 ms ease. */
    private val easingMs = 96L

    @Test
    fun `a classic pebble keeps its card, with no words on it`() {
        setCard(detail("classic", photo = true))

        compose.onNode(card).assertIsDisplayed()
        // The words are the page's, under the card; the card keeps its own title heading.
        compose.onAllNodes(hasText(WORDS)).assertCountEquals(0)
        compose.onAllNodes(isHeading()).assertCountEquals(1)
    }

    @Test
    fun `a classic card wears one shell`() {
        setCard(detail("classic", photo = true))

        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SpineShellKey), useUnmergedTree = true).assertCountEquals(1)
    }

    /** A photo, no title, nobody: iOS reads the photo and an "Untitled" heading (`SpineCardFace.swift`). */
    @Test
    fun `a classic card with only a photo is not silent`() {
        setCard(detail("classic", photo = true).withoutWords())

        compose.onNode(isHeading() and hasContentDescription("untitled")).assertExists()
        compose.onNode(hasContentDescription("Photo")).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
    }

    @Test
    fun `a classic card is one traversal group - the title, the people, then the photo`() {
        val row = detail("classic", photo = true)
        setCard(row.copy(pebble = row.pebble?.copy(souls = listOf(SoulRef("a", "Ana")))))

        val group = SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true)
        val stops =
            listOf(hasText("Coffee"), hasContentDescription("Ana"), hasContentDescription("Photo")).map {
                compose.onNode(it and hasAnyAncestor(group)).fetchSemanticsNode()
            }
        val order = stops.map { it.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f }
        assertEquals(order.sorted(), order)
        assertEquals("$order", 3, order.toSet().size)
    }

    @Test
    fun `a classic card eases to its photo's ratio once probed`() {
        var ratio by mutableStateOf<Float?>(null)
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    PebbleCard(
                        detail = detail("classic", photo = true),
                        palette = null,
                        families = null,
                        ratio = ratio,
                        soulsById = emptyMap(),
                    )
                }
            }
        }

        fun height(): Dp = compose.onNode(card).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        val square = height()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            ratio = 2f
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(easingMs)
        val between = height()
        compose.mainClock.advanceTimeBy(1_000)
        val wide = height()

        assertTrue("no ease: $square, $between, $wide", square > between && between > wide)
    }

    private fun MomentDetail.withoutWords(): MomentDetail = copy(name = "", pebble = pebble?.copy(souls = emptyList()))

    @Test
    fun `a tag pebble draws its object, and its card prints no words`() {
        val recording = Recording(MomentObjects.TAG)
        setCard(detail("tag"), drawing = { if (it == MomentObjects.TAG) recording else null })

        compose.onNodeWithTag("drawn tag", useUnmergedTree = true).assertIsDisplayed()
        // The words are the page's, under the card, and the object's own node is the one picture.
        compose.onAllNodes(hasText(WORDS)).assertCountEquals(0)
        assertTrue(recording.forms.all { it == MomentObjectForm.OPENED })
    }

    @Test
    fun `the object is drawn at the held card's width`() {
        val recording = Recording(MomentObjects.TAG)
        setCard(detail("tag"), drawing = { if (it == MomentObjects.TAG) recording else null })
        compose.waitForIdle()

        // 390 dp phone: the held card's own width rule.
        val expected =
            ObjectSizes.openedWidth(390.dp)
        assertEquals(expected, recording.widths.last())
    }

    @Test
    fun `the mark lands with the landing`() {
        val recording = Recording(MomentObjects.TAG)
        setCard(detail("tag"), markLanding = 0f, drawing = { if (it == MomentObjects.TAG) recording else null })
        compose.waitForIdle()

        assertEquals(0f, recording.landings.last(), 0f)
    }

    @Test
    fun `a saved card changes the object drawn at once, from the patched detail`() {
        val tag = Recording(MomentObjects.TAG)
        val telegram = Recording(MomentObjects.TELEGRAM)
        var current by mutableStateOf(detail("tag"))
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    PebbleCard(
                        detail = current,
                        palette = null,
                        families = null,
                        ratio = null,
                        soulsById = emptyMap(),
                        drawing = { if (it == MomentObjects.TAG) tag else telegram },
                    )
                }
            }
        }
        compose.onNodeWithTag("drawn tag", useUnmergedTree = true).assertExists()

        current = current.copy(pebble = current.pebble!!.copy(skin = MomentObjects.TELEGRAM.slug))
        compose.waitForIdle()

        compose.onNodeWithTag("drawn telegram", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("drawn tag", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun oneHeadingAndNoWords(
        skin: String,
        photo: Boolean = false,
        voice: Boolean = false,
    ) {
        val withVoice =
            if (voice) {
                detail(
                    skin,
                    photo,
                ).copy(voice = VoiceNote("voice-1", "user/voice-1.m4a", 42_000))
            } else {
                detail(skin, photo)
            }
        setCard(withVoice)
        compose.waitForIdle()

        val headings = compose.onAllNodes(isHeading())
        headings.assertCountEquals(1)
        headings[0].assert(
            SemanticsMatcher("names the title, is one picture") {
                val text =
                    it.config
                        .getOrNull(SemanticsProperties.ContentDescription)
                        ?.joinToString(" ")
                        .orEmpty()
                text.contains("Coffee") && it.config.getOrNull(SemanticsProperties.Role) == Role.Image
            },
        )
        // The words are not the card's: no text node and no label reads them.
        compose.onAllNodes(hasText(WORDS)).assertCountEquals(0)
        compose
            .onAllNodes(
                SemanticsMatcher("a label that reads the words") {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.contains("before the train") } == true
                },
            ).assertCountEquals(0)
    }

    @Test
    fun `an instant has one heading and its card no words`() = oneHeadingAndNoWords("instant", photo = true)

    @Test
    fun `an old print has one heading and its card no words`() = oneHeadingAndNoWords("old-print", photo = true)

    @Test
    fun `a tag has one heading and its card no words`() = oneHeadingAndNoWords("tag")

    @Test
    fun `a telegram has one heading and its card no words`() = oneHeadingAndNoWords("telegram")

    @Test
    fun `a cassette has one heading and its card no words`() = oneHeadingAndNoWords("cassette", voice = true)

    private fun fivePeople(
        skin: String,
        photo: Boolean = false,
    ): MomentDetail {
        val row = detail(skin, photo)
        return row.copy(pebble = row.pebble!!.copy(souls = FIVE.mapIndexed { i, name -> SoulRef("soul-$i", name) }))
    }

    @Test
    fun `a classic card names all five people, read as one stop`() {
        setCard(fivePeople("classic", photo = true))

        FIVE.forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertExists() }
        compose.onAllNodes(readsAll).assertCountEquals(1)
        compose.onAllNodes(isHeading()).assertCountEquals(1)
        compose.onNode(isHeading()).assert(hasText("Coffee"))
    }

    /** One node whose label or text says every one of the five. */
    private val readsAll =
        SemanticsMatcher("reads all five") { node ->
            val said =
                node.config
                    .getOrNull(SemanticsProperties.ContentDescription)
                    ?.joinToString(" ")
                    .orEmpty()
            FIVE.all { it in said }
        }

    @Test
    fun `a bare model's card is its object and nothing under it`() {
        val wide = Recording(MomentObjects.TAG, aspect = 1.9f)
        setCard(detail("tag"), drawing = { if (it == MomentObjects.TAG) wide else null })
        compose.waitForIdle()

        val obj = compose.onNodeWithTag("drawn tag", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val bottom = compose.onNode(card).getUnclippedBoundsInRoot().bottom
        assertEquals(obj.bottom.value, bottom.value, 1f)
    }

    @Test
    fun `a wide object fits its card and nothing is cut at the largest font`() {
        // A landscape model at font scale 2: the card is as tall as its content.
        val recording = Recording(MomentObjects.TAG, aspect = 1.9f)
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides
                    Density(LocalDensity.current.density, fontScale = 2f),
            ) {
                PebblesTestHarness {
                    PebblesTheme {
                        PebbleCard(
                            detail = detail("tag"),
                            palette = null,
                            families = null,
                            ratio = null,
                            soulsById = emptyMap(),
                            drawing = { if (it == MomentObjects.TAG) recording else null },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()

        val card = compose.onNode(hasTestTag(PEBBLE_CARD_TAG)).getUnclippedBoundsInRoot()
        val obj = compose.onNodeWithTag("drawn tag", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val objWidth = obj.right - obj.left
        val objHeight = obj.bottom - obj.top
        // The object is its own size, and the card is as tall as it is.
        assertEquals(recording.widths.last().value, objWidth.value, 1f)
        assertEquals(objWidth.value / 1.9f, objHeight.value, 1f)
        assertEquals(objHeight.value, (card.bottom - card.top).value, 1f)
    }
}

private fun hasText(text: String) =
    androidx.compose.ui.test
        .hasText(text)

private const val WORDS = "Coffee with Ana before the train."

private val FIVE = listOf("Ana", "Bruno", "Chloe", "Diego", "Emma")
