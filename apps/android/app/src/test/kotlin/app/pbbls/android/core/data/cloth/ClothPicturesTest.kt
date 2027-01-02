package app.pbbls.android.core.data.cloth

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothMark
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.data.stones.StoneGlException
import app.pbbls.android.testing.FakeClothPictureStore
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val REST = 20_000L

/** Bare cloth under one name: [number] tells the jobs apart, as a person would. */
private fun job(number: Int = 1) =
    ClothJob(
        ClothBand(
            width = 200.0,
            height = 146.0,
            centre = 76.0,
            ends = false,
            marks = listOf(ClothMark(x = 100.0, side = 54.0, strokes = null)),
            names = ClothStrip(top = 108.0, height = 26.0, texts = listOf(ClothName("Person $number", x = 100.0, size = 16.0))),
        ),
        density = 3f,
        night = false,
    )

private fun lost() = StoneGlException("lost", lost = true)

private fun cannot() = StoneGlException("no GL", lost = false)

/** An engine that draws what the test says, when the test says. */
private class FakeStudios : ClothStudios {
    val painted = mutableListOf<ClothJob>()
    var opens = 0
    var closes = 0

    /** What was asked of the painter, in order. */
    val work = mutableListOf<String>()
    var prepares = 0
    val prepareErrors = ArrayDeque<Throwable>()
    val openErrors = ArrayDeque<Throwable>()
    val paintErrors = ArrayDeque<Throwable>()
    val bad = mutableMapOf<ClothJob, Throwable>()

    /** The side of what it draws from now on, in pixels. */
    var side = 32

    private var gate: CompletableDeferred<Unit>? = null

    /** Openings and paints wait for [release]. */
    fun hold() {
        gate = CompletableDeferred()
    }

    fun release() {
        val held = gate
        gate = null
        held?.complete(Unit)
    }

    override suspend fun open(): ClothPainting {
        opens++
        gate?.await()
        openErrors.removeFirstOrNull()?.let { throw it }
        return object : ClothPainting {
            override suspend fun paint(job: ClothJob): Bitmap {
                painted += job
                work += "paint"
                gate?.await()
                (bad[job] ?: paintErrors.removeFirstOrNull())?.let { throw it }
                return createBitmap(side, side)
            }

            override suspend fun prepare() {
                prepares++
                work += "prepare"
                gate?.await()
                prepareErrors.removeFirstOrNull()?.let { throw it }
            }

            override suspend fun close() {
                closes++
            }
        }
    }
}

private val NAMES =
    object : ClothNames {
        override fun sewn(
            name: String,
            size: Double,
            widest: Double,
        ) = name

        override fun width(
            text: String,
            size: Double,
        ) = 1.0
    }

