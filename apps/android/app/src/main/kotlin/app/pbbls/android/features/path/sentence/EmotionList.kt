package app.pbbls.android.features.path.sentence

import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PageTypography
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PebblesActionHeight
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.EmotionSection
import app.pbbls.android.core.model.EmotionWithPalette
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.emotionSections
import app.pbbls.android.core.model.searchEmotions
import kotlinx.coroutines.launch

/** One line of the list: a family's name, or a line of its cells. */
private sealed interface EmotionItem {
    val key: String

    data class Family(
        val section: EmotionSection,
    ) : EmotionItem {
        override val key: String get() = section.family
    }

    data class Cells(
        val rows: List<EmotionWithPalette>,
    ) : EmotionItem {
        override val key: String get() = rows.first().id
    }
}

/** Where the focus goes as the search closes. */
private enum class AfterSearch { SEARCH, VALIDATE }

/** Every emotion, by family (F20), with the families as shortcuts and a search over the keyboard. */
@Composable
internal fun EmotionList(
    line: SentenceLine,
    name: String?,
    rows: Collection<EmotionWithPalette>,
    draft: SentenceDraft,
    words: SentenceWords,
    isNight: Boolean,
    model: SentenceModel,
    modifier: Modifier = Modifier,
    initialQuery: String? = null,
) {
    val sections =
        remember(rows, draft.intensity, draft.positiveness, words) {
            emotionSections(rows.toList(), draft.shownIntensity, draft.shownPositiveness, words.locale, words::emotionName)
        }
    // Null while the families show.
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val list = rememberLazyListState()
    val cell: @Composable (EmotionWithPalette, (String) -> Unit, Modifier) -> Unit = { row, onToggle, at ->
        val isFull = draft.emotionIds.size >= SentenceDraft.MAX_EMOTIONS
        EmotionCell(row, words.emotionName(row), draft.emotionIds, isFull, isNight, onToggle, at)
    }
    val asked = query
    var afterSearch by remember { mutableStateOf<AfterSearch?>(null) }
    if (asked == null) {
        EmotionFamilies(
            line = line,
            sections = sections,
            picked = draft.emotionIds,
            list = list,
            words = words,
            isNight = isNight,
            afterSearch = afterSearch,
            model = model,
            onSearch = { query = "" },
            modifier = modifier,
        ) { row, at -> cell(row, model::toggleEmotion, at) }
    } else {
        val close = { next: AfterSearch ->
            afterSearch = next
            query = null
        }
        val results =
            remember(sections, asked, words) {
                if (asked.isBlank()) emptyList() else searchEmotions(sections, asked, words::emotionName).flatMap { it.rows }
            }
        EmotionSearch(line, name, asked, onQuery = { query = it }, results, { close(AfterSearch.SEARCH) }, modifier) { row, at ->
            cell(
                row,
                {
                    model.toggleEmotion(it)
                    // Picked, what is next is to validate.
                    close(
                        if (model.state.value.draft.emotionIds
                                .isEmpty()
                        ) {
                            AfterSearch.SEARCH
                        } else {
                            AfterSearch.VALIDATE
                        },
                    )
                },
                at,
            )
        }
    }
}

