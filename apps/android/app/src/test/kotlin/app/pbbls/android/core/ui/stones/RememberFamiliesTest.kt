package app.pbbls.android.core.ui.stones

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A list row is skipped only if its families are the same list, not an equal one. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RememberFamiliesTest {
    @get:Rule
    val compose = createComposeRule()

    private fun moment(second: String?) =
        UiFixtures.pathMoment(
            pebble = UiFixtures.pathPebble().copy(emotion = emotion("joy"), secondaryEmotion = second?.let(::emotion)),
        )

    private fun emotion(family: String) = EmotionRef(id = "emotion-$family", slug = family, name = family)

    @Test
    fun `the same list each time it is composed, until the emotions load or the pebble's change`() {
        val palettes = fakeEmotionPaletteService(EmotionRows("joy", "fear").engine)
        var round by mutableIntStateOf(0)
        var moment by mutableStateOf(moment("fear"))
        val seen = mutableListOf<List<String>?>()
        compose.setContent {
            round
            seen += rememberFamilies(moment, palettes::familiesOf)
        }

        fun composeAgain(): List<String>? {
            val before = seen.size
            round++
            compose.waitForIdle()
            assertEquals(before + 1, seen.size)
            return seen.last()
        }
        compose.waitForIdle()
        assertEquals(null, composeAgain())

        runBlocking { palettes.load() }
        val loaded = composeAgain()
        assertEquals(listOf("joy", "fear"), loaded)
        assertSame(loaded, composeAgain())

        runBlocking { palettes.load() }
        assertSame("the same emotions loaded again", loaded, composeAgain())

        moment = moment(null)
        assertEquals(listOf("joy"), composeAgain())
    }
}
