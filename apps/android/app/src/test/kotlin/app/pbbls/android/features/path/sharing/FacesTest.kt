package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentAudience.CONNECTIONS
import app.pbbls.android.core.model.MomentAudience.PEOPLE
import app.pbbls.android.core.model.MomentAudience.PUBLIC
import app.pbbls.android.core.model.MomentAudience.SECRET
import app.pbbls.android.testing.connection
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every case of `apps/web/lib/sharing/faces.test.ts`. */
class FacesTest {
    private val all = listOf("lea", "tom", "ines", "max", "noa", "sam", "zoe", "eli")

    /** The row as words: `+` is a lit face. */
    private fun row(faces: List<Face>): List<String> =
        faces.map { face ->
            when (face) {
                is Face.Level -> face.level.wire + if (face.on) "+" else ""
                is Face.Person -> face.id + if (face.on) "+" else ""
                is Face.Stack -> "stack ${face.ids.joinToString(",")} +${face.more}"
                Face.Other -> "other"
            }
        }

    private fun faces(
        level: MomentAudience,
        picked: List<String> = emptyList(),
        connections: List<String>? = all,
        suggested: List<String> = listOf("lea", "tom", "ines"),
    ) = row(facesFor(Pick(level, picked), connections, suggested))

    private fun people(vararg ids: String) = ids.map { connection(it, it) }

    // ---- facesFor ----

    @Test
    fun `no connection offers no My connections`() {
        assertEquals(listOf("secret+", "other", "public"), faces(SECRET, connections = emptyList(), suggested = emptyList()))
    }

    @Test
    fun `unknown connections still offer My connections`() {
        assertEquals(
            listOf("secret+", "other", "connections", "public"),
            faces(SECRET, connections = null, suggested = emptyList()),
        )
    }

    @Test
    fun `two suggested people are drawn, none lit`() {
        assertEquals(listOf("secret+", "lea", "tom", "other", "connections", "public"), faces(SECRET))
    }

    @Test
    fun `someone picked who is not suggested comes first`() {
        assertEquals(
            listOf("secret", "ines+", "lea", "other", "connections", "public"),
            faces(PEOPLE, listOf("ines"), suggested = listOf("lea", "tom")),
        )
    }

    @Test
    fun `the suggested faces stay where they are when one is picked`() {
        assertEquals(listOf("secret", "lea", "tom+", "other", "connections", "public"), faces(PEOPLE, listOf("tom")))
        assertEquals(listOf("secret", "lea+", "tom+", "other", "connections", "public"), faces(PEOPLE, listOf("tom", "lea")))
    }

    @Test
    fun `a picked person never leaves the row`() {
        assertEquals(listOf("secret", "ines+", "tom+", "other", "connections", "public"), faces(PEOPLE, listOf("tom", "ines")))
    }

    @Test
    fun `two picked people take the places of the suggested ones`() {
        assertEquals(
            listOf("secret", "ines+", "lea+", "other", "connections", "public"),
            faces(PEOPLE, listOf("ines", "lea"), suggested = listOf("lea", "tom")),
        )
    }

    @Test
    fun `they stack from three, and are counted past four`() {
        fun stack(count: Int) = faces(PEOPLE, all.take(count))
        assertEquals(listOf("secret", "stack lea,tom,ines +0", "connections", "public"), stack(3))
        assertEquals(listOf("secret", "stack lea,tom,ines,max +0", "connections", "public"), stack(4))
        assertEquals(listOf("secret", "stack lea,tom,ines +2", "connections", "public"), stack(5))
        assertEquals(listOf("secret", "stack lea,tom,ines +5", "connections", "public"), stack(8))
    }

    @Test
    fun `someone no longer a connection is not drawn, suggested or picked`() {
        val expected = listOf("secret+", "tom", "other", "connections", "public")
        assertEquals(expected, faces(SECRET, connections = listOf("tom")))
        assertEquals(expected, faces(PEOPLE, listOf("lea"), connections = listOf("tom")))
    }

    @Test
    fun `who is picked stays on the row while the connections are unknown`() {
        assertEquals(
            listOf("secret", "ines+", "other", "connections", "public"),
            faces(PEOPLE, listOf("ines"), connections = null),
        )
    }

    @Test
    fun `no person is lit at My connections or Public, whoever was picked before`() {
        assertEquals(listOf("secret", "lea", "tom", "other", "connections+", "public"), faces(CONNECTIONS, all))
        assertEquals(listOf("secret", "lea", "tom", "other", "connections", "public+"), faces(PUBLIC, listOf("ines")))
    }

    @Test
    fun `My connections is lit when it is the level, even with no connection left`() {
        assertEquals(
            listOf("secret", "other", "connections+", "public"),
            faces(CONNECTIONS, connections = emptyList(), suggested = emptyList()),
        )
    }

    // ---- afterPersonTap ----

