package app.pbbls.android.features.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.failure
import app.pbbls.android.core.ui.souls.LinkedConnectionText
import app.pbbls.android.core.ui.souls.UndoLinkButton

private val ROW_HEIGHT = 56.dp

/** The row and its sheet, over [viewModel]. */
@Composable
internal fun SoulConnection(
    viewModel: SoulConnectionViewModel,
    name: String,
    onInvite: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = rememberTapHaptics { viewModel.hapticsOn }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }
    ObserveUiEffects(viewModel.effects) { haptics(TapHaptic.SELECTION) }
    Column {
        // The sheet says its own.
        AnnouncedFailures(failure(state.unlinkErrorRes, state.failures))
        SoulConnectionRow(state = state, name = name, onChoose = { viewModel.openSheet(name) }, onUndo = viewModel::unlink)
    }
    SoulConnectionSheet(
        state = state,
        name = name,
        onPick = {
            haptics(TapHaptic.SELECTION)
            viewModel.pick(it)
        },
        onLink = viewModel::link,
        onInvite = {
            viewModel.leaveToInvite()
            onInvite()
        },
        onClose = viewModel::closeSheet,
    )
}

/**
 * Which connection this person is, on their page (F16): the question, or the link and its undo. Private to the owner.
 * Absent without connections.
 */
@Composable
internal fun SoulConnectionRow(
    state: SoulConnectionState,
    name: String,
    onChoose: () -> Unit,
    onUndo: (Connection) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.showsRow) return
    val linked = state.linked
    val linkedName = linked?.let { it.peer.displayName ?: stringResource(R.string.connections_unnamed_peer) }
    val space = PebblesTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = space.md),
        verticalArrangement = Arrangement.spacedBy(space.sm),
    ) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable(enabled = !state.isSaving, role = Role.Button, onClick = onChoose)
                            .heightIn(min = ROW_HEIGHT)
                            .padding(horizontal = space.lg, vertical = space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(space.md),
                ) {
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.LINK,
                        size = PbblsGlyphSize.ROW,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    if (linkedName != null) {
                        LinkedConnectionText(linkedName, Modifier.weight(1f))
                    } else {
                        Question(name, Modifier.weight(1f))
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (linked != null && linkedName != null) {
                    UndoLinkButton(linkedName, state.isSaving, { onUndo(linked) }, Modifier.padding(end = space.xs))
                }
            }
        }
        state.unlinkErrorRes?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (linked != null) SoulLinkNote(name)
    }
}

@Composable
private fun Question(
    name: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = stringResource(R.string.soul_link_ask, name),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.soul_link_choose),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What the link does not do, said wherever it is made or shown. */
@Composable
internal fun SoulLinkNote(name: String) {
    Text(
        text = stringResource(R.string.soul_link_note, name),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
