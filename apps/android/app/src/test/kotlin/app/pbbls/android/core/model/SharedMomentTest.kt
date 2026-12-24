package app.pbbls.android.core.model

import app.pbbls.android.core.data.sharedMomentsParams
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `shared-moments.json` is `list_shared_moments` as the live project answered on 2026-12-24, byte for byte the
 * iOS fixture. The guest photo cannot be captured yet: no client can add one (spec A11).
 */
class SharedMomentTest {
    private fun items(name: String): JsonArray =
        Json.parseToJsonElement(requireNotNull(javaClass.classLoader?.getResource(name)).readText()).jsonArray

    @Test
    fun `the captured page decodes, nulls included`() {
        val page = SharedMomentsPage.decode(items("shared-moments.json")) { throw it }

        val (coffee, unnamed, wordless) = page.moments
        assertEquals("Coffee", coffee.name)
        assertTrue(coffee.isSharedWithYou)
        assertNull("the owner's own photo is not credited", coffee.photos.single().credit(owner = "Tom"))
        assertNull(unnamed.name)
        assertTrue(unnamed.photos.isEmpty())
        assertFalse(unnamed.isSharedWithYou)
        assertNull(wordless.description)
        assertFalse(page.hasMore)
    }

    @Test
    fun `a photo by someone else names them`() {
        val moment = SharedMomentsPage.decode(items("shared-moments-guest-photo.json")) { throw it }.moments.single()

        assertEquals(listOf(null, "Léa"), moment.photos.map { it.credit(owner = "Tom") })
    }

    @Test
    fun `an unreadable item is dropped and still counts towards a full page`() {
        val good = items("shared-moments.json").first()
        var dropped = 0

        val page = SharedMomentsPage.decode(JsonArray(List(29) { good } + JsonPrimitive("?"))) { dropped++ }

        assertEquals(29, page.moments.size)
        assertEquals(1, dropped)
        assertTrue(page.hasMore)
    }

    @Test
    fun `the cursor is the last item at whole seconds, and is left out of the first page`() {
        val raw = """[{"id":"m-1","happened_at":"2026-12-20T10:12:00.987654+01:00"}]"""
        val last = SharedMomentsPage.decode(Json.parseToJsonElement(raw).jsonArray).moments.single()

        val next = sharedMomentsParams("c-1", last)
        assertEquals(JsonPrimitive("2026-12-20T09:12:00Z"), next["p_before"])
        assertEquals(JsonPrimitive("m-1"), next["p_before_id"])
        assertEquals(setOf("p_connection_id", "p_limit"), sharedMomentsParams("c-1", null).keys)
    }
}
