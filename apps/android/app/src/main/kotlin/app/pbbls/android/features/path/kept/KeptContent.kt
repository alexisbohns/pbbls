package app.pbbls.android.features.path.kept

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.PebblesTopBarTextButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.Failure
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.EditLoadError
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.WhenSource
import app.pbbls.android.features.path.card.BareObject
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.flow.steps.MomentMediaActions
import app.pbbls.android.features.path.flow.steps.MomentPhoto
import app.pbbls.android.features.path.flow.steps.RecordMomentStep
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.people.peopleNames
import app.pbbls.android.features.path.photoStaysPrivate
import app.pbbls.android.features.path.sharing.KeepBar
import app.pbbls.android.features.path.sharing.KeepNote
import app.pbbls.android.features.path.sharing.LARGE_TEXT
import app.pbbls.android.features.path.sharing.SHORT_WINDOW
import app.pbbls.android.features.path.sharing.SaveVerb
import app.pbbls.android.features.path.sharing.ShowProposal
import app.pbbls.android.features.path.sharing.ShowToQuestion
import app.pbbls.android.features.path.sharing.WhoSeesIt
import app.pbbls.android.features.path.sharing.glyph
import app.pbbls.android.features.path.sharing.notYetText
import app.pbbls.android.features.path.sharing.nothingWords
import app.pbbls.android.features.path.sharing.sharingSummary
import app.pbbls.android.features.path.sharing.showToNews
import app.pbbls.android.features.path.sharing.text
import app.pbbls.android.features.path.sharing.words
import app.pbbls.android.features.path.voice.VoiceChip
import kotlinx.coroutines.launch

private val MIN_TARGET = 48.dp
private val DOOR_DISC = 44.dp
private val CHEVRON = 16.dp

