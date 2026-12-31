package app.pbbls.android.core.data

import app.pbbls.android.testing.InMemoryPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeptFormsTest {
    private val prefs = InMemoryPrefs()

    @Test
    fun `a form noted is known to the next process, another is not`() {
        KeptForms(prefs).note("a")
        val next = KeptForms(prefs)
        assertTrue(next.isKept("a"))
        assertFalse(next.isKept("b"))
    }

    @Test
    fun `only the last few are remembered`() {
        val kept = KeptForms(prefs)
        repeat(20) { kept.note("form-$it") }
        assertFalse(kept.isKept("form-0"))
        assertTrue(kept.isKept("form-19"))
        assertTrue(kept.isKept("form-12"))
        assertFalse(kept.isKept("form-11"))
    }

    @Test
    fun `an unreadable note counts as none`() {
        prefs.edit().putString("keptForms", "{not a list").commit()
        val kept = KeptForms(prefs)
        assertFalse(kept.isKept("a"))
        kept.note("a")
        assertTrue(kept.isKept("a"))
    }
}
