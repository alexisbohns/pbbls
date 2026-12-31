package app.pbbls.android.features.path.flow.steps

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.common.takeSafely
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.capture.WhenSource
import app.pbbls.android.features.path.objects.forms.rememberObjectPhotoRequest
import app.pbbls.android.features.path.voice.AddVoiceButton
import app.pbbls.android.features.path.voice.VoiceChip
import coil3.compose.AsyncImage
import java.time.OffsetDateTime

/** The counter fades in once this many characters are left. */
private const val COUNTDOWN_FROM = 40

private val PhotoHeight = 184.dp

/** Shorter when the bar under the page holds more than the faces. */
private val PhotoHeightShared = 150.dp
private val ThumbSize = 72.dp
private val ThumbSizeWords = 58.dp
private val FocusedBorder = 2.dp
private const val SCRIM_ALPHA = 0.32f

/** A text button whose label sits on the column edge: the 48 dp target stays, the inset goes. */
private val FlushStart = PaddingValues(end = Spacing.md)

/** The 48 dp touch target. */
private val MinTarget = 48.dp

/** The field the keyboard writes in. */
enum class MomentField { NAME, WORDS }

/** The moment page's photo. */
@Immutable
data class MomentPhoto(
    val snap: FormSnap? = null,
    /** Its own bytes; null for a photo restored after a kill, drawn from [storagePath] instead. */
    val bytes: ByteArray? = null,
    val storagePath: String? = null,
    /** One is being read or made ready, over this one or not. */
    val isPicking: Boolean = false,
    val canCrop: Boolean = false,
    /** The cross on it. A photo the moment already holds is not taken off from here. */
    val canRemove: Boolean = true,
    @StringRes val errorRes: Int? = null,
) {
    val isThere: Boolean get() = snap != null || isPicking
    val upload: AttachedSnap.UploadState? get() = (snap as? FormSnap.Pending)?.snap?.state
}

/** What the page reports about its photo and voice; every default is a no-op, for previews. */
class MomentMediaActions(
    val onPick: () -> Unit = {},
    /** Several photos at once, from the start page only. */
    val onSeveral: () -> Unit = {},
    /** Null when no camera app answers. */
    val onTake: (() -> Unit)? = null,
    val onCrop: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onAddVoice: () -> Unit = {},
    val onOpenVoice: () -> Unit = {},
)

/**
 * The moment page (F3): the photo and the voice, then NAME, WHEN and A FEW WORDS. Who sees it and the button are in the
 * bar under it. While the keyboard is up ([typing]) the photo sits small beside the name, and what is not being written
 * steps back; the two fields stay where they are in the composition, so neither loses its focus or its text.
 *
 * Focus lands on NAME only when there is no photo, and the IME's next action moves to the words. Stateless.
 */
