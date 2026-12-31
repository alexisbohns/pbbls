package app.pbbls.android.features.path.sharing

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.Failure

private val FOLDED_FACE = 36.dp
private val FOLDED_MIN_WIDTH = 76.dp
private val FOLDED_HEIGHT = 52.dp
private val CHEVRON = 16.dp
private val MIN_TARGET = 48.dp
private const val CHEVRON_DOWN = 90f

/** What the page says over the button. */
data class KeepNote(
    val text: String,
    val isProblem: Boolean = true,
)

/** Who the button names, with the names known so far. */
@Composable
internal fun SharingChoiceState.words(): SaveWords =
    saveWords(pick, faceNames(pick.people, connections.orEmpty(), stringResource(R.string.connections_unnamed_peer)))

/**
 * The one button that keeps a moment ([verb] SHOW: one already kept) and shows it to who it names (F8), under the faces
 * that choose them. Over the keyboard it is one line (F11): its left part, or the button while the photo question waits, calls [onUnfold], which
 * puts the keyboard away. [holdsFaces] is false when the page has too little room and draws [WhoSeesIt] itself:
 * [onUnfold] then brings it into view.
 */
@Composable
internal fun KeepBar(
    choice: SharingChoiceState,
    actions: FaceActions,
    onPhotoAnswer: (Boolean) -> Unit,
    onUnfold: () -> Unit,
    canKeep: Boolean,
    isKeeping: Boolean,
    onKeep: () -> Unit,
    isFolded: Boolean,
    modifier: Modifier = Modifier,
    /** The moment has a name and no words: with a voice, that is what one person will see. */
    nameOnly: Boolean = false,
    /** The page's own line, before anything the choice has to say. */
    note: KeepNote? = null,
    holdsFaces: Boolean = true,
    /** SHOW for a moment already kept. */
    verb: SaveVerb = SaveVerb.KEEP,
) {
    val words = choice.words()
    val waits = nothingWords(choice, words)?.let { KeepNote(it.text(LocalResources.current)) }
    val shown = note ?: waits ?: if (isFolded) voiceNote(choice, words, nameOnly) else null
    val label = words.text(LocalResources.current, verb)
    val reduceMotion = rememberReduceMotion()
    // The question is out of sight: the button leads to it.
    val asks = choice.waitsForPhotoAnswer && (isFolded || !holdsFaces)
    val button: @Composable (Modifier) -> Unit = { at ->
        PebblesPrimaryButton(
            text = if (asks) stringResource(R.string.sharing_and_photo) else label,
            onClick = if (asks) onUnfold else onKeep,
            enabled = asks || canKeep,
            isLoading = isKeeping,
            modifier = at,
        )
    }
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        // [note] is the page's to say.
        AnnouncedFailures(shown?.takeIf { note == null }?.let { Failure(it.text) })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .readableWidth()
                    .padding(horizontal = PebblesTheme.spacing.lg, vertical = PebblesTheme.spacing.md)
                    .animateContentSize(if (reduceMotion) snap() else MaterialTheme.motionScheme.fastSpatialSpec()),
            verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md),
        ) {
            if (isFolded) {
                shown?.let { NoteLine(it) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm),
                ) {
                    FoldedFaces(choice, onUnfold)
                    button(Modifier.weight(1f))
                }
            } else {
                if (holdsFaces) WhoSeesIt(choice, actions, onPhotoAnswer, nameOnly)
                shown?.let { NoteLine(it) }
                button(Modifier)
            }
        }
    }
}

@Composable
private fun voiceNote(
    choice: SharingChoiceState,
    words: SaveWords,
    nameOnly: Boolean,
): KeepNote? =
    voiceSeenBy(choice, words, nameOnly)?.let { KeepNote(stringResource(R.string.sharing_voice_not_seen, it), isProblem = false) }

@Composable
private fun NoteLine(note: KeepNote) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = note.text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (note.isProblem) FontWeight.Bold else null,
        color = if (note.isProblem) colors.error else colors.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The faces, the photo question when someone else can see the moment, and what they will never see. */
