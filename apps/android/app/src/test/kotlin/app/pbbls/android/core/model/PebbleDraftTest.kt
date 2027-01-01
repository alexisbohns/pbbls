package app.pbbls.android.core.model

import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

/** The prefill of Edit moment over a [MomentDetail]; the pebble half is [PebbleEditTest]'s. */
class PebbleDraftTest {
    @Test
    fun `from a moment reads its date, name and description`() {
        val source = UiFixtures.momentDetail(description = "Finally.")
        assertEquals(PebbleDraft(source.happenedAt, "Morning walk", "Finally."), PebbleDraft.from(source))
    }

    @Test
    fun `from a moment maps a null description to an empty string`() {
        assertEquals("", PebbleDraft.from(UiFixtures.momentDetail(description = null)).description)
    }

    @Test
    fun `from a photo-only moment reads an empty name`() {
        assertEquals("", PebbleDraft.from(UiFixtures.momentDetail(name = null)).name)
    }
}
