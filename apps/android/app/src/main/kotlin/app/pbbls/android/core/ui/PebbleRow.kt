package app.pbbls.android.core.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.stones.MomentStone
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** A stone's longest side. Under 41 dp it would get the simple drawing (`detailClass`). */
private val STONE_SIDE = 56.dp

/**
 * Shared list row for a moment — ports iOS `Components/PebbleRow.swift`, the
 * thumbnail + name + date treatment the souls/collections detail lists share
 * (the timeline sets its moments on the Spine instead, `features/path/spine/`).
 *
 * The row owns the long-press Delete menu (M39 D8 idiom) so every list using
 * it gets the affordance for free; the parent owns the destructive flow —
 * confirmation dialog, error alert, the `delete_moment` RPC, and the reload.
 *
 * [families] (null while the emotions are not loaded) is a parameter, not a
 * service read, so screenshot previews can drive the row. The stone is the
 * pebble's own ([MomentStone]), or the blank one of a moment that is not a
 * pebble yet, silent either way; a null name reads "Untitled" (R3).
 * [hapticsOn] is Pebbles' haptics switch (#1242 D23), from the host's ViewModel:
 * off, the long press opens the menu without its buzz (iOS `pebblesContextMenu`).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PebbleRow(
    moment: PathMoment,
    families: List<String>?,
    onTap: () -> Unit,
    onDelete: () -> Unit,
    hapticsOn: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }
    val locale = Locale.getDefault()
    val dateText =
        remember(moment.happenedAt, locale) {
            moment.happenedAt
                .atZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        }

    val presses = remember { MutableInteractionSource() }

    Box(modifier = modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        interactionSource = presses,
                        indication = null,
                        onClick = onTap,
                        onLongClick = { menuExpanded = true },
                        hapticFeedbackEnabled = hapticsOn,
                    ).padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(STONE_SIDE), contentAlignment = Alignment.Center) {
                MomentStone(
                    valence = moment.valence,
                    pebbleId = moment.pebble?.id,
                    families = families,
                    glyph = moment.pebble?.glyph,
                    width = StoneGeometry.widthFor(moment.valence.sizeGroup, STONE_SIDE),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MomentNameText(
                    name = moment.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        // The press, rounded, over the row and not around it: clipping the row would cut the stone's shadow.
        Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.medium).indication(presses, LocalIndication.current))
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.pebble_delete),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.error,
                    )
                },
                leadingIcon = {
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.TRASH,
                        size = PbblsGlyphSize.ROW,
                        contentDescription = null,
                        tint = colors.error,
                    )
                },
                onClick = {
                    menuExpanded = false
                    onDelete()
                },
            )
        }
    }
}
