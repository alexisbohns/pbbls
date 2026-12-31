package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.postgrestException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

/** Contract point 7, second rule: a label never says fewer people than the truth. */
@OptIn(ExperimentalCoroutinesApi::class)
class AudienceKnowledgeTest {
    private val known = AudienceKnowledge()
    private val me = MomentSharing.ONLY_ME
    private val public = MomentSharing.of(MomentAudience.PUBLIC)
    private val now get() = known.of("m")

    private fun moment(sharing: MomentSharing) = UiFixtures.momentDetail(id = "m", sharing = sharing)

    /** A read that leaves now, and answers [sharing] when its gate opens. */
    private fun TestScope.reading(sharing: MomentSharing): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        launch {
            runCatching {
                known.read("m") {
                    gate.await()
                    moment(sharing)
                }
            }
        }
        runCurrent()
        return gate
    }

    private fun TestScope.sending(sharing: MomentSharing): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        launch { runCatching { known.send("m", sharing) { gate.await() } } }
        runCurrent()
        return gate
    }

    private fun TestScope.open(gate: CompletableDeferred<Unit>) {
        gate.complete(Unit)
        runCurrent()
    }

    private fun TestScope.fail(
        gate: CompletableDeferred<Unit>,
        failure: Throwable,
    ) {
        gate.completeExceptionally(failure)
        runCurrent()
    }

    @Test
    fun `nothing is named before a read, then what it says`() =
        runTest {
            assertNull(now)
            open(reading(me))
            assertEquals(me, now)
        }

    @Test
    fun `a saved share stands over the reads begun before its answer, and a failed one after`() =
        runTest {
            open(reading(me))
            val before = reading(me)
            val share = sending(public)
            assertNull("no answer yet", now)
            val during = reading(me)
            val late = reading(me)
            open(during)
            assertNull(now)
            open(share)
            assertEquals(public, now)
            open(before)
            open(late)
            assertEquals(public, now)
            fail(reading(me), IOException("offline"))
            assertEquals(public, now)
            open(reading(me))
            assertEquals("taken back from elsewhere since", me, now)
        }

    @Test
    fun `after a lost answer only a read that left after it names someone`() =
        runTest {
            open(reading(me))
            val before = reading(me)
            fail(sending(public), IOException("lost"))
            assertNull(now)
            open(before)
            assertNull(now)
            open(reading(public))
            assertEquals(public, now)
        }

    @Test
    fun `a refused share changed nothing, so what was read still counts`() =
        runTest {
            val share = sending(public)
            open(reading(me))
            assertNull(now)
            fail(share, postgrestException("audience_not_allowed"))
            assertEquals(me, now)
        }

    @Test
    fun `of two reads the later one wins, whichever answers first`() =
        runTest {
            val older = reading(me)
            val newer = reading(public)
            open(newer)
            open(older)
            assertEquals(public, now)
        }
}
