package app.pbbls.android.features.path.card.logic

import app.pbbls.android.features.path.card.logic.PageBlock.COLLECTIONS
import app.pbbls.android.features.path.card.logic.PageBlock.NOTE
import app.pbbls.android.features.path.card.logic.PageBlock.PEOPLE
import app.pbbls.android.features.path.card.logic.PageBlock.SHARING
import app.pbbls.android.features.path.card.logic.PageBlock.VOICE
import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `PageBlocksTests`. */
class PageBlocksTest {
    @Test
    fun fullOrder() {
        assertEquals(
            listOf(NOTE, SHARING, PEOPLE, VOICE, COLLECTIONS),
            PageBlocks.shown("x", hasVoice = true, hasCollections = true, hasPeople = true),
        )
    }

    @Test
    fun minimum() {
        assertEquals(listOf(SHARING), PageBlocks.shown("  \n", hasVoice = false))
    }

    @Test
    fun noRowUntilTheAudienceIsKnown() {
        assertEquals(listOf(NOTE, VOICE), PageBlocks.shown("x", hasVoice = true, hasSharing = false))
        assertEquals(emptyList<PageBlock>(), PageBlocks.shown(null, hasVoice = false, hasSharing = false))
    }

    @Test
    fun noCollectionsNoLine() {
        assertEquals(listOf(NOTE, SHARING), PageBlocks.shown("x", hasVoice = false))
    }
}
