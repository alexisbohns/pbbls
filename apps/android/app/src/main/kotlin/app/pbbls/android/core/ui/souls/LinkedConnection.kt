package app.pbbls.android.core.ui.souls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage

/** "Connection: Inès Moreau", the name standing out. */
@Composable
fun LinkedConnectionText(
    name: String,
    modifier: Modifier = Modifier,
) {
    val sentence = stringResource(R.string.soul_link_connection, name)
    Text(
        text =
            buildAnnotatedString {
                append(sentence)
                val start = sentence.lastIndexOf(name)
                if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + name.length)
            },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** Undo of the link with [name], its wheel while a write runs. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UndoLinkButton(
    name: String,
    isSaving: Boolean,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.soul_link_undo_a11y, name)
    Box(modifier, contentAlignment = Alignment.Center) {
        TextButton(onClick = onUndo, enabled = !isSaving, modifier = Modifier.semantics { contentDescription = label }) {
            Text(stringResource(R.string.soul_link_undo), modifier = Modifier.alpha(if (isSaving) 0f else 1f))
        }
        if (isSaving) LoadingIndicator(Modifier.size(32.dp))
    }
}

private val BADGE_SIDE = 18.dp
private val BADGE_ICON = 11.dp
private val BADGE_BORDER = 2.dp

/** On the drawing of a person who is a connection. */
@Composable
internal fun LinkedBadge(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            modifier
                .size(BADGE_SIDE)
                .background(colors.surface, CircleShape)
                .padding(BADGE_BORDER)
                .background(colors.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        PbblsGlyphImage(glyph = PbblsGlyph.LINK, contentDescription = null, size = BADGE_ICON, tint = colors.onPrimary)
    }
}

/** "Inès, one of your connections": the badge, for who hears the name. */
@Composable
internal fun Modifier.saysLinked(
    name: String,
    isLinked: Boolean,
): Modifier {
    if (!isLinked) return this
    val spoken = stringResource(R.string.soul_link_linked_a11y, name)
    return semantics { contentDescription = spoken }
}
