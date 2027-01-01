package app.pbbls.android.features.path.sentence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PageTypography
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.domainGroups
import app.pbbls.android.core.model.otherDomains
import app.pbbls.android.core.ui.SentenceStrings

private val ROW = 60.dp

/** Every domain with its description, in four groups (F20), and what this build knows of no group. */
@Composable
internal fun DomainList(
    line: SentenceLine,
    rows: List<Domain>,
    draft: SentenceDraft,
    withPeople: Boolean,
    words: SentenceWords,
    model: SentenceModel,
    modifier: Modifier = Modifier,
) {
    // A group's title, then its rows.
    val items: List<Pair<Int?, Domain?>> =
        remember(rows, withPeople, words) {
            val groups =
                domainGroups(withPeople).map { group ->
                    SentenceStrings.group(group) to group.slugs.mapNotNull { slug -> rows.firstOrNull { it.slug == slug } }
                } + (R.string.sentence_group_other to otherDomains(rows, words.locale, words::domainName))
            groups.filter { (_, members) -> members.isNotEmpty() }.flatMap { (title, members) ->
                listOf<Pair<Int?, Domain?>>(title to null) + members.map { null to it }
            }
        }
    val list = rememberLazyListState()
    val heading = remember { FocusRequester() }
    ListOpening(heading, list) { items.indexOfFirst { (_, row) -> row != null && row.id in draft.domainIds } }

    Column(modifier.fillMaxSize()) {
        ListHeader(line, heading, model::closeList)
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(items.size, key = { items[it].second?.id ?: "group-${items[it].first}" }) { at ->
                val (title, row) = items[at]
                if (title != null) {
                    Text(
                        stringResource(title),
                        style = PageTypography.sentenceSection,
                        modifier = Modifier.padding(top = Spacing.md).semantics { heading() },
                    )
                }
                if (row != null) DomainRow(row, draft.domainIds, words, model::toggleDomain)
            }
        }
        SentenceBar(isRuled = true) { ValidateButton(enabled = draft.domainIds.isNotEmpty(), onClick = model::validate, it) }
    }
}

@Composable
private fun DomainRow(
    row: Domain,
    picked: List<String>,
    words: SentenceWords,
    onToggle: (String) -> Unit,
) {
    val isPicked = row.id in picked
    AnswerCell(
        isPicked = isPicked,
        enabled = isPicked || picked.size < SentenceDraft.MAX_DOMAINS,
        ground = domainGround(isPicked),
        onToggle = { onToggle(row.id) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.heightIn(min = ROW), contentAlignment = Alignment.Center) { DomainMark(row, isPicked) }
        Column {
            Text(words.domainName(row), style = MaterialTheme.typography.titleMedium, color = domainInk(isPicked))
            Text(
                words.domainLabel(row),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isPicked) domainInk(true) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
