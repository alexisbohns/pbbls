package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.ui.unit.Density
import app.pbbls.android.core.model.Valence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal fun sampleJobs(valence: Valence = Valence.NEUTRAL_MEDIUM): SuccessStone.Jobs =
    checkNotNull(SuccessStone("pebble-1", valence, glyph = null, families = listOf("joy")).jobs(Density(2f), night = false))

class SuccessStoneTest {
    @Test
    fun `one stone, asked for at the hero's size and at the size it lands`() {
        for (valence in Valence.entries) {
            val jobs = sampleJobs(valence)
            assertEquals(jobs.hero.inputs, jobs.landing.inputs.copy(displayed = jobs.hero.inputs.displayed))
            assert(jobs.hero.inputs.displayed > jobs.landing.inputs.displayed)
        }
    }

    @Test
    fun `nothing is asked for before its emotions are known`() {
        assertNull(SuccessStone("pebble-1", Valence.NEUTRAL_SMALL, null, families = null).jobs(Density(2f), night = false))
    }
}
