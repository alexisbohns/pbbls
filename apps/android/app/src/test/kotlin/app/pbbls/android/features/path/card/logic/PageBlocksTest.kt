package app.pbbls.android.features.path.card.logic

import app.pbbls.android.features.path.card.logic.PageBlock.COLLECTIONS
import app.pbbls.android.features.path.card.logic.PageBlock.NOTE
import app.pbbls.android.features.path.card.logic.PageBlock.VOICE
import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `PageBlocksTests`, without the sharing row (it lands with the turn's removal). */
class PageBlocksTest {
    @Test
    fun pebbleOrder() {
        assertEquals(listOf(NOTE, VOICE, COLLECTIONS), PageBlocks.shown("x", hasVoice = true, isPebble = true, hasCollections = true))
    }

    @Test
    fun blankWordsPrintNoNote() {
        assertEquals(emptyList<PageBlock>(), PageBlocks.shown("  \n", hasVoice = false, isPebble = true, hasCollections = false))
        assertEquals(emptyList<PageBlock>(), PageBlocks.shown(null, hasVoice = false))
    }

    @Test
    fun bareHasNoCollections() {
        assertEquals(listOf(NOTE, VOICE), PageBlocks.shown("x", hasVoice = true, isPebble = false, hasCollections = true))
    }

    @Test
    fun bareWithWords() {
        assertEquals(listOf(NOTE, VOICE), PageBlocks.shown("x", true, isPebble = false))
    }

    @Test
    fun bareWithoutWords() {
        assertEquals(emptyList<PageBlock>(), PageBlocks.shown(null, false, isPebble = false))
    }

    @Test
    fun noCollectionsNoLine() {
        assertEquals(listOf(NOTE), PageBlocks.shown("x", hasVoice = false))
    }
}