@Composable
fun RecordMomentStep(
    draft: CaptureDraft,
    whenSource: WhenSource,
    photo: MomentPhoto,
    actions: MomentMediaActions,
    typing: MomentField?,
    onFieldFocus: (MomentField, Boolean) -> Unit,
    onNameChange: (String) -> Unit,
    onWordsChange: (String) -> Unit,
    onWhenChange: (OffsetDateTime) -> Unit,
    modifier: Modifier = Modifier,
    /** False once a save has read the page: what was sent cannot be changed here any more. */
    enabled: Boolean = true,
    isShared: Boolean = false,
    voice: FormVoice? = null,
    /** "Add a photo" when there is none. */
    offersPhoto: Boolean = true,
    /** "Add a voice" when there is none; a voice already there shows either way. */
    offersVoice: Boolean = false,
    /** The onboarding hand-off's prompt, shown in the empty NAME field (#1510 D9). */
    @StringRes namePromptRes: Int? = null,
    /** The moment is kept already: nothing takes the focus by itself, and the name's OK closes the keyboard. */
    isKept: Boolean = false,
    /** Moves when [draft] was changed from elsewhere than these fields, which then show it. */
    textVersion: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    val nameFocus = remember { FocusRequester() }
    val wordsFocus = remember { FocusRequester() }
    // Read once: a photo picked later must not steal focus from wherever the user is typing.
    val hadPhotoAtStart = remember { photo.isThere }
    LaunchedEffect(Unit) { if (!hadPhotoAtStart && enabled && !isKept) nameFocus.requestFocus() }
    val focus = LocalFocusManager.current
    val leaveName: () -> Unit = { if (isKept) focus.clearFocus() else wordsFocus.requestFocus() }
    val writesWords = typing == MomentField.WORDS

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        if (typing == null) {
            if (photo.isThere) LargePhoto(photo, actions, enabled, if (isShared) PhotoHeightShared else PhotoHeight)
        }
        // A voice stays there to be heard while the moment is written.
        AddRow(photo, voice, offersPhoto, offersVoice, canAdd = enabled && typing == null, actions = actions)
        photo.errorRes?.let { PhotoLine(stringResource(it)) }

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (typing != null && photo.isThere) SmallPhoto(photo, writesWords)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (typing == null) FieldLabel(stringResource(R.string.capture_field_name))
                FieldBlock(isFocused = typing == MomentField.NAME, isBare = writesWords) {
                    ClampedField(
                        text = draft.name,
                        limit = CaptureFlowModel.NAME_LIMIT,
                        onChange = onNameChange,
                        textStyle = PebblesTheme.hand.nameInputHand,
                        placeholder = stringResource(namePromptRes ?: R.string.capture_name_placeholder),
                        minLines = 1,
                        maxLines = 2,
                        keyboardOptions =
                            KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = if (isKept) ImeAction.Done else ImeAction.Next,
                            ),
                        keyboardActions = KeyboardActions(onNext = { leaveName() }, onDone = { leaveName() }),
                        focusRequester = nameFocus,
                        // A name is one line: a return key (a hardware keyboard sends one) moves on, as the IME's next does.
                        onNewline = leaveName,
                        label = stringResource(R.string.capture_field_name),
                        readOnly = !enabled,
                        version = textVersion,
                        onFocus = { onFieldFocus(MomentField.NAME, it) },
                    )
                }
                if (writesWords) {
                    Text(
                        text = whenText(draft.happenedAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (!writesWords) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (typing == null) FieldLabel(stringResource(R.string.capture_field_when))
                RecordWhenChip(happenedAt = draft.happenedAt, source = whenSource, onChange = onWhenChange, enabled = enabled)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (!writesWords) FieldLabel(stringResource(R.string.capture_field_words))
            FieldBlock(isFocused = writesWords) {
                ClampedField(
                    text = draft.description,
                    limit = CaptureFlowModel.DESCRIPTION_LIMIT,
                    onChange = onWordsChange,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    placeholder = stringResource(R.string.capture_words_placeholder),
                    minLines = if (writesWords) 5 else 3,
                    maxLines = if (writesWords) 8 else 6,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                    keyboardActions = KeyboardActions.Default,
                    focusRequester = wordsFocus,
                    label = stringResource(R.string.capture_field_words),
                    readOnly = !enabled,
                    version = textVersion,
                    onFocus = { onFieldFocus(MomentField.WORDS, it) },
                )
            }
            WordsLeft(draft.description, Modifier.align(Alignment.End))
        }
    }
}

/** How many characters are left, near the end. Always laid out, only faded: the page must not jump mid-typing. */
@Composable
private fun WordsLeft(
    words: String,
    modifier: Modifier = Modifier,
) {
    val remaining = (CaptureFlowModel.DESCRIPTION_LIMIT - words.length).coerceAtLeast(0)
    val shows = remaining <= COUNTDOWN_FROM
    val alpha by animateFloatAsState(
        targetValue = if (shows) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "momentWordsCountdownAlpha",
    )
    val spoken = stringResource(R.string.record_name_remaining_a11y, remaining)
    Text(
        text = remaining.toString(),
        style = MaterialTheme.typography.labelMediumEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.alpha(alpha).clearAndSetSemantics { if (shows) contentDescription = spoken },
    )
}

