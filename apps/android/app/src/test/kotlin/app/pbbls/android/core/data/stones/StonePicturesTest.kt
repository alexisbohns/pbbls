package app.pbbls.android.core.data.stones

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.StoneBirth
import app.pbbls.android.core.common.stones.StoneBirthClock
import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.StoneBirthFilm
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.testing.FakeStonePictureStore
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val MB = 1024 * 1024
private const val REST = 20_000L

private fun job(
    pebbleId: String,
    displayed: Int = 44,
) = StonePictureJob(StoneInputs(1, 2, listOf("joy"), emptyList(), pebbleId, displayed), density = 2f, night = false)

/** A picture of so many megabytes. */
private fun bitmap(megabytes: Int = 1): Bitmap = createBitmap(512, 512 * megabytes)

private fun lost() = StoneGlException("lost", lost = true)

/** A studio that draws when told, so that a test can look in between. Its work is done on [thread], as the real one's. */
private class StudioByHand(
    private val thread: CoroutineDispatcher,
) : StoneStudios {
    /** What was asked of the studios, in order: pebbles, and `prepare <material>`. */
    val asked = mutableListOf<String>()
    val densities = mutableListOf<Float>()
    private val answers = mutableListOf<CompletableDeferred<Bitmap?>>()

    /** What happened to the studios, in order. */
    val life = mutableListOf<String>()

    /** What the next openings throw; none left, they succeed. */
    val refusals = ArrayDeque<Exception>()
    var openGate: CompletableDeferred<Unit>? = null

    /** What the next studio says of the matters to try last. */
    var doubtful = emptySet<StoneMaterial>()

    /** Answers by itself when set. */
    var drawsAtOnce: (() -> Bitmap)? = null

    val opened get() = life.count { it == "open" }
    val closed get() = life.count { it == "close" }

    override suspend fun open(): StoneStudio =
        withContext(thread) {
            life += "open"
            openGate?.await()
            refusals.removeFirstOrNull()?.let { throw it }
            object : StoneStudio {
                override val doubtful = this@StudioByHand.doubtful

                override suspend fun paint(job: StonePictureJob): Bitmap? {
                    densities += job.density
                    return work(job.inputs.pebbleId)
                }

                override suspend fun prepare(material: StoneMaterial) {
                    work("prepare ${material.id}")
                }

                override suspend fun light(job: StonePictureJob): StudioLight? {
                    val pebble = job.inputs.pebbleId
                    return if (work("light $pebble") == null) null else Lit(pebble)
                }

                override suspend fun birth(job: StonePictureJob): StudioBirth? {
                    val pebble = job.inputs.pebbleId
                    return if (work("birth $pebble") == null) null else Born(pebble)
                }

                override suspend fun prepareBirth(like: StoneInputs) {
                    work("prepare birth ${like.pebbleId}")
                }

                override suspend fun close() = withContext(thread) { life += "close" }.let {}
            }
        }

    private inner class Lit(
        private val pebble: String,
    ) : StudioLight {
        override suspend fun draw(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ): Bitmap = work("lean $pebble ${lean.first}" + if (isMoving) "" else " still")!!

        override suspend fun close() = withContext(thread) { life += "dark $pebble" }.let {}
    }

    private inner class Born(
        private val pebble: String,
    ) : StudioBirth {
        override val film =
            StoneBirthFilm(
                StoneBirth.DAWN,
                StoneBirthClock(emptyList(), 1.0, 1.0, 3.0, emptyList(), 0.02, emptyList()),
                StoneBirthFeel(emptyList(), emptyList()),
            )

        override suspend fun draw(seconds: Double): Bitmap = work("image $pebble $seconds")!!

        override suspend fun close() = withContext(thread) { life += "over $pebble" }.let {}
    }

    private suspend fun work(what: String): Bitmap? =
        withContext(thread) {
            asked += what
            drawsAtOnce?.invoke() ?: CompletableDeferred<Bitmap?>().also { answers += it }.await()
        }

    fun answer(picture: Bitmap? = bitmap()) = answers.removeAt(0).complete(picture)

    fun fail(error: Exception) = answers.removeAt(0).completeExceptionally(error)
}

/**
 * `Dispatchers.Main.immediate` on virtual time: what is resumed from the main thread runs on the spot, what comes from
 * another waits its turn. `UnconfinedTestDispatcher` would run both at once.
 */
@OptIn(InternalCoroutinesApi::class)
private class ImmediateMain(
    private val queue: TestDispatcher,
) : CoroutineDispatcher(),
    Delay by queue {
    private var isRunning = false

    override fun isDispatchNeeded(context: CoroutineContext) = !isRunning

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) = queue.dispatch(context) {
        isRunning = true
        try {
            block.run()
        } finally {
            isRunning = false
        }
    }
}

