package app.pbbls.android.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import kotlinx.coroutines.delay

/** A tap this soon after the question came was meant for what stood there before. */
internal const val QUESTION_SETTLES_MS = 500L

/** Beside larger words the drawing would take their width. */
private const val DRAWING_MAX_FONT_SCALE = 1.5f

internal val QUESTION_DRAWING = 46.dp

/**
 * One question about one person, answered in place: "Is Inès also your connection?", "Show this moment to Tom too?".
 *
 * Under a [androidx.compose.runtime.key] of what it asks, so that the next question is a new one: its taps wait
 * [QUESTION_SETTLES_MS], or the second tap on Yes would answer it. They are counted from when it can be pressed: not under
 * a sheet still sliding away. Whoever draws it announces it and its [error].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PeopleQuestionLine(
    question: String,
    yes: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /** The answer is being sent. */
    isSending: Boolean = false,
    isEnabled: Boolean = true,
    error: String? = null,
    drawing: @Composable () -> Unit,
) {
    var isSettled by remember { mutableStateOf(false) }
    val isInFront = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isInFront) {
        isSettled = false
        if (isInFront) {
            delay(QUESTION_SETTLES_MS)
            isSettled = true
        }
    }
    val space = PebblesTheme.spacing
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.md)) {
            if (LocalDensity.current.fontScale < DRAWING_MAX_FONT_SCALE) {
                Box(Modifier.size(QUESTION_DRAWING), contentAlignment = Alignment.Center) { drawing() }
            }
            Column(Modifier.weight(1f)) {
                Text(question, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurface)
                detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.sm)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                FilledTonalButton(
                    onClick = { if (isSettled) onYes() },
                    enabled = isEnabled && !isSending,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(yes, modifier = Modifier.alpha(if (isSending) 0f else 1f))
                }
                if (isSending) LoadingIndicator(Modifier.size(32.dp))
            }
            TextButton(onClick = { if (isSettled) onNo() }, enabled = isEnabled && !isSending) {
                Text(stringResource(R.string.people_question_no))
            }
        }
        error?.let { PeopleQuestionError(it) }
    }
}

/** Under its question, or alone when there is no longer one to ask. */
@Composable
internal fun PeopleQuestionError(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.fillMaxWidth(),
    )
}