@Composable
internal fun FieldLabel(label: String) =
    Text(text = label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The rounded block a field sits in; [isBare] keeps the field and drops the block. */
@Composable
internal fun FieldBlock(
    isFocused: Boolean,
    isBare: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (isBare) {
                        Modifier
                    } else {
                        Modifier
                            .clip(shape)
                            .background(colors.surfaceContainerLow)
                            .then(if (isFocused) Modifier.border(FocusedBorder, colors.primary, shape) else Modifier)
                            .padding(Spacing.md)
                    },
                ),
    ) {
        content()
    }
}

/**
 * A text field that owns the text it renders.
 *
 * **The clamp writes into the state the field itself renders.** Handing `BasicTextField` a
 * [TextFieldValue] whose `onValueChange` truncates *without* writing the truncated value back into local
 * state is the bug iOS shipped and fixed: the text control keeps its own buffer, so the extra characters
 * stay on screen and are only trimmed at publish, and the field says one thing while the saved moment says
 * another. Local state is the fix; [onChange] carries the already-clamped value up.
 */
@Composable
private fun ClampedField(
    text: String,
    limit: Int,
    onChange: (String) -> Unit,
    textStyle: TextStyle,
    placeholder: String,
    minLines: Int,
    maxLines: Int,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    focusRequester: FocusRequester,
    label: String,
    readOnly: Boolean,
    version: Int,
    onFocus: (Boolean) -> Unit,
    onNewline: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    // [text] only seeds the field. The model's value reaches here through a flow, so it lags the
    // keyboard, and resyncing to it undid keystrokes when text came quickly (seen on a Pixel 8). A
    // restored draft needs no resync: it is in place before the first frame. Only a new [version] says that something
    // else wrote it.
    var field by remember { mutableStateOf(TextFieldValue(text = text, selection = TextRange(text.length))) }
    LaunchedEffect(version) {
        if (field.text != text) field = TextFieldValue(text = text, selection = TextRange(text.length))
    }

    var isFocused by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        if (field.text.isEmpty()) {
            Text(text = placeholder, style = textStyle, color = colors.onSurfaceVariant)
        }
        BasicTextField(
            value = field,
            onValueChange = { raw ->
                val hadNewline = onNewline != null && raw.text.contains('\n')
                val incoming =
                    if (hadNewline) {
                        raw.copy(
                            text = raw.text.replace("\n", ""),
                            selection = TextRange(raw.text.replace("\n", "").length),
                        )
                    } else {
                        raw
                    }
                val clamped = incoming.text.takeSafely(limit)
                // Assigning state (not just reporting upward) is what actually rewrites the visible field.
                field =
                    if (clamped == incoming.text) {
                        incoming
                    } else {
                        incoming.copy(text = clamped, selection = TextRange(minOf(incoming.selection.end, clamped.length)))
                    }
                onChange(clamped)
                if (hadNewline) onNewline?.invoke()
            },
            readOnly = readOnly,
            textStyle = textStyle.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        // Said once at the start too, before anything had the focus: only a loss is news.
                        if (it.isFocused != isFocused) {
                            isFocused = it.isFocused
                            onFocus(it.isFocused)
                        }
                    }.semantics { contentDescription = label },
        )
    }
}

