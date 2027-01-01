package app.pbbls.android.features.path.sharing

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.designsystem.ListGroup
import app.pbbls.android.core.designsystem.ListGroupItemScope
import app.pbbls.android.core.designsystem.ListGroupSwitchItem
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing

private val CHEVRON = 16.dp

/** The choice's name. `private` and `secret` never appear in the interface. */
@get:StringRes
internal val MomentAudience.labelRes: Int
    get() =
        when (this) {
            MomentAudience.SECRET -> R.string.sharing_only_you
            MomentAudience.PEOPLE -> R.string.sharing_some_people
            MomentAudience.CONNECTIONS -> R.string.sharing_my_connections
            MomentAudience.PUBLIC -> R.string.sharing_face_public
        }

internal val MomentAudience.glyph: PbblsGlyph
    get() =
        when (this) {
            MomentAudience.SECRET -> PbblsGlyph.LOCK
            MomentAudience.PEOPLE -> PbblsGlyph.PERSON
            MomentAudience.CONNECTIONS -> PbblsGlyph.PEOPLE
            MomentAudience.PUBLIC -> PbblsGlyph.GLOBE
        }

/** Who can see the moment, as the opened page's row says it. */
@Immutable
internal data class SharingLine(
    /** "Only you", "Léa and Tom", "My connections"… */
    val label: String,
    /** Null when nobody can say who sees it: [label] says so, and the tap reads the moment. */
    val level: MomentAudience?,
    /** The moment is shared and its photo is not. */
    val photoStaysPrivate: Boolean = false,
    /** Opens the sharing sheet; null while the page cannot (a seed, the print). */
    val onTap: (() -> Unit)? = null,
    /** What the tap does, in words, when it does not open the sheet. */
    val check: String? = null,
    val isChecking: Boolean = false,
)

/** "Only you", "Léa and Tom", "My connections"… Whoever has no known name is counted, never left out. */
@Composable
internal fun sharingSummary(
    sharing: MomentSharing,
    connections: List<Connection>,
): String = sharing.summary(LocalResources.current, connections)

internal fun MomentSharing.summary(
    resources: Resources,
    connections: List<Connection>,
): String {
    val label = resources.getString(level.labelRes)
    if (level != MomentAudience.PEOPLE) return label
    val someone = resources.getString(R.string.connections_unnamed_peer)
    val names = faceNames(connections.map { it.connectionId }.filter { it in connectionIds }, connections, someone)
    val count = connectionIds.size
    return when {
        names.isEmpty() -> if (count == 1) someone else "$label ($count)"
        names.size == count && count <= 2 ->
            if (count == 1) names[0] else resources.getString(R.string.sharing_two_people, names[0], names[1])
        names.size == 1 -> stackLabel(names, more = count - 1)
        else -> resources.getString(R.string.sharing_many_people, names[0], names[1], count - 2)
    }
}

/** One choice of a list: its icon, its name, what it holds, a tick when chosen. TalkBack reads a radio button. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ListGroupItemScope.SharingChoiceItem(
    title: String,
    glyph: PbblsGlyph,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    detail: String? = null,
    /** The row opens a list of its own. */
    opens: Boolean = false,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = colors,
        enabled = enabled,
        modifier =
            Modifier.semantics {
                role = Role.RadioButton
                selected = isSelected
            },
        leadingContent = { PbblsGlyphImage(glyph = glyph, size = PbblsGlyphSize.ROW, contentDescription = null) },
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = {
            when {
                isSelected ->
                    PbblsGlyphImage(
                        glyph = PbblsGlyph.CHECKMARK_DOT,
                        size = PbblsGlyphSize.ROW,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                opens -> SharingChevron()
            }
        },
    ) {
        Text(title)
    }
}

@Composable
internal fun SharingChevron(modifier: Modifier = Modifier) {
    Icon(painter = painterResource(R.drawable.ic_chevron_right), contentDescription = null, modifier = modifier.size(CHEVRON))
}

/** "Share the photo too": two choices with none selected the first time, a switch after. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PhotoAnswerGroup(
    answer: PhotoAnswer,
    enabled: Boolean,
    onAnswer: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    header: String? = stringResource(R.string.create_photo_header),
) {
    if (answer.isLoading) {
        Box(modifier.fillMaxWidth(), Alignment.Center) { LoadingIndicator() }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm)) {
        if (answer.mustPick) {
            ListGroup(
                header = header,
                items =
                    listOf(
                        {
                            SharingChoiceItem(
                                title = stringResource(R.string.sharing_photo_share),
                                glyph = PbblsGlyph.CAMERA_FOCUS,
                                isSelected = answer.value == true,
                                enabled = enabled,
                                onClick = { onAnswer(true) },
                            )
                        },
                        {
                            SharingChoiceItem(
                                title = stringResource(R.string.sharing_photo_keep),
                                glyph = PbblsGlyph.LOCK,
                                isSelected = answer.value == false,
                                enabled = enabled,
                                onClick = { onAnswer(false) },
                            )
                        },
                    ),
            )
            SharingNote(stringResource(R.string.sharing_photo_first_time))
        } else {
            ListGroup(
                header = header,
                items =
                    listOf {
                        ListGroupSwitchItem(
                            headline = stringResource(R.string.sharing_photo_share),
                            checked = answer.value == true,
                            onCheckedChange = onAnswer,
                            enabled = enabled,
                        )
                    },
            )
        }
    }
}

/** A line under a list, inset to its text. */
@Composable
internal fun SharingNote(
    text: String,
    isError: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isError) colors.error else colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = PebblesTheme.spacing.lg),
    )
}
