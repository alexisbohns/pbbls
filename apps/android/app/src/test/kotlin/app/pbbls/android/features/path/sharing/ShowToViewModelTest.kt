package app.pbbls.android.features.path.sharing

import androidx.lifecycle.ViewModelStore
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.features.path.PathChange
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.fakeShowing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The opened moment's own part of the question: what leaves the page with an answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShowToViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val changes = PathChanges()
    private val server = FakeMomentServer()
    private val id =
        server.add(
            UiFixtures
                .momentDetail(name = "Swim", pebble = null, souls = listOf(SoulRef("s-tom", "Tommy")))
                .withSharing(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea"))),
        )
    private val connections =
        FakeConnectionsService(listOf(connection("c-lea", "Léa"), connection("c-tom", "Tom"))).apply {
            links = listOf(SoulLink("s-tom", "Tommy", "c-tom"))
        }

    private fun TestScope.heard(): List<PathChange> {
        val seen = mutableListOf<PathChange>()
        backgroundScope.launch { changes.changes.collect { seen += it } }
        runCurrent()
        return seen
    }

    /** Another moment pressed in the list takes the page away while the share is on its way. */
    @Test
    fun `the Path hears of a share whose page went before the answer`() =
        runTest {
            for (fault in listOf(null, Fault.LostAnswer)) {
                val seen = heard()
                val moment = server.moments.single().withSharing(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea")))
                server.change(id) { moment }
                val model = fakeShowing(connections, server, server, pathChanges = changes)
                model.start(id)
                model.onAdded(listOf("s-tom"))
                advanceUntilIdle()
                val gate = CompletableDeferred<Unit>()
                server.audienceGate = gate
                server.audienceFaults += fault
                model.show(model.state.value.question(moment)!!, moment)
                advanceUntilIdle()
                ViewModelStore().apply { put("showing", model) }.clear()
                gate.complete(Unit)
                advanceUntilIdle()
                // The collector is in the background, which advanceUntilIdle does not wait for.
                runCurrent()
                assertEquals("$fault", listOf<PathChange>(PathChange.Audience(id)), seen)
            }
        }
}
