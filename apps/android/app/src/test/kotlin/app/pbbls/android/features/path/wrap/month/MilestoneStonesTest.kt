package app.pbbls.android.features.path.wrap.month

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.SpineFixtureWeek
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pictures the month's milestones ask for, in the list and on a card. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w400dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MilestoneStonesTest {
    @get:Rule
    val compose = createComposeRule()

    private val stones = FakeStonePictures()
    private val wrap = SpineFixtureWeek.monthWrap
    private var families by mutableStateOf<List<String>?>(listOf("joy", "fear"))
    private val lookups =
        SpineFixtureWeek.lookups.let {
            WrapLookups(it.moment, it.soul, it.family, it.domain, it.paletteFor, familiesFor = { families }, it.emotion)
        }
    private val pebbles = MonthSections.milestones(wrap, lookups).mapNotNull { it.pebble }

    private fun show(room: Dp?) {
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(stones = stones) {
                    Box(Modifier.size(390.dp, 1200.dp)) {
                        MilestonesSection(wrap, lookups, SpineFixtureWeek.zone, onOpen = {}, onCard = room != null, room = room)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun assertAsked(sides: Map<ValenceSizeGroup, Int>) {
        assertTrue(pebbles.isNotEmpty())
        assertEquals(
            pebbles.associate { it.id to sides.getValue(it.valence.sizeGroup) },
            stones.asked.associate { it.inputs.pebbleId to it.inputs.displayed },
        )
    }

    @Test
    fun `in the list they are asked for at 62 percent of the Spine's, in whole dp`() {
        show(room = null)
        assertAsked(mapOf(ValenceSizeGroup.SMALL to 21, ValenceSizeGroup.MEDIUM to 27, ValenceSizeGroup.LARGE to 40))
        assertEquals(setOf(listOf("joy", "fear")), stones.asked.map { it.inputs.families }.toSet())
    }

    @Test
    fun `on a roomy card they are asked for at the Spine's own size`() {
        show(room = 1000.dp)
        assertAsked(mapOf(ValenceSizeGroup.SMALL to 34, ValenceSizeGroup.MEDIUM to 44, ValenceSizeGroup.LARGE to 64))
    }

    @Test
    fun `they wait for the families, then ask`() {
        families = null
        show(room = null)
        assertEquals(emptyList<Any>(), stones.asked)
        families = listOf("joy")
        compose.waitForIdle()
        assertEquals(pebbles.size, stones.asked.size)
    }
}
