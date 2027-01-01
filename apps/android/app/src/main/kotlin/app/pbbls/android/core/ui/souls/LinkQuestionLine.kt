package app.pbbls.android.core.ui.souls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.LinkQuestion
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.PeopleQuestionError
import app.pbbls.android.core.ui.PeopleQuestionLine
import app.pbbls.android.core.ui.QUESTION_DRAWING
import app.pbbls.android.core.ui.SoulMark

private val DRAWING_GLYPH = 34.dp

/** "Is Inès also your connection?" for whoever is chosen in [state], or the link just made and its Undo. */
@Composable
internal fun LinkQuestionLine(
    linking: SoulLinking,
    state: SoulChooserState,
    isEnabled: Boolean,
) {
    val question = linking.question(state.selection)
    val made = linking.made
    val failure = linking.shownFailure(state.selection)
    if (question != null) {
        key(question.soulId) {
            PeopleQuestionLine(
                question = stringResource(R.string.soul_link_also, question.name),
                detail = stringResource(R.string.soul_link_also_detail),
                yes = stringResource(R.string.soul_link_yes),
                onYes = { linking.link(question) },
                onNo = { linking.decline(question) },
                isSending = linking.isSaving,
                isEnabled = isEnabled,
                error = failure?.takeIf { it.soulId == question.soulId }?.let { stringResource(it.messageRes) },
                drawing = { SoulDrawing(state.souls.firstOrNull { it.id == question.soulId }) },
            )
        }
    } else if (made != null) {
        MadeLine(made, isSaving = linking.isSaving || !isEnabled, onUndo = { linking.undo(made) })
    }
    failure?.takeIf { it.soulId != question?.soulId }?.let { PeopleQuestionError(stringResource(it.messageRes)) }
}

/** What a screen reader is told as it comes: the question, or the link made. */
@Composable
internal fun linkNews(
    linking: SoulLinking,
    staged: List<String>,
): String? =
    linking.question(staged)?.let { stringResource(R.string.soul_link_also, it.name) }
        ?: linking.made?.let { stringResource(R.string.soul_link_connection, it.shownName()) }

@Composable
private fun LinkQuestion.shownName(): String = connection.peer.displayName ?: stringResource(R.string.connections_unnamed_peer)

@Composable
private fun SoulDrawing(soul: SoulWithGlyph?) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(QUESTION_DRAWING).background(colors.primaryContainer, MaterialTheme.shapes.large),
        contentAlignment = Alignment.Center,
    ) {
        SoulMark(glyph = soul?.glyph, ink = colors.onPrimaryContainer, modifier = Modifier.size(DRAWING_GLYPH))
    }
}

/** "Connection: Inès Moreau", and Undo. */
@Composable
private fun MadeLine(
    made: LinkQuestion,
    isSaving: Boolean,
    onUndo: () -> Unit,
) {
    val name = made.shownName()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md),
    ) {
        PbblsGlyphImage(
            glyph = PbblsGlyph.LINK,
            size = PbblsGlyphSize.ROW,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        LinkedConnectionText(name, Modifier.weight(1f))
        UndoLinkButton(name, isSaving, onUndo)
    }
}
