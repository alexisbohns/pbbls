package app.pbbls.android.features.path.batch

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.common.takeSafely
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.flow.steps.FieldBlock
import app.pbbls.android.features.path.flow.steps.FieldLabel
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.sharing.LARGE_TEXT

private val MIN_TARGET = 48.dp
private val SHEET_SHADOW = 3.dp
private const val SHEET_TILT = 2.2f

/** What the rest of the page needs of the room, at rest and over the keyboard; the photo has what is left. */
private val REST_AROUND = 390.dp
private val REST_PHOTO = 120.dp..215.dp
private val NAME_AROUND = 150.dp
private val NAME_PHOTO = 64.dp..210.dp
private val WORDS_PHOTO = 64.dp

/** Under this, the words need all the room. */
private val WORDS_MIN_ROOM = 320.dp
private const val DARK_GROUND = 0.5f

/**
 * Naming the photos just kept, one at a time (canvas L3 and L3k). Optional: Skip, or Finish later. The page stays from
 * photo to photo, and so do its two fields: the name lies in its own box at rest and on the card over the keyboard, but it
 * is always the same field, so the keyboard never closes between two photos.
 */
@Composable
internal fun ColumnScope.BatchNamingPage(
    uiState: BatchUiState,
    naming: BatchNaming,
    actions: BatchActions,
    isKeyboardUp: Boolean,
    initialField: MomentField? = null,
) {
    var focused by remember { mutableStateOf(initialField) }
    // Over the keyboard only what is typed stays: the name, or the words.
    val typing = focused.takeIf { isKeyboardUp }
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    LaunchedEffect(naming.id) { scroll.scrollTo(0) }

    fun onFocus(
        field: MomentField,
        isFocused: Boolean,
    ) {
        if (isFocused) {
            focused = field
        } else if (focused == field) {
            focused = null
        }
    }

    Header(naming, actions.onFinishLater)
    BoxWithConstraints(Modifier.weight(1f).readableWidth()) {
        val room = maxHeight
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    // Beside the field, a touch leads back to the words.
                    .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                    .verticalScroll(scroll)
                    .padding(horizontal = Spacing.lg)
                    .padding(top = Spacing.sm, bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            NamedPhoto(uiState, naming, typing, room, actions, ::onFocus)
            // Next goes to the next photo, so the words wait until the name's keyboard is closed.
            if (typing != MomentField.NAME) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    val label = stringResource(R.string.capture_field_words)
                    FieldLabel(label)
                    FieldBlock(isFocused = typing == MomentField.WORDS) {
                        BatchField(
                            photo = naming.id,
                            text = uiState.draft.words,
                            limit = CaptureFlowModel.DESCRIPTION_LIMIT,
                            style = MaterialTheme.typography.bodyLarge,
                            placeholder = stringResource(R.string.batch_words_placeholder),
                            label = label,
                            lines = if (typing == null) 2..6 else 4..8,
                            onChange = actions.onWords,
                            onFocus = { onFocus(MomentField.WORDS, it) },
                        )
                    }
                }
            }
        }
    }
    NamingBar(typing, actions)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Header(
    naming: BatchNaming,
    onFinishLater: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val position = stringResource(R.string.batch_position, naming.at + 1, naming.ids.size)
    val spoken = stringResource(R.string.batch_name_them) + " " + position
    Row(
        modifier = Modifier.readableWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(onClick = onFinishLater, shape = CircleShape, color = colors.surfaceContainerHigh) {
            Box(Modifier.heightIn(min = MIN_TARGET).padding(horizontal = Spacing.lg), Alignment.Center) {
                Text(stringResource(R.string.batch_finish_later), style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = position,
            style = MaterialTheme.typography.titleMediumEmphasized,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            // The next photo is news: the page around it stays.
            modifier =
                Modifier.clearAndSetSemantics {
                    contentDescription = spoken
                    liveRegion = LiveRegionMode.Polite
                    heading()
                },
        )
    }
}

/** At rest the card, then the name in its box. Over the keyboard the field is on the card, between the photo and its date. */
@Composable
private fun NamedPhoto(
    uiState: BatchUiState,
    naming: BatchNaming,
    typing: MomentField?,
    room: Dp,
    actions: BatchActions,
    onFocus: (MomentField, Boolean) -> Unit,
) {
    val onCard = typing != null
    val sheet = sheetColor()
    val height =
        when (typing) {
            null -> (room - REST_AROUND).coerceIn(REST_PHOTO)
            MomentField.NAME -> (room - NAME_AROUND).coerceIn(NAME_PHOTO)
            MomentField.WORDS -> if (room < WORDS_MIN_ROOM) 0.dp else WORDS_PHOTO
        }
    Column(
        modifier =
            if (onCard) {
                Modifier
                    .padding(horizontal = Spacing.lg)
                    .shadow(SHEET_SHADOW, RectangleShape)
                    .background(sheet)
                    .padding(Spacing.md)
            } else {
                Modifier
            },
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (onCard) {
            Photo(uiState, naming.id, height)
        } else {
            Card(uiState, naming, height, sheet, Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md))
            FieldLabel(stringResource(R.string.capture_field_name))
        }
        FieldBlock(isFocused = false, isBare = onCard) {
            BatchField(
                photo = naming.id,
                text = uiState.draft.name,
                limit = CaptureFlowModel.NAME_LIMIT,
                style = BatchType.nameInput,
                placeholder = stringResource(R.string.capture_name_placeholder),
                label = stringResource(R.string.capture_field_name),
                lines = 1..2,
                onChange = actions.onName,
                onFocus = { onFocus(MomentField.NAME, it) },
                onReturn = actions.onNext,
            )
        }
        if (onCard) TakenAt(uiState, naming.id)
    }
}

/** The photo on its card, with as many sheets under it as photos left, two at most. */
@Composable
private fun Card(
    uiState: BatchUiState,
    naming: BatchNaming,
    height: Dp,
    color: Color,
    modifier: Modifier,
) {
    val left = naming.ids.size - naming.at - 1
    Box(modifier) {
        for (tilt in listOf(SHEET_TILT, -SHEET_TILT).takeLast(left.coerceAtMost(2))) {
            Box(
                Modifier
                    .matchParentSize()
                    .rotate(tilt)
                    .shadow(SHEET_SHADOW, RectangleShape)
                    .background(color),
            )
        }
        Column(
            modifier =
                Modifier
                    .shadow(SHEET_SHADOW, RectangleShape)
                    .background(color)
                    .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Photo(uiState, naming.id, height)
            Text(
                // The hand's last letter runs past its width: the space gives it room.
                text = uiState.draft.name + " ",
                style = BatchType.nameInput,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                // The field reads it out.
                modifier = Modifier.clearAndSetSemantics {},
            )
            TakenAt(uiState, naming.id)
        }
    }
}

@Composable
private fun Photo(
    uiState: BatchUiState,
    id: String,
    height: Dp,
) {
    val name = stringResource(R.string.batch_photo_alt)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = name },
    ) {
        BatchPicture(uiState.picture ?: uiState.thumbs[id], key = id, Modifier.fillMaxSize(), before = "thumb-$id")
    }
}