@Composable
private fun EmotionFamilies(
    line: SentenceLine,
    sections: List<EmotionSection>,
    picked: List<String>,
    list: LazyListState,
    words: SentenceWords,
    isNight: Boolean,
    afterSearch: AfterSearch?,
    model: SentenceModel,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    cell: @Composable (EmotionWithPalette, Modifier) -> Unit,
) {
    val columns = answerColumns()
    val items =
        remember(sections, columns) {
            sections.flatMap { listOf(EmotionItem.Family(it)) + it.rows.chunked(columns).map(EmotionItem::Cells) }
        }
    val searchFocus = remember { FocusRequester() }
    val heading = remember { FocusRequester() }
    val validateFocus = remember { FocusRequester() }
    val opensOn =
        when (afterSearch) {
            null -> heading
            AfterSearch.SEARCH -> searchFocus
            AfterSearch.VALIDATE -> validateFocus
        }
    ListOpening(opensOn, list) {
        items.indexOfFirst { item -> item is EmotionItem.Cells && item.rows.any { it.id in picked } }
    }
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val familyFocus = remember(sections) { sections.associate { it.family to FocusRequester() } }

    Column(modifier.fillMaxSize()) {
        ListHeader(line, heading, model::closeList)
        val families = stringResource(R.string.sentence_families)
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = families }
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.sm),
        ) {
            sections.forEach { section ->
                TextButton(
                    onClick = {
                        val at = items.indexOfFirst { it is EmotionItem.Family && it.section.family == section.family }
                        scope.launch {
                            if (reduceMotion) list.scrollToItem(at) else list.animateScrollToItem(at)
                            familyFocus[section.family]?.requestFocus()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = EmotionInk(section.rows.first().palette, isNight).label),
                ) {
                    Text(words.familyName(section.rows.first()))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(items.size, key = { items[it].key }, contentType = { items[it]::class }) { at ->
                when (val item = items[at]) {
                    is EmotionItem.Family -> {
                        val first = item.section.rows.first()
                        Text(
                            words.familyName(first),
                            style = PageTypography.sentenceSection,
                            color = EmotionInk(first.palette, isNight).word,
                            modifier =
                                Modifier
                                    .padding(top = Spacing.md)
                                    .focusRequester(familyFocus.getValue(item.section.family))
                                    .focusable()
                                    .semantics { heading() },
                        )
                    }
                    is EmotionItem.Cells -> AnswerLine(item.rows, cell)
                }
            }
        }
        SentenceBar(
            isRuled = true,
            quiet = {
                FilledTonalIconButton(
                    onClick = onSearch,
                    modifier = Modifier.size(PebblesActionHeight).returnsFocus(searchFocus),
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                ) {
                    PbblsGlyphImage(PbblsGlyph.MAGNIFYING_MD, stringResource(R.string.sentence_search))
                }
            },
            main = { ValidateButton(enabled = picked.isNotEmpty(), onClick = model::validate, it.returnsFocus(validateFocus)) },
        )
    }
}

/** The sentence stays in sight, what matches stands just over the field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmotionSearch(
    line: SentenceLine,
    name: String?,
    query: String,
    onQuery: (String) -> Unit,
    results: List<EmotionWithPalette>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    cell: @Composable (EmotionWithPalette, Modifier) -> Unit,
) {
    // Back leaves the search before the list.
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None)) { onClose() }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        field.requestFocus()
    }
    Column(modifier.fillMaxSize()) {
        SentenceHeader(onBack = onClose) { name?.let { SentenceName(it) } }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            SentenceLineText(
                line,
                PageTypography.sentenceQuestion,
                Modifier
                    .semantics(mergeDescendants = true) { heading() }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg),
            )
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            AnswerGrid(results, cell = cell)
            Text(
                if (query.isNotBlank() && results.isEmpty()) stringResource(R.string.sentence_search_none) else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Surface(
            shape = SearchBarDefaults.inputFieldShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm).heightIn(min = PebblesActionHeight),
        ) {
            val label = stringResource(R.string.sentence_search)
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = onQuery,
                onSearch = { keyboard?.hide() },
                expanded = false,
                onExpandedChange = {},
                modifier = Modifier.fillMaxWidth().focusRequester(field).semantics { contentDescription = label },
                placeholder = { Text(label) },
                leadingIcon = { PbblsGlyphImage(PbblsGlyph.MAGNIFYING_MD, null) },
                trailingIcon = {
                    IconButton(onClick = { if (query.isEmpty()) onClose() else onQuery("") }) {
                        Icon(
                            painterResource(R.drawable.ic_x_circle),
                            stringResource(if (query.isEmpty()) R.string.sentence_search_close else R.string.sentence_search_clear),
                        )
                    }
                },
            )
        }
    }
}

/** A full list's top: the sentence as it stands. Pulled down, or by its arrow, the list closes. */
@Composable
internal fun ListHeader(
    line: SentenceLine,
    heading: FocusRequester,
    onClose: () -> Unit,
) {
    SentenceHeader(onBack = onClose, Modifier.swipes(onDown = onClose)) {
        SentenceLineText(line, PageTypography.sentenceBefore, Modifier.screenHeading(heading))
    }
}

/** As a full list opens: what is picked comes into sight, and [focus] takes the focus. */
@Composable
internal fun ListOpening(
    focus: FocusRequester,
    list: LazyListState,
    pickedAt: () -> Int,
) {
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val at = pickedAt()
        // The last line in sight may be cut.
        val seen =
            list.layoutInfo.visibleItemsInfo
                .dropLast(1)
                .map { it.index }
        if (at >= 0 && at !in seen) list.scrollToItem(maxOf(0, at - 1))
        focus.requestFocus()
    }
}