/** Stateless: what the previews render. [initialField] is the field focused before any is, for them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun KeptContent(
    uiState: KeptUiState,
    keptAtOnce: Boolean,
    actions: KeptActions,
    modifier: Modifier = Modifier,
    wayOut: KeptWayOut = KeptWayOut.FREE,
    isKeyboardUp: Boolean = false,
    ratio: Float? = null,
    soulsById: Map<String, SoulWithGlyph> = emptyMap(),
    initialField: MomentField? = null,
    voice: (@Composable (VoiceNote) -> Unit)? = null,
    voiceBand: (@Composable (VoiceNote) -> Unit)? = null,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
    /** The failure that a sheet over the page says by itself. */
    @StringRes saidBySheet: Int? = null,
    /** A sheet, or a dialog, is over it: no question is asked behind. */
    isCovered: Boolean = false,
) {
    val content =
        (uiState as? KeptUiState.Content)?.let {
            if (isCovered || isKeyboardUp || wayOut == KeptWayOut.ASKS) it.copy(question = null) else it
        }
    val isCramped =
        LocalDensity.current.fontScale >= LARGE_TEXT || LocalWindowInfo.current.containerDpSize.height < SHORT_WINDOW
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        KeptAnnounced(content, wayOut, saidBySheet, asked = (uiState as? KeptUiState.Content)?.question)
        PebblesTopBar(
            title = stringResource(titleOf(content?.detail, keptAtOnce)),
            trailing = {
                if (content?.isLeaving == true) {
                    val waiting = stringResource(R.string.voice_loading)
                    LoadingIndicator(Modifier.size(MIN_TARGET).semantics { contentDescription = waiting })
                } else {
                    PebblesTopBarTextButton(
                        text = stringResource(R.string.kept_done),
                        onClick = actions.onDone,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
        )
        if (wayOut == KeptWayOut.ASKS) LeaveDialog(actions)
        // Not read yet, or not readable: no line of the page can say why it stays.
        if (content == null && wayOut != KeptWayOut.FREE) {
            Box(Modifier.readableWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
                FailedLine(stringResource(R.string.moment_save_error_generic))
            }
        }
        // Over the keyboard the bar says it.
        if (content != null && !isKeyboardUp && !isCramped) {
            HoldsDone(content, actions, Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm))
        }
        when (uiState) {
            KeptUiState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
            KeptUiState.Error -> EditLoadError(actions.onRetryLoad)
            is KeptUiState.Content ->
                if (content == null) {
                    Unit
                } else if (content.keptAtOnce) {
                    FieldsPage(content, actions, isCramped, isKeyboardUp, initialField, voice, voiceBand)
                } else {
                    ObjectPage(content, actions, isCramped, ratio, soulsById, voice, drawing)
                }
        }
    }
}

/** What failed on the page, wherever its line is; the question over it says by itself that the text is not saved. */
@Composable
private fun KeptAnnounced(
    content: KeptUiState.Content?,
    wayOut: KeptWayOut,
    @StringRes saidBySheet: Int?,
    /** The question, hidden or not. */
    asked: ShowProposal?,
) {
    val failures = content?.failures ?: KeptFailures()
    // The question speaks of the text, and of nothing else that fails under it.
    val asksAboutText = wayOut == KeptWayOut.ASKS
    val unread = R.string.moment_save_error_generic
    AnnouncedFailures(
        failure(unread.takeIf { content == null && wayOut != KeptWayOut.FREE }, saidOver = unread.takeIf { asksAboutText }),
        failure(content?.fieldsErrorRes, failures.fields, saidOver = content?.fieldsErrorRes.takeIf { asksAboutText }),
        failure(content?.takeErrorRes, failures.take, saidOver = saidBySheet),
        content?.notice?.takeIf { content.isNoticeSettled }?.let {
            // The sharing sheet may have said the same sentence of the same save.
            val isSaidOver = it == ShareNotice.Unchecked && saidBySheet == R.string.sharing_unchecked
            Failure(noticeText(it, content), failures.share + failures.reads, isSaidOver)
        },
        failure(content?.peopleErrorRes, failures.reads),
        failure(R.string.connections_error_generic.takeIf { content?.hasQuestionProblem == true }, failures.share),
        showToNews(asked, isHidden = content?.question == null),
    )
}

/** What was typed will not save, and leaving gives it up, and nothing else: the moment stays kept. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LeaveDialog(actions: KeptActions) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        // A tap outside keeps the text.
        onDismissRequest = actions.onKeepEditing,
        containerColor = colors.surfaceContainerHigh,
        title = {
            Text(
                stringResource(R.string.kept_leave_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colors.onSurface,
            )
        },
        confirmButton = {
            TextButton(onClick = actions.onLeaveWithoutSaving) {
                Text(stringResource(R.string.kept_leave), style = MaterialTheme.typography.bodyLarge, color = colors.error)
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onKeepEditing) {
                Text(
                    stringResource(R.string.kept_keep_editing),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
        },
    )
}

private fun titleOf(
    detail: MomentDetail?,
    keptAtOnce: Boolean,
): Int =
    when {
        !keptAtOnce || detail == null -> R.string.capture_moment_title
        detail.snaps.isNotEmpty() -> R.string.kept_photo_title
        detail.voice != null -> R.string.kept_voice_title
        else -> R.string.capture_moment_title
    }

/** The moment kept from its own page: its object, who sees it and the doors (canvas A4). */
@Composable
private fun ObjectPage(
    uiState: KeptUiState.Content,
    actions: KeptActions,
    isCramped: Boolean,
    ratio: Float?,
    soulsById: Map<String, SoulWithGlyph>,
    voice: (@Composable (VoiceNote) -> Unit)?,
    drawing: (MomentObjectSpec) -> MomentObject?,
) {
    val scroll = rememberScrollState()
    val said = remember { BringIntoViewRequester() }
    WhenHeld(uiState, scroll, said)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .readableWidth()
                .padding(horizontal = Spacing.lg)
                .padding(top = Spacing.sm, bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (isCramped) HoldsDone(uiState, actions)
        // The stone is a reward, never shown here: the object is the bare moment's, whatever the moment carries.
        // Room for its shadow, which the next block would cut.
        Box(Modifier.padding(bottom = Spacing.sm)) { BareObject(uiState.detail, ratio, soulsById, drawing = drawing) }
        Voice(uiState.detail, voice)
        Rest(uiState, actions, said)
    }
}

/** The moment kept at once: what can be said of it, then the same rest, over "Show to…" (canvas B3 and C3). */
@Composable
private fun FieldsPage(
    uiState: KeptUiState.Content,
    actions: KeptActions,
    isCramped: Boolean,
    isKeyboardUp: Boolean,
    initialField: MomentField?,
    voice: (@Composable (VoiceNote) -> Unit)?,
    voiceBand: (@Composable (VoiceNote) -> Unit)?,
) {
    val detail = uiState.detail
    var focused by remember { mutableStateOf(initialField) }
    val typing = focused.takeIf { isKeyboardUp }
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val said = remember { BringIntoViewRequester() }
    WhenHeld(uiState, scroll, said)
    val photo = detail.sortedSnaps.firstOrNull()
    val fields = uiState.fields
    val nameOnly = fields.name.isNotBlank() && fields.description.isBlank()
    // It takes the photo's place, or its own under the words.
    val machine: @Composable () -> Unit = { Voice(detail, voice) }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .readableWidth()
                    .verticalScroll(scroll)
                    .then(
                        if (uiState.showsBar) {
                            Modifier
                        } else {
                            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                        },
                    ).padding(horizontal = Spacing.lg)
                    .padding(top = Spacing.sm, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (isCramped && !isKeyboardUp) HoldsDone(uiState, actions)
            // The machine has no room over the keyboard: a band stands for it, and plays the same voice.
            if (typing != null) {
                detail.voice?.let { note -> voiceBand?.invoke(note) }
            } else if (photo == null) {
                machine()
            }
            RecordMomentStep(
                draft = CaptureDraft(fields.name, fields.description, fields.happenedAt),
                whenSource = WhenSource.NOW,
                photo =
                    if (photo == null) {
                        MomentPhoto()
                    } else {
                        MomentPhoto(
                            snap = FormSnap.Existing(photo.id, photo.storagePath),
                            storagePath = photo.storagePath,
                            canRemove = false,
                        )
                    },
                actions = MomentMediaActions(),
                typing = typing,
                onFieldFocus = { field, isFocused ->
                    if (isFocused) {
                        focused = field
                    } else {
                        if (focused == field) focused = null
                        actions.onFieldLeft()
                    }
                },
                onNameChange = actions.onName,
                onWordsChange = actions.onWords,
                onWhenChange = actions.onWhen,
                enabled = uiState.fieldsEnabled,
                isShared = uiState.showsBar,
                offersPhoto = false,
                isKept = true,
                textVersion = uiState.fieldsVersion,
            )
            if (typing == null) {
                if (photo != null) machine()
                Rest(uiState, actions, said)
                if (uiState.showsBar && isCramped) {
                    WhoSeesIt(uiState.choice, actions.faces, actions.onPhotoAnswer, nameOnly)
                }
            }
        }
        if (uiState.showsBar) {
            KeepBar(
                choice = uiState.choice,
                actions = actions.faces,
                onPhotoAnswer = actions.onPhotoAnswer,
                onUnfold = {
                    focus.clearFocus()
                    if (isCramped) scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                },
                canKeep = uiState.canShow,
                isKeeping = uiState.isSharing,
                onKeep = { actions.onShow(uiState.choice) },
                isFolded = typing != null,
                nameOnly = nameOnly,
                // Over the keyboard the page's own line is out of sight.
                note = uiState.fieldsErrorRes?.takeIf { typing != null }?.let { KeepNote(stringResource(it)) },
                holdsFaces = !isCramped,
                verb = SaveVerb.SHOW,
            )
        }
    }
}

