package app.pbbls.android.core.data.stones

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class SystemProcessEndsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val ends = SystemProcessEnds(context)

    private fun ended(
        pid: Int,
        at: Long,
        reason: Int,
    ) = shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
        ApplicationExitInfoBuilder
            .newBuilder()
            .setPid(pid)
            .setTimestamp(at)
            .setReason(reason)
            .build(),
    )

    @Test
    fun `only a crash in native code is one`() {
        ended(1, at = 100, ApplicationExitInfo.REASON_CRASH_NATIVE)
        ended(2, at = 100, ApplicationExitInfo.REASON_CRASH)
        ended(3, at = 100, ApplicationExitInfo.REASON_USER_REQUESTED)
        ended(4, at = 100, ApplicationExitInfo.REASON_LOW_MEMORY)

        assertEquals(listOf(true, false, false, false), (1..4).map { ends.wasNativeCrash(it, aliveAt = 50) })
    }

    @Test
    fun `nothing is known of a process with no record`() {
        ended(1, at = 100, ApplicationExitInfo.REASON_CRASH_NATIVE)

        assertNull(ends.wasNativeCrash(2, aliveAt = 50))
    }

    @Test
    fun `a number used again is told apart by the time`() {
        ended(1, at = 100, ApplicationExitInfo.REASON_CRASH_NATIVE)
        assertNull("it ended before the mark", ends.wasNativeCrash(1, aliveAt = 150))

        ended(1, at = 200, ApplicationExitInfo.REASON_USER_REQUESTED)
        ended(1, at = 300, ApplicationExitInfo.REASON_CRASH_NATIVE)
        assertEquals("the first to end after it", false, ends.wasNativeCrash(1, aliveAt = 150))
    }
}