    @Test
    fun `a tap on a person adds, removes, or picks them alone`() {
        fun check(
            from: Pick,
            tapped: String,
            expected: Pick,
        ) = assertEquals("$from, tapping $tapped", expected, from.afterPersonTap(tapped))

        val lea = Pick(PEOPLE, listOf("lea"))
        check(Pick(SECRET, emptyList()), "lea", lea)
        check(lea, "tom", Pick(PEOPLE, listOf("lea", "tom")))
        check(lea, "lea", Pick(SECRET, emptyList()))
        check(Pick(CONNECTIONS, emptyList()), "lea", lea)
        check(Pick(PUBLIC, emptyList()), "lea", lea)
        // Picked before the level changed: not lit, so not brought back.
        check(Pick(CONNECTIONS, listOf("tom")), "lea", lea)
        check(Pick(SECRET, listOf("lea")), "lea", lea)
    }

    // ---- names ----

    @Test
    fun `names follow the ids, name the unnamed, and leave out who is unknown`() {
        val connections = listOf(connection("lea", "Léa"), connection("tom", " "), connection("max", null))
        assertEquals(
            listOf("Someone", "Léa", "Someone"),
            faceNames(listOf("tom", "gone", "lea", "max"), connections, unnamed = "Someone"),
        )
    }

    @Test
    fun `a stack's label lists the names, then how many are left`() {
        val names = listOf("Léa", "Tom", "Inès")
        assertEquals("Léa, Tom, Inès +2", stackLabel(names, 2))
        assertEquals("Léa, Tom, Inès", stackLabel(names, 0))
    }

    // ---- foldedFaces ----

    @Test
    fun `folded, three of three are shown, and two then a count past that`() {
        fun folded(count: Int) = foldedFaces(Pick(PEOPLE, all.take(count)))
        assertEquals(listOf("lea", "tom") to 0, folded(2))
        assertEquals(listOf("lea", "tom", "ines") to 0, folded(3))
        assertEquals(listOf("lea", "tom") to 2, folded(4))
        assertEquals(listOf("lea", "tom") to 6, folded(8))
    }

    @Test
    fun `folded, no one is shown at another level`() {
        assertEquals(emptyList<String>() to 0, foldedFaces(Pick(CONNECTIONS, all)))
        assertEquals(emptyList<String>() to 0, foldedFaces(Pick(SECRET, listOf("lea"))))
    }

    // ---- orderSuggestions ----

    @Test
    fun `a refused suggestion falls back to the newest connections`() {
        assertEquals(listOf("noa", "lea", "tom"), orderSuggestions(null, people("noa", "lea", "tom")))
    }

    @Test
    fun `the server's order is kept, without anyone no longer connected`() {
        assertEquals(listOf("tom", "lea"), orderSuggestions(listOf("tom", "gone", "lea"), people("noa", "lea", "tom")))
    }

    // ---- suggestAgain ----

    private val shown = listOf("lea", "tom", "max")

    private fun again(
        picked: List<String>,
        next: List<String>,
    ): List<String> =
        faces(if (picked.isEmpty()) SECRET else PEOPLE, picked, suggested = suggestAgain(shown, next, picked))
            .filter { it.removeSuffix("+") in all }

    @Test
    fun `a new best guess comes first when nobody is picked`() {
        assertEquals(listOf("ines", "lea"), again(emptyList(), listOf("ines", "lea", "tom")))
    }

    @Test
    fun `whoever is picked stays where they are when the suggestions change`() {
        val next = listOf("ines", "tom", "lea")
        assertEquals(listOf("lea+", "ines"), again(listOf("lea"), next))
        assertEquals(listOf("ines", "tom+"), again(listOf("tom"), next))
        assertEquals(listOf("lea+", "tom+"), again(listOf("lea", "tom"), next))
        // Picked from the list, so drawn first though never suggested.
        assertEquals(listOf("zoe+", "ines"), again(listOf("zoe"), listOf("ines", "zoe", "lea")))
    }

    @Test
    fun `new suggestions never pick anyone, and drop nobody from the answer`() {
        assertEquals(listOf("ines", "tom"), suggestAgain(shown, listOf("ines", "tom"), emptyList()))
        assertEquals(listOf("ines", "lea", "tom"), suggestAgain(shown, listOf("ines", "tom", "lea"), listOf("tom")).sorted())
    }

    // ---- serverAnswerAgain ----

    @Test
    fun `the whole answer is kept while the connections are not read`() {
        val ids = serverAnswerAgain(listOf("lea"), listOf("tom", "lea"), emptyList(), emptyList())
        assertEquals(listOf("tom", "lea"), orderSuggestions(ids, people("lea", "tom")))
    }

    @Test
    fun `someone picked keeps their place, and those not known yet come after`() {
        assertEquals(
            listOf("lea", "ines", "tom", "gone"),
            serverAnswerAgain(
                shown = listOf("gone", "lea", "tom"),
                server = listOf("gone", "ines", "tom", "lea"),
                connections = people("lea", "tom", "ines"),
                picked = listOf("lea"),
            ),
        )
    }
}
