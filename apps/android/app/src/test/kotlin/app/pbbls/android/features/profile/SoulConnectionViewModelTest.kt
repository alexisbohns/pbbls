package app.pbbls.android.features.profile

import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeConnectionsService.LinkFault
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.recordEffects
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The cases of `SoulConnectionModelTests.swift`: which connection a person is, on their page (F16). */
@OptIn(ExperimentalCoroutinesApi::class)
class SoulConnectionViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lea = connection("c-lea", "Léa Martin")
    private val tom = connection("c-tom", "Tom")

    private fun server(
        linkedTo: String? = null,
        vararg others: SoulLink,
    ) = FakeConnectionsService(listOf(lea, tom)).apply { links = listOf(SoulLink("soul", "Léa", linkedTo)) + others }

    private fun TestScope.page(server: FakeConnectionsService): SoulConnectionViewModel {
        val vm = SoulConnectionViewModel(server, HapticsPreference(inMemorySettings()))
        vm.start("soul")
        advanceUntilIdle()
        return vm
    }

    private val SoulConnectionViewModel.ui get() = uiState.value

    @Test
    fun `nothing is asked without connections, or when they cannot be read`() =
        runTest {
            assertFalse(page(server().apply { connections = emptyList() }).ui.showsRow)
            assertFalse(page(server().apply { readsFail = true }).ui.showsRow)
            assertTrue(page(server()).ui.showsRow)
        }

    @Test
    fun `the same name is picked but not written until Link`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.openSheet("Léa")
            assertEquals("c-lea", vm.ui.pickedId)
            assertTrue(vm.ui.canLink && server.linkWrites.isEmpty() && vm.ui.linked == null)
            val told = recordEffects(vm.effects)
            vm.link()
            advanceUntilIdle()
            assertEquals(listOf("soul" to "c-lea"), server.linkWrites)
            assertEquals(lea, vm.ui.linked)
            assertFalse("the sheet closes", vm.ui.isPicking)
            assertEquals(1, told.values.size)
            told.stop()
        }

    @Test
    fun `a link is changed in one write`() =
        runTest {
            val server = server(linkedTo = "c-lea")
            val vm = page(server)
            vm.openSheet("Léa")
            assertEquals("c-lea", vm.ui.pickedId)
            assertFalse("nothing to write", vm.ui.canLink)
            vm.pick("c-tom")
            vm.link()
            advanceUntilIdle()
            assertEquals(listOf("soul" to "c-tom"), server.linkWrites)
            assertEquals(tom, vm.ui.linked)
        }

    @Test
    fun `undo writes a null, and a failed one keeps the link and says so`() =
        runTest {
            val server = server(linkedTo = "c-lea")
            val vm = page(server)
            server.linkFaults += LinkFault.NEVER_ARRIVED
            vm.unlink(lea)
            advanceUntilIdle()
            assertEquals(lea, vm.ui.linked)
            assertEquals(R.string.soul_link_undo_error, vm.ui.unlinkErrorRes)
            assertEquals(1, vm.ui.failures)
            vm.unlink(lea)
            advanceUntilIdle()
            assertEquals(listOf("soul" to null, "soul" to null), server.linkWrites)
            assertNull(vm.ui.linked)
            assertNull(vm.ui.unlinkErrorRes)
        }

    @Test
    fun `someone else's connection cannot be picked`() =
        runTest {
            val vm = page(server(null, SoulLink("s-9", "Tommy", "c-tom")))
            assertEquals("Tommy", vm.ui.taken("c-tom")?.name)
            vm.openSheet("Zoé")
            vm.pick("c-tom")
            assertNull(vm.ui.pickedId)
            assertFalse(vm.ui.canLink)
        }

    @Test
    fun `a connection linked elsewhere meanwhile is said, and shown as taken`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.openSheet("Léa")
            server.links += SoulLink("s-9", "Lili", "c-lea")
            vm.link()
            advanceUntilIdle()
            assertEquals(R.string.soul_link_error_taken, vm.ui.linkErrorRes)
            assertEquals("Lili", vm.ui.taken("c-lea")?.name)
            assertNull(vm.ui.pickedId)
            assertTrue("the sheet stays", vm.ui.isPicking)
        }

    @Test
    fun `a connection removed meanwhile is said, and leaves the list`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.openSheet("Léa")
            server.connections = listOf(tom)
            vm.link()
            advanceUntilIdle()
            assertEquals(R.string.soul_link_error_gone, vm.ui.linkErrorRes)
            assertEquals(listOf(tom), vm.ui.connections)
            assertNull(vm.ui.pickedId)
        }

    @Test
    fun `any other failure keeps the pick, to try again`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.openSheet("Léa")
            server.linkFaults += LinkFault.NEVER_ARRIVED
            vm.link()
            advanceUntilIdle()
            assertEquals(R.string.soul_link_error, vm.ui.linkErrorRes)
            assertTrue(vm.ui.canLink)
            vm.link()
            advanceUntilIdle()
            assertNull(vm.ui.linkErrorRes)
            assertEquals(lea, vm.ui.linked)
        }

    @Test
    fun `while a link is written nothing else is, and the sheet stays`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.openSheet("Léa")
            server.linkGate = CompletableDeferred()
            vm.link()
            vm.link()
            vm.pick("c-tom")
            vm.closeSheet()
            advanceUntilIdle()
            assertTrue(vm.ui.isSaving && vm.ui.isPicking)
            assertEquals("c-lea", vm.ui.pickedId)
            server.linkGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, server.linkWrites.size)
        }

    @Test
    fun `a list read before the link does not take it back`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.onResumed()
            server.linksReadGate = CompletableDeferred()
            vm.onResumed()
            advanceUntilIdle()
            vm.openSheet("Léa")
            vm.link()
            advanceUntilIdle()
            server.linksReadGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(lea, vm.ui.linked)
        }

    @Test
    fun `back from the invite, the sheet is there with who accepted meanwhile`() =
        runTest {
            val server = server()
            val vm = page(server)
            vm.onResumed()
            vm.openSheet("Léa")
            vm.pick("c-tom")
            vm.leaveToInvite()
            assertFalse("the page behind is seen going", vm.ui.isPicking)
            server.connections += connection("c-zoe", "Zoé")
            vm.onResumed()
            advanceUntilIdle()
            assertTrue(vm.ui.isPicking)
            assertEquals("c-tom", vm.ui.pickedId)
            assertEquals(3, vm.ui.connections.size)
            vm.closeSheet()
            vm.onResumed()
            advanceUntilIdle()
            assertFalse("once", vm.ui.isPicking)
        }

    @Test
    fun `an undo drawn for one connection does not undo the link to another`() =
        runTest {
            val server = server(linkedTo = "c-lea")
            val vm = page(server)
            server.links = listOf(SoulLink("soul", "Léa", "c-tom"))
            repeat(2) { vm.onResumed() }
            advanceUntilIdle()
            assertEquals(tom, vm.ui.linked)
            vm.unlink(lea)
            advanceUntilIdle()
            assertTrue(server.linkWrites.isEmpty())
            vm.unlink(tom)
            advanceUntilIdle()
            assertEquals(listOf("soul" to null), server.linkWrites)
        }
}
