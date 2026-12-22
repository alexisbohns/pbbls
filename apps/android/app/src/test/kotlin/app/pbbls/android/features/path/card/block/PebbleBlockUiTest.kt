package app.pbbls.android.features.path.card.block

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.features.path.card.CollectionsLine
import app.pbbls.android.features.path.card.block.logic.BlockInk
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pebble block's cells: what TalkBack reads, what is printed, that nothing is cut, and the collections line. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "fr-rFR-w412dp-h1400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleBlockUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val joy =
        requireNotNull(
            EmotionPalette.fromHex("#A15C08FF", "#CF8C39FF", "#FAF6EAFF", "#A15C081A", "#201202FF", "#714006FF"),
        )

    private fun domain(
        id: String,
        slug: String,
        name: String,
    ) = DomainRef(id, slug, name)

    private val friends = domain("d-friends", "friends", "Friends")
    private val work = domain("d-work", "work", "Work")

    private val longNames =
        listOf(
            domain("d-1", "custom-1", "développement personnel"),
            domain("d-2", "custom-2", "santé mentale"),
            domain("d-3", "custom-3", "vie de famille"),
        )

    private val references =
        (listOf(friends, work) + longNames).map {
            Domain(it.id, it.slug, it.name, "", listOf(GlyphStroke("M 40,160 L 100,40 L 160,160 Z", 6.0)), "0 0 200 200")
        }

    private fun pebble(domains: List<DomainRef> = listOf(friends, work)) =
        MomentPebble(
            id = "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a01",
            intensity = 2,
            positiveness = 1,
            visibility = Visibility.PRIVATE,
            emotion = EmotionRef("e-angry", "angry", "Anger"),
            domains = domains,
        )

    /** One block to compose; several stand in a column so their heights can be compared in one go. */
    private class Block(
        val pebble: MomentPebble?,
        val width: Dp = 361.dp,
        val references: List<Domain>? = null,
        val onEmptyTap: (() -> Unit)? = null,
    )

    private fun set(
        vararg blocks: Block,
        fontScale: Float = 1f,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                PebblesTestHarness {
                    PebblesTheme {
                        Column {
                            blocks.forEach { block ->
                                Box {
                                    PebbleBlock(
                                        content = PebbleBlockContent.of(block.pebble),
                                        pebble = block.pebble,
                                        palette = if (block.pebble == null) null else joy,
                                        domains = block.references ?: references,
                                        width = block.width,
                                        modifier = Modifier,
                                        onEmptyTap = block.onEmptyTap,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private val inBlock = hasAnyAncestor(hasTestTag(PEBBLE_BLOCK_TAG))

    private fun cells(): List<SemanticsNode> =
        compose
            .onAllNodes(inBlock and SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            .fetchSemanticsNodes()
            .sortedBy { it.config.getOrNull(SemanticsProperties.TraversalIndex) }

    private fun readings() = cells().map { it.config[SemanticsProperties.ContentDescription].single() }

    private class Printed(
        val text: String,
        val layout: TextLayoutResult,
        val bounds: Rect,
    )

    private fun printed(): List<Printed> =
        compose
            .onAllNodes(inBlock and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
                Printed(node.config[SemanticsProperties.Text].joinToString { it.text }, results.single(), node.boundsInRoot)
            }

    /**
     * Whether glyphs run past the text's box. `hasVisualOverflow` will not do: the layout the semantics hand out is as
     * wide as the widest it was allowed, so it reports an overflow for every text narrower than its column.
     */
    private fun TextLayoutResult.cut() = didOverflowHeight || (0 until lineCount).any { getLineRight(it) > size.width + 1 }

    private fun heights() = compose.onAllNodes(hasTestTag(PEBBLE_BLOCK_TAG)).fetchSemanticsNodes().map { it.size.height }

    @Test
    fun `each cell is one node, in reading order`() {
        set(Block(pebble()))

        assertEquals(
            listOf("Gemme moyenne", "Émotion, colère", "Domaines, amis et travail", "Polarité, positif", "Intensité, de la semaine"),
            readings(),
        )
    }

    @Test
    fun `an empty block asks`() {
        set(Block(pebble = null))

        assertEquals(
            listOf("Une pierre", "Émotion, laquelle ?", "Domaines, lesquels ?", "Polarité, quel sens ?", "Intensité, de quand ?"),
            readings(),
        )
        // The mark never stands alone on a line: it is glued to its word where it is drawn.
        assertTrue(printed().filter { "?" in it.text }.all { "\u00A0?" in it.text })
    }

    @Test
    fun `four domains draw three`() {
        set(Block(pebble(listOf(friends, work) + longNames.take(2))))

        val texts = printed().map { it.text.replace('\n', ' ') }
        assertTrue(texts.containsAll(listOf("amis", "travail", "développement personnel")))
        assertFalse("santé mentale" in texts)
    }

    @Test
    fun `the box stands as tall without the reference domains`() {
        set(Block(pebble(), references = emptyList()), Block(pebble()))

        val (without, with) = heights()
        assertEquals(with, without)
    }

    private fun sameHeightAt(
        width: Dp,
        fontScale: Float,
    ) {
        val kinds = listOf(1, 2, 3).map { Block(pebble().copy(intensity = it), width = width) }
        set(
            Block(pebble = null, width = width),
            Block(pebble(emptyList()), width = width),
            *kinds.toTypedArray(),
            fontScale = fontScale,
        )

        val heights = heights()
        assertEquals(heights.toString(), 1, heights.toSet().size)
    }

    @Test
    fun `one height whatever it says at 328 dp`() = sameHeightAt(328.dp, 1f)

    @Test
    fun `one height whatever it says at 328 dp and scale 1,15`() = sameHeightAt(328.dp, 1.15f)

    @Test
    fun `one height whatever it says at 328 dp and scale 1,3`() = sameHeightAt(328.dp, 1.3f)

    @Test
    fun `one height whatever it says at 361 dp`() = sameHeightAt(361.dp, 1f)

    @Test
    fun `one height whatever it says at 361 dp and scale 1,15`() = sameHeightAt(361.dp, 1.15f)

    @Test
    fun `one height whatever it says at 361 dp and scale 1,3`() = sameHeightAt(361.dp, 1.3f)

    private fun assertNamesWholeAndApart() {
        val printed = printed()
        assertTrue(printed.none { it.layout.cut() })
        printed.forEach { one ->
            val text = one.layout.layoutInput.text.text
            for (line in 0 until one.layout.lineCount - 1) {
                val end = one.layout.getLineEnd(line)
                val before = text[end - 1]
                assertTrue("\"$text\" is split at $end", before.isWhitespace() || before == '-')
            }
        }
        val names = printed.filter { one -> longNames.any { it.name == one.text.replace('\n', ' ') } }
        assertEquals(3, names.size)
        names.forEachIndexed { index, name ->
            names.drop(index + 1).forEach { other -> assertFalse(name.bounds.overlaps(other.bounds)) }
        }
    }

    @Test
    fun `long names are whole and apart at 360 dp`() = longNamesAt(1f, 320.dp)

    @Test
    fun `long names are whole and apart at 360 dp and scale 1,3`() = longNamesAt(1.3f, 320.dp)

    @Test
    fun `long names are whole and apart at 360 dp and scale 2`() = longNamesAt(2f, 320.dp)

    @Test
    fun `long names are whole and apart at 320 dp`() = longNamesAt(1f, 280.dp)

    @Test
    fun `long names are whole and apart at 320 dp and scale 1,3`() = longNamesAt(1.3f, 280.dp)

    @Test
    fun `long names are whole and apart at 320 dp and scale 2`() = longNamesAt(2f, 280.dp)

    private fun longNamesAt(
        fontScale: Float,
        width: Dp,
    ) {
        set(Block(pebble(longNames), width = width), fontScale = fontScale)

        assertNamesWholeAndApart()
    }

    @Test
    fun `the box grows at the largest font and nothing is cut`() {
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                PebblesTestHarness {
                    PebblesTheme {
                        PebbleBlock(PebbleBlockContent.of(pebble(longNames)), pebble(longNames), joy, references, 361.dp)
                    }
                }
            }
        }
        val before = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).getUnclippedBoundsInRoot()

        scale = 2f
        compose.waitForIdle()

        val after = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).getUnclippedBoundsInRoot()
        assertTrue(after.bottom - after.top > before.bottom - before.top)
        assertTrue(printed().none { it.layout.cut() })
    }

    private fun bandTextStaysOnOneLine(
        width: Dp,
        fontScale: Float,
    ) {
        set(Block(pebble(), width = width), fontScale = fontScale)

        val band = printed().filter { it.text in listOf("de la semaine", "Intensité", "positif", "Polarité") }
        assertEquals(4, band.size)
        band.forEach { assertEquals(it.text, 1, it.layout.lineCount) }
        assertTrue(band.none { it.layout.cut() })
    }

    @Test
    fun `the band's words stay on one line at 360 dp`() = bandTextStaysOnOneLine(320.dp, 1f)

    @Test
    fun `the band's words stay on one line at 360 dp and scale 1,3`() = bandTextStaysOnOneLine(320.dp, 1.3f)

    @Test
    fun `the band's words stay on one line at 320 dp`() = bandTextStaysOnOneLine(280.dp, 1f)

    @Test
    fun `the band's words stay on one line at 320 dp and scale 1,3`() = bandTextStaysOnOneLine(280.dp, 1.3f)

    @Test
    fun `a tap on an empty block asks, with the five cells left alone`() {
        var taps = 0
        set(Block(pebble = null, onEmptyTap = { taps++ }))

        compose.onNodeWithTag(PEBBLE_BLOCK_TAG).performTouchInput { click(center) }

        assertEquals(1, taps)
        assertEquals(5, cells().size)
        assertTrue(cells().none { SemanticsActions.OnClick in it.config })
    }

    @Test
    fun `a filled block ignores the tap`() {
        var taps = 0
        set(Block(pebble(), onEmptyTap = { taps++ }))

        compose.onNodeWithTag(PEBBLE_BLOCK_TAG).performTouchInput { click(center) }

        assertEquals(0, taps)
    }

    @Test
    fun `a long emotion is set smaller rather than split`() {
        val amazed = pebble().copy(emotion = EmotionRef("e-custom", "custom", "Émerveillement"))
        set(Block(amazed, width = 280.dp), fontScale = 2f)

        val name = printed().single { it.text == "émerveillement" }
        assertEquals(1, name.layout.lineCount)
        assertFalse(name.layout.cut())
    }

    @Test
    fun `a landed completion is announced and can be focused on the stone`() {
        val focus = FocusRequester()
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    PebbleBlock(
                        content = PebbleBlockContent.of(pebble()),
                        pebble = pebble(),
                        palette = joy,
                        domains = references,
                        width = 361.dp,
                        stoneFocus = focus,
                        announce = true,
                    )
                }
            }
        }
        compose.runOnIdle { focus.requestFocus() }

        assertEquals("Ton galet. Gemme moyenne", readings().first())
        assertTrue(cells().first().config[SemanticsProperties.Focused])
        assertEquals(LiveRegionMode.Polite, cells().first().config[SemanticsProperties.LiveRegion])
    }

    @Test
    fun `the emotion's name alone wears the emotion's ink`() {
        set(Block(pebble()))

        val colours = printed().associate { it.text to it.layout.layoutInput.style.color }
        assertEquals(BlockInk.emotion(joy, night = false).color, colours["colère"])
        assertEquals(PulpPalette.LIGHT.color(PulpPalette.LIGHT.ink), colours["positif"])
        assertEquals(PulpPalette.LIGHT.color(PulpPalette.LIGHT.ink), colours["de la semaine"])
        assertEquals(PulpPalette.LIGHT.color(PulpPalette.LIGHT.ink), colours["amis"])
    }

    private fun setLine(collections: List<PebbleCollection>) {
        compose.setContent { PebblesTheme { CollectionsLine(collections) } }
    }

    @Test
    fun `two collections are one node naming both`() {
        setLine(listOf(PebbleCollection("c1", "Été 2026"), PebbleCollection("c2", "Le groupe")))

        val said =
            compose
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
                .fetchSemanticsNodes()
                .map { it.config[SemanticsProperties.ContentDescription].single() }
        assertEquals(listOf("Collections : Été 2026 et Le groupe"), said)
    }

    @Test
    fun `no collection, no node`() {
        setLine(emptyList())

        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            .fetchSemanticsNodes()
            .let { assertTrue(it.isEmpty()) }
    }
}
