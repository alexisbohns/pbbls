package app.pbbls.android.features.path.card.block

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.card.block.logic.BlockInk
import app.pbbls.android.features.path.card.block.logic.PebbleBlockCell
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.card.block.logic.PebbleBlockWords
import app.pbbls.android.features.path.objects.forms.rememberObjectGrain
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.spine.focusOutline

internal const val PEBBLE_BLOCK_TAG = "pebble_block"

/** The room the words keep from the curves and figures, and the gap above them when they stand under. */
private val FIGURE_CLEARANCE = 8.dp

/** The focus outline follows a cell's hollow. */
private val FOCUS_SHAPE = RoundedCornerShape(PebbleBlockLayout.HOLLOW_RADIUS)

/** What a child of the block's layout is: a cell's pressed shell, or something that rests in one. */
private enum class Part {
    STONE,
    EMOTION,
    DOMAINS,
    POLARITY,
    POLARITY_FIGURES,
    INTENSITY,
    INTENSITY_FIGURES,
}

/** A column of a box [width] wide, in whole pixels, so the two columns and their gaps never pass the box. */
internal fun Density.blockColumnPx(width: Dp): Int = PebbleBlockLayout.column(width).toPx().toInt()

private data class Shell(
    val cell: PebbleBlockCell,
)

/**
 * The pebble block (spec §The pebble block): a moulded-pulp box under the opened page, its cells hollowed into it. The
 * stone spans the first column's two top rows; the emotion and the domains sit beside it; the polarity and the intensity
 * make the bottom band. One colour, the emotion's ink ([BlockInk]), on the chosen name, curve and figure; every other
 * value in the pulp's plain ink. Nothing animates at rest.
 *
 * TalkBack reads one node per cell, in [PebbleBlockCell] order. Each cell is two children of one layout: a shell (the
 * hollow, and the cell's reading) sized after its contents, and the contents, silent. That gives equal heights without
 * measuring anything twice or asking intrinsics of the stone.
 *
 * [families] are the pebble's emotions', for its stone; null while they are not loaded.
 *
 * [stoneFocus] and [announce] are the stone cell's, for a completion that lands; [onEmptyTap] answers a tap on an empty
 * block only, and is no action for TalkBack, whose route is the button under the box.
 */