/** What can still be added: a photo, from the library or the camera, and a voice. A voice already there is its chip. */
@Composable
private fun AddRow(
    photo: MomentPhoto,
    voice: FormVoice?,
    offersPhoto: Boolean,
    offersVoice: Boolean,
    canAdd: Boolean,
    actions: MomentMediaActions,
) {
    val addsPhoto = !photo.isThere && offersPhoto && canAdd
    val addsVoice = voice == null && offersVoice && canAdd
    if (!addsPhoto && !addsVoice && voice == null) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (addsPhoto) {
            TextButton(onClick = actions.onPick, modifier = Modifier.heightIn(min = MinTarget), contentPadding = FlushStart) {
                PbblsGlyphImage(
                    glyph = PbblsGlyph.CAMERA_FOCUS,
                    size = PbblsGlyphSize.ROW,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.photo_add),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }
            actions.onTake?.let { take ->
                IconButton(onClick = take, modifier = Modifier.size(MinTarget)) {
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.CAMERA,
                        size = PbblsGlyphSize.ROW,
                        contentDescription = stringResource(R.string.capture_take_photo_a11y),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (voice != null) {
            VoiceChip(voice = voice, onClick = actions.onOpenVoice)
        } else if (addsVoice) {
            AddVoiceButton(actions.onAddVoice)
        }
    }
}

/** The photo across the page, its cross and its "Crop" (F3); a failed upload says so under it, with its retry. */
@Composable
private fun LargePhoto(
    photo: MomentPhoto,
    actions: MomentMediaActions,
    enabled: Boolean,
    height: Dp,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        Box(Modifier.fillMaxWidth().height(height)) {
            PhotoPicture(photo, Modifier.fillMaxSize().clip(MaterialTheme.shapes.large))
            if (enabled && photo.canRemove) {
                IconButton(onClick = actions.onRemove, modifier = Modifier.align(Alignment.TopEnd).size(MinTarget)) {
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.X_CIRCLE,
                        size = PbblsGlyphSize.TOOLBAR,
                        contentDescription = stringResource(R.string.photo_remove_a11y),
                        tint = colors.onSurface,
                        modifier = Modifier.background(colors.surfaceContainerLowest, CircleShape),
                    )
                }
            }
            if (enabled && photo.canCrop) {
                Surface(
                    onClick = actions.onCrop,
                    shape = CircleShape,
                    color = colors.surfaceContainerLowest,
                    contentColor = colors.onSurface,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.sm),
                ) {
                    Text(
                        text = stringResource(R.string.photo_crop),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
                    )
                }
            }
        }
        if (photo.upload == AttachedSnap.UploadState.FAILED) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PhotoLine(stringResource(R.string.photo_state_failed)) }
                if (enabled) {
                    TextButton(onClick = actions.onRetry, modifier = Modifier.heightIn(min = MinTarget)) {
                        Text(stringResource(R.string.record_photo_retry), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoLine(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

@Composable
private fun SmallPhoto(
    photo: MomentPhoto,
    writesWords: Boolean,
) = PhotoPicture(photo, Modifier.size(if (writesWords) ThumbSizeWords else ThumbSize).clip(MaterialTheme.shapes.medium))

/** One element for TalkBack, with its state; the spinner stands over it while it is on its way to Storage. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PhotoPicture(
    photo: MomentPhoto,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val bitmap =
        remember(photo.bytes) {
            photo.bytes?.let { bytes ->
                runCatching {
                    android.graphics.BitmapFactory
                        .decodeByteArray(bytes, 0, bytes.size)
                        ?.asImageBitmap()
                }.getOrNull()
            }
        }
    val isBusy = photo.isPicking || photo.upload == AttachedSnap.UploadState.UPLOADING
    val name = stringResource(R.string.photo_label)
    val state =
        when {
            isBusy -> stringResource(R.string.capture_photo_uploading)
            photo.upload == AttachedSnap.UploadState.FAILED -> stringResource(R.string.photo_state_failed)
            else -> null
        }
    Box(
        modifier =
            modifier.background(colors.surfaceContainerHigh).clearAndSetSemantics {
                contentDescription = name
                if (state != null) stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null ->
                Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            photo.storagePath != null ->
                AsyncImage(
                    model = rememberObjectPhotoRequest(photo.storagePath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
        }
        if (isBusy) {
            Box(Modifier.fillMaxSize().background(colors.scrim.copy(alpha = SCRIM_ALPHA)), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(MinTarget))
            }
        }
    }
}
