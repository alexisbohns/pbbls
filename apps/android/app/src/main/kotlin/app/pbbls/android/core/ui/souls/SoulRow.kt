package app.pbbls.android.core.ui.souls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.SoulMark

private val ROW_GLYPH = 28.dp
private val BADGE_OVERHANG = 6.dp

/** How many moments, beside the small pebble mark of the mocks. */
@Composable
private fun SoulCount(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val description = pluralStringResource(R.plurals.moments_count, count, count)
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.xs),
    ) {
        PbblsGlyphImage(
            glyph = PbblsGlyph.PEBBLE_ROUND,
            contentDescription = null,
            size = PbblsGlyphSize.INLINE,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = count.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A soul as a list row (mock 10, 11, 13). Pick mode trails the count then a plus or a check ring;
 * browse trails the count alone. [highlight] paints the matched letters (mock 11). [hapticsOn] is
 * Pebbles' haptics switch, for the long press's buzz (#1242 D23).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SoulRow(
    soul: SoulWithGlyph,
    isSelected: Boolean,
    showsSelection: Boolean,
    highlight: IntRange?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    hapticsOn: Boolean,
    /** They are a connection (F16). */
    isLinked: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val chosen = showsSelection && isSelected
    val name =
        buildAnnotatedString {
            val range = highlight?.takeIf { it.first >= 0 && it.last < soul.name.length }
            if (range == null) {
                append(soul.name)
            } else {
                append(soul.name.substring(0, range.first))
                withStyle(SpanStyle(background = colors.primaryContainer)) { append(soul.name.substring(range.first, range.last + 1)) }
                append(soul.name.substring(range.last + 1))
            }
        }
    val semanticsModifier =
        if (showsSelection) {
            Modifier.semantics {
                role = Role.Checkbox
                toggleableState = ToggleableState(isSelected)
            }
        } else {
            Modifier
        }
    Column {
        ListItem(
            modifier =
                modifier
                    .then(semanticsModifier)
                    .combinedClickable(
                        role = if (showsSelection) null else Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick,
                        hapticFeedbackEnabled = hapticsOn,
                    ),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                Box {
                    SoulMark(glyph = soul.glyph, ink = colors.onSurface, modifier = Modifier.size(ROW_GLYPH))
                    if (isLinked) LinkedBadge(Modifier.align(Alignment.BottomEnd).offset(BADGE_OVERHANG, BADGE_OVERHANG))
                }
            },
            headlineContent = {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (chosen) FontWeight.Bold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.saysLinked(soul.name, isLinked),
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md)) {
                    SoulCount(count = soul.pebblesCount)
                    if (showsSelection) {
                        PbblsGlyphImage(
                            glyph = if (chosen) PbblsGlyph.CHECK_CIRCLE else PbblsGlyph.PLUS_CIRCLE,
                            contentDescription = null,
                            size = PbblsGlyphSize.TOOLBAR,
                            tint = if (chosen) colors.primary else colors.onSurface,
                        )
                    }
                }
            },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = PebblesTheme.spacing.lg), color = colors.outlineVariant)
    }
}

/** The Add row: first slot of the results while the query matches nobody exactly. */
@Composable
fun SoulAddRow(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = AddRow(
    stringResource(R.string.souls_add_named, name),
    stringResource(R.string.souls_add_caption),
    PbblsGlyph.PLUS_CIRCLE,
    onClick,
    modifier,
)

/** The same, linked at once to the [connection] by that name. */
@Composable
internal fun SoulAddLinkedRow(
    name: String,
    connection: String,
    onClick: () -> Unit,
) = AddRow(
    title = stringResource(R.string.souls_add_linked, name),
    caption = stringResource(R.string.souls_add_linked_detail, connection),
    glyph = PbblsGlyph.LINK,
    onClick = onClick,
)

/** The same, for someone else who has the name of a connection. */
@Composable
internal fun SoulAddApartRow(
    name: String,
    onClick: () -> Unit,
) = AddRow(
    title = stringResource(R.string.souls_add_apart, name),
    caption = stringResource(R.string.souls_add_apart_detail),
    glyph = PbblsGlyph.PLUS_CIRCLE,
    onClick = onClick,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AddRow(
    title: String,
    caption: String,
    glyph: PbblsGlyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        ListItem(
            modifier = modifier.combinedClickable(role = Role.Button, onClick = onClick),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { SoulMark(glyph = null, ink = colors.onSurface, modifier = Modifier.size(ROW_GLYPH)) },
            headlineContent = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            },
            trailingContent = {
                PbblsGlyphImage(
                    glyph = glyph,
                    contentDescription = null,
                    size = PbblsGlyphSize.TOOLBAR,
                    tint = colors.primary,
                )
            },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = PebblesTheme.spacing.lg), color = colors.outlineVariant)
    }
}