@Composable
internal fun PebbleBlock(
    content: PebbleBlockContent,
    pebble: MomentPebble?,
    palette: EmotionPalette?,
    families: List<String>?,
    domains: List<Domain>,
    width: Dp,
    modifier: Modifier = Modifier,
    stoneFocus: FocusRequester? = null,
    announce: Boolean = false,
    onEmptyTap: (() -> Unit)? = null,
) {
    val night = PebblesTheme.spine.colors.isNight
    val pulp = PulpPalette.of(night)
    val ink = remember(palette, night) { BlockInk.emotion(palette, night).color }
    val grain = rememberObjectGrain(ObjectGrain.FIBRE)
    val density = LocalDensity.current
    val widthPx = with(density) { width.roundToPx() }
    val gapPx = with(density) { PebbleBlockLayout.GAP.roundToPx() }
    val columnPx = density.blockColumnPx(width)
    val column = with(density) { columnPx.toDp() }
    val inside = column - PebbleBlockLayout.CELL_PADDING * 2
    // A pane too narrow for a box, or for anything inside a cell's padding, draws none.
    if (inside <= 0.dp) return
    val band = rememberBandForm(inside)
    // Held, so a recomposition (the reference domains landing) does not build the slab and its blur again.
    val slab = remember(pulp, grain, night) { Modifier.pulpSlab(pulp, grain, night) }
    val latestTap by rememberUpdatedState(onEmptyTap)
    val tapToFill =
        if (content.isEmpty && onEmptyTap != null) {
            Modifier.pointerInput(Unit) { detectTapGestures { latestTap?.invoke() } }
        } else {
            Modifier
        }

    // The stone cell takes focus: it is what brings the block into view. Outlined while a keyboard holds it there, and
    // never in touch mode, where TalkBack draws its own frame.
    var stoneFocused by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current
    val outlined = stoneFocused && inputMode.inputMode == InputMode.Keyboard
    val focusColor = MaterialTheme.colorScheme.primary

    Layout(
        content = {
            PebbleBlockCell.entries.forEach { cell ->
                val focus =
                    if (cell == PebbleBlockCell.STONE) {
                        Modifier
                            .then(if (stoneFocus != null) Modifier.focusRequester(stoneFocus) else Modifier)
                            .onFocusChanged { stoneFocused = it.isFocused }
                            .focusable()
                            .then(if (outlined) Modifier.focusOutline(focusColor, FOCUS_SHAPE) else Modifier)
                    } else {
                        Modifier
                    }
                CellShell(cell, content, pulp, announce && cell == PebbleBlockCell.STONE, Modifier.layoutId(Shell(cell)).then(focus))
            }
            StoneCell(content, pebble, families, pulp, column, Modifier.silent(Part.STONE))
            EmotionCell(content, ink, pulp, inside, Modifier.silent(Part.EMOTION))
            DomainsCell(content, pulp, domains, inside, Modifier.silent(Part.DOMAINS))
            BlockCellText(
                PebbleBlockCell.POLARITY,
                content,
                pulp.color(pulp.ink),
                pulp,
                Modifier.silent(Part.POLARITY),
                valueMinHeight = band.valueHeight,
            )
            PolarityCurves(content.polarity, ink, pulp, Modifier.silent(Part.POLARITY_FIGURES))
            BlockCellText(
                PebbleBlockCell.INTENSITY,
                content,
                pulp.color(pulp.ink),
                pulp,
                Modifier.silent(Part.INTENSITY),
                valueMinHeight = band.valueHeight,
            )
            IntensityFigures(content.intensity, ink, pulp, Modifier.silent(Part.INTENSITY_FIGURES))
        },
        modifier =
            modifier
                .testTag(PEBBLE_BLOCK_TAG)
                .semantics { isTraversalGroup = true }
                .then(tapToFill)
                .then(slab),
    ) { measurables, _ ->
        val parts = measurables.associateBy(Measurable::layoutId)
        val under = band.under
        val pad = PebbleBlockLayout.CELL_PADDING.roundToPx()
        val clearance = FIGURE_CLEARANCE.roundToPx()
        val insidePx = (columnPx - pad * 2).coerceAtLeast(0)

        fun part(
            part: Part,
            constraints: Constraints,
        ) = parts.getValue(part).measure(constraints)

        fun loose(maxWidth: Int) = Constraints(maxWidth = maxWidth.coerceAtLeast(0))

        val emotion = part(Part.EMOTION, loose(insidePx))
        val domainsCell = part(Part.DOMAINS, Constraints.fixedWidth(insidePx))
        val curves = part(Part.POLARITY_FIGURES, Constraints())
        val figures = part(Part.INTENSITY_FIGURES, Constraints())
        val polarity = part(Part.POLARITY, loose(if (under) insidePx else insidePx - curves.width - clearance))
        val intensity = part(Part.INTENSITY, loose(if (under) insidePx else insidePx - figures.width - clearance))

        val row = PebbleBlockLayout.ROW_HEIGHT.roundToPx()
        val domainsHeight = maxOf(row, domainsCell.height + pad * 2)
        val top =
            maxOf(
                PebbleBlockLayout.STONE_CELL_HEIGHT.roundToPx(),
                maxOf(row, emotion.height + pad * 2) + gapPx + domainsHeight,
                PebbleBlockLayout.oval(column).height.roundToPx() + pad * 2,
            )
        // The domains' names keep their lines; the emotion takes what they leave.
        val emotionHeight = top - gapPx - domainsHeight
        // The curves stand beside the words but out of the height; under them they count.
        val polarityContent = if (under) polarity.height + clearance + curves.height else polarity.height
        val intensityContent =
            if (under) intensity.height + clearance + figures.height else maxOf(intensity.height, figures.height)
        val bandHeight = maxOf(PebbleBlockLayout.BAND_HEIGHT.roundToPx(), polarityContent + pad * 2, intensityContent + pad * 2)
        val stone = part(Part.STONE, Constraints.fixed(columnPx, top))

        fun shell(
            cell: PebbleBlockCell,
            height: Int,
        ) = parts.getValue(Shell(cell)).measure(Constraints.fixed(columnPx, height))

        val stoneShell = shell(PebbleBlockCell.STONE, top)
        val emotionShell = shell(PebbleBlockCell.EMOTION, emotionHeight)
        val domainsShell = shell(PebbleBlockCell.DOMAINS, domainsHeight)
        val polarityShell = shell(PebbleBlockCell.POLARITY, bandHeight)
        val intensityShell = shell(PebbleBlockCell.INTENSITY, bandHeight)

        val first = gapPx
        val second = gapPx * 2 + columnPx
        val bandTop = gapPx * 2 + top
        val domainsTop = gapPx * 2 + emotionHeight

        layout(widthPx, bandTop + bandHeight + gapPx) {
            stoneShell.placeRelative(first, gapPx)
            emotionShell.placeRelative(second, gapPx)
            domainsShell.placeRelative(second, domainsTop)
            polarityShell.placeRelative(first, bandTop)
            intensityShell.placeRelative(second, bandTop)

            stone.placeRelative(first, gapPx)
            emotion.placeRelative(second + pad, gapPx + pad)
            domainsCell.placeRelative(second + pad, domainsTop + pad)
            polarity.placeRelative(first + pad, bandTop + pad)
            intensity.placeRelative(second + pad, bandTop + pad)
            if (under) {
                curves.placeRelative(first + pad, bandTop + pad + polarity.height + clearance)
                figures.placeRelative(second + pad, bandTop + pad + intensity.height + clearance)
            } else {
                curves.placeRelative(first + columnPx - pad - curves.width, bandTop + (bandHeight - curves.height) / 2)
                figures.placeRelative(second + columnPx - pad - figures.width, bandTop + bandHeight - pad - figures.height)
            }
        }
    }
}