/** The moment's voice machine, with room for its shadow. */
@Composable
private fun Voice(
    detail: MomentDetail,
    machine: (@Composable (VoiceNote) -> Unit)?,
) {
    val note = detail.voice ?: return
    machine?.let { draw -> Box(Modifier.padding(bottom = Spacing.sm)) { key(note.id) { draw(note) } } }
}

/** A press the page did not follow would look dead: what holds it comes into view, wherever the page was scrolled to. */
@Composable
private fun WhenHeld(
    uiState: KeptUiState.Content,
    scroll: ScrollState,
    said: BringIntoViewRequester,
) {
    // Back from a door, nothing moves for a press that is over.
    val before = remember { uiState.holds }
    LaunchedEffect(uiState.holds) {
        when {
            uiState.holds == before -> Unit
            uiState.fieldsErrorRes != null || uiState.takeErrorRes != null -> scroll.animateScrollTo(0)
            uiState.notice != null || uiState.hasQuestionProblem -> said.bringIntoView()
        }
    }
}

/**
 * What keeps Done from leaving, by the button itself: down the page it would be out of sight, and Done would look dead.
 * With little room it scrolls with the page, or it would leave none to the fields ([WhenHeld] brings it back).
 */
@Composable
private fun HoldsDone(
    uiState: KeptUiState.Content,
    actions: KeptActions,
    modifier: Modifier = Modifier,
) {
    val retry = stringResource(R.string.action_retry)
    if (uiState.fieldsErrorRes == null && uiState.takeErrorRes == null) return
    Column(
        modifier = Modifier.readableWidth().then(modifier),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        uiState.fieldsErrorRes?.let { FailedLine(stringResource(it), retry, onPress = actions.onRetryFields) }
        uiState.takeErrorRes?.let {
            FailedLine(
                text = stringResource(it),
                button = retry,
                onPress = actions.onRetryTake,
                other = stringResource(R.string.voice_remove_confirm),
                onOther = actions.onRemoveTake,
            )
        }
    }
}

