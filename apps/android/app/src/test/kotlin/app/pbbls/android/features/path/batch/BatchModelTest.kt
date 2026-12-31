package app.pbbls.android.features.path.batch

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** The cases of `apps/web/lib/record/batch.test.ts` and of iOS `BatchRulesTests`. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BatchModelTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val utc = ZoneId.of("UTC")

    private fun item(
        name: String,
        at: String = "2026-12-27T09:00:00Z",
    ) = BatchItem(snapId = name, uri = Uri.parse("content://photos/$name"), happenedAt = OffsetDateTime.parse(at))

    private fun items(count: Int) = List(count) { item("p$it") }

    // ---- What is taken ----

    @Test
    fun `the first twenty are taken, and the others counted`() {
        assertEquals(20, BATCH_MAX)
        assertEquals(TakenPhotos((0 until 20).toList(), left = 5), takeBatch((0 until 25).toList()))
        assertEquals(0, takeBatch((0 until 20).toList()).left)
        assertEquals(TakenPhotos(listOf(1, 2, 3), left = 0), takeBatch(listOf(1, 2, 3)))
    }

    // ---- Order and days ----

    @Test
    fun `oldest first, and in the order picked at the same instant`() {
        val late = item("late", "2026-12-20T10:00:00Z")
        val first = item("first", "2026-12-19T10:00:00Z")
        // The same instant, said in another zone.
        val second = item("second", "2026-12-19T11:00:00+01:00")
        assertEquals(listOf(first, second, late), oldestFirst(listOf(late, first, second)))
    }

    @Test
    fun `days are the phone's own, oldest first`() {
        // 23:30 UTC is already the next day in Paris.
        val evening = item("evening", "2026-12-19T23:30:00Z")
        val noon = item("noon", "2026-12-20T11:00:00Z")
        val morning = item("morning", "2026-12-19T09:00:00Z")
        val all = listOf(noon, evening, morning)
        val nineteenth = LocalDate.of(2026, 12, 19)
        val twentieth = LocalDate.of(2026, 12, 20)
        assertEquals(
            listOf(BatchDay(nineteenth, listOf(morning)), BatchDay(twentieth, listOf(evening, noon))),
            byDay(all, paris),
        )
        assertEquals(
            listOf(BatchDay(nineteenth, listOf(morning, evening)), BatchDay(twentieth, listOf(noon))),
            byDay(all, utc),
        )
    }

    @Test
    fun `the days on each side of a clock change are 23 and 25 hours long`() {
        // Paris leaves summer time on 25 October 2026 and enters it on 28 March 2027.
        val autumn = listOf(item("a", "2026-10-24T22:00:00Z"), item("b", "2026-10-25T22:59:59Z"), item("c", "2026-10-25T23:00:00Z"))
        assertEquals(listOf(listOf("a", "b"), listOf("c")), byDay(autumn, paris).map { day -> day.items.map { it.snapId } })
        val spring = listOf(item("a", "2027-03-27T23:00:00Z"), item("b", "2027-03-28T21:59:59Z"), item("c", "2027-03-28T22:00:00Z"))
        assertEquals(listOf(listOf("a", "b"), listOf("c")), byDay(spring, paris).map { day -> day.items.map { it.snapId } })
    }

    // ---- What TalkBack hears ----

    @Test
    fun `a quarter of the batch is announced at a time, and the end`() {
        assertEquals(
            listOf(0, 0, 0, 0, 0, 5, 5, 5, 5, 5, 10, 10, 10, 10, 10, 15, 15, 15, 15, 15, 20),
            (0..20).map { announcedKept(it, 20) },
        )
        assertEquals(listOf(0, 1, 2, 3), (0..3).map { announcedKept(it, 3) })
        assertEquals(listOf(0, 0, 2, 2, 4, 4, 6), (0..6).map { announcedKept(it, 6) })
    }

    // ---- keepBatch ----

    /** What [keepBatch] said of each photo, the last word of it. */
    private class Told {
        val all = mutableListOf<BatchItem>()

        fun last(id: String) = all.last { it.snapId == id }
    }

    @Test
    fun `never more than two are kept at once`() =
        runTest {
            var going = 0
            var most = 0
            val kept = mutableListOf<String>()
            keepBatch(
                items(7),
                keep = { item ->
                    going += 1
                    most = maxOf(most, going)
                    delay(10)
                    going -= 1
                    kept += item.snapId
                    item.snapId
                },
                onChange = {},
            )
            assertEquals(2, most)
            assertEquals(7, kept.toSet().size)
        }

    @Test
    fun `the third of six fails, and the five others are kept`() =
        runTest {
            val told = Told()
            keepBatch(
                items(6),
                keep = { if (it.snapId == "p2") throw IOException("offline") else "moment-${it.snapId}" },
                onChange = { told.all += it },
            )
            assertEquals(
                listOf("moment-p0", "moment-p1", null, "moment-p3", "moment-p4", "moment-p5"),
                (0..5).map { told.last("p$it").momentId },
            )
            assertEquals(listOf(BatchStatus.SENDING, BatchStatus.FAILED), told.all.filter { it.snapId == "p2" }.map { it.status })
        }

    @Test
    fun `only those not kept are tried again, under the same id`() =
        runTest {
            val list =
                items(3).mapIndexed { i, it ->
                    if (i ==
                        1
                    ) {
                        it.copy(status = BatchStatus.FAILED)
                    } else {
                        it.copy(status = BatchStatus.KEPT)
                    }
                }
            val tried = mutableListOf<String>()
            keepBatch(list, keep = { it.snapId.also(tried::add) }, onChange = {})
            assertEquals(listOf("p1"), tried)
        }

    @Test
    fun `told to stop, no other photo starts and those under way finish`() =
        runTest {
            var isStopped = false
            val gate = CompletableDeferred<Unit>()
            val told = Told()
            val run =
                launch {
                    keepBatch(
                        items(5),
                        isStopped = { isStopped },
                        keep = {
                            gate.await()
                            it.snapId
                        },
                        onChange = { told.all += it },
                    )
                }
            advanceUntilIdle()
            isStopped = true
            gate.complete(Unit)
            run.join()
            assertEquals(setOf("p0", "p1"), told.all.map { it.snapId }.toSet())
            assertTrue(listOf("p0", "p1").all { told.last(it).status == BatchStatus.KEPT })
        }

    @Test
    fun `a request the client gave up is a failure of that photo, and not the end of the run`() =
        runTest {
            val told = Told()
            keepBatch(
                items(4),
                keep = { if (it.snapId == "p0") throw CancellationException("dropped") else it.snapId },
                onChange = { told.all += it },
            )
            assertEquals(BatchStatus.FAILED, told.last("p0").status)
            assertNull(told.last("p0").momentId)
            assertTrue((1..3).all { told.last("p$it").status == BatchStatus.KEPT })
        }

    @Test
    fun `a cancellation of the run itself goes through`() =
        runTest {
            val told = Told()
            val run = launch { keepBatch(items(3), keep = { CompletableDeferred<String>().await() }, onChange = { told.all += it }) }
            advanceUntilIdle()
            run.cancel()
            run.join()
            assertTrue(run.isCancelled)
            assertTrue(told.all.none { it.status == BatchStatus.FAILED })
        }
}
