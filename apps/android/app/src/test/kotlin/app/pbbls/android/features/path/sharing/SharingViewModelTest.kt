package app.pbbls.android.features.path.sharing

import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** iOS `SharingModelTests`: the choice, what Save needs, and what each failure says. */
@OptIn(ExperimentalCoroutinesApi::class)
class SharingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val connections = FakeConnectionsService(connections = listOf(connection("c-1", "Léa"), connection("c-2", "Tom")))
    private val profiles = FakeProfileService()
    private val reads = FakeMomentReadService()
    private val writes = FakeMomentWriteService()
    private val vm by lazy { fakeSharing(connections, profiles, reads, writes) }

    private val photo = listOf(MomentSnap("snap-1", "user-1/snap-1", 0))
    private val personGone get() = postgrestException("connection_not_found", sqlState = "P0002")
    private val sheet get() = vm.sheet.value!!

    private fun detail(
        sharing: MomentSharing = MomentSharing.ONLY_ME,
        hasPhoto: Boolean = true,
        name: String? = "Swim",
    ) = UiFixtures.momentDetail(name = name, snaps = if (hasPhoto) photo else emptyList(), sharing = sharing)

    @Test
    fun `the first photo answer is asked, saved with the choice, and kept`() =
        runTest {
            vm.open(detail(), SharingPage.CHOICES)
            advanceUntilIdle()
            assertFalse("nothing changed", sheet.canSave)

            vm.choose(MomentAudience.CONNECTIONS)
            assertTrue(sheet.asksPhoto)
            assertFalse("the photo question is open", sheet.canSave)
            vm.answerPhoto(true)
            assertTrue(sheet.canSave)

            val effects = recordEffects(vm.effects)
            vm.save()
            advanceUntilIdle()
            effects.stop()

            val saved = MomentSharing.of(MomentAudience.CONNECTIONS, photosShared = true)
            assertEquals(listOf("moment-1" to saved), writes.audiences)
            assertEquals(listOf(true), profiles.setUsualPhotoAnswerCalls)
            assertNull(vm.sheet.value)
            assertTrue(SharingEffect.Saved("moment-1", saved) in effects.values)
        }

    @Test
    fun `the usual answer is preselected, and another one here leaves it alone`() =
        runTest {
            profiles.usualPhotoAnswer = true
            vm.open(detail(), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.CONNECTIONS)
            assertTrue(sheet.canSave)
            vm.answerPhoto(false)
            vm.save()
            advanceUntilIdle()
            assertEquals(
                false,
                writes.audiences
                    .single()
                    .second.photosShared,
            )
            assertTrue(profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `some people opens the list and needs someone`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PEOPLE)
            assertEquals(SharingPage.PEOPLE, sheet.page)
            assertTrue(sheet.needsPeople)
            assertFalse(sheet.canSave)
            vm.toggle("c-2")
            vm.back()
            assertEquals(SharingPage.CHOICES, sheet.page)
            assertTrue(sheet.canSave)
            vm.save()
            advanceUntilIdle()
            assertEquals(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-2")), writes.audiences.single().second)
        }

    @Test
    fun `opened with someone picked, they join whoever sees it, wait for the photo's answer, and nothing is sent yet`() =
        runTest {
            vm.open(detail(), SharingPage.PARTS, picked = connection("c-2", "Tom"))
            advanceUntilIdle()
            assertEquals(MomentAudience.PEOPLE, sheet.level)
            assertEquals(setOf("c-2"), sheet.selectedIds)
            assertTrue(sheet.asksPhoto)
            assertFalse(sheet.canSave)
            assertTrue(writes.audiences.isEmpty())
            vm.answerPhoto(false)
            assertTrue(sheet.canSave)
            vm.close()
            vm.open(detail(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))), SharingPage.PARTS, picked = connection("c-2", "Tom"))
            assertEquals(setOf("c-1", "c-2"), sheet.selectedIds)
            vm.close()
            vm.open(detail(MomentSharing.of(MomentAudience.PUBLIC)), SharingPage.PARTS, picked = connection("c-2", "Tom"))
            assertEquals("never narrower", MomentAudience.PUBLIC, sheet.level)
        }

    @Test
    fun `someone removed since leaves the choice when the list loads`() =
        runTest {
            vm.open(detail(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1", "c-gone"))), SharingPage.PARTS)
            advanceUntilIdle()
            assertEquals(setOf("c-1"), sheet.selectedIds)
            assertEquals(PeoplePhase.LOADED, sheet.people)
        }

    @Test
    fun `a person gone during the save is said, and the list is read again`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PEOPLE)
            vm.toggle("c-1")
            vm.toggle("c-2")
            connections.connections = listOf(connection("c-1", "Léa"))
            writes.failOnAudience = personGone
            vm.save()
            advanceUntilIdle()
            assertEquals(R.string.sharing_error_person_gone, sheet.errorRes)
            assertEquals(setOf("c-1"), sheet.selectedIds)
            assertFalse(sheet.isSaving)
        }

    @Test
    fun `a lost answer keeps the choice, never says nothing changed, and Save tries again`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            writes.failOnAudience = IOException("offline")
            vm.save()
            advanceUntilIdle()
            assertEquals(R.string.sharing_unchecked, sheet.errorRes)
            assertEquals(MomentAudience.PUBLIC, sheet.level)
            vm.save()
            advanceUntilIdle()
            assertEquals(1, writes.audiences.size)
            assertNull(vm.sheet.value)
        }

    @Test
    fun `a save that fails like the last is another failure`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            repeat(2) {
                writes.failOnAudience = IOException("offline")
                vm.save()
                advanceUntilIdle()
            }
            assertEquals(2, sheet.failures)
        }

    @Test
    fun `after a lost answer, only you can still be chosen and saved`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            writes.failOnAudience = IOException("offline")
            val effects = recordEffects(vm.effects)
            vm.save()
            advanceUntilIdle()
            effects.stop()
            assertEquals("the page under the sheet has to read it", listOf(SharingEffect.Unchecked("moment-1")), effects.values)

            vm.choose(MomentAudience.SECRET)
            assertTrue("the same as what the sheet opened on, which may no longer be true", sheet.canSave)
            vm.save()
            advanceUntilIdle()
            assertEquals(listOf("moment-1" to MomentSharing.ONLY_ME), writes.audiences)
            assertNull(vm.sheet.value)
        }

    @Test
    fun `a refusal after a lost answer does not say that nothing changed`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            writes.failOnAudience = IOException("offline")
            vm.save()
            advanceUntilIdle()
            writes.failOnAudience = postgrestException("audience_not_allowed")
            vm.save()
            advanceUntilIdle()
            assertEquals(R.string.sharing_unchecked, sheet.errorRes)
        }

    @Test
    fun `the only person picked, refused as gone, leaves the list and the choice even when the list cannot be read`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PEOPLE)
            vm.toggle("c-1")
            writes.failOnAudience = personGone
            connections.failNext = IOException("offline")
            vm.save()
            advanceUntilIdle()
            assertEquals(R.string.sharing_error_person_gone, sheet.errorRes)
            assertEquals(emptySet<String>(), sheet.selectedIds)
            assertEquals(listOf("c-2"), sheet.connections.map { it.connectionId })
            assertEquals("the list without them stands", PeoplePhase.LOADED, sheet.people)
            assertFalse(sheet.canSave)
        }

    @Test
    fun `one of several gone, and no list to tell who, is still said as that`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PEOPLE)
            vm.toggle("c-1")
            vm.toggle("c-2")
            writes.failOnAudience = personGone
            connections.failNext = IOException("offline")
            vm.save()
            advanceUntilIdle()
            assertEquals(R.string.sharing_error_person_gone, sheet.errorRes)
            assertEquals("nobody is dropped by guess", setOf("c-1", "c-2"), sheet.selectedIds)
        }

    @Test
    fun `a refusal says nothing changed`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            writes.failOnAudience = postgrestException("audience_not_allowed")
            vm.save()
            advanceUntilIdle()
            assertEquals(R.string.sharing_error, sheet.errorRes)
        }

    @Test
    fun `by link, the photo is asked about like at the other levels`() =
        runTest {
            vm.open(detail(), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            assertTrue(sheet.asksPhoto)
            assertFalse(sheet.canSave)
            vm.answerPhoto(true)
            vm.save()
            advanceUntilIdle()
            assertEquals(MomentSharing.of(MomentAudience.PUBLIC, photosShared = true), writes.audiences.single().second)
        }

    @Test
    fun `nothing closes or changes the sheet while the save runs`() =
        runTest {
            vm.open(detail(hasPhoto = false), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.PUBLIC)
            val gate = CompletableDeferred<Unit>()
            writes.gate = gate
            vm.save()
            advanceUntilIdle()
            vm.close()
            vm.back()
            vm.choose(MomentAudience.SECRET)
            assertNotNull(vm.sheet.value)
            assertEquals(MomentAudience.PUBLIC, sheet.level)
            gate.complete(Unit)
            advanceUntilIdle()
            assertNull(vm.sheet.value)
        }

    @Test
    fun `a photo-only moment with its photo private would show nothing`() =
        runTest {
            vm.open(detail(name = null), SharingPage.CHOICES)
            advanceUntilIdle()
            vm.choose(MomentAudience.CONNECTIONS)
            assertFalse("the question is still open", sheet.showsNothing)
            vm.answerPhoto(false)
            assertTrue(sheet.showsNothing)
            vm.answerPhoto(true)
            assertFalse(sheet.showsNothing)
        }

    @Test
    fun `a moment that cannot be read opens no sheet`() =
        runTest {
            reads.failNext = IOException("offline")
            val effects = recordEffects(vm.effects)
            vm.open("moment-1", SharingPage.CHOICES)
            advanceUntilIdle()
            effects.stop()
            assertNull(vm.sheet.value)
            assertTrue(SharingEffect.Unavailable in effects.values)
        }

    @Test
    fun `the row reads the names once, and only for named people`() =
        runTest {
            vm.nameRow(MomentSharing.of(MomentAudience.CONNECTIONS))
            advanceUntilIdle()
            assertEquals(0, connections.listCount)
            val people = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))
            vm.nameRow(people)
            advanceUntilIdle()
            vm.nameRow(people)
            advanceUntilIdle()
            assertEquals(1, connections.listCount)
        }

    @Test
    fun `the sheet starts from the latest that is known, not from an older read that answers late`() =
        runTest {
            val audiences = AudienceKnowledge()
            val opening = fakeSharing(connections, profiles, reads, writes, audiences)
            val public = MomentSharing.of(MomentAudience.PUBLIC)
            reads.moments = mapOf("moment-1" to detail(hasPhoto = false))
            val old = CompletableDeferred<Unit>()
            reads.momentGate = old
            opening.open("moment-1", SharingPage.CHOICES)
            runCurrent()
            audiences.send("moment-1", public) {}
            old.complete(Unit)
            advanceUntilIdle()
            assertEquals(public, opening.sheet.value!!.saved)
            assertEquals(MomentAudience.PUBLIC, opening.sheet.value!!.level)
        }

    /** The row that names nobody opens the sheet: the person asks. */
    @Test
    fun `opening the sheet ends the doubt of a sharing lost before`() =
        runTest {
            val audiences = AudienceKnowledge()
            val opening = fakeSharing(connections, profiles, reads, writes, audiences)
            reads.moments = mapOf("moment-1" to detail(hasPhoto = false))
            runCatching { audiences.send("moment-1", MomentSharing.of(MomentAudience.PUBLIC)) { throw IOException("lost") } }
            opening.open("moment-1", SharingPage.CHOICES)
            advanceUntilIdle()
            assertEquals(MomentSharing.ONLY_ME, opening.sheet.value!!.saved)
        }

    @Test
    fun `a sharing without an answer leaves the sheet nothing to start from`() =
        runTest {
            val audiences = AudienceKnowledge()
            val opening = fakeSharing(connections, profiles, reads, writes, audiences)
            reads.moments = mapOf("moment-1" to detail(hasPhoto = false))
            val answer = CompletableDeferred<Unit>()
            launch { audiences.send("moment-1", MomentSharing.of(MomentAudience.PUBLIC)) { answer.await() } }
            runCurrent()
            val effects = recordEffects(opening.effects)
            opening.open("moment-1", SharingPage.CHOICES)
            runCurrent()
            effects.stop()
            assertNull(opening.sheet.value)
            assertEquals(listOf<SharingEffect>(SharingEffect.Unavailable), effects.values)
            answer.complete(Unit)
        }

    @Test
    fun `an older list of people that answers late never brings back someone gone`() =
        runTest {
            val gates = ArrayDeque<CompletableDeferred<List<Connection>>>()
            val slow =
                object : ConnectionsServicing by connections {
                    override suspend fun list() = CompletableDeferred<List<Connection>>().also(gates::addLast).await()
                }
            val lea = connection("c-1", "Léa")
            val tom = connection("c-2", "Tom")
            val held = fakeSharing(slow, profiles, reads, writes)
            held.open(detail(hasPhoto = false), SharingPage.CHOICES)
            runCurrent()
            // A second read of the list, then the save that says someone is gone.
            held.retryPeople()
            runCurrent()
            gates[1].complete(listOf(lea, tom))
            runCurrent()
            held.choose(MomentAudience.PEOPLE)
            held.toggle("c-1")
            writes.failOnAudience = personGone
            held.save()
            runCurrent()
            assertEquals(3, gates.size)
            gates[0].complete(listOf(lea, tom))
            runCurrent()
            assertEquals(listOf(tom), held.sheet.value!!.connections)
            gates[2].complete(listOf(tom))
            advanceUntilIdle()
            assertEquals(listOf(tom), held.sheet.value!!.connections)
            assertEquals(listOf(tom), held.connections.value)
        }

    /** The tap before named them, and Save would send it. */
    @Test
    fun `whoever the sheet was opened for keeps their name when the list does not come`() =
        runTest {
            connections.readsFail = true
            vm.open(detail(), SharingPage.PARTS, picked = connection("c-2", "Tom"))
            assertEquals(listOf("Tom"), sheet.named.map { it.peer.displayName })
            advanceUntilIdle()
            assertEquals(PeoplePhase.FAILED, sheet.people)
            assertEquals(listOf("Tom"), sheet.named.map { it.peer.displayName })
            assertTrue("no list of one", sheet.connections.isEmpty())
            connections.readsFail = false
            connections.connections = listOf(connection("c-1", "Léa"))
            vm.retryPeople()
            advanceUntilIdle()
            assertEquals("the list says who there is", listOf("Léa"), sheet.named.map { it.peer.displayName })
            assertTrue(sheet.selectedIds.isEmpty())
        }
}
