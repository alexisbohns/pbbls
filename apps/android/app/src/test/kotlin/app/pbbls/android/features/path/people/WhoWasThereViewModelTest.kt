package app.pbbls.android.features.path.people

import app.pbbls.android.core.data.KarmaEarnedContent
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeWhoWasThere
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class WhoWasThereViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lea = SoulRef("s-lea", "Léa")
    private val tom = SoulRef("s-tom", "Tom")

    private class Harness(
        scope: CoroutineScope,
    ) {
        val reads = FakeMomentReadService()
        val writes = FakeMomentWriteService()
        val refs =
            FakeReferenceDataService(
                souls = listOf(UiFixtures.soul(id = "s-lea", name = "Léa"), UiFixtures.soul(id = "s-tom", name = "Tom")),
                hasLoaded = true,
            )
        val snapshots = FakeCompleteSnapshotStore()
        val achievements = FakeAchievementsService()
        val karma = KarmaNotificationService(scope)
        val viewModel = fakeWhoWasThere(reads, writes, refs, snapshots, karma, achievements)

        /** The page shows [detail], and the server has it so. */
        fun open(detail: MomentDetail) {
            reads.moments = mapOf(detail.id to detail)
            viewModel.open(detail)
        }
    }

    private fun moment(
        vararg people: SoulRef,
        pebble: MomentPebble? = null,
    ): MomentDetail = UiFixtures.momentDetail(pebble = pebble, souls = people.toList())

    @Test
    fun `the same people, in any order, write nothing`() =
        runTest {
            val h = Harness(backgroundScope)
            h.open(moment(lea, tom))
            h.viewModel.save(listOf("s-tom", "s-lea"))
            advanceUntilIdle()
            assertTrue(h.writes.people.isEmpty())
            assertNull(h.viewModel.sheet.value)
        }

    @Test
    fun `a set can end empty, and nobody is left out for want of a cached name`() =
        runTest {
            val h = Harness(backgroundScope)
            h.open(moment(lea))
            h.viewModel.save(emptyList())
            advanceUntilIdle()
            h.open(moment(SoulRef("s-web", "Zoé"), lea))
            h.viewModel.save(listOf("s-web", "s-lea", "s-tom"))
            advanceUntilIdle()
            assertEquals(listOf(emptyList(), listOf("s-lea", "s-tom", "s-web")), h.writes.people.map { it.second })
        }

    @Test
    fun `two Dones at once write once, and nothing closes the sheet meanwhile`() =
        runTest {
            val h = Harness(backgroundScope)
            h.writes.gate = CompletableDeferred()
            h.open(moment())
            h.viewModel.save(listOf("s-lea"))
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            h.viewModel.close()
            assertNotNull(h.viewModel.sheet.value)
            h.writes.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, h.writes.people.size)
            assertNull(h.viewModel.sheet.value)
        }

    @Test
    fun `with a pebble the achievements are checked and the karma it brings is said`() =
        runTest {
            val h = Harness(backgroundScope)
            h.writes.karmaTotalBefore = 1
            h.writes.karmaTotalAfter = 4
            h.open(moment(pebble = UiFixtures.momentPebble()))
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            assertEquals(1, h.achievements.fireCheckCount)
            assertEquals(KarmaEarnedContent(3, KarmaReason.PEBBLE_ENRICHED), h.karma.activeCapsule)
        }

    @Test
    fun `a bare moment checks nothing and reads no karma`() =
        runTest {
            val h = Harness(backgroundScope)
            h.open(moment())
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            assertEquals(1, h.writes.people.size)
            assertEquals(0, h.achievements.fireCheckCount)
            assertTrue(h.writes.karmaTotalReads.isEmpty())
        }

    @Test
    fun `someone taken off the moment leaves its half-made pebble too`() =
        runTest {
            val h = Harness(backgroundScope)
            h.snapshots.save("moment-1", "user-1", CompleteSnapshot(emotionId = "e-1", soulIds = listOf("s-lea", "s-other")))
            h.open(moment(lea))
            h.viewModel.save(emptyList())
            advanceUntilIdle()
            assertEquals(CompleteSnapshot(emotionId = "e-1", soulIds = listOf("s-other")), h.snapshots.stored["moment-1"]?.second)
        }

    @Test
    fun `a moment that is gone closes the sheet and says so to the page`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.writes.failOnPeople = postgrestException("moment_not_found", sqlState = "P0002", status = HttpStatusCode.NotFound)
            h.open(moment())
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            assertNull(h.viewModel.sheet.value)
            assertEquals(listOf<WhoWasThereEffect>(WhoWasThereEffect.MomentGone("moment-1")), effects.values)
            effects.stop()
        }

    // --- a save whose answer is lost ---

    @Test
    fun `a lost answer reads the moment again, and a set that landed is saved`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.writes.losePeopleAnswer = true
            h.writes.onPeople = { h.reads.moments = mapOf("moment-1" to moment(lea)) }
            h.open(moment())
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            assertNull(h.viewModel.sheet.value)
            assertEquals(listOf<WhoWasThereEffect>(WhoWasThereEffect.Saved("moment-1", listOf(lea))), effects.values)
            assertEquals(1, h.writes.people.size)
            effects.stop()
        }

    @Test
    fun `while the moment cannot be read again nothing is written, and the page is told on the way out`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.writes.losePeopleAnswer = true
            h.writes.onPeople = { h.reads.failMoment = IOException("offline") }
            h.open(moment())
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            h.viewModel.save(listOf("s-tom"))
            advanceUntilIdle()
            // Back to the list it opened with is no longer "unchanged" either.
            h.viewModel.save(emptyList())
            advanceUntilIdle()
            assertEquals(1, h.writes.people.size)
            assertEquals(
                false,
                h.viewModel.sheet.value
                    ?.isSaving,
            )
            assertNotNull(
                h.viewModel.sheet.value
                    ?.errorRes,
            )

            h.viewModel.close()
            advanceUntilIdle()
            assertEquals(listOf<WhoWasThereEffect>(WhoWasThereEffect.Unknown("moment-1")), effects.values)
            effects.stop()
        }

    @Test
    fun `the next set after a lost answer is built from the moment read again`() =
        runTest {
            val h = Harness(backgroundScope)
            val zoe = SoulRef("s-zoe", "Zoé")
            h.writes.losePeopleAnswer = true
            h.writes.onPeople = { h.reads.failMoment = IOException("offline") }
            h.open(moment())
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            h.reads.failMoment = null
            // It had landed, and someone else was noted since.
            h.reads.moments = mapOf("moment-1" to moment(lea, zoe))
            h.viewModel.save(listOf("s-tom"))
            advanceUntilIdle()
            assertEquals(
                "Léa is taken off, Zoé stays",
                listOf("s-tom", "s-zoe"),
                h.writes.people
                    .last()
                    .second,
            )
            assertNull(h.viewModel.sheet.value)
        }

    @Test
    fun `after a lost answer, the list back to what it was is still written`() =
        runTest {
            val h = Harness(backgroundScope)
            h.writes.losePeopleAnswer = true
            h.writes.onPeople = { h.reads.failMoment = IOException("offline") }
            h.open(moment(tom))
            h.viewModel.save(listOf("s-tom", "s-lea"))
            advanceUntilIdle()
            h.reads.failMoment = null
            // It had landed: the server still holds Léa.
            h.reads.moments = mapOf("moment-1" to moment(lea, tom))
            h.viewModel.save(listOf("s-tom"))
            advanceUntilIdle()
            assertEquals(listOf(listOf("s-lea", "s-tom"), listOf("s-tom")), h.writes.people.map { it.second })
            assertNull(h.viewModel.sheet.value)
        }

    // --- the page may be old ---

    @Test
    fun `someone noted elsewhere after the page was read stays, and the page then shows them`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            val zoe = SoulRef("s-zoe", "Zoé")
            h.open(moment(tom))
            h.reads.moments = mapOf("moment-1" to moment(tom, zoe))
            h.viewModel.save(listOf("s-tom", "s-lea"))
            advanceUntilIdle()
            assertEquals(listOf(listOf("s-lea", "s-tom", "s-zoe")), h.writes.people.map { it.second })
            assertEquals(listOf<WhoWasThereEffect>(WhoWasThereEffect.Saved("moment-1", listOf(lea, tom, zoe))), effects.values)
            effects.stop()
        }

    @Test
    fun `when the people cannot be read nothing is written, the choice is kept and the next Done tries again`() =
        runTest {
            val h = Harness(backgroundScope)
            h.open(moment(tom))
            h.reads.failMoment = IOException("offline")
            h.viewModel.save(listOf("s-tom", "s-lea"))
            advanceUntilIdle()
            assertTrue(h.writes.people.isEmpty())
            assertNotNull(
                h.viewModel.sheet.value
                    ?.errorRes,
            )
            assertEquals(
                false,
                h.viewModel.sheet.value
                    ?.isSaving,
            )

            h.reads.failMoment = null
            h.viewModel.save(listOf("s-tom", "s-lea"))
            advanceUntilIdle()
            assertEquals(listOf(listOf("s-lea", "s-tom")), h.writes.people.map { it.second })
        }

    @Test
    fun `a moment that is not there any more when it is read closes the sheet`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.open(moment())
            h.reads.moments = emptyMap()
            h.viewModel.save(listOf("s-lea"))
            advanceUntilIdle()
            assertTrue(h.writes.people.isEmpty())
            assertEquals(listOf<WhoWasThereEffect>(WhoWasThereEffect.MomentGone("moment-1")), effects.values)
            effects.stop()
        }

    @Test
    fun `a lost write may still land after a read that shows the old list, so Done with that list writes it`() =
        runTest {
            val h = Harness(backgroundScope)
            h.writes.losePeopleAnswer = true
            h.open(moment(tom))
            h.viewModel.save(listOf("s-tom", "s-lea"))
            advanceUntilIdle()
            assertNotNull(
                h.viewModel.sheet.value
                    ?.errorRes,
            )
            h.viewModel.save(listOf("s-tom"))
            advanceUntilIdle()
            assertEquals(
                listOf("s-tom"),
                h.writes.people
                    .last()
                    .second,
            )
            assertEquals(2, h.writes.people.size)
            assertNull(h.viewModel.sheet.value)
        }

    @Test
    fun `someone the cache lost is named after a refresh, not left blank`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.refs.soulsOnRefresh = h.refs.souls + UiFixtures.soul(id = "s-ana", name = "Ana")
            h.open(moment())
            h.viewModel.save(listOf("s-ana"))
            advanceUntilIdle()
            assertEquals(listOf<WhoWasThereEffect>(WhoWasThereEffect.Saved("moment-1", listOf(SoulRef("s-ana", "Ana")))), effects.values)
            effects.stop()
        }

    @Test
    fun `after a lost answer, someone noted elsewhere before it is not taken for a pick made here`() =
        runTest {
            val zoe = SoulRef("s-zoe", "Zoé")
            for (landed in listOf(true, false)) {
                for (isReadAtOnce in listOf(true, false)) {
                    // Landed and read at once is saved there and then: the case above.
                    if (landed && isReadAtOnce) continue
                    val h = Harness(backgroundScope)
                    h.open(moment(tom))
                    h.reads.moments = mapOf("moment-1" to moment(tom, zoe))
                    h.writes.losePeopleAnswer = true
                    h.writes.onPeople = { if (!isReadAtOnce) h.reads.failMoment = IOException("offline") }
                    h.viewModel.save(listOf("s-tom", "s-lea"))
                    advanceUntilIdle()
                    assertNotNull(
                        h.viewModel.sheet.value
                            ?.errorRes,
                    )

                    h.reads.failMoment = null
                    h.writes.onPeople = {}
                    if (landed) h.reads.moments = mapOf("moment-1" to moment(lea, tom, zoe))
                    h.viewModel.save(listOf("s-tom", "s-lea"))
                    advanceUntilIdle()
                    val case = "landed $landed, read at once $isReadAtOnce"
                    assertEquals(case, 2, h.writes.people.size)
                    assertEquals(
                        case,
                        listOf("s-lea", "s-tom", "s-zoe"),
                        h.writes.people
                            .last()
                            .second,
                    )
                }
            }
        }
}