@Composable
private fun TakenAt(
    uiState: BatchUiState,
    id: String,
) {
    val item = uiState.items.firstOrNull { it.snapId == id } ?: return
    Text(
        text = BatchWhen.dayAndTime(item.happenedAt, LocalConfiguration.current.locales[0]),
        style = BatchType.time,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Lighter than its ground, by night too. */
@Composable
private fun sheetColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() < DARK_GROUND) colors.surfaceContainerHigh else colors.surfaceContainerLowest
}

/**
 * A field that owns the text it shows, one text per [photo]: with the next photo it holds that one's at once, in the same
 * frame, and what it reports always says which photo it was typed on. [onReturn] ends a text of one line.
 */
@Composable
private fun BatchField(
    photo: String,
    text: String,
    limit: Int,
    style: TextStyle,
    placeholder: String,
    label: String,
    lines: IntRange,
    onChange: (String, String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onReturn: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var field by remember(photo) { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var isFocused by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        if (field.text.isEmpty()) Text(placeholder, style = style, color = colors.onSurfaceVariant)
        BasicTextField(
            value = field,
            onValueChange = { raw ->
                val line = if (onReturn == null) raw.text else raw.text.replace("\n", "")
                val kept = line.takeSafely(limit)
                // Written back into the field itself, or it would go on showing what is not kept.
                field = if (kept == raw.text) raw else TextFieldValue(kept, TextRange(minOf(raw.selection.end, kept.length)))
                onChange(photo, kept)
                // A real keyboard's Return ends the text; one pasted in the middle does not.
                if (raw.text.endsWith('\n')) onReturn?.invoke()
            },
            textStyle = style.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            minLines = lines.first,
            maxLines = lines.last,
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = if (onReturn == null) ImeAction.Default else ImeAction.Next,
                ),
            // In place of the system's own move, which would leave the field and could close the keyboard.
            keyboardActions = KeyboardActions(onNext = onReturn?.let { next -> { next() } }),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        // Said once at the start too, before anything had the focus: only a change is news.
                        if (it.isFocused != isFocused) {
                            isFocused = it.isFocused
                            onFocus(it.isFocused)
                        }
                    }.semantics { contentDescription = label },
        )
    }
}

@Composable
private fun NamingBar(
    typing: MomentField?,
    actions: BatchActions,
) {
    val isLarge = LocalDensity.current.fontScale >= LARGE_TEXT
    val next = stringResource(R.string.action_next)
    BatchBar {
        if (typing != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // In a large text the keyboard leaves no room for it; the page says it at rest.
                if (isLarge) Spacer(Modifier.weight(1f)) else BatchLockLine(stringResource(R.string.sharing_only_you), Modifier.weight(1f))
                if (typing == MomentField.WORDS) {
                    // Return is a new line here: Next must stay in sight.
                    PebblesPrimaryButton(next, onClick = actions.onNext, modifier = Modifier.width(IntrinsicSize.Max))
                } else {
                    SkipButton(actions.onSkip)
                }
            }
        } else {
            BatchLockLine(stringResource(R.string.batch_already_kept))
            if (isLarge) {
                PebblesPrimaryButton(next, onClick = actions.onNext)
                SkipButton(actions.onSkip, Modifier.fillMaxWidth())
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SkipButton(actions.onSkip)
                    PebblesPrimaryButton(next, onClick = actions.onNext, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SkipButton(
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) = TextButton(onClick = onSkip, modifier = modifier.heightIn(min = MIN_TARGET)) {
    Text(stringResource(R.string.batch_skip), style = MaterialTheme.typography.titleMedium)
}
