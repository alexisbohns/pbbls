package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.testing.UiFixtures.momentDetail
import app.pbbls.android.testing.connection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The cases of `apps/web/lib/sharing/proposals.test.ts` about showing a moment to one more person. */
class ShowProposalsTest {
    private val tom = connection("c-tom", "Tom")
    private val lea = connection("c-lea", "Léa")
    private val connections = listOf(tom, lea)
    private val links = listOf(SoulLink("s-tom", "Tom", "c-tom"), SoulLink("s-lea", "Léa", "c-lea"), SoulLink("s-mum", "Maman"))
    private val snap = MomentSnap("snap-1", "user-1/snap-1")

    private fun people(
        vararg ids: String,
        photos: Boolean = false,
    ) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet(), photos)

    private fun moment(
        sharing: MomentSharing? = MomentSharing.ONLY_ME,
        name: String? = "Le canal",
        description: String? = null,
        snaps: List<MomentSnap> = emptyList(),
        voice: VoiceNote? = null,
        noted: List<String> = listOf("s-tom", "s-lea", "s-mum"),
    ): MomentDetail =
        momentDetail(
            name = name,
            description = description,
            snaps = snaps,
            voice = voice,
            pebble = null,
            souls = noted.map { SoulRef(it, it) },
        ).withSharing(sharing)

    private fun asked(
        moment: MomentDetail,
        added: List<String> = listOf("s-tom"),
    ) = showProposals(added, links, connections, moment).map { it.soulId }

    // ---- Whom to ask about ----

    @Test
    fun `the linked people just added are asked about in the order added`() {
        assertEquals(listOf("s-lea", "s-tom"), asked(moment(), listOf("s-lea", "s-mum", "s-tom")))
    }

    @Test
    fun `whoever sees the moment already is not asked about`() {
        assertEquals(listOf("s-lea"), asked(moment(people("c-tom")), listOf("s-tom", "s-lea")))
        for (level in listOf(MomentAudience.CONNECTIONS, MomentAudience.PUBLIC)) {
            assertEquals("$level", emptyList<String>(), asked(moment(MomentSharing.of(level))))
        }
        assertEquals("unknown", emptyList<String>(), asked(moment(sharing = null)))
    }

    @Test
    fun `someone no longer a connection, or no longer noted, is not asked about`() {
        assertEquals(emptyList<ShowProposal>(), showProposals(listOf("s-tom"), links, listOf(lea), moment()))
        assertEquals(emptyList<String>(), asked(moment(noted = listOf("s-lea"))))
    }

    @Test
    fun `only a moment they would see something of is offered`() {
        val voice = VoiceNote(id = "v-1", storagePath = "user-1/v-1.m4a", durationMs = 1_000)
        assertEquals(emptyList<String>(), asked(moment(name = null)))
        assertEquals(emptyList<String>(), asked(moment(name = " ", description = "\n")))
        assertEquals("a voice is never theirs to hear", emptyList<String>(), asked(moment(name = null, voice = voice)))
        assertEquals("words alone", listOf("s-tom"), asked(moment(name = null, description = "Il pleuvait")))
        assertEquals("a photo nobody was asked about", listOf("s-tom"), asked(moment(name = null, snaps = listOf(snap))))
        assertEquals("a photo kept private", emptyList<String>(), asked(moment(people("c-lea"), name = null, snaps = listOf(snap))))
        assertEquals(
            "a photo shared",
            listOf("s-tom"),
            asked(moment(people("c-lea", photos = true), name = null, snaps = listOf(snap))),
        )
    }

    // ---- What Show does ----

    @Test
    fun `at Only me they alone see it, and with a photo the sheet asks`() {
        assertEquals(ShowAnswer.Share(people("c-tom")), acceptShow(moment(), "c-tom", connections))
        assertEquals(ShowAnswer.Sheet("c-tom"), acceptShow(moment(snaps = listOf(snap)), "c-tom", connections))
    }

    @Test
    fun `they join whoever sees it, the photo's answer stands, and whoever left is dropped`() {
        val now = moment(people("c-lea", "c-gone", photos = true), snaps = listOf(snap))
        assertEquals(ShowAnswer.Share(people("c-lea", "c-tom", photos = true)), acceptShow(now, "c-tom", connections))
    }

    @Test
    fun `they see it already`() {
        for (sharing in listOf(MomentSharing.of(MomentAudience.CONNECTIONS), MomentSharing.of(MomentAudience.PUBLIC), people("c-tom"))) {
            assertEquals("$sharing", ShowAnswer.Seen, acceptShow(moment(sharing), "c-tom", connections))
        }
        assertEquals(
            "anyone with the link, connected or not",
            ShowAnswer.Seen,
            acceptShow(moment(MomentSharing.of(MomentAudience.PUBLIC)), "c-tom", emptyList()),
        )
    }

    @Test
    fun `someone who is no longer a connection is sent nothing`() {
        for (sharing in listOf(MomentSharing.ONLY_ME, MomentSharing.of(MomentAudience.CONNECTIONS), people("c-lea"))) {
            assertEquals("$sharing", ShowAnswer.NotConnected, acceptShow(moment(sharing), "c-tom", listOf(lea)))
        }
    }

    @Test
    fun `a photo made private meanwhile, with nothing else to see, is theirs to decide in the sheet`() {
        val now = moment(people("c-lea"), name = null, snaps = listOf(snap))
        assertEquals(ShowAnswer.Sheet("c-tom"), acceptShow(now, "c-tom", connections))
    }

    @Test
    fun `an audience this build does not know is never widened`() {
        assertNull(acceptShow(moment(sharing = null), "c-tom", connections))
    }
}