/** How the bottom band is set: whether its figures stand [under] the words, and the line its values are held to. */
private class BandForm(
    val under: Boolean,
    val valueHeight: Dp,
)

/**
 * The band's form for cells [inside] wide, chosen from everything the two cells can say in this language, never from
 * what they say now: the empty box and every filled one stand the same height. The figures go under the words from
 * [PebbleBlockLayout.FIGURES_UNDER_AT_FONT_SCALE], or as soon as a label, a value or a question would not fit on one
 * line beside them; under them, every value is held as tall as the tallest.
 */
@Composable
private fun rememberBandForm(inside: Dp): BandForm {
    val density = LocalDensity.current
    val labelDensity = rememberLabelDensity()
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    return remember(inside, density, resources, locale) {
        val contents =
            Valence.entries.map { PebbleBlockContent(valence = it, emotion = null, domains = emptyList()) } +
                PebbleBlockContent.EMPTY
        val band =
            listOf(
                PebbleBlockCell.POLARITY to POLARITY_CURVES_SIZE.width,
                PebbleBlockCell.INTENSITY to INTENSITY_FIGURES_SIZE.width,
            ).map { (cell, figure) ->
                val label = PebbleBlockWords.labelRes(cell)?.let(resources::getString).orEmpty()
                val values =
                    contents
                        .mapNotNull { PebbleBlockWords.value(cell, it, resources, locale) }
                        .distinct()
                        .map(::glueQuestion)
                Triple(label, values, figure)
            }

        fun width(
            text: String,
            style: TextStyle,
            at: Density,
        ) = measurer.measure(text, style, softWrap = false, maxLines = 1, density = at).size.width

        val under =
            density.fontScale >= PebbleBlockLayout.FIGURES_UNDER_AT_FONT_SCALE ||
                band.any { (label, values, figure) ->
                    val room = with(density) { (inside - figure - FIGURE_CLEARANCE).toPx() }
                    width(label, SpineTypography.blockLabel, labelDensity) > room ||
                        values.any { width(it, SpineTypography.blockValue, density) > room }
                }
        val maxWidth = with(density) { inside.roundToPx() }.coerceAtLeast(0)
        val tallest =
            band.flatMap { it.second }.maxOf {
                measurer.measure(it, SpineTypography.blockValue, constraints = Constraints(maxWidth = maxWidth)).size.height
            }
        BandForm(under, with(density) { tallest.toDp() })
    }
}

/** A cell's hollow, and the one thing TalkBack reads for it. */
@Composable
private fun CellShell(
    cell: PebbleBlockCell,
    content: PebbleBlockContent,
    pulp: PulpPalette,
    announce: Boolean,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val label = remember(cell, content, resources, locale) { PebbleBlockWords.accessibilityLabel(cell, content, resources, locale) }
    val said = if (announce) "${stringResource(R.string.pebble_block_announce)}. $label" else label
    Box(
        modifier
            .clearAndSetSemantics {
                contentDescription = said
                traversalIndex = cell.ordinal.toFloat()
                if (announce) liveRegion = LiveRegionMode.Polite
            }.rememberPulpHollow(PulpShape.CELL, pulp),
    )
}

/** Contents resting in a cell: its shell reads for it. */
private fun Modifier.silent(part: Part): Modifier = layoutId(part).clearAndSetSemantics { testTag = part.name }
