package app.pbbls.android.features.path.sentence

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PageTypography
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.glyph.GlyphForm
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionWithPalette
import app.pbbls.android.core.ui.render.GlyphImage

private val CELL = 48.dp
private val FIGURE = 48.dp
private val DOMAIN_GLYPH = 24.dp

/** What waits because as many are picked as can be. */
private const val FULL_ALPHA = 0.4f
private const val PICKED_ALPHA = 0.1f

/** One answer of the first two questions: its words, and the figure over them. */
internal class FigureAnswer(
    val value: Int,
    val label: String,
    val figure: @Composable () -> Unit,
)

/** Three figures side by side; in a large text, one under the other. [picked] is the answer given: the pale default is not one. */
@Composable
internal fun FigureCells(
    answers: List<FigureAnswer>,
    picked: Int?,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cell: @Composable (FigureAnswer, Modifier) -> Unit = { answer, at ->
        val isPicked = picked == answer.value
        val shape = MaterialTheme.shapes.large
        val press =
            at
                .clip(shape)
                .background(if (isPicked) MaterialTheme.colorScheme.primary.copy(alpha = PICKED_ALPHA) else Color.Transparent)
                .selectable(selected = isPicked, role = Role.RadioButton) { onPick(answer.value) }
        if (isLargeText()) {
            Row(
                press.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(FIGURE), contentAlignment = Alignment.Center) { answer.figure() }
                Text(answer.label, style = PageTypography.sentenceFigure)
            }
        } else {
            Column(
                press.padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Box(Modifier.height(FIGURE), contentAlignment = Alignment.BottomCenter) { answer.figure() }
                Text(answer.label, style = PageTypography.sentenceFigure, textAlign = TextAlign.Center)
            }
        }
    }
    if (isLargeText()) {
        Column(modifier.fillMaxWidth().selectableGroup()) { answers.forEach { cell(it, Modifier) } }
    } else {
        Row(modifier.fillMaxWidth().selectableGroup()) { answers.forEach { cell(it, Modifier.weight(1f)) } }
    }
}

/** A moment, a day, a period of life: a sign for how long, never the person's stone (F22). */
@Composable
internal fun DurationFigure(intensity: Int) {
    when (intensity) {
        1 ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PbblsGlyphImage(PbblsGlyph.PEBBLE_FLAT, null, Modifier.offset(y = GROUND_GAP), GlyphForm.SOLID, 28.dp)
                Box(Modifier.width(36.dp).height(3.dp).background(LocalContentColor.current, MaterialTheme.shapes.extraSmall))
            }
        2 -> PbblsGlyphImage(PbblsGlyph.MENHIR, null, form = GlyphForm.SOLID, size = FIGURE)
        else -> PbblsGlyphImage(PbblsGlyph.DOLMEN_2, null, form = GlyphForm.SOLID, size = FIGURE)
    }
}

/** The flat pebble touches the ground: its drawing leaves room under it. */
private val GROUND_GAP = 6.dp

/** A line that falls, one that stays level, one that rises. */
@Composable
internal fun PolarityFigure(positiveness: Int) {
    val ink = LocalContentColor.current
    Canvas(Modifier.width(42.dp).height(24.dp)) {
        val curve = CURVES.getValue(positiveness)
        scale(density, density, pivot = Offset.Zero) {
            drawPath(curve, ink, style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** In a box of 42 by 24. */
private val CURVES =
    mapOf(
        -1 to "M2 6H15L21 20L27 6H40",
        0 to "M2 12H40",
        1 to "M2 19C12 19 13 4 21 4S30 19 40 19",
    ).mapValues { (_, path) -> PathParser().parsePathString(path).toPath() }

/** Cells in two columns; one in a large text. */
@Composable
internal fun <T> AnswerGrid(
    rows: List<T>,
    modifier: Modifier = Modifier,
    cell: @Composable (T, Modifier) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        rows.chunked(answerColumns()).forEach { AnswerLine(it, cell) }
    }
}

@Composable
internal fun answerColumns(): Int = if (isLargeText()) 1 else 2

/** One line of the grid, for the full list too, which lays them out as they come into sight. */
@Composable
internal fun <T> AnswerLine(
    rows: List<T>,
    cell: @Composable (T, Modifier) -> Unit,
) {
    val columns = answerColumns()
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        rows.forEach { cell(it, Modifier.weight(1f)) }
        repeat(columns - rows.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** An emotion in its family's colours. */
@Composable
internal fun EmotionCell(
    row: EmotionWithPalette,
    name: String,
    picked: List<String>,
    isFull: Boolean,
    isNight: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPicked = row.id in picked
    val ink = EmotionInk(row.palette, isNight)
    AnswerCell(
        isPicked = isPicked,
        enabled = isPicked || !isFull,
        ground = if (isPicked) ink.pressedCell else ink.cell,
        onToggle = { onToggle(row.id) },
        modifier = modifier,
    ) {
        Text(row.emoji, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
        Text(name, style = MaterialTheme.typography.labelLarge, color = if (isPicked) ink.onPressedCell else ink.label)
    }
}

@Composable
internal fun DomainCell(
    row: Domain,
    name: String,
    picked: List<String>,
    isFull: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPicked = row.id in picked
    AnswerCell(
        isPicked = isPicked,
        enabled = isPicked || !isFull,
        ground = domainGround(isPicked),
        onToggle = { onToggle(row.id) },
        modifier = modifier,
    ) {
        DomainMark(row, isPicked)
        Text(name, style = MaterialTheme.typography.labelLarge, color = domainInk(isPicked))
    }
}

@Composable
internal fun domainGround(isPicked: Boolean): Color =
    if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest

@Composable
internal fun domainInk(isPicked: Boolean): Color =
    if (isPicked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

/** The domain's own drawing, when it has one. */
@Composable
internal fun DomainMark(
    row: Domain,
    isPicked: Boolean,
) {
    val strokes = row.strokes ?: return
    val viewBox = row.viewBox ?: return
    GlyphImage(
        strokes = strokes,
        viewBox = viewBox,
        strokeColor = if (isPicked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(DOMAIN_GLYPH),
    )
}

@Composable
internal fun AnswerCell(
    isPicked: Boolean,
    enabled: Boolean,
    ground: Color,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier
            .alpha(if (enabled) 1f else FULL_ALPHA)
            .clip(MaterialTheme.shapes.medium)
            .background(ground)
            .toggleable(value = isPicked, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .heightIn(min = CELL)
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}
