package app.pbbls.android.core.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentReadServiceTest {
    @Test
    fun `the soul filter is a jsonb containment on the moment's own people`() {
        assertEquals(
            Json.parseToJsonElement("""[{"id":"50000000-0000-4000-8000-000000000004"}]"""),
            Json.parseToJsonElement(MomentReadService.withSoul("50000000-0000-4000-8000-000000000004")),
        )
    }

    @Test
    fun `the collection filter is a jsonb containment on the caller's pebble`() {
        assertEquals(
            Json.parseToJsonElement("""{"collections":[{"id":"c-1"}]}"""),
            Json.parseToJsonElement(MomentReadService.inCollection("c-1")),
        )
    }

    @Test
    fun `the view is read through an explicit column list`() {
        assertEquals(
            "id, name, description, happened_at, created_at, snaps, pebble, voice, audience, audience_connection_ids, photos_shared, souls",
            MomentReadService.COLUMNS,
        )
        assertTrue("souls" in MomentReadService.COLUMNS.split(",").map(String::trim))
    }

    @Test
    fun `the select is the one the recorded production read used, so the page gets its voice, plus who can see it and who was there`() {
        // GET v_moments_full?select=… as captured in MomentProductionPayloadTest.V_MOMENTS_FULL_VOICED (#1729).
        // Without `voice` here the page never sees a voice, whatever MomentDetail can decode.
        assertEquals(
            "id,name,description,happened_at,created_at,snaps,pebble,voice,audience,audience_connection_ids,photos_shared,souls",
            MomentReadService.COLUMNS.replace(" ", ""),
        )
    }
}