/** What both drawings share: a share that failed, who sees the moment, who was there, and the doors. */
@Composable
private fun Rest(
    uiState: KeptUiState.Content,
    actions: KeptActions,
    said: BringIntoViewRequester,
) {
    val going = remember { BringIntoViewRequester() }
    // Done waits for the voice: it is what the page shows meanwhile.
    LaunchedEffect(uiState.isLeaving) { if (uiState.isLeaving && uiState.take != null) going.bringIntoView() }
    uiState.take?.let { Box(Modifier.bringIntoViewRequester(going)) { VoiceChip(voice = it, onClick = actions.onOpenTake) } }
    uiState.notice?.let { Box(Modifier.bringIntoViewRequester(said)) { Notice(it, uiState, actions) } }
    uiState.seenBy?.let { SharingLine(it, uiState, actions.onSharing) }
    uiState.peopleErrorRes?.let {
        FailedLine(
            text = stringResource(it),
            button = stringResource(R.string.action_retry),
            isBusy = uiState.isChecking,
            onPress = actions.onCheckAgain,
        )
    }
    peopleNames(uiState.detail.people)?.let { names ->
        PageRow(PbblsGlyph.PEOPLE, names, stringResource(R.string.people_row_a11y, names), detail = null, actions.onPeople)
    }
    uiState.question?.let { asked ->
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().then(if (uiState.hasQuestionProblem) Modifier.bringIntoViewRequester(said) else Modifier),
        ) {
            ShowToQuestion(
                proposal = asked,
                isSending = uiState.isSharing,
                isEnabled = !uiState.isLeaving,
                hasProblem = uiState.hasQuestionProblem,
                onShow = { actions.onShowToo(asked) },
                onNo = { actions.onNotToo(asked) },
                modifier = Modifier.padding(Spacing.lg),
            )
        }
    }
    if (uiState.doors.isNotEmpty()) {
        Text(
            text = stringResource(R.string.kept_more),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = Spacing.md).semantics { heading() },
        )
        uiState.doors.forEach { door -> key(door) { Door(door, uiState.hasStartedPebble) { actions.onDoor(door) } } }
    }
}

@Composable
private fun noticeText(
    notice: ShareNotice,
    uiState: KeptUiState.Content,
): String =
    when (notice) {
        ShareNotice.Refused -> {
            val words = uiState.choice.words()
            val resources = LocalResources.current
            // With the bar, the bar says why nothing can be shown.
            val why = nothingWords(uiState.choice, words)?.takeUnless { uiState.showsBar }?.text(resources)
            listOfNotNull(words.notYetText(resources), why).joinToString(". ")
        }
        is ShareNotice.NotAdded ->
            stringResource(
                R.string.kept_not_added,
                notice.person.name ?: stringResource(R.string.connections_unnamed_peer),
            )
        ShareNotice.Unchecked -> stringResource(R.string.sharing_unchecked)
        ShareNotice.StaysWithYou -> stringResource(R.string.sharing_stays_with_you)
        ShareNotice.SomeoneGone -> stringResource(R.string.sharing_someone_gone)
    }

@Composable
private fun Notice(
    notice: ShareNotice,
    uiState: KeptUiState.Content,
    actions: KeptActions,
) {
    val text = noticeText(notice, uiState)
    when (notice) {
        ShareNotice.Refused, is ShareNotice.NotAdded ->
            FailedLine(
                text = text,
                button = stringResource(R.string.action_retry),
                isBusy = uiState.isSharing,
                enabled = uiState.canRetryShare,
                onPress = {
                    if (notice is ShareNotice.NotAdded) actions.onShowAgain(notice.person) else actions.onShow(uiState.choice)
                },
            )
        ShareNotice.Unchecked ->
            FailedLine(
                text = text,
                button = stringResource(R.string.kept_check_again),
                isBusy = uiState.isChecking,
                onPress = actions.onCheckAgain,
            )
        ShareNotice.StaysWithYou, ShareNotice.SomeoneGone -> FailedLine(text)
    }
}

