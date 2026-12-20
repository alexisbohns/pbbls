package app.pbbls.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `MomentExcerptTests`, case for case: the cut must give iOS's answer (and SQL's) on every input. */
class MomentExcerptTest {
    private fun String.cp() = codePointCount(0, length)

    @Test
    fun `nil and blank give nil`() {
        assertNull(MomentExcerpt.make(null))
        assertNull(MomentExcerpt.make("   "))
        assertNull(MomentExcerpt.make(" \n\t "))
    }

    @Test
    fun `a long sentence is cut on a word`() {
        val long = "The rails hummed all the way to Lyon and I watched the fields go by. ".repeat(7)
        val collapsed = long.trim(' ')
        val excerpt = MomentExcerpt.make(long)
        assertNotNull(excerpt)
        assertTrue(excerpt!!.cp() <= 160)
        assertTrue(collapsed.startsWith(excerpt))
        assertEquals(' ', collapsed[excerpt.length])
    }

    @Test
    fun `a word that ends exactly at the limit is kept whole`() {
        val a160 = "a".repeat(160)
        assertEquals(a160, MomentExcerpt.make("$a160 b"))
        val a158 = "a".repeat(158)
        assertEquals("x $a158", MomentExcerpt.make("x $a158 b"))
    }

    @Test
    fun `no space cuts at the limit`() {
        assertEquals(160, MomentExcerpt.make("x".repeat(300))!!.cp())
    }

    @Test
    fun `scalars count once`() {
        val excerpt = MomentExcerpt.make("🪨\u00E9".repeat(150))!!
        assertEquals(160, excerpt.cp())
        assertTrue(excerpt.startsWith("🪨\u00E9🪨\u00E9"))
    }

    @Test
    fun `flags count two scalars each`() {
        assertEquals("🇫🇷".repeat(80), MomentExcerpt.make("🇫🇷".repeat(100)))
    }

    @Test
    fun `a no-break space is not whitespace`() {
        assertEquals("\u00A0a\u00A0\u00A0b\u00A0", MomentExcerpt.make("\u00A0a\u00A0\u00A0b\u00A0"))
        assertEquals("\u00A0", MomentExcerpt.make("\u00A0"))
    }

    @Test
    fun `the six ASCII whitespace characters collapse`() {
        assertEquals("a b", MomentExcerpt.make("\u000Ca\u000B\r\nb\t"))
    }

    @Test
    fun `runs collapse and the ends trim`() {
        assertEquals("a b", MomentExcerpt.make("  a\n\nb  "))
    }

    @Test
    fun `a short description is kept`() {
        assertEquals("Coffee with Ana before the train.", MomentExcerpt.make("Coffee with Ana before the train."))
    }

    @Test
    fun `a long note is cut on a word`() {
        val description =
            "We walked down to the fountain a little before the lights came on. " +
                "Ana had brought a thermos of tea and Elio a bag of small oranges. " +
                "Nobody said much for a while, and it was good not to have to. " +
                "A child ran circles around the basin until her father caught her by the hood."
        assertEquals(
            "We walked down to the fountain a little before the lights came on. Ana had brought a thermos of tea and Elio a bag of small oranges. Nobody said much for a",
            MomentExcerpt.make(description),
        )
    }

    @Test
    fun `supplementaryCharactersCountOnce`() {
        val input = "🪨".repeat(100) + " tail"
        assertEquals(205, input.length)
        assertEquals(105, input.cp())
        assertEquals(input, MomentExcerpt.make(input))
    }
}