@Composable
internal fun WhoSeesIt(
    choice: SharingChoiceState,
    actions: FaceActions,
    onPhotoAnswer: (Boolean) -> Unit,
    nameOnly: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val words = choice.words()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm)) {
        Text(
            text = stringResource(R.string.richer_who_can_see).uppercase(LocalConfiguration.current.locales[0]),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        FacesRow(choice, actions)
        if (choice.asksPhoto) PhotoQuestion(choice.photo, enabled = !choice.isHeld && !choice.isUnchecked, onAnswer = onPhotoAnswer)
        if (choice.pick.level == MomentAudience.PUBLIC) {
            Text(
                text = stringResource(R.string.sharing_anyone_with_link),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // A voice nobody would hear is what stops the button then, and says it itself.
        if (!choice.pick.isMe && !(choice.hasVoice && choice.showsNothing)) {
            Text(
                text = voiceNote(choice, words, nameOnly)?.text ?: stringResource(R.string.sharing_always_private),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** "The photo too?": two answers with none given the first time, a switch after; always the two when [asksEachTime]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PhotoQuestion(
    answer: PhotoAnswer,
    enabled: Boolean,
    onAnswer: (Boolean) -> Unit,
    asksEachTime: Boolean = false,
) {
    val question = stringResource(R.string.sharing_photo_too)
    val label: @Composable (Modifier) -> Unit = { at ->
        Text(text = question, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = at)
    }
    when {
        answer.isLoading ->
            Row(Modifier.fillMaxWidth().heightIn(min = MIN_TARGET), verticalAlignment = Alignment.CenterVertically) {
                label(Modifier.weight(1f))
                LoadingIndicator(Modifier.size(MIN_TARGET))
            }
        answer.mustPick || asksEachTime ->
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                label(Modifier.padding(end = PebblesTheme.spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm)) {
                    listOf(true to R.string.sharing_photo_yes, false to R.string.sharing_photo_no).forEach { (share, name) ->
                        val isPicked = answer.value == share
                        FilterChip(
                            selected = isPicked,
                            onClick = { onAnswer(share) },
                            enabled = enabled,
                            label = { Text(stringResource(name)) },
                            leadingIcon =
                                if (isPicked) {
                                    { PbblsGlyphImage(PbblsGlyph.CHECKMARK, contentDescription = null, size = PbblsGlyphSize.INLINE) }
                                } else {
                                    null
                                },
                        )
                    }
                }
            }
        else ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = MIN_TARGET)
                        .toggleable(answer.value == true, enabled = enabled, role = Role.Switch, onValueChange = onAnswer),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                label(Modifier.weight(1f))
                Switch(checked = answer.value == true, onCheckedChange = null, enabled = enabled)
            }
    }
}

/** Who sees it, small enough to sit beside the button over the keyboard. */
@Composable
private fun FoldedFaces(
    choice: SharingChoiceState,
    onUnfold: () -> Unit,
) {
    val connections = choice.connections.orEmpty()
    val resources = LocalResources.current
    val level = if (choice.pick.isMe) MomentAudience.SECRET else choice.pick.level
    val (shown, more) = foldedFaces(choice.pick)
    val who =
        if (level == MomentAudience.PEOPLE) {
            stackLabel(shown.map { Face.Person(it, on = true).label(resources, connections) }, more)
        } else {
            stringResource(level.labelRes)
        }
    val name = stringResource(R.string.sharing_unfold_a11y, who)
    OutlinedCard(
        onClick = onUnfold,
        shape = CircleShape,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = name },
    ) {
        Row(
            modifier =
                Modifier
                    .widthIn(min = FOLDED_MIN_WIDTH)
                    .heightIn(min = FOLDED_HEIGHT)
                    .padding(horizontal = PebblesTheme.spacing.md)
                    .clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm, Alignment.CenterHorizontally),
        ) {
            Box {
                if (level == MomentAudience.PEOPLE) {
                    FaceStack(shown, more, connections, FOLDED_FACE)
                } else {
                    LevelFace(level, if (level == MomentAudience.SECRET) FaceTone.OPEN else FaceTone.LIT, FOLDED_FACE)
                }
            }
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(CHEVRON).rotate(CHEVRON_DOWN))
        }
    }
}
