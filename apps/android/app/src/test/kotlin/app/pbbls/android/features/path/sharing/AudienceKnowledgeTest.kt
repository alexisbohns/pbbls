package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.postgrestException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Contract point 7, second rule: a label never says fewer people than the truth. */
@OptIn(ExperimentalCoroutinesApi::class)
class AudienceKnowledgeTest {
    private val known = AudienceKnowledge()
    private val me = MomentSharing.ONLY_ME
    private val public = MomentSharing.of(MomentAudience.PUBLIC)
    private val now get() = known.of("m")

    private fun moment(sharing: MomentSharing) = UiFixtures.momentDetail(id = "m", sharing = sharing)

    /** A read that leaves now, and answers [sharing] when its gate opens. */
    private fun TestScope.reading(
        sharing: MomentSharing,
        isAsked: Boolean = false,
    ): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        launch {
            runCatching {
                known.read("m", isAsked) {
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
    fun `after a lost answer, a read of the app's own settles only by finding what was asked`() =
        runTest {
            fail(sending(public), IOException("lost"))
            assertTrue("the person can ask", known.isUnsure("m"))
            open(reading(me))
            assertNull("the share may still land", now)
            assertTrue(known.isUnsure("m"))
            open(reading(public))
            assertEquals(public, now)
            assertFalse(known.isUnsure("m"))
            open(reading(me))
            assertEquals("the doubt is over", me, now)
        }

    @Test
    fun `after a lost answer, a read the person asks for settles it either way`() =
        runTest {
            fail(sending(public), IOException("lost"))
            open(reading(me, isAsked = true))
            assertEquals(me, now)
            assertFalse(known.isUnsure("m"))
        }

    @Test
    fun `what was only read is not named once a newer read fails, and what was saved is`() =
        runTest {
            open(reading(public))
            val older = reading(public)
            fail(reading(me), IOException("offline"))
            assertNull(now)
            assertTrue(known.isUnsure("m"))
            open(older)
            assertNull("it left before the one that failed", now)
            open(reading(public))
            assertEquals(public, now)
            open(sending(me))
            fail(reading(me), IOException("offline"))
            assertEquals(me, now)
            assertFalse(known.isUnsure("m"))
        }

    @Test
    fun `a read given up says nothing, and one out of time failed`() =
        runTest {
            open(reading(public))
            fail(reading(me), CancellationException("replaced"))
            assertEquals(public, now)
            runCatching { withTimeout(10) { known.read("m", isAsked = false) { awaitCancellation() } } }
            assertNull(now)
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