/** What did not go through, and the button that answers it, or the two of them. Its page says it, with [AnnouncedFailures]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun FailedLine(
    text: String,
    button: String? = null,
    isBusy: Boolean = false,
    enabled: Boolean = true,
    onPress: () -> Unit = {},
    other: String? = null,
    onOther: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    // In a large text the button would leave the sentence no width, and so would two: they go under it.
    val isStacked = other != null || LocalDensity.current.fontScale >= LARGE_TEXT
    val said: @Composable (Modifier) -> Unit = { at ->
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = at.padding(vertical = Spacing.md),
        )
    }
    val press: @Composable (String, Modifier, () -> Unit) -> Unit = { name, at, act ->
        TextButton(
            onClick = act,
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.onErrorContainer),
            modifier = at.heightIn(min = MIN_TARGET),
        ) {
            Text(name, style = MaterialTheme.typography.labelLarge)
        }
    }
    val answer: @Composable (Modifier) -> Unit = { at ->
        when {
            button == null -> Unit
            isBusy -> LoadingIndicator(at.size(MIN_TARGET))
            other == null -> press(button, at, onPress)
            // Side by side, or one over the other.
            else ->
                FlowRow(at, horizontalArrangement = Arrangement.End) {
                    press(other, Modifier, onOther)
                    press(button, Modifier, onPress)
                }
        }
    }
    Surface(shape = MaterialTheme.shapes.large, color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        val room = Modifier.fillMaxWidth().heightIn(min = MIN_TARGET).padding(start = Spacing.lg, end = Spacing.sm)
        if (isStacked) {
            Column(room) {
                said(Modifier.padding(end = Spacing.sm))
                answer(Modifier.align(Alignment.End))
            }
        } else {
            Row(room, verticalAlignment = Alignment.CenterVertically) {
                said(Modifier.weight(1f))
                answer(Modifier)
            }
        }
    }
}

@Composable
private fun SharingLine(
    sharing: MomentSharing,
    uiState: KeptUiState.Content,
    onTap: () -> Unit,
) {
    val label = sharingSummary(sharing, uiState.choice.connections.orEmpty())
    val photo = stringResource(R.string.sharing_photo_stays_private).takeIf { uiState.detail.photoStaysPrivate }
    PageRow(
        glyph = sharing.level.glyph,
        label = label,
        spoken = listOfNotNull(stringResource(R.string.sharing_row_a11y, label), photo).joinToString(" "),
        detail = photo,
        onTap = onTap,
    )
}

/** One answered line that opens its sheet. */
@Composable
private fun PageRow(
    glyph: PbblsGlyph,
    label: String,
    spoken: String,
    detail: String?,
    onTap: () -> Unit,
) = Block(onTap) {
    Row(
        modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        PbblsGlyphImage(glyph, contentDescription = null, size = PbblsGlyphSize.ROW, tint = MaterialTheme.colorScheme.primary)
        Labels(label, detail)
    }
}

@Composable
private fun Door(
    door: KeptDoor,
    hasStartedPebble: Boolean,
    onTap: () -> Unit,
) {
    val (glyph, title, detail) =
        when (door) {
            KeptDoor.PEOPLE -> Triple(PbblsGlyph.PEOPLE, R.string.souls_who_was_there, R.string.kept_people_detail)
            KeptDoor.PEBBLE ->
                Triple(
                    PbblsGlyph.SPARKLES,
                    R.string.complete_cta,
                    if (hasStartedPebble) R.string.bare_place_started else R.string.kept_pebble_detail,
                )
            KeptDoor.VOICE -> Triple(PbblsGlyph.MICROPHONE, R.string.voice_add, R.string.kept_voice_detail)
        }
    val colors = MaterialTheme.colorScheme
    Block(onTap) {
        Box(Modifier.size(DOOR_DISC).background(colors.primaryContainer, CircleShape), Alignment.Center) {
            PbblsGlyphImage(glyph, contentDescription = null, size = PbblsGlyphSize.ROW, tint = colors.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) { Labels(stringResource(title), stringResource(detail)) }
    }
}

@Composable
private fun Labels(
    label: String,
    detail: String?,
) = Column {
    val colors = MaterialTheme.colorScheme
    Text(label, style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurface)
    detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
}

@Composable
private fun Block(
    onTap: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) = Surface(
    onClick = onTap,
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth(),
) {
    Row(
        modifier = Modifier.heightIn(min = MIN_TARGET).padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        content()
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(CHEVRON),
        )
    }
}
