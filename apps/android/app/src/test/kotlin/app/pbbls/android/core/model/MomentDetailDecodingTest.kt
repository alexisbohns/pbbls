package app.pbbls.android.core.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentDetailDecodingTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val ownCompleted =
        """
        {
          "id": "7d1f6a2e-0c4b-4e8a-9b51-2f3c4d5e6f70",
          "user_id": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f",
          "name": "Swim at dawn",
          "description": "Cold, then not.",
          "happened_at": "2026-10-12T06:40:00+00:00",
          "hidden_at": null,
          "created_at": "2026-10-12T07:02:13.481516+00:00",
          "updated_at": "2026-10-12T07:02:13.481516+00:00",
          "snaps": [
            {"id": "aa000000-0000-4000-8000-000000000002", "storage_path": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/aa000000-0000-4000-8000-000000000002", "sort_order": 1},
            {"id": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d", "storage_path": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d", "sort_order": 0}
          ],
          "pebble": {
            "id": "c2b1a090-8f7e-4d6c-b5a4-938271605f4e",
            "emotion_id": "e1000000-0000-4000-8000-000000000001",
            "intensity": 3,
            "positiveness": 1,
            "visibility": "public",
            "created_at": "2026-10-12T07:02:13.481516+00:00",
            "updated_at": "2026-10-12T07:02:13.481516+00:00",
            "emotion": {"id": "e1000000-0000-4000-8000-000000000001", "slug": "joy", "name": "Joy", "color": "#F6C445FF"},
            "glyph": {"id": "b2000000-0000-4000-8000-000000000003", "name": null, "strokes": [{"d": "M 10 10 L 190 190", "width": 6}], "view_box": "0 0 200 200", "source": "domain"},
            "cards": [],
            "souls": [{"id": "50000000-0000-4000-8000-000000000004", "name": "Ana"}],
            "domains": [{"id": "d0000000-0000-4000-8000-000000000005", "slug": "health", "name": "Health", "label": "Body, sleep, movement"}],
            "collections": [{"id": "c0000000-0000-4000-8000-000000000006", "name": "Sea days", "glyph_id": "91c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e"}]
          }
        }
        """.trimIndent()

    private val ownPhotoOnly =
        """
        {
          "id": "0b9e8d7c-6b5a-4f3e-9d2c-1b0a9f8e7d6c",
          "user_id": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f",
          "name": null,
          "description": null,
          "happened_at": "2026-10-11T18:05:27+00:00",
          "hidden_at": null,
          "created_at": "2026-10-11T18:06:00.000001+00:00",
          "updated_at": "2026-10-11T18:06:00.000001+00:00",
          "snaps": [{"id": "11111111-2222-4333-8444-555555555555", "storage_path": "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/11111111-2222-4333-8444-555555555555", "sort_order": 0}],
          "pebble": null
        }
        """.trimIndent()

    private val connectionsMoment =
        """
        {
          "id": "f0000000-0000-4000-8000-000000000007",
          "user_id": "99999999-0000-4000-8000-000000000008",
          "name": "Their trip",
          "description": null,
          "happened_at": "2026-10-09T12:00:00+00:00",
          "hidden_at": null,
          "created_at": "2026-10-09T12:30:00+00:00",
          "updated_at": "2026-10-09T12:30:00+00:00",
          "snaps": [],
          "pebble": null
        }
        """.trimIndent()

    @Test
    fun `an own completed moment decodes every nested relation`() {
        val moment = json.decodeFromString<MomentDetail>(ownCompleted)
        val pebble = moment.pebble!!
        assertEquals("Cold, then not.", moment.description)
        assertEquals(Visibility.PUBLIC, pebble.visibility)
        assertEquals("joy", pebble.emotion.slug)
        assertEquals(listOf("Ana"), pebble.souls.map { it.name })
        assertEquals(listOf("health"), pebble.domains.map { it.slug })
        assertEquals(listOf("Sea days"), pebble.collections.map { it.name })
        assertEquals("domain", pebble.glyph?.source)
        assertNull(pebble.glyph?.name)
        assertEquals(Valence.HIGHLIGHT_LARGE, pebble.valence)
    }

    @Test
    fun `snaps sort by sort_order and the first one is the path photo`() {
        val moment = json.decodeFromString<MomentDetail>(ownCompleted)
        assertEquals(listOf(0, 1), moment.sortedSnaps.map { it.sortOrder })
        assertEquals("3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d", moment.toPathMoment().firstSnapPath)
    }

    @Test
    fun `an own photo-only moment has explicit nulls and no pebble`() {
        val moment = json.decodeFromString<MomentDetail>(ownPhotoOnly)
        assertNull(moment.name)
        assertNull(moment.description)
        assertNull(moment.pebble)
        assertEquals(1, moment.snaps.size)
    }

    @Test
    fun `a connection's moment has no snaps and no pebble of yours`() {
        val moment = json.decodeFromString<MomentDetail>(connectionsMoment)
        assertTrue(moment.snaps.isEmpty())
        assertNull(moment.pebble)
    }

    @Test
    fun `toPathMoment keeps what a row needs`() {
        val row = json.decodeFromString<MomentDetail>(ownCompleted).toPathMoment()
        assertEquals("7d1f6a2e-0c4b-4e8a-9b51-2f3c4d5e6f70", row.id)
        assertEquals("c2b1a090-8f7e-4d6c-b5a4-938271605f4e", row.pebble?.id)
        assertEquals("joy", row.pebble?.emotion?.slug)
        assertEquals("b2000000-0000-4000-8000-000000000003", row.pebble?.glyph?.id)
    }

    /** `v_moments_full` rows as production answers them since the audiences (#1849), captured verbatim. */
    private fun captured(sharing: String) =
        """{"id":"af4ea67d-b8f8-42dd-895b-97fef75d6afc","user_id":"a9935fa5-4e61-4071-89a2-29c4fd719db1","name":"Coffee",""" +
            """"description":"The first one outside since October.","happened_at":"2026-12-20T09:12:00+00:00","hidden_at":null,""" +
            """"created_at":"2026-12-23T23:18:56.028983+00:00","updated_at":"2026-12-23T23:18:56.111117+00:00",""" +
            """"snaps":[{"id":"1a323105-71a8-4881-93c1-66f23055ff85","sort_order":0,"storage_path":""" +
            """"a9935fa5-4e61-4071-89a2-29c4fd719db1/1a323105-71a8-4881-93c1-66f23055ff85"}],"pebble":null,"voice":null,""" +
            """$sharing}"""

    @Test
    fun `a moment shared with one person decodes who and its photo`() {
        val row =
            captured(""""audience":"people","audience_connection_ids":["57d15e67-afef-43f7-b467-e823aa2e8084"],"photos_shared":true""")
        assertEquals(
            MomentSharing.of(MomentAudience.PEOPLE, setOf("57d15e67-afef-43f7-b467-e823aa2e8084"), photosShared = true),
            json.decodeFromString<MomentDetail>(row).sharing,
        )
    }

    @Test
    fun `a secret moment decodes to only me, and a row from before the columns to nothing`() {
        val row = captured(""""audience":"secret","audience_connection_ids":[],"photos_shared":false""")
        assertEquals(MomentSharing.ONLY_ME, json.decodeFromString<MomentDetail>(row).sharing)
        assertNull(json.decodeFromString<MomentDetail>(ownCompleted).sharing)
    }

    // --- who was there (#1871, #1915) ---

    /** Web's own read of two moments with people (`moments-captured.ts`, `WEB_MOMENTS_WITH_PEOPLE`), verbatim. */
    private val webMomentsWithPeople =
        """
[{"id":"847f4ab7-ce89-4cce-b643-195f864743c4","user_id":"4f279801-e0ba-4432-8499-33ba3d8a16d7","name":"Picnic by the lake","description":null,"happened_at":"2026-12-24T12:30:00+00:00","created_at":"2026-12-25T00:48:26.765037+00:00","updated_at":"2026-12-25T00:48:26.765037+00:00","snaps":[],"pebble":null,"audience":"secret","audience_connection_ids":[],"photos_shared":false,"souls":[{"id": "83a4489c-b437-4d2d-b7ea-20deabcc463b", "name": "Léa"}, {"id": "a1a2085e-59bb-4920-9a97-6f5a08333ea0", "name": "Tom"}]}, 
 {"id":"c2f6ce1b-d736-4a6c-b289-da07eebaf220","user_id":"4f279801-e0ba-4432-8499-33ba3d8a16d7","name":"Late dinner","description":null,"happened_at":"2026-12-24T20:15:00+00:00","created_at":"2026-12-25T00:48:26.930071+00:00","updated_at":"2026-12-25T00:48:26.930071+00:00","snaps":[],"pebble":{"id": "3f4be885-7fdb-4059-8398-ed7ec18258e0", "skin": null, "cards": [], "glyph": {"id": "f738661b-6f49-448e-916c-443fed751475", "name": "domain:hobbies", "source": "domain", "strokes": [{"d": "M80.3,79.73 Q72.23,80.22 70.03,84.00999999999999 Q67.83,87.8 67.955,90.36500000000001 Q68.08,92.93 71.99000000000001,92.93 Q75.9,92.93 78.95500000000001,91.1 Q82.01,89.27 83.355,86.82499999999999 Q84.7,84.38 84.21000000000001,79.125 Q83.72,73.87 78.1,61.400000000000006 Q72.48,48.93 72.48,44.775 Q72.48,40.62 75.045,38.91 Q77.61,37.2 84.33500000000001,36.71 Q91.06,36.22 95.33500000000001,40.620000000000005 Q99.61,45.02 100.345,51.255 Q101.08,57.49 94.47999999999999,57.245000000000005 Q87.88,57 87.755,54.435 Q87.63,51.87 90.445,50.644999999999996 L93.26,49.42", "width": 6}, {"d": "M168.3,122.76 Q158.77,120.8 157.18,126.78999999999999 Q155.59,132.78 160.965,133.025 Q166.34,133.27 169.4,130.58 Q172.46,127.89 172.46,123.97999999999999 Q172.46,120.07 166.47,106.99 Q160.48,93.91 165.61,93.545 Q170.74,93.18 181.255,86.45500000000001 Q191.77,79.73 195.315,88.53 Q198.86,97.33 198.98000000000002,103.685 Q199.1,110.04 197.265,111.875 Q195.43,113.71 191.275,114.32 Q187.12,114.93 186.755,111.265 Q186.39,107.6 189.935,105.4 L193.48,103.2", "width": 6}, {"d": "M130.17,82.18 Q123.32,81.44 122.22,86.82 Q121.12,92.2 126.86500000000001,92.69 Q132.61,93.18 137.745,76.555 Q142.88,59.93 147.155,57.730000000000004 Q151.43,55.53 151.8,63.355000000000004 L152.17,71.18", "width": 6}, {"d": "M104.74,130.09 Q97.66,131.56 97.9,138.525 Q98.14,145.49 102.53999999999999,145.49 Q106.94,145.49 109.50999999999999,139.5 Q112.08,133.51 111.83500000000001,127.155 Q111.59,120.8 107.92500000000001,110.78 Q104.26,100.76 108.045,101.49000000000001 Q111.83,102.22 115.375,108.945 L118.92,115.67", "width": 6}, {"d": "M64.66,130.09 Q56.1,131.31 55,134 Q53.9,136.69 57.32,136.69 Q60.74,136.69 61.11,132.78 Q61.48,128.87 52.31,113.1 Q43.14,97.33 47.42,97.33 Q51.7,97.33 55.735,101.245 L59.77,105.16", "width": 6}], "view_box": "0 0 200 200"}, "souls": [{"id": "83a4489c-b437-4d2d-b7ea-20deabcc463b", "name": "Léa"}, {"id": "a1a2085e-59bb-4920-9a97-6f5a08333ea0", "name": "Tom"}], "domains": [{"id": "574216e8-8a96-9059-b3de-cfa568b76016", "name": "Passions", "slug": "hobbies", "label": "Self-actualization"}], "emotion": {"id": "332cabe9-c76d-d737-bba6-f2d7024de808", "name": "Disgust", "slug": "disgusted", "color": "#8E4242"}, "intensity": 2, "created_at": "2026-12-25T00:48:27.183441+00:00", "emotion_id": "332cabe9-c76d-d737-bba6-f2d7024de808", "updated_at": "2026-12-25T00:48:27.183441+00:00", "visibility": "secret", "collections": [], "positiveness": 1},"audience":"secret","audience_connection_ids":[],"photos_shared":false,"souls":[{"id": "83a4489c-b437-4d2d-b7ea-20deabcc463b", "name": "Léa"}, {"id": "a1a2085e-59bb-4920-9a97-6f5a08333ea0", "name": "Tom"}]}]
        """

    /** A bare moment read before `souls` existed (`moments-captured.ts`, `ANDROID_DETAIL_BARE_NAMED`), verbatim. */
    private val androidDetailBareNamed =
        """
[{"id":"ffd58f73-0339-4590-ad0e-84b894a266d8","name":"Morning coffee on the balcony","description":"First cold morning of the season.","happened_at":"2026-10-12T06:40:00+00:00","created_at":"2026-10-13T00:20:24.890253+00:00","snaps":[],"pebble":null}]
        """

    /** [ownCompleted], whose pebble holds Ana, with a `souls` of the moment's own. */
    private fun completedWithSouls(souls: String) = ownCompleted.trimEnd().removeSuffix("}") + """, "souls": $souls}"""

    @Test
    fun `the moment's own people are read, with or without a pebble`() {
        val moments = json.decodeFromString<List<MomentDetail>>(webMomentsWithPeople)
        assertEquals(2, moments.size)
        moments.forEach { assertEquals(listOf("Léa", "Tom"), it.people.map { soul -> soul.name }) }
    }

    @Test
    fun `a bare moment without the souls key has nobody`() {
        val moment = json.decodeFromString<List<MomentDetail>>(androidDetailBareNamed).single()
        assertNull(moment.souls)
        assertEquals(emptyList<SoulRef>(), moment.people)
    }

    @Test
    fun `an empty souls is nobody, whatever the pebble says`() {
        val moment = json.decodeFromString<MomentDetail>(completedWithSouls("[]"))
        assertEquals(listOf("Ana"), moment.pebble?.souls?.map { it.name })
        assertEquals(emptyList<SoulRef>(), moment.people)
    }

    @Test
    fun `without the souls key the pebble's people stand in`() {
        val moment = json.decodeFromString<MomentDetail>(ownCompleted)
        assertNull(moment.souls)
        assertEquals(listOf("Ana"), moment.people.map { it.name })
    }
}
