package app.pbbls.android.features.path.card.logic

import app.pbbls.android.features.path.card.logic.PageBlock.COLLECTIONS
import app.pbbls.android.features.path.card.logic.PageBlock.NOTE
import app.pbbls.android.features.path.card.logic.PageBlock.SHARING
import app.pbbls.android.features.path.card.logic.PageBlock.VOICE
import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `PageBlocksTests`. */
class PageBlocksTest {
    @Test
    fun pebbleOrder() {
        assertEquals(
            listOf(SHARING, NOTE, VOICE, COLLECTIONS),
            PageBlocks.shown("x", hasVoice = true, isPebble = true, hasCollections = true),
        )
    }

    @Test
    fun pebbleMinimum() {
        assertEquals(listOf(SHARING), PageBlocks.shown("  \n", hasVoice = false, isPebble = true, hasCollections = false))
    }

    @Test
    fun bareNothing() {
        assertEquals(emptyList<PageBlock>(), PageBlocks.shown(null, hasVoice = false, isPebble = false))
    }

    @Test
    fun bareHasNoSharingRow() {
        assertEquals(listOf(NOTE, VOICE), PageBlocks.shown("x", hasVoice = true, isPebble = false, hasCollections = true))
    }

    @Test
    fun noCollectionsNoLine() {
        assertEquals(listOf(SHARING, NOTE), PageBlocks.shown("x", hasVoice = false))
    }
}
