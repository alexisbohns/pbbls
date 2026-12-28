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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import app.pbbls.android.features.path.card.block.logic.PebbleBlockCell
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertArrayEquals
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
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "fr-rFR-w480dp-h1400dp-xhdpi")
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
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalLayoutDirection provides direction,
            ) {
                PebblesTestHarness {
                    PebblesTheme {
                        Column {
                            blocks.forEach { block ->
                                Box {
                                    PebbleBlock(
                                        content = PebbleBlockContent.of(block.pebble),
                                        pebble = block.pebble,
                                        palette = if (block.pebble == null) null else joy,
                                        families = listOf("joy"),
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
                Printed(node.config[SemanticsProperties.Text].joinToString { it.text }, results.single(), node.whole())
            }

    /**
     * The text laid out again as it was drawn: its own string, style and density, wrapping at the node's width or not at
     * all. The layout the semantics hand out will not do: it is as wide as the widest the text was allowed.
     */
    private fun Printed.asDrawn(): TextLayoutResult {
        val input = layout.layoutInput
        return TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection).measure(
            text = input.text,
            style = input.style,
            softWrap = input.softWrap,
            constraints = if (input.softWrap) Constraints(maxWidth = bounds.width.toInt()) else Constraints(),
        )
    }

    /** Whether the node is smaller than what was to be drawn in it. */
    private fun Printed.cut() = asDrawn().size.let { it.width > bounds.width + 1 || it.height > bounds.height + 1 }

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

    /** Every printed text is drawn whole, breaks only between words, and no two long names touch. */
    private fun assertNamesWholeAndApart() {
        val printed = printed()
        printed.forEach { one ->
            assertFalse("\"${one.text}\" is cut", one.cut())
            val drawn = one.asDrawn()
            val text = one.layout.layoutInput.text.text
            for (line in 0 until drawn.lineCount - 1) {
                val end = drawn.getLineEnd(line)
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

    private fun cell(cell: PebbleBlockCell): Rect = cells()[cell.ordinal].whole()

    private fun SemanticsNode.whole() = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))

    private fun Rect.holds(other: Rect) =
        other.left >= left - 1 && other.top >= top - 1 && other.right <= right + 1 && other.bottom <= bottom + 1

    private fun namesFitAt(
        width: Dp,
        fontScale: Float,
        row: Boolean,
    ) {
        set(Block(pebble(longNames), width = width), fontScale = fontScale)

        val domains = cell(PebbleBlockCell.DOMAINS)
        val names = printed().filter { one -> longNames.any { it.name == one.text.replace('\n', ' ') } }
        assertEquals(3, names.size)
        // The row's names start on one line, the list's one under the other.
        assertEquals(if (row) 1 else 3, names.map { it.bounds.top }.toSet().size)
        names.forEachIndexed { index, name ->
            assertTrue("${name.text} ${name.bounds} leaves $domains", domains.holds(name.bounds))
            names.drop(index + 1).forEach { other -> assertFalse(name.bounds.overlaps(other.bounds)) }
        }
    }

    @Test
    fun `the row's names stay in their cell and apart at 361 dp`() = namesFitAt(361.dp, 1f, row = true)

    /** At this width and scale « développement » no longer fits under its seal even at 0.8: the list. */
    @Test
    fun `the names stay in their cell and apart at 361 dp and scale 1,3`() = namesFitAt(361.dp, 1.3f, row = false)

    @Test
    fun `the row's names stay in their cell and apart at 440 dp and scale 1,3`() = namesFitAt(440.dp, 1.3f, row = true)

    /** Which part of the block each silent child is, and the cell that must hold it. */
    private val parts =
        mapOf(
            "STONE" to PebbleBlockCell.STONE,
            "EMOTION" to PebbleBlockCell.EMOTION,
            "DOMAINS" to PebbleBlockCell.DOMAINS,
            "POLARITY" to PebbleBlockCell.POLARITY,
            "POLARITY_FIGURES" to PebbleBlockCell.POLARITY,
            "INTENSITY" to PebbleBlockCell.INTENSITY,
            "INTENSITY_FIGURES" to PebbleBlockCell.INTENSITY,
        )

    private fun assertCellsHoldTheirContents() {
        parts.forEach { (part, cell) ->
            val bounds = compose.onNode(hasTestTag(part), useUnmergedTree = true).fetchSemanticsNode().whole()
            assertTrue("$part $bounds leaves ${cell(cell)}", cell(cell).holds(bounds))
        }
        val printed = printed()
        printed.forEach { one ->
            assertTrue("\"${one.text}\" ${one.bounds} is in no cell", PebbleBlockCell.entries.any { cell(it).holds(one.bounds) })
        }
    }

    private fun contentsHeldAt(
        width: Dp,
        fontScale: Float,
    ) {
        set(Block(pebble(longNames), width = width), fontScale = fontScale)

        assertCellsHoldTheirContents()
    }

    @Test
    fun `cells hold their contents at 328 dp`() = contentsHeldAt(328.dp, 1f)

    @Test
    fun `cells hold their contents at 361 dp`() = contentsHeldAt(361.dp, 1f)

    @Test
    fun `cells hold their contents at 328 dp and scale 2`() = contentsHeldAt(328.dp, 2f)

    @Test
    fun `cells hold their contents at 361 dp and scale 2`() = contentsHeldAt(361.dp, 2f)

    @Test
    fun `right to left mirrors the places`() {
        set(Block(pebble()), direction = LayoutDirection.Rtl)

        assertTrue(cell(PebbleBlockCell.STONE).left > cell(PebbleBlockCell.EMOTION).left)
        assertTrue(cell(PebbleBlockCell.POLARITY).left > cell(PebbleBlockCell.INTENSITY).left)
        val names = printed().associate { it.text to it.bounds }
        assertTrue(names.getValue("amis").left > names.getValue("travail").left)
        assertCellsHoldTheirContents()
    }

    @Test
    fun `the box is one traversal group`() {
        set(Block(pebble()))

        assertTrue(compose.onNodeWithTag(PEBBLE_BLOCK_TAG).fetchSemanticsNode().config[SemanticsProperties.IsTraversalGroup])
    }

    /** Pixels of the sealing wax: a red brown no pulp, ink or label comes near. */
    @Test
    fun `the seals are drawn`() {
        set(Block(pebble()))

        val image = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).captureToImage()
        val domains = cell(PebbleBlockCell.DOMAINS)
        val origin = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).fetchSemanticsNode().positionInRoot
        val pixels = image.toPixelMap()
        var wax = 0
        for (x in (domains.left - origin.x).toInt() until (domains.right - origin.x).toInt()) {
            for (y in (domains.top - origin.y).toInt() until (domains.bottom - origin.y).toInt()) {
                val pixel = pixels[x, y]
                if (pixel.red - pixel.blue > 0.3f && pixel.red < 0.85f) wax++
            }
        }
        // Two seals 33 dp round at 2x hold some 3,400 pixels each.
        assertTrue("$wax wax pixels", wax > 3000)
    }

    @Test
    fun `a box with no width draws nothing`() {
        set(Block(pebble(), width = 0.dp))

        assertTrue(compose.onAllNodes(hasTestTag(PEBBLE_BLOCK_TAG)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a box narrower than its cells' padding draws nothing`() {
        set(Block(pebble(), width = 22.dp))

        assertTrue(compose.onAllNodes(hasTestTag(PEBBLE_BLOCK_TAG)).fetchSemanticsNodes().isEmpty())
    }

    /** The stone's cell as drawn, before and after it takes focus in [mode]. */
    private fun stoneCellAroundFocus(mode: InputMode): Pair<IntArray, IntArray> {
        val focus = FocusRequester()
        val inputMode =
            object : InputModeManager {
                override val inputMode = mode

                override fun requestInputMode(inputMode: InputMode) = false
            }
        compose.setContent {
            CompositionLocalProvider(LocalInputModeManager provides inputMode) {
                PebblesTestHarness {
                    PebblesTheme {
                        PebbleBlock(PebbleBlockContent.of(null), null, null, null, references, 361.dp, stoneFocus = focus)
                    }
                }
            }
        }

        fun drawn(): IntArray {
            val map = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).captureToImage().toPixelMap()
            return IntArray(map.width * map.height) { map[it % map.width, it / map.width].toArgb() }
        }
        val before = drawn()
        compose.runOnIdle { focus.requestFocus() }
        assertTrue(cells().first().config[SemanticsProperties.Focused])
        return before to drawn()
    }

    @Test
    fun `the stone's focus is outlined for a keyboard`() {
        val (before, focused) = stoneCellAroundFocus(InputMode.Keyboard)

        assertFalse(before.contentEquals(focused))
    }

    @Test
    fun `the stone's focus is not outlined in touch mode`() {
        val (before, focused) = stoneCellAroundFocus(InputMode.Touch)

        assertArrayEquals(before, focused)
    }

    private val unbreakable = "a".repeat(60)

    /** A word no cell can hold is set at the floor, then broken: never smaller, never out of its cell. */
    private fun assertBrokenAtTheFloor(
        text: String,
        fullLine: Float,
    ) {
        val word = printed().single { it.text == text }
        val drawn = word.asDrawn()
        assertTrue("${drawn.lineCount} lines", drawn.lineCount > 1)
        assertFalse(word.cut())
        assertTrue("${drawn.getLineBottom(0)} of $fullLine", drawn.getLineBottom(0) >= fullLine * 0.55f)
    }

    @Test
    fun `an endless domain name breaks at the floor`() {
        set(Block(pebble(listOf(domain("d-long", "custom-4", unbreakable), friends)), width = 328.dp))
        val full = printed().single { it.text == "amis" }.asDrawn().getLineBottom(0)

        assertBrokenAtTheFloor(unbreakable, full)
    }

    @Test
    fun `an endless emotion name breaks at the floor`() {
        val long = pebble().copy(emotion = EmotionRef("e-long", "custom", unbreakable))
        set(Block(long, width = 328.dp))
        // « positif » is set in the same style, at its full size.
        val full = printed().single { it.text == "positif" }.asDrawn().getLineBottom(0)

        assertBrokenAtTheFloor(unbreakable, full)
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
                        PebbleBlock(PebbleBlockContent.of(pebble(longNames)), pebble(longNames), joy, listOf("joy"), references, 361.dp)
                    }
                }
            }
        }
        val before = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).getUnclippedBoundsInRoot()

        scale = 2f
        compose.waitForIdle()

        val after = compose.onNodeWithTag(PEBBLE_BLOCK_TAG).getUnclippedBoundsInRoot()
        assertTrue(after.bottom - after.top > before.bottom - before.top)
        assertTrue(printed().none { it.cut() })
    }

    private fun bandTextStaysOnOneLine(
        width: Dp,
        fontScale: Float,
    ) {
        set(Block(pebble(), width = width), fontScale = fontScale)

        val band = printed().filter { it.text in listOf("de la semaine", "Intensité", "positif", "Polarité") }
        assertEquals(4, band.size)
        band.forEach { assertEquals(it.text, 1, it.asDrawn().lineCount) }
        assertTrue(band.none { it.cut() })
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
        assertEquals(1, name.asDrawn().lineCount)
        assertFalse(name.cut())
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
                        families = listOf("joy"),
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
