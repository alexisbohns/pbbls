package app.pbbls.android.features.path.sharing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.ui.PeerGlyphMark

private val FACE = 52.dp
private val MIN_TARGET = 48.dp

/** What a face draws inside, for a shape of [FACE]. */
private const val DRAWING = 24f / 52f
private const val CONNECTIONS_WEIGHT = 1.3f
private const val STACK_WEIGHT = 3f
private const val STACK_OVERLAP = 14f / 52f
private val STROKE = 1.5.dp
private val DASH = 4.dp
private const val HELD_ALPHA = 0.6f

/** From here the labels need more room than six columns leave. */
internal const val LARGE_TEXT = 1.5f

/** Under this height the faces in the bar would leave the fields no room. */
internal val SHORT_WINDOW = 600.dp
private const val LARGE_TEXT_COLUMNS = 3

/** What a tap on a face reports; every default is a no-op, for previews. */
class FaceActions(
    val onLevel: (MomentAudience) -> Unit = {},
    val onPerson: (String) -> Unit = {},
    /** Other, or the people stacked: the whole list, or the invite screen when there is no connection. */
    val onPeople: () -> Unit = {},
)

/** How a shape is filled. */
internal enum class FaceTone {
    /** Chosen. */
    LIT,

    /** A level that can be chosen. */
    OPEN,

    /** A person who can be picked. */
    FADED,

    /** Other. */
    ADD,

    /** The people a stack does not draw. */
    COUNT,
}

/** Who sees the moment, as a row of shapes from Me to Public (F7). At a large text, three to a line. */
@Composable
internal fun FacesRow(
    choice: SharingChoiceState,
    actions: FaceActions,
    modifier: Modifier = Modifier,
) {
    val enabled = !choice.isHeld && !choice.isUnchecked
    val lines = if (LocalDensity.current.fontScale >= LARGE_TEXT) choice.faces.chunked(LARGE_TEXT_COLUMNS) else listOf(choice.faces)
    Column(
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else HELD_ALPHA),
        verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm),
    ) {
        lines.forEach { faces ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                faces.forEach { FaceButton(it, choice.connections.orEmpty(), enabled, actions) }
            }
        }
    }
}

@Composable
private fun RowScope.FaceButton(
    face: Face,
    connections: List<Connection>,
    enabled: Boolean,
    actions: FaceActions,
) {
    val label = face.label(LocalResources.current, connections)
    val isOn =
        when (face) {
            is Face.Level -> face.on
            is Face.Person -> face.on
            is Face.Stack -> true
            Face.Other -> false
        }
    val stackName = if (face is Face.Stack) stringResource(R.string.sharing_stack_a11y, label) else null
    Column(
        modifier =
            Modifier
                .weight(
                    when {
                        face is Face.Stack -> STACK_WEIGHT
                        face is Face.Level && face.level == MomentAudience.CONNECTIONS -> CONNECTIONS_WEIGHT
                        else -> 1f
                    },
                ).clip(MaterialTheme.shapes.medium)
                .clickable(enabled = enabled, role = Role.Button) {
                    when (face) {
                        is Face.Level -> actions.onLevel(face.level)
                        is Face.Person -> actions.onPerson(face.id)
                        is Face.Stack, Face.Other -> actions.onPeople()
                    }
                }.semantics(mergeDescendants = true) {
                    // Other and the stack open a list: they are not chosen themselves.
                    if (face is Face.Level || face is Face.Person) selected = isOn
                    if (stackName != null) contentDescription = stackName
                }.heightIn(min = MIN_TARGET)
                .padding(vertical = PebblesTheme.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.xs),
    ) {
        FaceDrawing(face, connections, FACE)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isOn) FontWeight.Bold else null,
            color = if (isOn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (stackName != null) Modifier.clearAndSetSemantics {} else Modifier,
        )
    }
}

