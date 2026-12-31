package app.pbbls.android.core.data

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cases of `apps/web/lib/sharing/link-declines.test.ts`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LinkDeclinesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("pebbles_prefs", Context.MODE_PRIVATE)

    private fun declines() = LinkDeclines(context)

    @Test
    fun `a No holds for one pair and one account, and a new process finds it`() {
        declines().decline("user-1", "soul-a", "c-1")
        val kept = declines()
        assertTrue(kept.isDeclined("user-1", "soul-a", "c-1"))
        assertFalse(kept.isDeclined("user-1", "soul-a", "c-2"))
        assertFalse(kept.isDeclined("user-1", "soul-b", "c-1"))
        assertFalse(kept.isDeclined("user-2", "soul-a", "c-1"))
    }

    @Test
    fun `ids are kept in lower case, each pair once, beside the others`() {
        declines().decline("USER-1", "SOUL-A", "C-1")
        declines().decline("user-1", "soul-a", "c-1")
        declines().decline("user-1", "soul-b", "c-1")
        assertEquals(setOf("soul-a:c-1", "soul-b:c-1"), prefs.getStringSet("linkDeclines.user-1", null))
        assertTrue(declines().isDeclined("User-1", "Soul-A", "C-1"))
    }

    @Test
    fun `an entry nobody can read declines nothing, and is written over`() {
        prefs.edit { putString("linkDeclines.user-1", "not a set") }
        assertFalse(declines().isDeclined("user-1", "soul-a", "c-1"))
        declines().decline("user-1", "soul-a", "c-1")
        assertTrue(declines().isDeclined("user-1", "soul-a", "c-1"))
    }

    @Test
    fun `signing out forgets every account's, and nothing else`() {
        prefs.edit { putString("other", "kept") }
        declines().decline("user-1", "soul-a", "c-1")
        declines().decline("user-2", "soul-a", "c-1")
        declines().clearAll()
        assertEquals(setOf("other"), prefs.all.keys)
    }
}