private class Bench(
    private val test: TestScope,
    ring: (List<RingPebble>) -> List<ClothSeat> = { emptyList() },
) {
    val studios = FakeStudios()
    val store = FakeClothPictureStore()
    private val dispatcher = StandardTestDispatcher(test.testScheduler)
    val pictures = ClothPictures(studios, store, NAMES, ring, CoroutineScope(SupervisorJob() + dispatcher), dispatcher)

    /** One who asks: what it was given, and how to leave. */
    inner class Asker(
        val job: ClothJob,
    ) {
        val given = mutableListOf<ClothPicture>()
        val last get() = given.lastOrNull()
        val image get() = (last as? ClothPicture.Ready)?.image
        private val collecting: Job = test.backgroundScope.launch(dispatcher) { pictures.ask(job).collect { given += it } }

        fun leave() = collecting.cancel()
    }

    fun ask(number: Int = 1) = Asker(job(number))

    fun run() = test.runCurrent()

    fun after(ms: Long) {
        test.advanceTimeBy(ms)
        test.runCurrent()
    }

    fun ready(number: Int) = pictures.peek(job(number)) is ClothPicture.Ready
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClothPicturesTest {
    private fun bench(block: Bench.() -> Unit) = runTest { Bench(this).block() }

    @Test
    fun `two asks for one picture share one drawing, which is then in memory and on the device`() =
        bench {
            val one = ask()
            val other = ask()
            run()

            assertNotNull(one.image)
            assertSame(one.last, other.last)
            assertSame(one.last, pictures.peek(job()))
            assertEquals(listOf(job()), studios.painted)
            assertEquals(1, store.kept.files.size)
        }

    @Test
    fun `one picture is drawn at a time, the first asked first`() =
        bench {
            studios.hold()
            ask(1)
            ask(2)
            ask(3)
            run()
            assertEquals(1, studios.opens)
            assertEquals(emptyList<ClothJob>(), studios.painted)

            studios.release()
            run()

            assertEquals(listOf(job(1), job(2), job(3)), studios.painted)
            assertEquals(1, studios.opens)
        }

    @Test
    fun `a picture kept on the device is not drawn`() =
        bench {
            store.kept.files[job().key] = createBitmap(8, 8)

            val asker = ask()
            run()

            assertNotNull(asker.image)
            assertEquals(0, studios.opens)
        }

    @Test
    fun `nothing is opened nor read until a picture is asked for`() =
        bench {
            pictures.setPaused(true)
            pictures.setPaused(false)
            assertEquals(ClothPicture.Waiting, pictures.peek(job()))
            run()
            assertEquals(0, studios.opens)
            assertEquals(emptyList<String>(), store.kept.reads)

            ask()
            run()
            assertEquals(1, studios.opens)
        }

    @Test
    fun `one who asked and left takes nothing from the other`() =
        bench {
            studios.hold()
            val gone = ask()
            val stays = ask()
            run()
            gone.leave()
            run()
            studios.release()
            run()

            assertNotNull(stays.image)
            assertEquals(1, studios.painted.size)
        }

    @Test
    fun `a picture nobody waits for is not begun, but one begun is finished and kept`() =
        bench {
            studios.hold()
            val first = ask(1)
            run()
            val second = ask(2)
            run()
            second.leave()
            run()
            studios.release()
            run()
            assertNotNull(first.image)

            studios.hold()
            val third = ask(3)
            run()
            third.leave()
            run()
            studios.release()
            run()

            assertTrue(ready(3))
            assertEquals(listOf(job(1), job(3)), studios.painted)
            assertEquals(2, store.kept.files.size)
        }

    @Test
    fun `whoever looked is told when the picture comes, and when it is forgotten`() =
        runTest {
            val bench = Bench(this)
            val seen = mutableListOf<ClothPicture>()
            backgroundScope.launch { snapshotFlow { bench.pictures.peek(job()) }.collect { seen += it } }
            runCurrent()

            bench.ask()
            runCurrent()
            Snapshot.sendApplyNotifications()
            runCurrent()
            bench.pictures.forget()
            Snapshot.sendApplyNotifications()
            runCurrent()

            assertEquals(3, seen.size)
            assertEquals(ClothPicture.Waiting, seen[0])
            assertTrue(seen[1] is ClothPicture.Ready)
            assertEquals(ClothPicture.Waiting, seen[2])
        }

    @Test
    fun `a studio lost off the screen counts for nothing`() =
        bench {
            studios.paintErrors += List(4) { lost() }
            val asker = ask()
            repeat(4) { round ->
                studios.hold()
                pictures.setPaused(false)
                run()
                studios.release()
                studios.hold()
                run()
                assertEquals(round + 1, studios.painted.size)
                pictures.setPaused(true)
                studios.release()
                run()
            }

            pictures.setPaused(false)
            run()

            assertNotNull(asker.image)
        }

    @Test
    fun `nothing is drawn while paused, and the studio is closed`() =
        bench {
            ask(1)
            run()
            pictures.setPaused(true)
            run()
            assertEquals(1, studios.closes)

            val asker = ask(2)
            run()
            assertEquals(1, studios.painted.size)

            pictures.setPaused(false)
            run()
            assertNotNull(asker.image)
        }

    @Test
    fun `a drawing under way when the app goes is finished, then the studio closes`() =
        bench {
            studios.hold()
            val asker = ask()
            run()
            studios.release()
            studios.hold()
            run()
            pictures.setPaused(true)
            run()
            assertEquals(0, studios.closes)

            studios.release()
            run()

            assertNotNull(asker.image)
            assertEquals(1, studios.closes)
        }

    @Test
    fun `a job that cannot be drawn fails alone, and is not tried again`() =
        bench {
            studios.bad[job(1)] = IllegalStateException("bad")
            val bad = ask(1)
            val good = ask(2)
            run()
            assertEquals(ClothPicture.Failed, bad.last)
            assertEquals(ClothPicture.Failed, pictures.peek(job(1)))
            assertNotNull(good.image)

            bad.leave()
            pictures.trimMemory()
            val again = ask(1)
            run()

            assertEquals(ClothPicture.Failed, again.last)
            assertEquals(2, studios.painted.size)
        }

    // The painter lets out no OutOfMemoryError: it hands it on as a lost studio.
    @Test
    fun `a lack of memory is a lost studio, three times and the drawing stops`() =
        bench {
            studios.bad[job(1)] = StoneGlException("cloth: out of memory", lost = true, OutOfMemoryError())
            val asker = ask(1)
            run()
            val next = ask(2)
            run()

            assertEquals(ClothPicture.Failed, asker.last)
            assertEquals(ClothPicture.Failed, next.last)
            assertEquals(3, studios.painted.size)
        }

    @Test
    fun `three lost studios in a row stop the drawing, not the reading`() =
        bench {
            store.kept.files[job(3).key] = createBitmap(8, 8)
            studios.paintErrors += List(3) { lost() }
            val one = ask(1)
            val other = ask(2)
            run()
            assertEquals(ClothPicture.Failed, one.last)
            assertEquals(ClothPicture.Failed, other.last)
            assertEquals(3, studios.painted.size)

            val unkept = ask(4)
            val kept = ask(3)
            run()
            assertEquals(ClothPicture.Failed, unkept.last)
            assertNotNull(kept.image)

            // For the launch: a return to the app changes nothing.
            pictures.setPaused(true)
            pictures.setPaused(false)
            run()
            assertEquals(3, studios.painted.size)
        }

    @Test
    fun `a picture drawn in between starts the count again`() =
        bench {
            for (number in 1..3) {
                studios.paintErrors += listOf(lost(), lost())
                val asker = ask(number)
                run()
                assertNotNull(asker.image)
            }
        }

    @Test
    fun `a studio that will not open is asked again, each time later`() =
        bench {
            studios.openErrors += List(9) { lost() }
            val asker = ask()
            run()
            for ((tries, seconds) in listOf(3, 6, 12, 24, 48, 96, 192, 300, 300).withIndex()) {
                after(seconds * 1000L - 1)
                assertEquals(tries + 1, studios.opens)
                after(1)
                assertEquals(tries + 2, studios.opens)
            }

            assertNotNull(asker.image)
        }

    @Test
    fun `a phone that cannot draw is not asked again`() =
        bench {
            studios.openErrors += cannot()
            val one = ask(1)
            run()
            val other = ask(2)
            after(600_000)

            assertEquals(ClothPicture.Failed, one.last)
            assertEquals(ClothPicture.Failed, other.last)
            assertEquals(1, studios.opens)
        }

    @Test
    fun `an opening that fails off the screen neither waits nor counts`() =
        bench {
            studios.openErrors += List(4) { lost() }
            val asker = ask()
            repeat(3) { round ->
                studios.hold()
                pictures.setPaused(false)
                run()
                assertEquals(round + 1, studios.opens)
                pictures.setPaused(true)
                studios.release()
                run()
            }
            // The pause is over before the opening fails: it waits, and still the shortest time.
            studios.hold()
            pictures.setPaused(false)
            run()
            pictures.setPaused(true)
            pictures.setPaused(false)
            studios.release()
            run()
            assertEquals(4, studios.opens)

            after(3_000)

            assertNotNull(asker.image)
        }

    @Test
    fun `a pause ends the wait before another try`() =
        bench {
            studios.openErrors += lost()
            val asker = ask()
            run()
            pictures.setPaused(true)
            after(600_000)
            assertEquals(1, studios.opens)

            pictures.setPaused(false)
            run()

            assertNotNull(asker.image)
        }

    @Test
    fun `the studio closes after twenty seconds with nothing to draw, and opens again`() =
        bench {
            ask(1)
            run()
            after(REST - 1)
            assertEquals(0, studios.closes)

            // Work in between starts the rest again.
            ask(2)
            run()
            after(REST - 1)
            assertEquals(0, studios.closes)
            after(1)
            assertEquals(1, studios.closes)

            val third = ask(3)
            run()
            assertNotNull(third.image)
            assertEquals(2, studios.opens)
        }

    @Test
    fun `past 24 MB the longest unasked go, never one somebody shows`() =
        bench {
            // 4 MB each.
            studios.side = 1024
            val shown = ask(1)
            run()
            for (number in 2..8) {
                val asker = ask(number)
                run()
                asker.leave()
                run()
            }

            assertTrue(ready(1))
            assertFalse(ready(2))
            assertFalse(ready(3))
            assertTrue((4..8).all(::ready))
            assertNotNull(shown.image)
        }

    @Test
    fun `memory wanted back takes the studio and the pictures nobody shows`() =
        bench {
            ask(1)
            val gone = ask(2)
            run()
            gone.leave()
            run()

            pictures.trimMemory()
            run()

            assertTrue(ready(1))
            assertFalse(ready(2))
            assertEquals(1, studios.closes)
        }

    // Between sessions: the pictures bear people's names, none may pass from one account to the next.

    @Test
    fun `a sign-out drops a drawing under way, nothing of it given, in memory or on the device`() =
        bench {
            ask(9)
            run()
            studios.hold()
            val asker = ask(1)
            run()

            pictures.forget()
            store.clearAll()
            run()
            studios.release()
            run()

            assertTrue(asker.given.none { it is ClothPicture.Ready })
            assertFalse(ready(9))
            assertFalse(ready(1))
            assertTrue(store.kept.files.isEmpty())
            assertEquals(1, studios.closes)
        }

    @Test
    fun `a sign-out drops a write under way`() =
        bench {
            store.kept.writeGate = CompletableDeferred()
            ask()
            run()

            pictures.forget()
            store.clearAll()
            store.kept.writeGate!!.complete(Unit)
            run()

            assertTrue(store.kept.files.isEmpty())
        }

    @Test
    fun `a sign-out drops a picture being read`() =
        bench {
            store.kept.files[job().key] = createBitmap(8, 8)
            val gate = CompletableDeferred<Unit>()
            store.kept.readGate = gate
            val asker = ask()
            run()

            pictures.forget()
            gate.complete(Unit)
            run()

            assertTrue(asker.given.none { it is ClothPicture.Ready })
            assertFalse(ready(1))
            assertEquals(0, studios.opens)
        }

    @Test
    fun `a sign-out drops a studio being opened`() =
        bench {
            studios.hold()
            ask()
            run()

            pictures.forget()
            studios.release()
            run()

            assertEquals(1, studios.closes)
            assertEquals(emptyList<ClothJob>(), studios.painted)
        }

    @Test
    fun `between a sign-out and the next session, an ask gets nothing and leaves nothing until it starts`() =
        bench {
            pictures.forget()
            val asker = ask()
            run()
            assertEquals(listOf<ClothPicture>(ClothPicture.Waiting), asker.given)
            assertEquals(emptyList<String>(), store.kept.reads)
            assertEquals(0, studios.opens)
            assertTrue(store.kept.files.isEmpty())

            pictures.sessionStarted()
            run()

            assertNotNull(asker.image)
            assertEquals(1, store.kept.files.size)
        }

    @Test
    fun `a session starting with nothing forgotten changes nothing`() =
        bench {
            studios.hold()
            val asker = ask()
            run()
            pictures.sessionStarted()
            run()
            studios.release()
            run()

            assertNotNull(asker.image)
            assertEquals(listOf(job()), studios.painted)
        }

    // Saving a long band takes memory beside its picture, and so does drawing one: never both at once.

    /** A long band drawn and not yet saved, and a second one asked. */
    private fun Bench.secondWaits(): Bench.Asker {
        studios.side = 1200
        store.kept.writeGate = CompletableDeferred()
        val one = ask(1)
        run()
        assertNotNull(one.image)
        val other = ask(2)
        run()
        assertEquals(listOf(job(1)), studios.painted)
        // Waiting is not rest.
        after(REST * 2)
        assertEquals(0, studios.closes)
        return other
    }

    private fun Bench.saved() {
        store.kept.writeGate!!.complete(Unit)
        run()
    }

    private fun Bench.closesAtRest(closed: Int = 0) {
        after(REST - 1)
        assertEquals(closed, studios.closes)
        after(1)
        assertEquals(closed + 1, studios.closes)
    }

    @Test
    fun `a second long band is drawn once the first is saved, by the same studio`() =
        bench {
            val other = secondWaits()
            saved()

            assertNotNull(other.image)
            assertEquals(1, studios.opens)
            assertEquals(2, store.kept.files.size)
            closesAtRest()
        }

    @Test
    fun `small pieces do not wait for one another`() =
        bench {
            store.kept.writeGate = CompletableDeferred()
            ask(1)
            val other = ask(2)
            run()

            assertNotNull(other.image)
        }

    @Test
    fun `a long band that could not be saved lets the next be drawn`() =
        bench {
            store.kept.failure = IllegalStateException("disk")
            val other = secondWaits()
            saved()

            assertNotNull(other.image)
            closesAtRest()
        }

    @Test
    fun `a sign-out while a band waits gives it nothing, and leaves nothing running`() =
        bench {
            val other = secondWaits()
            pictures.forget()
            store.clearAll()
            saved()
            after(REST * 2)

            assertTrue(other.given.none { it is ClothPicture.Ready })
            assertTrue(store.kept.files.isEmpty())
            assertEquals(listOf(job(1)), studios.painted)
            assertEquals(1, studios.closes)
        }

    @Test
    fun `a pause while a band waits closes the studio, and the return draws it`() =
        bench {
            val other = secondWaits()
            pictures.setPaused(true)
            run()
            assertEquals(1, studios.closes)
            saved()
            assertEquals(listOf(job(1)), studios.painted)

            pictures.setPaused(false)
            run()

            assertNotNull(other.image)
            closesAtRest(closed = 1)
        }

    @Test
    fun `the studio closes at rest when whoever waited has left`() =
        bench {
            val other = secondWaits()
            other.leave()
            run()
            saved()

            closesAtRest()
            assertEquals(listOf(job(1)), studios.painted)
        }

    // The programs, built ahead of the first picture.

    @Test
    fun `preparing builds the programs once in a process, draws nothing, and rests`() =
        bench {
            pictures.prepare()
            pictures.prepare()
            run()
            assertEquals(1, studios.prepares)
            assertTrue(studios.painted.isEmpty())
            assertTrue(store.kept.files.isEmpty())
            after(REST)
            assertEquals(1, studios.closes)

            pictures.prepare()
            run()
            assertEquals(1, studios.prepares)
            assertEquals(1, studios.opens)
        }

    @Test
    fun `preparing gives way to a picture asked for, even one still being read`() =
        bench {
            val gate = CompletableDeferred<Unit>()
            store.kept.readGate = gate
            ask()
            run()
            pictures.prepare()
            run()
            assertEquals(0, studios.opens)

            gate.complete(Unit)
            run()

            assertEquals(listOf("paint", "prepare"), studios.work)
        }

    @Test
    fun `preparing goes on once a picture is found on the device`() =
        bench {
            store.kept.files[job().key] = createBitmap(8, 8)
            ask()
            pictures.prepare()
            run()

            assertEquals(listOf("prepare"), studios.work)
        }

    @Test
    fun `preparing waits out a pause`() =
        bench {
            pictures.setPaused(true)
            pictures.prepare()
            run()
            assertEquals(0, studios.opens)

            pictures.setPaused(false)
            run()
            assertEquals(1, studios.prepares)
        }

    @Test
    fun `a sign-out drops what was to be prepared, and nothing is before the next session`() =
        bench {
            pictures.setPaused(true)
            pictures.prepare()
            pictures.forget()
            pictures.setPaused(false)
            pictures.prepare()
            run()
            pictures.sessionStarted()
            run()
            assertEquals(0, studios.opens)

            pictures.prepare()
            run()
            assertEquals(1, studios.prepares)
        }

    @Test
    fun `a studio lost while preparing is opened again, and the third in a row is the last`() =
        bench {
            studios.prepareErrors += List(3) { lost() }
            pictures.prepare()
            run()
            assertEquals(3, studios.prepares)
            assertEquals(3, studios.closes)

            val asker = ask()
            run()
            assertEquals(ClothPicture.Failed, asker.last)
        }

    @Test
    fun `preparing that fails is not tried again, and takes nothing from the pictures`() =
        bench {
            studios.prepareErrors += cannot()
            pictures.prepare()
            run()
            pictures.prepare()
            val asker = ask()
            run()

            assertNotNull(asker.image)
            assertEquals(1, studios.prepares)
        }

    @Test
    fun `the era changes at each sign-out, and only then`() =
        bench {
            val first = pictures.era
            ask()
            run()
            pictures.setPaused(true)
            pictures.trimMemory()
            assertEquals(first, pictures.era)

            pictures.forget()
            assertEquals(first + 1, pictures.era)
            pictures.sessionStarted()
            assertEquals(first + 1, pictures.era)
        }
}
