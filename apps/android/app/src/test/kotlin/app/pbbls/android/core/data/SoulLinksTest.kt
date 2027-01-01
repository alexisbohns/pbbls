package app.pbbls.android.core.data

import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.testing.connection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The cases of `apps/web/lib/sharing/proposals.test.ts` about links, and of `SoulLinkTests.swift` about the wire. */
class SoulLinksTest {
    private val ines = connection("c-ines", "Inès Moreau")
    private val tom = connection("c-tom", "Tom")
    private val connections = listOf(ines, tom)

    private fun soul(
        id: String,
        name: String,
        connectionId: String? = null,
    ) = SoulLink(id, name, connectionId)

    // ---- The wire ----

    @Test
    fun `linking sends both ids in lower case`() {
        assertEquals(
            Json.parseToJsonElement(
                """{"p_connection_id":"0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d","p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}""",
            ),
            linkSoulParams("5DABCB08-96A0-4EE0-8AE6-C247AEC58CA8", "0B8F7C6E-3F0E-4E0F-9A43-0F7F0D1B2C3D"),
        )
    }

    @Test
    fun `unlinking sends an explicit null`() {
        val sent: JsonObject = linkSoulParams("5DABCB08-96A0-4EE0-8AE6-C247AEC58CA8", null)
        assertEquals(
            Json.parseToJsonElement("""{"p_connection_id":null,"p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}"""),
            sent,
        )
    }

    @Test
    fun `a row decodes with and without a link`() {
        val rows =
            Json.decodeFromString<List<SoulLink>>(
                """[{"id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8","name":"Léa","connection_id":"0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d"},
                    {"id":"6dabcb08-96a0-4ee0-8ae6-c247aec58ca8","name":"Maman","connection_id":null}]""",
            )
        assertEquals(listOf("0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d", null), rows.map { it.connectionId })
    }

    // ---- The connection a name is ----

    @Test
    fun `a name is a connection's full name or its first word, whatever the case, the accents or the spaces`() {
        for (name in listOf("Inès", "ines", " INÈS  ", "Inès Moreau", "ines   moreau", "Ine\u0300s")) {
            assertEquals(name, ines, emptyList<SoulLink>().matching(name, connections))
        }
        for (name in listOf("Moreau", "Iné", "Inès M", "", "  ")) {
            assertNull(name, emptyList<SoulLink>().matching(name, connections))
        }
    }

    @Test
    fun `an unnamed connection is nobody's match`() {
        assertNull(emptyList<SoulLink>().matching("", listOf(connection("c-x", null))))
    }

    @Test
    fun `two who could be it are no match, even when one is taken`() {
        val both = listOf(ines, connection("c-2", "Inès Petit"))
        assertNull(emptyList<SoulLink>().matching("Inès", both))
        assertNull(listOf(soul("s-1", "Inès", "c-2")).matching("Inès", both))
        assertEquals("the full name tells them apart", ines, emptyList<SoulLink>().matching("Inès Moreau", both))
    }

    @Test
    fun `a connection someone already is, is no match`() {
        assertNull(listOf(soul("s-1", "Maman", "c-ines")).matching("Inès", connections))
    }

    @Test
    fun `a link to a connection that is gone is no link`() {
        val links = listOf(soul("s-1", "Inès", "c-ines"), soul("s-2", "Tom", "c-gone"))
        assertEquals(ines, links.connectionOf("s-1", connections))
        assertNull(links.connectionOf("s-2", connections))
        assertNull(links.connectionOf("s-3", connections))
        assertEquals("s-1", links.otherOn("c-ines", "s-9")?.id)
        assertNull(links.otherOn("c-ines", "s-1"))
    }

    // ---- "Is Inès also your connection?" ----

    private val souls = listOf(soul("s-ines", "Inès"), soul("s-tom", "Tom"), soul("s-lea", "Léa"))

    private fun ask(
        staged: List<String>,
        before: List<String> = emptyList(),
        links: List<SoulLink> = souls,
        connections: List<Connection>? = this.connections,
        declined: Set<String> = emptySet(),
    ) = linkQuestion(before, staged, links, connections) { soulId, _ -> soulId in declined }?.soulId

    @Test
    fun `the latest picked is asked about first, then the one before`() {
        val staged = listOf("s-ines", "s-tom", "s-lea")
        assertEquals("s-tom", ask(staged))
        assertEquals("s-ines", ask(staged, declined = setOf("s-tom")))
        assertNull(ask(staged, declined = setOf("s-tom", "s-ines")))
    }

    @Test
    fun `who was there already, who is not picked and who is linked are not asked about`() {
        assertNull(ask(listOf("s-ines"), before = listOf("s-ines")))
        assertNull(ask(emptyList()))
        assertNull(ask(listOf("s-ines"), links = listOf(soul("s-ines", "Inès", "c-ines"))))
        assertEquals("their connection is gone", "s-ines", ask(listOf("s-ines"), links = listOf(soul("s-ines", "Inès", "c-gone"))))
    }

    @Test
    fun `nothing is asked while the connections are not known, or when two could be`() {
        assertNull(ask(listOf("s-ines"), connections = null))
        assertNull(ask(listOf("s-ines"), connections = connections + connection("c-2", "Inès")))
        assertNull("taken", ask(listOf("s-ines"), links = souls + soul("s-9", "Maman", "c-ines")))
    }
}
