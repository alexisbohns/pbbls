package app.pbbls.android.core.ui.stones

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.pbbls.android.core.data.stones.LightSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val IDLE = 20_000L

/** Between two tries, when no light is given. */
private const val RETRY = 5_000L

/** What a 60 Hz screen gives, to the whole millisecond. */
private const val FRAME = 16L

private class NoImage : ImageBitmap {
    override val width = 1
    override val height = 1
    override val colorSpace = ColorSpaces.Srgb
    override val hasAlpha = true
    override val config = ImageBitmapConfig.Argb8888

    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit

    override fun prepareToDraw() = Unit
}

/** The behaviour of the web's `stone-light.test.ts`, on virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoneLightTest {
    private class Session : LightSession {
        val leans = mutableListOf<Pair<Float, Float>>()

        /** Which of [leans] were asked for at the picture's own quality. */
        val still = mutableListOf<Int>()
        var closes = 0

        /** Holds the next draws until completed. */
        var gate: CompletableDeferred<Unit>? = null
        var failure: Exception? = null

        /** A draw that does not notice it is no longer waited for. */
        var isDeaf = false

        override suspend fun draw(
            lean: Pair<Float, Float>,
            isMoving: Boolean,
        ): ImageBitmap {
            if (!isMoving) still += leans.size
            leans += lean
            gate?.let { if (isDeaf) withContext(NonCancellable) { it.await() } else it.await() }
            failure?.let { throw it }
            return NoImage()
        }

        override fun close() {
            closes++
        }
    }

    private inner class World(
        test: TestScope,
        frame: Long,
    ) {
        /** False once the app is no longer on screen. */
        var hasFrames = true
        private val clock =
            object : MonotonicFrameClock {
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                    if (!hasFrames) awaitCancellation()
                    delay(frame)
                    return onFrame(test.currentTime * 1_000_000)
                }
            }
        val scope = CoroutineScope(test.coroutineContext + SupervisorJob() + clock)
        val sessions = mutableListOf<Session>()
        val shown = mutableListOf<ImageBitmap>()

        /** Holds the opening; it does not notice that nobody waits any more. */
        var openGate: CompletableDeferred<Unit>? = null
        var opens = 0

        /** What the next openings give: a session unless told. */
        var next: () -> Session? = { Session() }
        val light =
            StoneLight(
                scope,
                open = {
                    opens++
                    openGate?.let { withContext(NonCancellable) { it.await() } }
                    next()?.also { sessions += it }
                },
                show = { shown += it },
            )
    }

    private fun world(
        frame: Long = FRAME,
        test: suspend TestScope.(World) -> Unit,
    ) = runTest {
        val world = World(this, frame)
        try {
            test(world)
        } finally {
            world.scope.cancel()
        }
    }

    @Test
    fun `it asks for nothing until the light leans`() =
        world { w ->
            w.light.lean(0f to 0f)
            w.light.lean(0.005f to -0.005f)
            advanceUntilIdle()
            assertEquals(0, w.opens)
        }

    @Test
    fun `it eases to where it leans, then draws no more, and closes after 20 s of stillness`() =
        world { w ->
            w.light.lean(1f to -1f)
            advanceTimeBy(2000)
            val session = w.sessions.single()
            val leans = session.leans.toList()
            assertEquals(0.2f, leans.first().first, 1e-5f)
            assertEquals(-0.2f, leans.first().second, 1e-5f)
            assertTrue("${leans.last()}", leans.last().first > 0.99f && leans.last().second < -0.99f)
            assertEquals(leans.size, w.shown.size)

            // It settled before the 2 s were over: the 20 s run from there.
            advanceTimeBy(IDLE - 2000)
            assertEquals(0, session.closes)
            advanceTimeBy(2000)
            assertEquals(1, session.closes)
            assertEquals("still, it draws nothing", leans, session.leans)
            val now = currentTime
            advanceUntilIdle()
            assertEquals("no timer is left", now, currentTime)
        }

    @Test
    fun `once still it draws one last image at its best where it leans, and no other`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(5000)
            val session = w.sessions.single()
            assertEquals("the last, alone", listOf(session.leans.lastIndex), session.still)
            assertEquals("it does not move", session.leans[session.leans.lastIndex - 1], session.leans.last())
            assertEquals(session.leans.size, w.shown.size)

            // Trembling under what is seen is stillness.
            repeat(50) {
                w.light.lean(1f - 0.001f * (it % 2) to 0f)
                advanceTimeBy(20)
            }
            assertEquals(1, session.still.size)
            // Another lean has its own.
            w.light.lean(0f to 0f)
            advanceTimeBy(5000)
            assertEquals(2, session.still.size)
            assertEquals(session.leans.lastIndex, session.still.last())
        }

    /** When a lean to the right asks for its last moving image: it is still from there. */
    private fun settledAt(): Long {
        var at = 0L
        world { w ->
            w.light.lean(1f to 0f)
            var count = 0
            repeat(3000) {
                advanceTimeBy(1)
                val moving = w.sessions.single().run { leans.size - still.size }
                if (moving != count) at = currentTime
                count = moving
            }
        }
        return at
    }

    @Test
    fun `a lean that comes before the last image drops it, and moves at the next frame`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            val session = w.sessions.single()
            val before = session.leans.size
            w.light.lean(0f to 0f)
            advanceTimeBy(FRAME + 1)
            assertEquals(before + 1, session.leans.size)
            assertEquals(emptyList<Int>(), session.still)
            advanceTimeBy(5000)
            assertEquals("the last image of the new lean", 1, session.still.size)
        }
    }

    @Test
    fun `a lean there and back before the last image still leaves the light at its best`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            w.light.lean(0.9f to 0f)
            w.light.lean(1f to 0f)
            runCurrent()
            w.light.lean(0.9f to 0f)
            runCurrent()
            w.light.lean(1f to 0f)
            advanceTimeBy(1000)
            assertEquals(
                1,
                w.sessions
                    .single()
                    .still.size,
            )
        }
    }

    @Test
    fun `a lean during the last image waits for that one alone`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            val session = w.sessions.single()
            val gate = CompletableDeferred<Unit>()
            session.gate = gate
            advanceTimeBy(200)
            assertEquals(1, session.still.size)
            val before = session.leans.size
            repeat(20) {
                w.light.lean(1f - it * 0.05f to 0f)
                advanceTimeBy(20)
            }
            assertEquals("nothing is asked for meanwhile", before, session.leans.size)
            gate.complete(Unit)
            advanceTimeBy(FRAME + 1)
            assertEquals("straight to where the phone is now", before + 1, session.leans.size)
            assertEquals(1, session.still.size)
            advanceTimeBy(5000)
            assertEquals("every image drawn is shown", session.leans.size, w.shown.size)
        }
    }

    @Test
    fun `the 20 s run from the stillness, not from the last image`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            val session = w.sessions.single()
            val gate = CompletableDeferred<Unit>()
            session.gate = gate
            advanceTimeBy(5000)
            gate.complete(Unit)
            advanceTimeBy(IDLE - 5050 - 10)
            assertEquals(0, session.closes)
            advanceTimeBy(20)
            assertEquals(1, session.closes)
        }
    }

    @Test
    fun `sent to rest while it moves, it stops there, draws its last image, and closes`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(FRAME * 3 + 1)
            w.light.rest()
            advanceTimeBy(500)
            val session = w.sessions.single()
            assertEquals(listOf(session.leans.lastIndex), session.still)
            assertTrue("${session.leans.last()}", session.leans.last().first < 0.7f)
            assertEquals(session.leans.size, w.shown.size)
            assertEquals(1, session.closes)
        }

    @Test
    fun `sent to rest in the stillness before the last image, it draws that one and closes`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            w.light.rest()
            advanceTimeBy(500)
            val session = w.sessions.single()
            assertEquals(listOf(session.leans.lastIndex), session.still)
            assertEquals(session.leans.size, w.shown.size)
            assertEquals(1, session.closes)
        }
    }

    @Test
    fun `sent to rest during the last image, it shows it, draws no other, and closes`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            val session = w.sessions.single()
            val gate = CompletableDeferred<Unit>()
            session.gate = gate
            advanceTimeBy(200)
            w.light.rest()
            runCurrent()
            assertEquals(0, session.closes)
            gate.complete(Unit)
            advanceTimeBy(500)
            assertEquals(1, session.still.size)
            assertEquals(session.leans.size, w.shown.size)
            assertEquals(1, session.closes)
        }
    }

    @Test
    fun `sent to rest between two images, it draws none but the last`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(FRAME * 3 + 1)
            val session = w.sessions.single()
            val before = session.leans.size
            w.light.rest()
            advanceTimeBy(500)
            assertEquals(before + 1, session.leans.size)
        }

    @Test
    fun `sent to rest when the screen gives no more frames, it still closes`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(FRAME * 3 + 1)
            w.hasFrames = false
            advanceTimeBy(FRAME * 2)
            w.light.rest()
            advanceTimeBy(500)
            assertEquals(1, w.sessions.single().closes)
        }

    @Test
    fun `a light that goes out while it goes to rest is asked for again at the next lean`() {
        // The app is left: its studio closes under a light that was having its last image, or an ordinary one.
        for (isDrawing in listOf(true, false)) {
            world { w ->
                val gate = CompletableDeferred<Unit>()
                w.light.lean(1f to 0f)
                advanceTimeBy(FRAME * 3 + 1)
                val session = w.sessions.single()
                if (isDrawing) {
                    session.gate = gate
                    advanceTimeBy(FRAME)
                }
                w.light.rest()
                session.failure = IllegalStateException("over")
                gate.complete(Unit)
                advanceTimeBy(500)
                assertEquals(1, session.closes)

                // Back, and the phone lies where the light stopped.
                val at = session.leans.last()
                w.light.lean(at)
                advanceTimeBy(500)
                assertEquals(2, w.opens)
                assertEquals("the stone is not left as it was moving", listOf(at), w.sessions[1].leans)
                assertEquals(listOf(0), w.sessions[1].still)
            }
        }
    }

    @Test
    fun `a last image that fails is asked for again after the wait, though the phone is still`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            w.sessions.single().failure = IllegalStateException("over")
            // The sensor goes on.
            repeat(200) {
                w.light.lean(1f to 0f)
                advanceTimeBy(20)
            }
            assertEquals("not before", 1, w.opens)
            repeat(100) {
                w.light.lean(1f to 0f)
                advanceTimeBy(20)
            }
            assertEquals(2, w.opens)
            assertEquals(listOf(0), w.sessions[1].still)
            assertEquals("then it is at its best, and rests", 1, w.sessions[1].leans.size)
        }
    }

    @Test
    fun `a last image that never comes is given up with the session, and asked for again only after the wait`() {
        val settled = settledAt()
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(settled + 50)
            val session = w.sessions.single()
            session.gate = CompletableDeferred()
            advanceTimeBy(IDLE)
            assertEquals(1, session.closes)
            // The sensor goes on.
            repeat(200) {
                w.light.lean(1f to 0f)
                advanceTimeBy(20)
            }
            assertEquals("not at its next reading", 1, w.opens)
            repeat(100) {
                w.light.lean(1f to 0f)
                advanceTimeBy(20)
            }
            assertEquals(2, w.opens)
            assertEquals(listOf(0), w.sessions[1].still)
        }
    }

    @Test
    fun `sent to rest once still, or before its session is there, it closes and draws nothing`() {
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(5000)
            val drawn = w.shown.size
            w.light.rest()
            assertEquals(1, w.sessions.single().closes)
            advanceUntilIdle()
            assertEquals(drawn, w.shown.size)
        }
        world { w ->
            w.openGate = CompletableDeferred()
            w.light.lean(1f to 0f)
            runCurrent()
            w.light.rest()
            w.openGate!!.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, w.sessions.single().closes)
            assertEquals(emptyList<Any>(), w.shown)
        }
    }

    @Test
    fun `a lean while it goes to rest keeps the session`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(FRAME * 3 + 1)
            w.light.rest()
            w.light.lean(0f to 1f)
            advanceTimeBy(5000)
            assertEquals(1, w.opens)
            assertEquals(0, w.sessions.single().closes)
            assertTrue(
                w.sessions
                    .single()
                    .leans
                    .last()
                    .second > 0.99f,
            )
        }

    @Test
    fun `a slow screen leans as fast as a quick one`() {
        // A first frame has no other to be timed from: it counts for one.
        world(frame = 50) { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(101)
            val left = Math.pow(0.8, 1 + 50 * 60 / 1000.0).toFloat()
            assertEquals(
                1 - left,
                w.sessions
                    .single()
                    .leans
                    .last()
                    .first,
                1e-4f,
            )
        }
        world(frame = 1000) { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(2001)
            assertEquals(
                "never by more than six frames",
                1 - Math.pow(0.8, 7.0).toFloat(),
                w.sessions
                    .single()
                    .leans
                    .last()
                    .first,
                1e-4f,
            )
        }
    }

    @Test
    fun `a lean while it is still wakes it, and puts the closing off`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(15_000)
            val before =
                w.sessions
                    .single()
                    .leans.size
            w.light.lean(0f to 0f)
            advanceTimeBy(FRAME + 1)
            val leans = w.sessions.single().leans
            assertEquals(before + 1, leans.size)
            assertEquals("the pause does not count as time", 0.8f, leans.last().first, 0.01f)
            advanceTimeBy(15_000)
            assertEquals(0, w.sessions.single().closes)
            assertEquals(1, w.opens)
        }

    @Test
    fun `it waits for an image before it asks for the next`() =
        world { w ->
            val gate = CompletableDeferred<Unit>()
            w.next = { Session().apply { this.gate = gate } }
            w.light.lean(1f to 0f)
            advanceTimeBy(200)
            w.light.lean(0f to 1f)
            advanceTimeBy(200)
            assertEquals(
                1,
                w.sessions
                    .single()
                    .leans.size,
            )
            gate.complete(Unit)
            advanceTimeBy(FRAME + 1)
            assertEquals(
                2,
                w.sessions
                    .single()
                    .leans.size,
            )
        }

    @Test
    fun `closed during a draw, it closes its session once and shows nothing`() =
        world { w ->
            val gate = CompletableDeferred<Unit>()
            w.next = {
                Session().apply {
                    this.gate = gate
                    isDeaf = true
                }
            }
            w.light.lean(1f to 0f)
            advanceTimeBy(50)
            w.light.close()
            assertEquals("at once", 1, w.sessions.single().closes)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(emptyList<ImageBitmap>(), w.shown)
            assertEquals(1, w.sessions.single().closes)
        }

    @Test
    fun `a page that goes takes its light along, whatever it was doing`() {
        for (at in listOf("a draw", "a frame", "the stillness")) {
            world { w ->
                if (at == "a draw") w.next = { Session().apply { gate = CompletableDeferred() } }
                w.light.lean(1f to 0f)
                advanceTimeBy(if (at == "the stillness") 5000L else FRAME * 3 + 1)
                w.scope.cancel()
                runCurrent()
                assertEquals(at, 1, w.sessions.single().closes)
            }
        }
    }

    @Test
    fun `it closes a session that opened too late, and draws nothing on it`() =
        world { w ->
            w.openGate = CompletableDeferred()
            w.light.lean(1f to 0f)
            runCurrent()
            w.light.close()
            w.openGate!!.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, w.sessions.single().closes)
            assertEquals(emptyList<Any>(), w.sessions.single().leans)
        }

    @Test
    fun `closed then leaned while a session is still opening, the late one is closed and the new one drawn on`() =
        world { w ->
            w.openGate = CompletableDeferred()
            w.light.lean(1f to 0f)
            runCurrent()
            w.light.close()
            w.light.lean(0.5f to 0f)
            runCurrent()
            assertEquals(2, w.opens)
            w.openGate!!.complete(Unit)
            advanceTimeBy(500)
            assertEquals(listOf(1, 0), w.sessions.map { it.closes })
            assertTrue(w.sessions[0].leans.isEmpty() && w.sessions[1].leans.isNotEmpty())
        }

    @Test
    fun `it starts again after a failure, at the first lean once it has waited`() =
        world { w ->
            w.next = { Session().apply { failure = IllegalStateException("over") } }
            w.light.lean(1f to 0f)
            advanceUntilIdle()
            assertEquals(1, w.sessions.single().closes)
            assertEquals("not by itself", 1, w.opens)

            w.next = { Session() }
            advanceTimeBy(RETRY)
            w.light.lean(0f to 1f)
            advanceTimeBy(100)
            assertEquals(2, w.opens)
            assertTrue(w.shown.isNotEmpty())
        }

    @Test
    fun `after closing, a lean starts again from where the light stopped`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceTimeBy(2000)
            w.light.close()
            w.light.lean(0f to 0f)
            advanceTimeBy(FRAME + 1)
            assertEquals(2, w.opens)
            assertEquals(
                "the image on screen still leans",
                0.8f,
                w.sessions[1]
                    .leans
                    .first()
                    .first,
                0.01f,
            )
        }

    @Test
    fun `a sensor that never stops asks for a light every 5 s, not at every reading, whether none is given or it fails`() {
        for (given in listOf({ null }, { Session().apply { failure = IllegalStateException("over") } })) {
            world { w ->
                w.next = given
                var turned = 0
                // 50 readings a second, for 11 s.
                repeat(550) {
                    w.light.lean((if (turned++ % 2 == 0) 1f else 0.5f) to 0f)
                    advanceTimeBy(20)
                }
                assertEquals(emptyList<ImageBitmap>(), w.shown)
                assertEquals(3, w.opens)
            }
        }
    }

    @Test
    fun `stopping to listen does not shorten the wait`() =
        world { w ->
            w.next = { null }
            w.light.lean(1f to 0f)
            advanceTimeBy(100)
            w.light.close()
            w.light.lean(1f to 0f)
            advanceTimeBy(100)
            assertEquals(1, w.opens)
        }

    @Test
    fun `after 20 s of stillness a lean starts again at once`() =
        world { w ->
            w.light.lean(1f to 0f)
            advanceUntilIdle()
            assertEquals(1, w.sessions.single().closes)
            w.light.lean(0f to 0f)
            runCurrent()
            assertEquals(2, w.opens)
        }
}
