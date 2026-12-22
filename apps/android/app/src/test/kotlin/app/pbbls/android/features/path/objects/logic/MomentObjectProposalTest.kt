package app.pbbls.android.features.path.objects.logic

import app.pbbls.android.features.path.objects.logic.ObjectSnapshots.snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports of iOS `MomentObjectProposalTests`. */
class MomentObjectProposalTest {
    private data class Row(
        val photo: Boolean,
        val words: Boolean,
        val voice: Boolean,
        val domains: Set<String>,
        val slug: String,
    )

    private val t = true
    private val f = false

    @Test
    fun `the proposal follows the rules in order`() {
        val rows =
            listOf(
                Row(f, f, t, emptySet(), "cassette"),
                Row(f, t, t, emptySet(), "cassette"),
                Row(f, t, f, emptySet(), "telegram"),
                Row(f, f, f, emptySet(), "tag"),
                Row(f, t, f, setOf("family"), "telegram"),
                Row(t, f, f, setOf("family"), "old-print"),
                Row(t, f, f, setOf("identity"), "old-print"),
                Row(t, f, f, setOf("spirituality"), "old-print"),
                Row(t, f, f, setOf("travel"), "tag"),
                Row(t, f, f, setOf("hobbies"), "tag"),
                Row(t, f, f, setOf("fitness"), "tag"),
                Row(t, f, f, setOf("travel", "family"), "old-print"),
                Row(t, f, f, setOf("work"), "instant"),
                Row(t, f, f, emptySet(), "instant"),
                Row(t, t, t, setOf("friends"), "instant"),
            )
        for (r in rows) {
            assertEquals("$r", r.slug, MomentObjectProposal.slug(r.photo, r.words, r.voice, r.domains))
        }
    }

    private val domainSets = listOf(emptySet(), setOf("family"), setOf("travel"), setOf("work"))

    @Test
    fun `the proposal is always a registered model whose needs the moment meets`() {
        for (photo in listOf(f, t)) {
            for (words in listOf(f, t)) {
                for (voice in listOf(f, t)) {
                    for (domains in domainSets) {
                        val snap = snapshot(photo, words, voice)
                        val slug = MomentObjectProposal.slug(snap, domains)
                        val model = MomentObjects.registered(slug)
                        assertNotNull("$slug is not registered", model)
                        assertTrue("$slug for $photo/$words/$voice/$domains", model!!.needs.metBy(snap))
                    }
                }
            }
        }
    }

    @Test
    fun `the snapshot overload reads the snapshot's photo words and voice`() {
        for (photo in listOf(f, t)) {
            for (words in listOf(f, t)) {
                for (voice in listOf(f, t)) {
                    for (domains in domainSets) {
                        assertEquals(
                            MomentObjectProposal.slug(photo, words, voice, domains),
                            MomentObjectProposal.slug(snapshot(photo, words, voice), domains),
                        )
                    }
                }
            }
        }
    }
}
