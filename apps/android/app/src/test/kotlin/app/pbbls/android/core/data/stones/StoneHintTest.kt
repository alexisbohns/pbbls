package app.pbbls.android.core.data.stones

import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a light tells the phone of its work, and that nothing the phone answers reaches the light. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [PIXEL_TEST_SDK])
class StoneHintTest {
    private class Phone : HintSession {
        val told = mutableListOf<LightWork>()
        var closes = 0
        var refuses = false

        override fun report(work: LightWork) {
            check(!refuses) { "refused" }
            told += work
        }

        override fun close() {
            closes++
        }
    }

    private val phone = Phone()
    private val hint = StoneHint(phone)

    @Test
    fun `it tells the whole of a draw, and what the thread and the GPU each took`() {
        hint.drawn(start = 1_000, submitted = 1_300, end = 9_000)
        val work = phone.told.single()
        assertEquals(listOf(1_000L, 8_000L, 300L, 7_700L), work.run { listOf(start, total, thread, gpu) })
    }

    @Test
    fun `a clock that did not move is not told, as the phone would refuse it`() {
        hint.drawn(start = 1_000, submitted = 1_000, end = 1_000)
        assertEquals(emptyList<LightWork>(), phone.told)
    }

    @Test
    fun `a phone that refuses is closed and left alone, and the light hears nothing of it`() {
        phone.refuses = true
        hint.drawn(1, 2, 3)
        assertEquals(1, phone.closes)
        phone.refuses = false
        hint.drawn(1, 2, 3)
        hint.close()
        assertEquals(emptyList<LightWork>(), phone.told)
        assertEquals(1, phone.closes)
    }

    @Test
    fun `it closes once, and tells nothing after`() {
        hint.close()
        hint.close()
        hint.drawn(1, 2, 3)
        assertEquals(1, phone.closes)
        assertEquals(emptyList<LightWork>(), phone.told)
    }
}
