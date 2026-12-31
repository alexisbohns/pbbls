package app.pbbls.android.core.data

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.CompleteSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** `RootViewModelTest` proves a signed-out phone calls `clearAll`; this is what the call erases. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CompleteSnapshotStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("pebbles_prefs", Context.MODE_PRIVATE)

    @Test
    fun `signing out forgets every draft and every account's recent domains, and nothing else`() {
        val store = CompleteSnapshotStore(context)
        store.save("moment-1", "user-1", CompleteSnapshot(intensity = 2))
        prefs.edit {
            putString("recentDomains.user-1", """["d-1"]""")
            putString("recentDomains.user-2", """["d-2"]""")
            putString("composerSnapshot", "{}")
            putBoolean("valenceHelpSeen.user-1", true)
        }
        assertEquals(5, prefs.all.size)

        store.clearAll()

        assertEquals(setOf("valenceHelpSeen.user-1"), prefs.all.keys)
    }
}
