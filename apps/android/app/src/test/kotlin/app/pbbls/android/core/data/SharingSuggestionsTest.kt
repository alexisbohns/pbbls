package app.pbbls.android.core.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** What `sharing_suggestions(p_moment_id uuid default null, p_limit int default 8)` is sent. */
class SharingSuggestionsTest {
    @Test
    fun `a moment kept already is named, lowercased`() {
        assertEquals(
            JsonObject(mapOf("p_moment_id" to JsonPrimitive("57d15e67-afef"), "p_limit" to JsonPrimitive(8))),
            sharingSuggestionsParams("57D15E67-AFEF", limit = 8),
        )
    }

    @Test
    fun `a moment not kept yet is left out, for the server's default`() {
        assertEquals(JsonObject(mapOf("p_limit" to JsonPrimitive(8))), sharingSuggestionsParams(null, limit = 8))
    }
}
