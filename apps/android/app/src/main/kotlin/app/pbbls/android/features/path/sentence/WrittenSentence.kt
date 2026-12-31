package app.pbbls.android.features.path.sentence

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.designsystem.PageTypography
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion

private val LINE = 48.dp

/**
 * The pebble's sentence written out (F24), each answer a button to its question.
 *
 * @param returnedFrom the question a screen reader comes back from, whose line takes the focus.
 */
@Composable
internal fun WrittenSentence(
    draft: SentenceDraft,
    enabled: Boolean,
    onOpen: (SentenceQuestion) -> Unit,
    modifier: Modifier = Modifier,
    returnedFrom: SentenceQuestion? = null,
) {
    val lines =
        rememberSentenceLines(
            draft,
            LocalEmotionPaletteService.current.byEmotionId.values,
            LocalReferenceDataService.current.domains,
            rememberSentenceWords(),
            PebblesTheme.spine.colors.isNight,
        )
    val back = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (returnedFrom == null) return@LaunchedEffect
        // After a frame it is attached.
        withFrameNanos { }
        back.requestFocus()
    }
    Column(modifier.fillMaxWidth()) {
        SentenceQuestion.entries.forEach { question ->
            SentenceLineText(
                lines(question).underlined(),
                PageTypography.sentenceBefore.copy(color = MaterialTheme.colorScheme.onSurface),
                Modifier
                    .fillMaxWidth()
                    .then(if (question == returnedFrom) Modifier.returnsFocus(back) else Modifier)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(enabled = enabled, role = Role.Button) { onOpen(question) }
                    .heightIn(min = LINE)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
    }
}

private fun SentenceLine.underlined(): SentenceLine =
    copy(
        answer =
            answer?.let {
                buildAnnotatedString { withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(it) } }
            },
    )