/**
 * Every test runs twice: on a main thread that queues what is launched, and on one that runs it on the spot when it is
 * already there, as `Dispatchers.Main.immediate` does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StonePicturesTest(
    private val immediate: Boolean,
) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "immediate = {0}")
        fun threads() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    private inner class World(
        test: TestScope,
    ) {
        val other = StandardTestDispatcher(test.testScheduler)
        val main =
            CoroutineScope(
                SupervisorJob() +
                    StandardTestDispatcher(test.testScheduler).let { if (immediate) ImmediateMain(it) else it },
            )
        val studio = StudioByHand(other)
        val store = FakeStonePictureStore(other)
        val pictures = newLaunch()

        /** The same phone, another process. */
        fun newLaunch() = StonePictures(studio, store, main, other)

        /** Collects a picture until the job is cancelled. What it saw goes in [seen]. */
        fun ask(
            job: StonePictureJob,
            seen: MutableList<StonePicture> = mutableListOf(),
            from: StonePictures = pictures,
            away: () -> Float = { 0f },
        ): Job = main.launch { from.ask(job, away).collect { seen += it } }
    }

    private fun world(test: suspend TestScope.(World) -> Unit) =
        runTest {
            val world = World(this)
            try {
                test(world)
            } finally {
                world.main.cancel()
            }
        }

    private fun StonePictures.isReady(job: StonePictureJob) = (peek(job) as? StonePicture.Ready)?.exact == true

    @Test
    fun `memory, then the device, then the studio`() =
        world { w ->
            val seen = mutableListOf<StonePicture>()
            val picture = bitmap()
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            w.ask(job("a"), seen)
            runCurrent()
            assertEquals(listOf(job("a").key), w.store.reads)
            assertEquals(listOf("a"), w.studio.asked)
            w.studio.answer(picture)
            runCurrent()
            assertEquals(2, seen.size)
            assertSame(StonePicture.Waiting, seen[0])
            assertSame(picture, (seen[1] as StonePicture.Ready).image.asAndroidBitmap())
            assertTrue(w.pictures.isReady(job("a")))
            assertEquals(setOf(job("a").key), w.store.files.keys)

            w.ask(job("a"))
            runCurrent()
            assertEquals("from memory", 1, w.store.reads.size)

            val later = w.newLaunch()
            w.ask(job("a"), from = later)
            runCurrent()
            assertTrue(later.isReady(job("a")))
            assertEquals("from the device", listOf("a"), w.studio.asked)
        }

    @Test
    fun `nothing is read nor opened before the first ask`() =
        world { w ->
            w.pictures.setPaused(false)
            w.pictures.peek(job("a"))
            w.pictures.forget()
            w.pictures.trimMemory()
            advanceUntilIdle()
            assertEquals(emptyList<String>(), w.studio.life)
            assertEquals(emptyList<String>(), w.store.reads)
        }

    @Test
    fun `one at a time, the nearest first, by where they are now`() =
        world { w ->
            var far = 900f
            w.ask(job("far")) { far }
            w.ask(job("near")) { 10f }
            w.ask(job("middle")) { 300f }
            runCurrent()
            assertEquals(listOf("near"), w.studio.asked)
            // The person scrolls while it draws.
            far = 0f
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("near", "far"), w.studio.asked)
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("near", "far", "middle"), w.studio.asked)
        }

    @Test
    fun `the nearest is chosen once the studio is ready`() =
        world { w ->
            w.studio.openGate = CompletableDeferred()
            var a = 0f
            w.ask(job("a")) { a }
            w.ask(job("b")) { 10f }
            runCurrent()
            a = 500f
            w.studio.openGate!!.complete(Unit)
            runCurrent()
            assertEquals(listOf("b"), w.studio.asked)
        }

    @Test
    fun `a place that cannot say where it is comes last and is drawn all the same`() =
        world { w ->
            w.ask(job("gone")) { error("not attached") }
            w.ask(job("nowhere")) { Float.NaN }
            w.ask(job("b")) { 10f }
            runCurrent()
            repeat(3) {
                w.studio.answer()
                runCurrent()
            }
            assertEquals("b", w.studio.asked.first())
            assertEquals(setOf("b", "gone", "nowhere"), w.studio.asked.toSet())
        }

    @Test
    fun `a stone shown in two places is drawn once, at the job's density`() =
        world { w ->
            w.ask(job("a"))
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("a"), w.studio.asked)
            assertEquals(listOf(2f), w.studio.densities)
        }

    @Test
    fun `what nobody waits for any more is not drawn`() =
        world { w ->
            w.ask(job("a"))
            val b = w.ask(job("b")) { 1f }
            runCurrent()
            b.cancel()
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("a"), w.studio.asked)
        }

    @Test
    fun `a stone let go while it is drawn is kept`() =
        world { w ->
            val a = w.ask(job("a"))
            runCurrent()
            a.cancel()
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
            assertEquals(1, w.store.files.size)
        }

    @Test
    fun `the same stone at another size stands in`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a", displayed = 56))
            runCurrent()
            w.studio.drawsAtOnce = null

            val large = job("a", displayed = 240)
            assertFalse((w.pictures.peek(large) as StonePicture.Ready).exact)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("b", displayed = 240)))
            val seen = mutableListOf<StonePicture>()
            w.ask(large, seen)
            runCurrent()
            assertEquals("drawn all the same", listOf("a", "a"), w.studio.asked)
            w.studio.answer()
            runCurrent()
            assertEquals(listOf(false, true), seen.map { (it as StonePicture.Ready).exact })
        }

    @Test
    fun `a size that arrives stands in for one that waits`() =
        world { w ->
            val seen = mutableListOf<StonePicture>()
            w.ask(job("a", displayed = 56)) { 0f }
            w.ask(job("a", displayed = 240), seen) { 1f }
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertSame(StonePicture.Waiting, seen[0])
            assertFalse((seen[1] as StonePicture.Ready).exact)
        }

    @Test
    fun `memory is held to 20 MB, the longest unasked going first`() =
        world { w ->
            w.studio.drawsAtOnce = { bitmap(megabytes = 5) }
            val asks = listOf("a", "b", "c", "d").associateWith { w.ask(job(it)) }
            runCurrent()
            // The first asked is the last let go.
            for (id in listOf("b", "c", "a")) {
                asks.getValue(id).cancel()
                runCurrent()
            }
            assertTrue("at the limit, nothing goes", listOf("a", "b", "c", "d").all { w.pictures.isReady(job(it)) })

            w.ask(job("e"))
            runCurrent()
            assertEquals(listOf("a", "c", "d", "e"), listOf("a", "b", "c", "d", "e").filter { w.pictures.isReady(job(it)) })
        }

    @Test
    fun `a picture that stands in is not let go`() =
        world { w ->
            w.studio.drawsAtOnce = { bitmap(megabytes = 5) }
            val small = w.ask(job("a", displayed = 56))
            runCurrent()
            small.cancel()
            // The large one waits: nothing is drawn, and the rest comes from the device.
            w.pictures.setPaused(true)
            val large = w.ask(job("a", displayed = 240))
            for (id in listOf("b", "c", "d", "e")) {
                w.store.files[job(id).key] = bitmap(megabytes = 5)
                w.ask(job(id))
            }
            runCurrent()
            assertTrue(w.pictures.isReady(job("a", displayed = 56)))
            w.pictures.trimMemory()
            assertTrue(w.pictures.isReady(job("a", displayed = 56)))

            large.cancel()
            runCurrent()
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a", displayed = 56)))
        }

    @Test
    fun `what is shown stays, even over the limit`() =
        world { w ->
            w.studio.drawsAtOnce = { bitmap(megabytes = 12) }
            val a = w.ask(job("a"))
            w.ask(job("b"))
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")) && w.pictures.isReady(job("b")))
            a.cancel()
            runCurrent()
            assertFalse(w.pictures.isReady(job("a")))
            assertTrue(w.pictures.isReady(job("b")))
        }

    @Test
    fun `the studio closes after 20 s of rest, and nothing runs any more`() =
        world { w ->
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            advanceTimeBy(REST - 1)
            runCurrent()
            assertEquals(0, w.studio.closed)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, w.studio.closed)
            val now = currentTime
            advanceUntilIdle()
            assertEquals("no timer is left", now, currentTime)

            w.ask(job("b"))
            runCurrent()
            assertEquals(2, w.studio.opened)
        }

    @Test
    fun `a stone asked for during the rest puts it off`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            runCurrent()
            advanceTimeBy(REST - 1)
            w.ask(job("b"))
            runCurrent()
            advanceTimeBy(REST - 1)
            runCurrent()
            assertEquals(listOf("open"), w.studio.life)
        }

    @Test
    fun `a pause closes the studio, and nothing is drawn until the app is back`() =
        world { w ->
            w.ask(job("a"))
            w.ask(job("b")) { 1f }
            runCurrent()
            w.pictures.setPaused(true)
            w.studio.answer()
            runCurrent()
            assertTrue("what was under way is kept", w.pictures.isReady(job("a")))
            assertEquals(1, w.studio.closed)
            advanceUntilIdle()
            assertEquals(listOf("a"), w.studio.asked)

            w.pictures.setPaused(false)
            runCurrent()
            assertEquals(listOf("a", "b"), w.studio.asked)
        }

    @Test
    fun `a pause closes a studio at rest at once`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            runCurrent()
            w.pictures.setPaused(true)
            runCurrent()
            assertEquals(1, w.studio.closed)
            assertEquals(0, currentTime)
        }

    @Test
    fun `a stone let go while its studio is lost is not drawn again`() =
        world { w ->
            val a = w.ask(job("a"))
            runCurrent()
            a.cancel()
            runCurrent()
            w.studio.fail(lost())
            advanceUntilIdle()
            assertEquals(listOf("a"), w.studio.asked)
            w.ask(job("a"))
            runCurrent()
            assertEquals("read anew", 2, w.store.reads.size)
        }

    @Test
    fun `a pause while the studio opens closes it`() =
        world { w ->
            w.studio.openGate = CompletableDeferred()
            w.ask(job("a"))
            runCurrent()
            w.pictures.setPaused(true)
            w.studio.openGate!!.complete(Unit)
            runCurrent()
            assertEquals(listOf("open", "close"), w.studio.life)
            assertEquals(emptyList<String>(), w.studio.asked)
        }

    /** Loses the studio under each stone drawn, so many times. */
    private fun TestScope.lose(
        world: World,
        times: Int,
    ) = repeat(times) {
        world.studio.fail(lost())
        runCurrent()
    }

    @Test
    fun `three stones that lose the studio in a row give up, and coming back to the app tries again`() =
        world { w ->
            listOf("a", "b", "c", "d").forEachIndexed { i, id -> w.ask(job(id)) { i.toFloat() } }
            runCurrent()
            lose(w, times = 4)
            assertEquals(listOf("a", "a", "b", "b", "c"), w.studio.asked)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("c")))
            assertSame(StonePicture.Waiting, w.pictures.peek(job("d")))
            lose(w, times = 1)
            assertEquals(5, w.studio.closed)
            w.ask(job("e")) { 4f }
            advanceUntilIdle()
            assertTrue(listOf("a", "b", "c", "d", "e").all { w.pictures.peek(job(it)) === StonePicture.Failed })
            assertEquals(5, w.studio.opened)

            w.pictures.setPaused(true)
            w.pictures.setPaused(false)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            w.studio.drawsAtOnce = ::bitmap
            runCurrent()
            assertTrue(listOf("a", "b", "c", "d", "e").all { w.pictures.isReady(job(it)) })
        }

    @Test
    fun `a stone that loses the studio each time does not stop the others`() =
        world { w ->
            w.ask(job("a"))
            w.ask(job("b")) { 1f }
            w.ask(job("c")) { 2f }
            runCurrent()
            lose(w, times = 1)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            lose(w, times = 1)
            assertSame(StonePicture.Failed, w.pictures.peek(job("a")))
            w.studio.drawsAtOnce = ::bitmap
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("b")) && w.pictures.isReady(job("c")))
            assertEquals(listOf("a", "a", "b", "c"), w.studio.asked)

            w.pictures.setPaused(true)
            w.pictures.setPaused(false)
            runCurrent()
            assertTrue("tried again", w.pictures.isReady(job("a")))
        }

    @Test
    fun `a stone failed for its losses and let go is tried again once the app is back`() =
        world { w ->
            val a = w.ask(job("a"))
            runCurrent()
            lose(w, times = 2)
            a.cancel()
            runCurrent()
            assertSame(StonePicture.Failed, w.pictures.peek(job("a")))
            w.pictures.setPaused(true)
            w.pictures.setPaused(false)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
        }

    @Test
    fun `a matter that loses the studio each time is left there`() =
        world { w ->
            w.pictures.prepare(linkedSetOf(StoneMaterial.ONYX, StoneMaterial.MALACHITE))
            for (id in listOf("a", "b", "c")) {
                w.ask(job(id))
                runCurrent()
                w.studio.answer()
                runCurrent()
                // Under the matter that follows. The next stone opens the next studio.
                if (id != "c") lose(w, times = 1)
            }
            assertEquals(listOf("a", "prepare onyx", "b", "prepare onyx", "c", "prepare malachite"), w.studio.asked)
        }

    @Test
    fun `a stone drawn in between starts the count of losses again`() =
        world { w ->
            listOf("a", "b", "c", "d", "e").forEachIndexed { i, id -> w.ask(job(id)) { i.toFloat() } }
            runCurrent()
            lose(w, times = 4)
            w.studio.answer()
            runCurrent()
            lose(w, times = 2)
            assertEquals(listOf("a", "a", "b", "b", "c", "d", "d", "e"), w.studio.asked)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("e")))
        }

    @Test
    fun `a studio that has given up still shows kept pictures`() =
        world { w ->
            w.studio.refusals += StoneGlException("no ES 3", lost = false)
            w.store.files[job("kept").key] = bitmap()
            w.ask(job("new"))
            runCurrent()
            assertSame(StonePicture.Failed, w.pictures.peek(job("new")))
            w.ask(job("kept"))
            runCurrent()
            assertTrue(w.pictures.isReady(job("kept")))
        }

    @Test
    fun `a phone that cannot draw is not asked again`() =
        world { w ->
            w.studio.refusals += StoneGlException("no ES 3", lost = false)
            w.ask(job("a"))
            runCurrent()
            w.pictures.setPaused(true)
            w.pictures.setPaused(false)
            advanceUntilIdle()
            assertEquals(1, w.studio.opened)
            assertSame(StonePicture.Failed, w.pictures.peek(job("a")))
        }

    @Test
    fun `one stone that fails does not stop the others`() =
        world { w ->
            w.ask(job("a"))
            w.ask(job("b")) { 1f }
            w.ask(job("c")) { 2f }
            runCurrent()
            w.studio.fail(IllegalStateException("shader"))
            runCurrent()
            // A matter this phone does not draw.
            w.studio.answer(null)
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertSame(StonePicture.Failed, w.pictures.peek(job("a")))
            assertSame(StonePicture.Failed, w.pictures.peek(job("b")))
            assertTrue(w.pictures.isReady(job("c")))
            assertEquals(1, w.studio.opened)
        }

    @Test
    fun `a studio that does not open is asked again, later and later`() =
        world { w ->
            repeat(20) { w.studio.refusals += lost() }
            w.ask(job("a"))
            runCurrent()
            val waits = mutableListOf<Long>()
            repeat(9) { i ->
                assertEquals(i + 1, w.studio.opened)
                val before = currentTime
                while (w.studio.opened == i + 1) {
                    advanceTimeBy(1000)
                    runCurrent()
                }
                waits += (currentTime - before) / 1000
            }
            assertEquals(listOf<Long>(3, 6, 12, 24, 48, 96, 192, 300, 300), waits)
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))

            w.studio.refusals.clear()
            w.pictures.setPaused(true)
            advanceUntilIdle()
            assertEquals("not while the app is away", 10, w.studio.opened)
            w.pictures.setPaused(false)
            runCurrent()
            assertEquals("at once when it is back", listOf("a"), w.studio.asked)
        }

    @Test
    fun `a device that keeps nothing only means drawing`() =
        world { w ->
            w.store.failure = IllegalStateException("full")
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
        }

    @Test
    fun `a lack of memory while reading or writing only means drawing`() =
        world { w ->
            w.store.failure = OutOfMemoryError()
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
        }

    @Test
    fun `signing out during a draw of a stone still shown, it is drawn again and never written`() =
        world { w ->
            val seen = mutableListOf<StonePicture>()
            w.ask(job("a"), seen)
            runCurrent()
            w.pictures.forget()
            w.store.clearAll()
            w.studio.answer(bitmap())
            runCurrent()
            assertTrue("the late one is dropped", seen.all { it === StonePicture.Waiting })
            assertEquals(listOf("a", "a"), w.studio.asked)
            val anew = bitmap()
            w.studio.answer(anew)
            advanceUntilIdle()
            assertSame(anew, (seen.last() as StonePicture.Ready).image.asAndroidBitmap())
            assertEquals(emptySet<String>(), w.store.files.keys)
        }

    @Test
    fun `signing out during a draw, the picture is neither shown nor written`() =
        world { w ->
            val seen = mutableListOf<StonePicture>()
            val a = w.ask(job("a"), seen)
            runCurrent()
            a.cancel()
            runCurrent()
            w.pictures.forget()
            w.store.clearAll()
            w.studio.answer()
            advanceUntilIdle()
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            assertEquals(emptySet<String>(), w.store.files.keys)
            assertEquals(listOf("open", "close"), w.studio.life)
            assertTrue(seen.all { it === StonePicture.Waiting })
        }

    @Test
    fun `signing out as a picture arrives, it is not written after the clearing`() =
        world { w ->
            w.store.writeGate = CompletableDeferred()
            // In the same instant as the picture is shown.
            w.main.launch {
                w.pictures.ask(job("a")) { 0f }.first { it is StonePicture.Ready }
                w.pictures.forget()
                w.store.clearAll()
            }
            runCurrent()
            w.studio.answer()
            runCurrent()
            w.store.writeGate!!.complete(Unit)
            runCurrent()
            assertEquals(1, w.store.clearAllCount)
            assertEquals(emptySet<String>(), w.store.files.keys)
        }

    @Test
    fun `signing out just after a picture arrives, it is not written after the clearing`() =
        world { w ->
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            // Queued behind the picture, ahead of anything the picture starts.
            w.other.dispatch(EmptyCoroutineContext) {
                w.main.launch {
                    w.pictures.forget()
                    w.store.clearAll()
                }
            }
            runCurrent()
            assertEquals(1, w.store.clearAllCount)
            assertEquals(emptySet<String>(), w.store.files.keys)
        }

    @Test
    fun `signing out during a read, the picture is dropped`() =
        world { w ->
            w.store.files[job("a").key] = bitmap()
            w.store.readGate = CompletableDeferred()
            w.store.files[job("b").key] = bitmap()
            val seen = mutableListOf<StonePicture>()
            w.ask(job("a"), seen)
            val b = w.ask(job("b"))
            runCurrent()
            b.cancel()
            runCurrent()
            w.pictures.forget()
            w.store.readGate!!.complete(Unit)
            runCurrent()
            assertEquals("drawn anew", listOf("a"), w.studio.asked)
            assertTrue(seen.all { it === StonePicture.Waiting })
            assertSame(StonePicture.Waiting, w.pictures.peek(job("b")))
        }

    @Test
    fun `what is still shown after a sign-out is drawn again and never written`() =
        world { w ->
            val seen = mutableListOf<StonePicture>()
            val a = w.ask(job("a"), seen)
            // A stand-in must not outlive it either.
            val large = w.ask(job("a", displayed = 240)) { 1f }
            runCurrent()
            w.studio.answer()
            runCurrent()
            w.studio.answer()
            runCurrent()
            large.cancel()
            runCurrent()
            w.pictures.forget()
            w.store.clearAll()
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            runCurrent()
            assertSame(StonePicture.Waiting, seen.last())
            w.studio.answer()
            runCurrent()
            assertTrue((seen.last() as StonePicture.Ready).exact)
            assertEquals(emptySet<String>(), w.store.files.keys)

            // Once off the screen it is gone, and the next one to ask has it kept.
            a.cancel()
            runCurrent()
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(setOf(job("a").key), w.store.files.keys)
        }

    @Test
    fun `warm returns once the picture is written`() =
        world { w ->
            w.store.writeGate = CompletableDeferred()
            val warm = w.main.launch { w.pictures.warm(job("a"), patienceMs = 5000) }
            w.ask(job("b")) { 1f }
            runCurrent()
            assertEquals("the nearest of all", listOf("a"), w.studio.asked)
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
            assertFalse(warm.isCompleted)
            w.store.writeGate!!.complete(Unit)
            runCurrent()
            assertTrue(warm.isCompleted)
        }

    @Test
    fun `warm does not take a stand-in for the picture`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a", displayed = 56))
            runCurrent()
            w.studio.drawsAtOnce = null
            val warm = w.main.launch { w.pictures.warm(job("a", displayed = 240), patienceMs = 5000) }
            runCurrent()
            assertFalse(warm.isCompleted)
        }

    @Test
    fun `warm returns on a failure though another size stands in`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a", displayed = 56))
            runCurrent()
            w.studio.drawsAtOnce = null
            val large = job("a", displayed = 240)
            val during = w.main.launch { w.pictures.warm(large, patienceMs = 5000) }
            runCurrent()
            w.studio.fail(IllegalStateException("shader"))
            runCurrent()
            val after = w.main.launch { w.pictures.warm(large, patienceMs = 5000) }
            runCurrent()
            assertTrue(during.isCompleted)
            assertTrue(after.isCompleted)
            assertEquals(0, currentTime)
        }

    @Test
    fun `warm returns when drawing is given up though another size stands in`() =
        world { w ->
            w.store.files[job("a", displayed = 56).key] = bitmap()
            w.ask(job("a", displayed = 56))
            runCurrent()
            w.studio.refusals += StoneGlException("no ES 3", lost = false)
            val during = w.main.launch { w.pictures.warm(job("a", displayed = 240), patienceMs = 5000) }
            runCurrent()
            val after = w.main.launch { w.pictures.warm(job("a", displayed = 240), patienceMs = 5000) }
            runCurrent()
            assertTrue(during.isCompleted)
            assertTrue(after.isCompleted)
            assertEquals(0, currentTime)
        }

    @Test
    fun `warm returns on a failure, and when patience is over`() =
        world { w ->
            val failed = w.main.launch { w.pictures.warm(job("a"), patienceMs = 5000) }
            runCurrent()
            val waiting = w.main.launch { w.pictures.warm(job("b"), patienceMs = 3000) }
            w.studio.fail(IllegalStateException("shader"))
            runCurrent()
            assertTrue(failed.isCompleted)
            assertEquals(listOf("a", "b"), w.studio.asked)
            val late = w.main.launch { w.pictures.warm(job("c"), patienceMs = 3000) }
            advanceTimeBy(3000)
            runCurrent()
            assertTrue(waiting.isCompleted && late.isCompleted)

            w.studio.answer()
            runCurrent()
            assertTrue("a draw under way goes on", w.pictures.isReady(job("b")))
            assertEquals("no longer asked for", listOf("a", "b"), w.studio.asked)
        }

    @Test
    fun `a caller of warm that leaves does not stop the draw`() =
        world { w ->
            val warm = w.main.launch { w.pictures.warm(job("a"), patienceMs = 5000) }
            runCurrent()
            warm.cancel()
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(1, w.store.files.size)
        }

    @Test
    fun `signing out releases who waits for a warm picture`() =
        world { w ->
            val warm = w.main.launch { w.pictures.warm(job("a"), patienceMs = 60_000) }
            runCurrent()
            w.pictures.forget()
            runCurrent()
            assertTrue(warm.isCompleted)
            assertEquals(0, currentTime)
        }

    @Test
    fun `who waited for a warm picture finds nothing of it after a sign-out`() =
        world { w ->
            w.store.writeGate = CompletableDeferred()
            var found: StonePicture? = null
            w.main.launch {
                w.pictures.warm(job("a"), patienceMs = 60_000)
                found = w.pictures.peek(job("a"))
            }
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
            // From the main thread, as the app does: who waits is resumed on the spot.
            w.main.launch { w.pictures.forget() }
            runCurrent()
            assertSame(StonePicture.Waiting, found)
            assertEquals(0, currentTime)
        }

    @Test
    fun `who waited for another size finds nothing of it after a sign-out`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a", displayed = 56))
            runCurrent()
            w.studio.drawsAtOnce = null
            var found: StonePicture? = null
            w.main.launch {
                w.pictures.warm(job("a", displayed = 240), patienceMs = 60_000)
                found = w.pictures.peek(job("a", displayed = 240))
            }
            runCurrent()
            w.main.launch { w.pictures.forget() }
            runCurrent()
            assertSame(StonePicture.Waiting, found)
        }

    @Test
    fun `matters are prepared after every asked stone, one at a time, giving way in between`() =
        world { w ->
            w.ask(job("a"))
            w.pictures.prepare(linkedSetOf(StoneMaterial.ONYX, StoneMaterial.MALACHITE))
            runCurrent()
            assertEquals(listOf("a"), w.studio.asked)
            w.studio.answer()
            runCurrent()
            w.ask(job("b"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            w.studio.answer()
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("a", "prepare onyx", "b", "prepare malachite"), w.studio.asked)

            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            advanceTimeBy(REST)
            runCurrent()
            assertEquals("once in a process", 4, w.studio.asked.size)
            assertEquals(1, w.studio.closed)
        }

    @Test
    fun `no matter is prepared while an asked stone is being read`() =
        world { w ->
            w.ask(job("a"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            w.store.readGate = CompletableDeferred()
            w.ask(job("b"))
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            runCurrent()
            assertEquals(listOf("a"), w.studio.asked)
            w.store.readGate!!.complete(Unit)
            runCurrent()
            assertEquals(listOf("a", "b"), w.studio.asked)
        }

    @Test
    fun `a matter that cannot be prepared is left there`() =
        world { w ->
            w.ask(job("a"))
            w.pictures.prepare(linkedSetOf(StoneMaterial.ONYX, StoneMaterial.MALACHITE))
            runCurrent()
            w.studio.answer()
            runCurrent()
            w.studio.fail(IllegalStateException("shader"))
            runCurrent()
            assertEquals(listOf("a", "prepare onyx", "prepare malachite"), w.studio.asked)
        }

    @Test
    fun `short of memory, the studio closes and only what is shown stays`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            val b = w.ask(job("b"))
            runCurrent()
            b.cancel()
            runCurrent()
            w.pictures.trimMemory()
            runCurrent()
            assertTrue(w.pictures.isReady(job("a")))
            assertSame(StonePicture.Waiting, w.pictures.peek(job("b")))
            assertEquals(1, w.studio.closed)
        }

    @Test
    fun `nothing about a stone is said twice in the log`() =
        world { w ->
            ShadowLog.clear()
            w.ask(job("a"))
            runCurrent()
            // The studio says by itself why it does not draw a matter.
            w.studio.answer(null)
            runCurrent()
            assertEquals(0, ShadowLog.getLogsForTag("stones").size)
        }

    @Test
    fun `matters alone open no studio, whether every picture is kept or none is asked for`() =
        world { w ->
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            advanceUntilIdle()
            w.store.files[job("kept").key] = bitmap()
            w.ask(job("kept"))
            runCurrent()
            assertTrue(w.pictures.isReady(job("kept")))
            w.pictures.setPaused(true)
            w.pictures.setPaused(false)
            advanceUntilIdle()
            assertEquals(emptyList<String>(), w.studio.life)
            assertEquals("no timer either", 0, currentTime)
        }

    @Test
    fun `matters that waited are prepared after the first stone that needs a studio`() =
        world { w ->
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            advanceUntilIdle()
            w.ask(job("a"))
            runCurrent()
            assertEquals(listOf("a"), w.studio.asked)
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("a", "prepare onyx"), w.studio.asked)
            assertEquals(1, w.studio.opened)
        }

    @Test
    fun `matters asked for while a studio rests are prepared there`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            runCurrent()
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            runCurrent()
            assertEquals(listOf("a", "prepare onyx"), w.studio.asked)
            assertEquals(listOf("open"), w.studio.life)
        }

    @Test
    fun `a studio that closes at rest with matters left is not opened again for them`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            runCurrent()
            // A slow read holds the matters back until the studio is closed.
            w.store.readGate = CompletableDeferred()
            w.store.files[job("kept").key] = bitmap()
            w.ask(job("kept"))
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            advanceTimeBy(REST)
            runCurrent()
            assertEquals(1, w.studio.closed)
            w.store.readGate!!.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("open", "close"), w.studio.life)

            w.ask(job("b"))
            runCurrent()
            assertEquals("they have not been lost", listOf("a", "b", "prepare onyx"), w.studio.asked)
        }

    @Test
    fun `one person's losses do not count against the next`() =
        world { w ->
            val first = listOf("a", "b").mapIndexed { i, id -> w.ask(job(id)) { i.toFloat() } }
            runCurrent()
            lose(w, times = 4)
            first.forEach { it.cancel() }
            runCurrent()
            w.pictures.forget()

            w.ask(job("c"))
            w.ask(job("d")) { 1f }
            runCurrent()
            lose(w, times = 2)
            assertSame("three in a row, but not hers", StonePicture.Waiting, w.pictures.peek(job("d")))
            assertEquals(listOf("a", "a", "b", "b", "c", "c", "d"), w.studio.asked)
        }

    @Test
    fun `a sign-out after giving up tries again, and gives up again after five studios`() =
        world { w ->
            val ids = listOf("a", "b", "c", "d")
            ids.forEachIndexed { i, id -> w.ask(job(id)) { i.toFloat() } }
            runCurrent()
            lose(w, times = 5)
            assertTrue(ids.all { w.pictures.peek(job(it)) === StonePicture.Failed })

            w.pictures.forget()
            assertSame(StonePicture.Waiting, w.pictures.peek(job("a")))
            runCurrent()
            lose(w, times = 5)
            advanceUntilIdle()
            assertEquals(10, w.studio.opened)
            assertTrue(ids.all { w.pictures.peek(job(it)) === StonePicture.Failed })
        }

    /** The onyx loses its studio once around a sign-out and once after it: that is not twice for the next person. */
    private suspend fun TestScope.loseTheOnyxAround(
        w: World,
        signOut: TestScope.() -> Unit,
    ) {
        suspend fun drawOne(id: String) {
            val asked = w.ask(job(id))
            // Asking again would hide that it was left there.
            if (id != "c") w.pictures.prepare(setOf(StoneMaterial.ONYX))
            runCurrent()
            w.studio.answer()
            runCurrent()
            asked.cancel()
            runCurrent()
        }
        drawOne("a")
        signOut()
        drawOne("b")
        lose(w, times = 1)
        drawOne("c")
        assertEquals(listOf("a", "prepare onyx", "b", "prepare onyx", "c", "prepare onyx"), w.studio.asked)
    }

    @Test
    fun `a matter's losses are forgotten at a sign-out`() =
        world { w ->
            loseTheOnyxAround(w) {
                lose(w, times = 1)
                w.pictures.forget()
            }
        }

    @Test
    fun `a matter that loses its studio after a sign-out does not count for the next person`() =
        world { w ->
            loseTheOnyxAround(w) {
                w.pictures.forget()
                lose(w, times = 1)
            }
        }

    @Test
    fun `a row that left before its picture was looked for is not read`() =
        world { w ->
            val a = w.ask(job("a"))
            w.ask(job("b"))
            // Once it is asked for, before its key is known.
            w.main.launch { a.cancel() }
            runCurrent()
            assertEquals(listOf(job("b").key), w.store.reads)

            w.ask(job("a")) { 1f }
            runCurrent()
            assertEquals("back on screen", listOf(job("b").key, job("a").key), w.store.reads)
        }

    @Test
    fun `a stone someone warms is read though its row has left`() =
        world { w ->
            val a = w.ask(job("a"))
            w.main.launch { w.pictures.warm(job("a"), patienceMs = 5000) }
            w.main.launch { a.cancel() }
            runCurrent()
            assertEquals(listOf(job("a").key), w.store.reads)
        }

    /** The others here are starry opals. */
    private fun nightOpal(pebbleId: String) =
        StonePictureJob(StoneInputs(-1, 2, listOf("joy"), emptyList(), pebbleId, 44), density = 2f, night = false)

    @Test
    fun `a doubtful matter comes after every other, those still being read too`() =
        world { w ->
            w.studio.doubtful = setOf(StoneMaterial.NIGHT_OPAL)
            w.studio.openGate = CompletableDeferred()
            w.ask(nightOpal("doubtful")) { 0f }
            runCurrent()
            w.store.readGate = CompletableDeferred()
            w.ask(job("a")) { 900f }
            w.studio.openGate!!.complete(Unit)
            runCurrent()
            assertEquals(emptyList<String>(), w.studio.asked)
            w.store.readGate!!.complete(Unit)
            runCurrent()
            assertEquals(listOf("a"), w.studio.asked)
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("a", "doubtful"), w.studio.asked)
        }

    @Test
    fun `a doubtful matter waits for no one when it is alone`() =
        world { w ->
            w.studio.doubtful = setOf(StoneMaterial.NIGHT_OPAL)
            w.ask(nightOpal("doubtful"))
            runCurrent()
            assertEquals(listOf("doubtful"), w.studio.asked)
        }

    @Test
    fun `a doubtful matter is prepared last`() =
        world { w ->
            w.studio.doubtful = setOf(StoneMaterial.ONYX)
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            w.pictures.prepare(linkedSetOf(StoneMaterial.ONYX, StoneMaterial.MALACHITE, StoneMaterial.NICOLO))
            runCurrent()
            assertEquals(listOf("a", "prepare malachite", "prepare nicolo", "prepare onyx"), w.studio.asked)
        }

    /** What someone who opened a light has: the session, and what became of its draws. */
    private class Lamp {
        var session: LightSession? = null
        var isAnswered = false
        val images = mutableListOf<ImageBitmap>()
        val failures = mutableListOf<Throwable>()
    }

    private fun World.light(
        job: StonePictureJob,
        lamp: Lamp = Lamp(),
    ): Pair<Lamp, Job> =
        lamp to
            main.launch {
                lamp.session = pictures.openLight(job)
                lamp.isAnswered = true
            }

    private fun World.lean(
        lamp: Lamp,
        x: Float,
        isMoving: Boolean = true,
    ): Job =
        main.launch {
            runCatchingCancellable { lamp.session!!.draw(x to 0f, isMoving) }
                .onSuccess { lamp.images += it }
                .onFailure { lamp.failures += it }
        }

    /** A light that is on, over a studio at rest. */
    private fun TestScope.lit(
        w: World,
        pebble: String = "a",
    ): Lamp {
        val (lamp, _) = w.light(job(pebble))
        runCurrent()
        w.studio.answer()
        runCurrent()
        assertTrue(lamp.session != null)
        return lamp
    }

    @Test
    fun `the studio is told whether the light moves`() =
        world { w ->
            val lamp = lit(w)
            for (isMoving in listOf(true, false)) {
                w.lean(lamp, 1f, isMoving)
                runCurrent()
                w.studio.answer()
                runCurrent()
            }
            assertEquals(listOf("lean a 1.0", "lean a 1.0 still"), w.studio.asked.takeLast(2))
        }

    @Test
    fun `a light opens a studio by itself, and draws what it is asked`() =
        world { w ->
            val lamp = lit(w)
            val picture = bitmap()
            w.lean(lamp, 0.5f)
            runCurrent()
            assertEquals(listOf("light a", "lean a 0.5"), w.studio.asked)
            w.studio.answer(picture)
            runCurrent()
            assertSame(picture, lamp.images.single().asAndroidBitmap())
            assertEquals("nothing of a light is kept", emptySet<String>(), w.store.files.keys)
        }

    @Test
    fun `the studio does not rest while a light is on, and rests 20 s after it`() =
        world { w ->
            val lamp = lit(w)
            advanceTimeBy(5 * REST)
            assertEquals(0, w.studio.closed)
            // A stone drawn meanwhile starts no rest either.
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("b"))
            advanceTimeBy(5 * REST)
            assertEquals(listOf("open"), w.studio.life)

            w.main.launch { lamp.session!!.close() }
            runCurrent()
            assertEquals(listOf("open", "dark a"), w.studio.life)
            advanceTimeBy(REST - 1)
            assertEquals(0, w.studio.closed)
            advanceTimeBy(2)
            assertEquals(1, w.studio.closed)
            val now = currentTime
            advanceUntilIdle()
            assertEquals("no timer is left", now, currentTime)
        }

    @Test
    fun `a light opened as the studio rests keeps it`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("a"))
            runCurrent()
            advanceTimeBy(REST - 1)
            w.light(job("a"))
            advanceTimeBy(5 * REST)
            assertEquals(listOf("open"), w.studio.life)
        }

    @Test
    fun `two lights are on at once, and the studio rests after the last`() =
        world { w ->
            val a = lit(w, "a")
            val b = lit(w, "b")
            assertEquals(1, w.studio.opened)
            w.main.launch { a.session!!.close() }
            advanceTimeBy(2 * REST)
            assertEquals(0, w.studio.closed)
            w.lean(b, 1f)
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(1, b.images.size)
            w.main.launch { b.session!!.close() }
            advanceTimeBy(REST + 1)
            assertEquals(listOf("open", "dark a", "dark b", "close"), w.studio.life)
        }

    @Test
    fun `a stone and a light that need a studio together open one`() =
        world { w ->
            w.studio.openGate = CompletableDeferred()
            w.ask(job("b"))
            val (lamp, _) = w.light(job("a"))
            runCurrent()
            w.studio.drawsAtOnce = ::bitmap
            w.studio.openGate!!.complete(Unit)
            runCurrent()
            assertEquals(1, w.studio.opened)
            assertTrue(w.pictures.isReady(job("b")))
            assertTrue(lamp.session != null)
        }

    @Test
    fun `a sign-out, a pause, or a want of memory during a draw ends the light, and another may be opened`() {
        val ends =
            listOf<Pair<String, (StonePictures) -> Unit>>(
                "sign-out" to { it.forget() },
                "pause" to {
                    it.setPaused(true)
                    it.setPaused(false)
                },
                "memory" to { it.trimMemory() },
            )
        for ((name, end) in ends) {
            world { w ->
                val lamp = lit(w)
                w.lean(lamp, 0.5f)
                runCurrent()
                w.main.launch { end(w.pictures) }
                runCurrent()
                w.studio.answer()
                runCurrent()
                assertEquals(name, 1, lamp.failures.size)
                assertEquals("$name: the late image goes to nobody", emptyList<Any>(), lamp.images)
                assertEquals(name, listOf("open", "close"), w.studio.life)

                w.lean(lamp, 0.6f)
                runCurrent()
                assertEquals("$name: it stays over", 2, lamp.failures.size)
                // The studio took it along.
                w.main.launch { lamp.session!!.close() }
                runCurrent()
                assertEquals(name, listOf("open", "close"), w.studio.life)

                lit(w)
                assertEquals(name, 2, w.studio.opened)
            }
        }
    }

    @Test
    fun `nothing is lit while the app is away, and no studio opens for it`() =
        world { w ->
            w.pictures.setPaused(true)
            val (lamp, _) = w.light(job("a"))
            runCurrent()
            assertTrue(lamp.isAnswered && lamp.session == null)
            assertEquals(emptyList<String>(), w.studio.life)
        }

    @Test
    fun `a sign-out or a pause while a light opens gives none, and leaves no studio behind`() {
        for (isPause in listOf(false, true)) {
            // While the studio opens, then while the stone is baked.
            for (isStudioThere in listOf(false, true)) {
                world { w ->
                    val gate = CompletableDeferred<Unit>()
                    if (!isStudioThere) w.studio.openGate = gate
                    val (lamp, _) = w.light(job("a"))
                    runCurrent()
                    w.main.launch { if (isPause) w.pictures.setPaused(true) else w.pictures.forget() }
                    runCurrent()
                    if (isStudioThere) w.studio.answer() else gate.complete(Unit)
                    advanceUntilIdle()
                    val case = "pause $isPause, studio there $isStudioThere"
                    assertTrue(case, lamp.isAnswered && lamp.session == null)
                    assertEquals(case, w.studio.opened, w.studio.closed)
                }
            }
        }
    }

    @Test
    fun `who leaves while a light opens gets it closed`() {
        for (isStudioThere in listOf(false, true)) {
            world { w ->
                val gate = CompletableDeferred<Unit>()
                if (!isStudioThere) w.studio.openGate = gate
                val (_, opening) = w.light(job("a"))
                runCurrent()
                opening.cancel()
                runCurrent()
                if (isStudioThere) w.studio.answer() else gate.complete(Unit)
                advanceUntilIdle()
                val expected = if (isStudioThere) listOf("open", "dark a", "close") else listOf("open", "close")
                assertEquals("studio there $isStudioThere", expected, w.studio.life)
            }
        }
    }

    @Test
    fun `closing a light during a draw gives its stone back after it`() =
        world { w ->
            val lamp = lit(w)
            val draw = w.lean(lamp, 0.5f)
            runCurrent()
            w.main.launch {
                draw.cancel()
                lamp.session!!.close()
                lamp.session!!.close()
            }
            runCurrent()
            assertEquals(listOf("open", "dark a"), w.studio.life)
            assertEquals(emptyList<Any>(), lamp.images)
        }

    @Test
    fun `a draw asked for while a stone is drawn comes before the next stone`() =
        world { w ->
            val lamp = lit(w)
            w.ask(job("b"))
            w.ask(job("c")) { 1f }
            runCurrent()
            w.lean(lamp, 0.5f)
            runCurrent()
            w.studio.answer()
            runCurrent()
            val asked = w.studio.asked
            assertTrue("$asked", asked.indexOf("lean a 0.5") < asked.indexOf("c"))
        }

    @Test
    fun `no matter is prepared while a light is on, but the stones are drawn`() =
        world { w ->
            val lamp = lit(w)
            w.studio.drawsAtOnce = ::bitmap
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            w.ask(job("b"))
            runCurrent()
            assertEquals(listOf("light a", "b"), w.studio.asked)
            w.main.launch { lamp.session!!.close() }
            runCurrent()
            assertEquals("prepare onyx", w.studio.asked.last())
        }

    @Test
    fun `a light that loses the studio closes it, and the stones go on in another`() =
        world { w ->
            val lamp = lit(w)
            w.lean(lamp, 0.5f)
            runCurrent()
            w.studio.fail(lost())
            runCurrent()
            assertEquals(1, lamp.failures.size)
            assertEquals(listOf("open", "close"), w.studio.life)
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("b"))
            runCurrent()
            assertTrue(w.pictures.isReady(job("b")))
        }

    @Test
    fun `a stone that loses the studio ends the light over another`() =
        world { w ->
            val lamp = lit(w)
            w.ask(job("b"))
            runCurrent()
            w.studio.fail(lost())
            w.studio.drawsAtOnce = ::bitmap
            runCurrent()
            w.lean(lamp, 0.5f)
            runCurrent()
            assertEquals(1, lamp.failures.size)
            assertTrue(w.pictures.isReady(job("b")))
        }

    @Test
    fun `after three failures there is no light until the app comes back, and the stones are drawn all the same`() =
        world { w ->
            // Refused, not drawn on this phone, and stopped on its way.
            w.light(job("a"))
            runCurrent()
            w.studio.fail(StoneGlException("no buffer", lost = false))
            w.light(job("a"))
            runCurrent()
            w.studio.answer(null)
            val lamp = lit(w)
            w.lean(lamp, 1f)
            runCurrent()
            w.studio.fail(StoneGlException("no frame", lost = false))
            runCurrent()
            assertEquals(1, lamp.failures.size)

            val asked = w.studio.asked.size
            val (none, _) = w.light(job("a"))
            runCurrent()
            assertTrue(none.isAnswered && none.session == null)
            assertEquals(asked, w.studio.asked.size)

            w.ask(job("b"))
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertTrue(w.pictures.isReady(job("b")))

            w.main.launch {
                w.pictures.setPaused(true)
                w.pictures.setPaused(false)
            }
            runCurrent()
            lit(w)
        }

    @Test
    fun `a phone that cannot draw has no light, and is asked once`() =
        world { w ->
            w.studio.refusals += StoneGlException("no ES 3", lost = false)
            repeat(3) {
                val (lamp, _) = w.light(job("a"))
                runCurrent()
                assertTrue(lamp.isAnswered && lamp.session == null)
            }
            assertEquals(1, w.studio.opened)
        }

    /** What someone who opened a birth has. */
    private class Cradle {
        var session: BirthSession? = null
        var isAnswered = false
        val images = mutableListOf<ImageBitmap>()
        val failures = mutableListOf<Throwable>()
    }

    private fun World.birth(
        job: StonePictureJob,
        cradle: Cradle = Cradle(),
    ): Pair<Cradle, Job> =
        cradle to
            main.launch {
                cradle.session = pictures.openBirth(job)
                cradle.isAnswered = true
            }

    private fun World.play(
        cradle: Cradle,
        seconds: Double,
    ): Job =
        main.launch {
            runCatchingCancellable { cradle.session!!.draw(seconds) }
                .onSuccess { cradle.images += it }
                .onFailure { cradle.failures += it }
        }

    @Test
    fun `a birth ends the lights, and none is given while it lasts`() =
        world { w ->
            val lamp = lit(w)
            w.studio.drawsAtOnce = ::bitmap
            val (cradle, _) = w.birth(job("b"))
            runCurrent()
            assertEquals(listOf("open", "dark a"), w.studio.life)
            assertEquals(StoneBirth.DAWN, cradle.session!!.film.birth)
            w.lean(lamp, 1f)
            val (none, _) = w.light(job("a"))
            w.play(cradle, 0.5)
            runCurrent()
            assertEquals(1, lamp.failures.size)
            assertTrue(none.isAnswered && none.session == null)
            assertEquals(listOf("light a", "birth b", "image b 0.5"), w.studio.asked)
            assertEquals(1, cradle.images.size)

            val (second, _) = w.birth(job("c"))
            w.play(cradle, 0.6)
            runCurrent()
            assertEquals(1, cradle.failures.size)
            repeat(2) { w.main.launch { second.session!!.close() } }
            val (light, _) = w.light(job("a"))
            runCurrent()
            assertEquals(listOf("open", "dark a", "over b", "over c"), w.studio.life)
            assertTrue(light.session != null)
        }

    @Test
    fun `the stones asked for wait for the birth to be over`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            val (cradle, _) = w.birth(job("a"))
            runCurrent()
            w.ask(job("b"))
            w.pictures.prepare(setOf(StoneMaterial.ONYX))
            advanceTimeBy(2 * REST)
            assertEquals(listOf("birth a"), w.studio.asked)
            assertEquals("the studio stays", listOf("open"), w.studio.life)
            w.main.launch { cradle.session!!.close() }
            runCurrent()
            assertEquals(listOf("birth a", "b", "prepare onyx"), w.studio.asked)
            advanceTimeBy(REST + 1)
            assertEquals(listOf("open", "over a", "close"), w.studio.life)
        }

    @Test
    fun `what a birth needs is built ahead, and the studio rests after it`() =
        world { w ->
            w.studio.drawsAtOnce = ::bitmap
            w.main.launch { w.pictures.prepareBirth(job("a").inputs) }
            advanceTimeBy(REST - 1)
            assertEquals(listOf("prepare birth a"), w.studio.asked)
            assertEquals(listOf("open"), w.studio.life)
            val (cradle, _) = w.birth(job("a"))
            runCurrent()
            w.main.launch { w.pictures.prepareBirth(job("b").inputs) }
            runCurrent()
            assertEquals("nothing is built under a birth", listOf("prepare birth a", "birth a"), w.studio.asked)
            w.main.launch { cradle.session!!.close() }
            advanceTimeBy(REST + 2)
            assertEquals(listOf("open", "over a", "close"), w.studio.life)
        }

    @Test
    fun `a birth that fails gives none, and one a sign-out ends says so`() =
        world { w ->
            val (none, _) = w.birth(job("a"))
            runCurrent()
            w.studio.fail(StoneGlException("no", lost = false))
            runCurrent()
            assertTrue(none.isAnswered && none.session == null)

            w.studio.drawsAtOnce = ::bitmap
            val (cradle, _) = w.birth(job("a"))
            w.ask(job("b"))
            runCurrent()
            w.main.launch { w.pictures.forget() }
            w.play(cradle, 0.0)
            runCurrent()
            assertEquals(1, cradle.failures.size)
            assertTrue("the stones go on", "b" in w.studio.asked)
        }

    @Test
    fun `who leaves while a birth opens gets it closed`() =
        world { w ->
            val (_, opening) = w.birth(job("a"))
            runCurrent()
            opening.cancel()
            runCurrent()
            w.studio.answer()
            runCurrent()
            assertEquals(listOf("open", "over a"), w.studio.life)
            w.studio.drawsAtOnce = ::bitmap
            w.ask(job("b"))
            runCurrent()
            assertTrue(w.pictures.isReady(job("b")))
        }
}
