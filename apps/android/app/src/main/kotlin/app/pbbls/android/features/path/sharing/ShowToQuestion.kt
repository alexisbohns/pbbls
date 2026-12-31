package app.pbbls.android.features.path.sharing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.pbbls.android.R
import app.pbbls.android.core.ui.Failure
import app.pbbls.android.core.ui.PeopleQuestionLine
import app.pbbls.android.core.ui.QUESTION_DRAWING

/** "Show this moment to Tom too?": they are named as their connection is, for that is who would see it. */
@Composable
internal fun showToQuestion(proposal: ShowProposal): String =
    stringResource(
        R.string.show_too_ask,
        proposal.connection.peer.displayName ?: stringResource(R.string.connections_unnamed_peer),
    )

/** The question for the page to say, once for each person; [isHidden] while a sheet or the keyboard is over it. */
@Composable
internal fun showToNews(
    proposal: ShowProposal?,
    isHidden: Boolean,
): Failure? = proposal?.let { Failure(showToQuestion(it), times = it.soulId.hashCode(), isHidden = isHidden) }

/** The question about one person, under who was there (F15), on the kept page and the opened one. The page says it. */
@Composable
internal fun ShowToQuestion(
    proposal: ShowProposal,
    isSending: Boolean,
    hasProblem: Boolean,
    onShow: () -> Unit,
    onNo: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
) = key(proposal.soulId) {
    PeopleQuestionLine(
        question = showToQuestion(proposal),
        yes = stringResource(R.string.show_too_yes),
        onYes = onShow,
        onNo = onNo,
        isSending = isSending,
        isEnabled = isEnabled,
        error = if (hasProblem) stringResource(R.string.connections_error_generic) else null,
        modifier = modifier,
        drawing = { PersonFace(proposal.connection, FaceTone.OPEN, QUESTION_DRAWING) },
    )
}
