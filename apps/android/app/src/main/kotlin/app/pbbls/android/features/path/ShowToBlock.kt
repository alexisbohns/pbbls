package app.pbbls.android.features.path

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.Failure
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.kept.FailedLine
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.ShowProposal
import app.pbbls.android.features.path.sharing.ShowToQuestion
import app.pbbls.android.features.path.sharing.ShowToState
import app.pbbls.android.features.path.sharing.showToNews

/** What the person answers; every default is a no-op, for previews. */
@Immutable
internal class ShowToActions(
    val onShow: (ShowProposal, MomentDetail) -> Unit = { _, _ -> },
    val onNo: (ShowProposal) -> Unit = {},
    val onRetry: (AddedPerson) -> Unit = {},
)

/** What stands under who was there, at most a line of what did not go through and one question. */
@Immutable
internal data class ShowToLine(
    val moment: MomentDetail? = null,
    val question: ShowProposal? = null,
    /** A sheet or the keyboard is over the page: the question waits. */
    val isQuestionHidden: Boolean = false,
    val refused: String? = null,
    val gone: String? = null,
    val problem: String? = null,
)

/** While nobody can say who sees the moment, its own row says so and offers the check: nothing is asked, nor said of a lost share. */
@Composable
internal fun showToLine(
    state: ShowToState,
    content: PebbleDetailUiState.Content,
    isCovered: Boolean,
): ShowToLine {
    val question = state.question(content.detail)?.takeUnless { content.isAudienceUnsure && !state.isRunning }
    return ShowToLine(
        moment = content.detail,
        question = question,
        isQuestionHidden = isCovered,
        refused =
            state.owed?.takeUnless { state.isOwedUnsure }?.let {
                stringResource(R.string.kept_not_added, it.name ?: stringResource(R.string.connections_unnamed_peer))
            },
        gone = if (state.isSomeoneGone) stringResource(R.string.sharing_someone_gone) else null,
        problem = if (question != null && state.hasProblem(question)) stringResource(R.string.connections_error_generic) else null,
    )
}

/** Composed with the page from its start, whatever it shows: see [AnnouncedFailures]. */
@Composable
internal fun ShowToAnnounced(
    line: ShowToLine,
    isAudienceUnsure: Boolean,
    failures: Int,
    failedChecks: Int,
    @StringRes saidBySheet: Int?,
) {
    AnnouncedFailures(
        // The sharing sheet may have said the same sentence of the same save.
        failure(R.string.sharing_unchecked.takeIf { isAudienceUnsure }, failures + failedChecks, saidOver = saidBySheet),
        line.refused?.let { Failure(it, failures) },
        line.gone?.let { Failure(it, failures) },
        line.problem?.let { Failure(it, failures) },
        showToNews(line.question, line.isQuestionHidden),
    )
}

@Composable
internal fun ShowToBlock(
    line: ShowToLine,
    state: ShowToState,
    actions: ShowToActions,
) {
    val question = line.question.takeUnless { line.isQuestionHidden }
    if (line.refused == null && line.gone == null && question == null) return
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CardLayout.FOOTER_PADDING_H)
                .padding(bottom = CardLayout.FOOTER_PADDING_V),
        verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md),
    ) {
        line.refused?.let {
            FailedLine(
                text = it,
                button = stringResource(R.string.action_retry),
                isBusy = state.isRunning,
                onPress = { state.owed?.let(actions.onRetry) },
            )
        }
        line.gone?.let { FailedLine(it) }
        question?.let { asked ->
            ShowToQuestion(
                proposal = asked,
                isSending = state.isRunning,
                hasProblem = line.problem != null,
                onShow = { line.moment?.let { actions.onShow(asked, it) } },
                onNo = { actions.onNo(asked) },
            )
        }
    }
}
