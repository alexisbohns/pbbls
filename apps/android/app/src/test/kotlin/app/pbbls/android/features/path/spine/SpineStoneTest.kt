package app.pbbls.android.features.path.spine

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/** The stone on the margin line: which picture it asks for, and that only the row speaks. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpineStoneTest {
    @get:Rule
    val compose = createComposeRule()

    private val stones = FakeStonePictures()
    private var moment by mutableStateOf(momentOf(Valence.HIGHLIGHT_MEDIUM))
    private var families by mutableStateOf<List<String>?>(listOf("joy", "fear"))

    private fun momentOf(valence: Valence): PathMoment = UiFixtures.pathMoment(pebble = UiFixtures.pathPebble(valence = valence))

    private fun show() {
        compose.setContent {
            PebblesTestHarness(stones = stones) {
                PebblesTheme {
                    Box(Modifier.size(390.dp, 700.dp)) {
                        SpinePebble(
                            moment = moment,
                            palette = null,
                            families = families,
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
        }
        compose.waitForIdle()
    }

    private fun said(): List<String> =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }

    @Test
    fun `the three sizes are asked for at 34, 44 and 64 dp`() {
        show()
        val asked =
            listOf(Valence.LOWLIGHT_SMALL, Valence.NEUTRAL_MEDIUM, Valence.HIGHLIGHT_LARGE).map {
                moment = momentOf(it)
                compose.waitForIdle()
                stones.asked
                    .last()
                    .inputs.displayed
            }
        assertEquals(listOf(34, 44, 64), asked)
    }

    @Test
    fun `its second emotion reaches the stone`() {
        show()
        assertEquals(
            listOf("joy", "fear"),
            stones.asked
                .single()
                .inputs.families,
        )
    }

    @Test
    fun `it waits for the families, then asks`() {
        families = null
        show()
        assertEquals(emptyList<Any>(), stones.asked)
        families = listOf("joy")
        compose.waitForIdle()
        assertEquals(listOf(listOf("joy")), stones.asked.map { it.inputs.families })
    }

    @Test
    fun `a moment that is not a pebble asks for nothing, and only its row says so`() {
        moment = UiFixtures.pathMoment(name = "Bread", pebble = null)
        show()
        assertEquals(emptyList<Any>(), stones.asked)
        val blank = ApplicationProvider.getApplicationContext<Application>().getString(R.string.moment_blank_a11y)
        // The slot and the stone's hit box, one sentence each.
        assertEquals(2, said().size)
        assertTrue("${said()}", said().all { it.startsWith("Bread") && blank in it })
    }

    @Test
    fun `a pebble is said by its slot and its stone, whether its picture can be asked for or not`() {
        show()
        val before = said()
        assertEquals(2, before.size)
        families = null
        compose.waitForIdle()
        assertEquals(before, said())
    }
}
