package app.pbbls.android.core.model

import app.pbbls.android.core.data.MomentReadService
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PebbleSkinWireTest {
    // supabase-kt's default decoder configuration.
    private val json = Json { ignoreUnknownKeys = true }

    private val literals =
        listOf(
            "null" to null,
            "\"instant\"" to "instant",
            "\"future-model\"" to "future-model",
            "\"postcard\"" to "postcard",
            "\"classic\"" to "classic",
            "\"old-print\"" to "old-print",
            "\"tag\"" to "tag",
            "\"telegram\"" to "telegram",
            "\"cassette\"" to "cassette",
        )

    // Copied from PathMomentDecodingTest: rows in today's shape, no `excerpt` key.
    private val rowsWithoutExcerpt =
        """
        [
          {
            "id": "7d1f6a2e-0c4b-4e8a-9b51-2f3c4d5e6f70",
            "name": "Swim at dawn",
            "happened_at": "2026-10-12T06:40:00+00:00",
            "created_at": "2026-10-12T07:02:13.481516+00:00",
            "first_snap_path": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
            "pebble": {
              "id": "c2b1a090-8f7e-4d6c-b5a4-938271605f4e",
              "intensity": 3,
              "positiveness": 1,
              "visibility": "private",
              "emotion": {"id": "e1000000-0000-4000-8000-000000000001", "slug": "joy", "name": "Joy"},
              "glyph": {
                "id": "91c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
                "name": "Wave",
                "strokes": [{"d": "M 20 100 Q 100 20 180 100", "width": 6}, {"d": "M 50 150 L 150 150", "width": 6.5}],
                "view_box": "0 0 200 200",
                "source": "collection"
              }
            }
          },
          {
            "id": "0b9e8d7c-6b5a-4f3e-9d2c-1b0a9f8e7d6c",
            "name": null,
            "happened_at": "2026-10-11T18:05:27.5+00:00",
            "created_at": "2026-10-11T18:06:00+00:00",
            "first_snap_path": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/11111111-2222-4333-8444-555555555555",
            "pebble": null
          },
          {
            "id": "5a4b3c2d-1e0f-4a9b-8c7d-6e5f4a3b2c1d",
            "name": "Coffee with Ana",
            "happened_at": "2026-10-10T09:00:00Z",
            "created_at": "2026-10-10T09:15:00+00:00",
            "first_snap_path": null,
            "pebble": {
              "id": "d4c3b2a1-0f9e-4d8c-b7a6-5f4e3d2c1b0a",
              "intensity": 1,
              "positiveness": -1,
              "visibility": "secret",
              "emotion": null,
              "glyph": null
            }
          }
        ]
        """.trimIndent()

    @Test
    fun `path and detail decode every skin shape the database emits`() {
        for ((literal, expected) in literals) {
            val path = json.decodeFromString<List<PathMoment>>(PebbleSkinFixtures.pathRow(literal)).single()
            assertEquals("path $literal", expected, path.pebble?.skin)
            val detail = json.decodeFromString<MomentDetail>(PebbleSkinFixtures.detailRow(literal))
            assertEquals("detail $literal", expected, detail.pebble?.skin)
        }
        val absent = json.decodeFromString<MomentDetail>(PebbleSkinFixtures.detailRowWithoutSkin())
        assertEquals("bdbc0b70-f8db-46ef-873f-f93a1ccd72dc", absent.pebble?.id)
        assertNull(absent.pebble?.skin)
    }

    @Test
    fun `excerpt decodes present null and absent`() {
        val present = json.decodeFromString<List<PathMoment>>(PebbleSkinFixtures.pathRow("null")).single()
        assertEquals("Coffee with Ana before the train.", present.excerpt)

        val rows = json.decodeFromString<List<PathMoment>>(PebbleSkinFixtures.PATH_EXCERPTS)
        assertNull(rows[1].excerpt)

        val absent = json.decodeFromString<List<PathMoment>>(rowsWithoutExcerpt)
        assertEquals(3, absent.size)
        assertTrue(absent.all { it.excerpt == null })
    }

    @Test
    fun `a moment with no pebble keeps its excerpt`() {
        val row = json.decodeFromString<List<PathMoment>>(PebbleSkinFixtures.PATH_EXCERPTS)[0]
        assertNull(row.pebble)
        assertEquals("The rails hummed all the way to Lyon and I", row.excerpt)
    }

    @Test
    fun `toPathMoment keeps skin and excerpt`() {
        val moment = json.decodeFromString<MomentDetail>(PebbleSkinFixtures.detailRow("\"tag\"")).toPathMoment()
        assertEquals("tag", moment.pebble?.skin)
        assertEquals("Coffee with Ana before the train.", moment.excerpt)
    }

    @Test
    fun `the read service selects the whole pebble`() {
        assertEquals("id, name, description, happened_at, created_at, snaps, pebble, voice", MomentReadService.COLUMNS)
    }
}