@Composable
private fun FaceDrawing(
    face: Face,
    connections: List<Connection>,
    side: Dp,
) {
    when (face) {
        is Face.Level -> LevelFace(face.level, if (face.on) FaceTone.LIT else FaceTone.OPEN, side)
        is Face.Person -> PersonFace(connections.find(face.id), if (face.on) FaceTone.LIT else FaceTone.FADED, side)
        is Face.Stack -> FaceStack(face.ids, face.more, connections, side)
        Face.Other ->
            FaceMark(FaceShapes.Person, FaceTone.ADD, side) { tint ->
                PbblsGlyphImage(glyph = PbblsGlyph.PLUS_CIRCLE, contentDescription = null, size = side * DRAWING, tint = tint)
            }
    }
}

private fun List<Connection>.find(id: String) = firstOrNull { it.connectionId == id }

@Composable
internal fun LevelFace(
    level: MomentAudience,
    tone: FaceTone,
    side: Dp,
) = FaceMark(level.shape, tone, side) { tint ->
    PbblsGlyphImage(glyph = level.glyph, contentDescription = null, size = side * DRAWING, tint = tint)
}

private val MomentAudience.shape: Shape
    get() =
        when (this) {
            MomentAudience.SECRET -> FaceShapes.Me
            MomentAudience.PEOPLE -> FaceShapes.Person
            MomentAudience.CONNECTIONS -> FaceShapes.Connections
            MomentAudience.PUBLIC -> FaceShapes.Public
        }

@Composable
internal fun PersonFace(
    connection: Connection?,
    tone: FaceTone,
    side: Dp,
) = FaceMark(FaceShapes.Person, tone, side) { tint ->
    PeerGlyphMark(glyph = connection?.peer?.glyph, side = side * DRAWING, tint = tint)
}

/** The people picked, one over the other, then how many more. */
@Composable
internal fun FaceStack(
    ids: List<String>,
    more: Int,
    connections: List<Connection>,
    side: Dp,
) {
    // The page behind shows between two shapes of the same colour.
    val seam = MaterialTheme.colorScheme.surfaceContainerLow
    val around = Modifier.border(STROKE, seam, FaceShapes.Person)
    Row(horizontalArrangement = Arrangement.spacedBy(-side * STACK_OVERLAP)) {
        ids.forEach { id -> Box(around) { PersonFace(connections.find(id), FaceTone.LIT, side) } }
        if (more > 0) {
            Box(around) {
                FaceMark(FaceShapes.Person, FaceTone.COUNT, side) { tint ->
                    Text(text = "+$more", style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
internal fun FaceMark(
    shape: Shape,
    tone: FaceTone,
    side: Dp,
    drawing: @Composable (Color) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fill =
        when (tone) {
            FaceTone.LIT -> colors.primary
            FaceTone.COUNT -> colors.secondaryContainer
            FaceTone.OPEN -> colors.surfaceContainerLowest
            FaceTone.FADED, FaceTone.ADD -> Color.Transparent
        }
    val edge =
        when (tone) {
            FaceTone.LIT, FaceTone.COUNT -> null
            FaceTone.OPEN, FaceTone.FADED, FaceTone.ADD -> colors.outline
        }
    val ink =
        when (tone) {
            FaceTone.LIT -> colors.onPrimary
            FaceTone.COUNT -> colors.onSecondaryContainer
            FaceTone.OPEN -> colors.onSurface
            FaceTone.FADED, FaceTone.ADD -> colors.onSurfaceVariant
        }
    Box(
        modifier =
            Modifier
                .size(side)
                .background(fill, shape)
                .drawWithCache {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val dashes = if (tone == FaceTone.ADD) PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH.toPx())) else null
                    val stroke = Stroke(STROKE.toPx(), pathEffect = dashes)
                    onDrawBehind { if (edge != null) drawOutline(outline, edge, style = stroke) }
                },
        contentAlignment = Alignment.Center,
    ) {
        drawing(ink)
    }
}
