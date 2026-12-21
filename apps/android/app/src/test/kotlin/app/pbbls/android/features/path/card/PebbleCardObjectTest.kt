package app.pbbls.android.features.path.card

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleSkinFixtures
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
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
 * The held card draws the moment's object (stack 3): a model that brings its own ground is the recto itself, bare, with the
 * words under it; `classic` keeps its card; the mark's landing reaches the model; the card still turns; and the page reads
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
                        ratio = null,
                        photoUrl = null,
                        thumbUrl = null,
                        soulsById = emptyMap(),
                        domains = emptyList(),
                        markLanding = markLanding,
                        drawing = drawing,
                    )
                }
            }
        }
    }

    private val dateline = hasTestTag(PEBBLE_CARD_TAG)

    @Test
    fun `a classic pebble keeps its card, with the leaf inside the shell`() {
        setCard(detail("classic", photo = true))

        compose.onNode(dateline).assertIsDisplayed()
        // The classic card's words and its own title heading, inside the shell as before.
        compose.onNodeWithText("Coffee with Ana before the train.").assertIsDisplayed()
        compose.onAllNodes(isHeading()).assertCountEquals(1)
    }

    @Test
    fun `a tag pebble draws its object with the words under it`() {
        val recording = Recording(MomentObjects.TAG)
        setCard(detail("tag"), drawing = { if (it == MomentObjects.TAG) recording else null })

        compose.onNodeWithTag("drawn tag", useUnmergedTree = true).assertIsDisplayed()
        // The words are the leaf's, once, and the object's own node is the one picture.
        compose.onAllNodes(hasText("Coffee with Ana before the train.")).assertCountEquals(1)
        assertTrue(recording.forms.all { it == app.pbbls.android.features.path.objects.MomentObjectForm.OPENED })
    }

    @Test
    fun `the object is drawn at the held card's width`() {
        val recording = Recording(MomentObjects.TAG)
        setCard(detail("tag"), drawing = { if (it == MomentObjects.TAG) recording else null })
        compose.waitForIdle()

        // 390 dp phone: the held card's own width rule.
        val expected =
            app.pbbls.android.features.path.objects.forms.ObjectSizes
                .openedWidth(390.dp)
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
        var current by androidx.compose.runtime.mutableStateOf(detail("tag"))
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    PebbleCard(
                        detail = current,
                        palette = null,
                        ratio = null,
                        photoUrl = null,
                        thumbUrl = null,
                        soulsById = emptyMap(),
                        domains = emptyList(),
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

    @Test
    fun `a tag pebble turns to its verso`() {
        setCard(detail("tag"))

        compose.onNodeWithContentDescription(context.getString(R.string.card_turn_action_to_pebble)).performClick()
        compose.waitForIdle()

        compose
            .onNode(hasContentDescription(context.getString(R.string.card_verso_heading), substring = true) and isHeading())
            .assertIsDisplayed()
        // The words under the object leave with it: a verso at rest has no leaf.
        compose.onAllNodes(hasText("Coffee with Ana before the train.")).assertCountEquals(0)
    }

    @Test
    fun `the page has one heading and reads its words once`() {
        setCard(detail("telegram"))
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
        // The words: the leaf's text node once; the object's label does not read them again.
        compose.onAllNodes(hasText("Coffee with Ana before the train.")).assertCountEquals(1)
        compose
            .onAllNodes(
                SemanticsMatcher("a label that reads the words") {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.contains("before the train") } == true
                },
            ).assertCountEquals(0)
    }

    @Test
    fun `the words sit tight under a wide object, not under the verso's height`() {
        val wide = Recording(MomentObjects.TAG, aspect = 1.9f)
        setCard(detail("tag"), drawing = { if (it == MomentObjects.TAG) wide else null })
        compose.waitForIdle()

        val obj = compose.onNodeWithTag("drawn tag", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val words = compose.onNodeWithText("Coffee with Ana before the train.").getUnclippedBoundsInRoot()
        assertTrue("words at ${words.top} under the object ending at ${obj.bottom}", words.top - obj.bottom < 120.dp)
    }

    @Test
    fun `a wide object fits its card and nothing is cut at the largest font`() {
        // A landscape model with a pebble's words under it, at font scale 2: the card is as tall as its content.
        val recording = Recording(MomentObjects.TAG, aspect = 1.9f)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit
                        .Density(androidx.compose.ui.platform.LocalDensity.current.density, fontScale = 2f),
            ) {
                PebblesTestHarness {
                    PebblesTheme {
                        PebbleCard(
                            detail = detail("tag"),
                            palette = null,
                            ratio = null,
                            photoUrl = null,
                            thumbUrl = null,
                            soulsById = emptyMap(),
                            domains = emptyList(),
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
        // The object is its own size at the top of the card; the words and the footer are under it, inside the card.
        assertEquals(recording.widths.last().value, objWidth.value, 1f)
        assertEquals(objWidth.value / 1.9f, objHeight.value, 1f)
        assertTrue("the card holds the object and more", card.bottom - card.top > objHeight)
        assertTrue("nothing hangs past the card", obj.bottom <= card.bottom)
        compose.onNodeWithText("Coffee with Ana before the train.").assertIsDisplayed()
    }
}

private fun hasText(text: String) =
    androidx.compose.ui.test
        .hasText(text)
