package app.pbbls.android.features.path.spine

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/** A moment with a voice on the Path: said in its stone's and its row's description, marked in its line of type (#1729). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpineVoiceRowTest {
    @get:Rule
    val compose = createComposeRule()

    private val voiceNote get() = ApplicationProvider.getApplicationContext<Application>().getString(R.string.voice_mark)

    private fun moment(hasVoice: Boolean) = UiFixtures.pathMoment(id = "voice-$hasVoice", name = "A").copy(hasVoice = hasVoice)

    private fun row(moment: PathMoment) =
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    SpinePebble(
                        moment = moment,
                        palette = null,
                        families = null,
                        soulsById = emptyMap(),
                        personsOrder = emptyList(),
                        aspect = null,
                        column = 290.dp,
                        zone = ZoneId.of("UTC"),
                        pressRequests = StonePressRequests(),
                        onOpen = {},
                        onRequestDelete = {},
                        hapticsOn = { false },
                    )
                }
            }
        }

    private fun saying() = compose.onAllNodes(hasContentDescription(voiceNote, substring = true)).fetchSemanticsNodes().size

    @Test
    fun `a voiced moment's stone and row both say it has a voice note`() {
        row(moment(hasVoice = true))
        compose.onNodeWithTag(JourneyTags.PATH_PEBBLE_STONE).assert(hasContentDescription(voiceNote, substring = true))
        assertEquals(2, saying())
    }

    @Test
    fun `a moment without a voice says nothing of one`() {
        row(moment(hasVoice = false))
        compose.onNodeWithTag(JourneyTags.PATH_PEBBLE_STONE).assertExists()
        assertEquals(0, saying())
    }

    /** The mark is silent, so it is found by the room it takes: its side and the gap before it, on the meta line. */
    @Test
    fun `a voiced moment's line carries the mark after the time and the emotion`() {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Column {
                        listOf(true, false).forEach { hasVoice ->
                            SpineEntry(moment(hasVoice), "Joy", Color.Black, people = null, modifier = Modifier.testTag("$hasVoice"))
                        }
                    }
                }
            }
        }
        val marked = compose.onNodeWithTag("true").getUnclippedBoundsInRoot().width
        val plain = compose.onNodeWithTag("false").getUnclippedBoundsInRoot().width
        assertEquals(13f + 6f, (marked - plain).value, 1f)
    }
}
