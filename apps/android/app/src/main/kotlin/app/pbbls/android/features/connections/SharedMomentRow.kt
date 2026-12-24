package app.pbbls.android.features.connections

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.model.SharedPhoto
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.LitStone
import app.pbbls.android.core.ui.render.stone.rememberStonePressState
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val TILE_SIDE = 80.dp
private val STONE_WIDTH = 60.dp

/**
 * One moment a connection shares (ports iOS `SharedMomentRow`): its photo or a neutral stone, its name, date
 * and description, and Report. The description is shown whole: there is no other page to read it on.
 *
 * [ownerName] is the connection's name: a photo is credited only when someone else took it.
 */
@Composable
internal fun SharedMomentRow(
    moment: SharedMoment,
    ownerName: String?,
    onReport: () -> Unit,
    loadPhoto: suspend (SharedPhoto) -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    var failed by remember(moment.id) { mutableStateOf(emptySet<String>()) }
    val photos = moment.photos.filter { it.id !in failed }
    val figure: @Composable (SharedPhoto) -> Unit = { photo ->
        SharedPhotoFigure(photo, photo.credit(ownerName), loadPhoto, onFailed = { failed = failed + photo.id })
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md),
    ) {
        photos.firstOrNull()?.let { figure(it) } ?: NeutralStone(moment.id)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm)) {
            Words(moment)
            photos.drop(1).forEach { figure(it) }
        }
        RowMenu(name = moment.name, onReport = onReport)
    }
}

/** Silent: the stone's own label says the moment is not a pebble yet, which a reader must not learn. */
@Composable
private fun NeutralStone(momentId: String) {
    Box(modifier = Modifier.size(TILE_SIDE).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        LitStone(
            valence = Valence.NEUTRAL_MEDIUM,
            palette = null,
            glyph = null,
            seed = UuidHash.fnv1a(momentId),
            press = rememberStonePressState(),
            width = STONE_WIDTH,
        )
    }
}

@Composable
private fun Words(moment: SharedMoment) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val date =
        remember(moment.happenedAt, locale) {
            moment.happenedAt
                .atZoneSameInstant(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
        }
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.xs),
    ) {
        moment.name?.takeIf { it.isNotBlank() }?.let { Text(it, style = type.titleMedium, color = colors.onSurface) }
        Text(date, style = type.labelMedium, color = colors.onSurfaceVariant)
        if (moment.isSharedWithYou) {
            Text(stringResource(R.string.connection_detail_shared_with_you), style = type.labelMedium, color = colors.onSurfaceVariant)
        }
        moment.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = type.bodyMedium, color = colors.onSurface) }
    }
}

@Composable
private fun RowMenu(
    name: String?,
    onReport: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription =
                    name?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.connections_more_a11y, it) }
                        ?: stringResource(R.string.connection_detail_more_a11y),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.report_action)) },
                leadingIcon = {
                    PbblsGlyphImage(glyph = PbblsGlyph.CIRCLE_DOT_EXCLAMATION, size = PbblsGlyphSize.ROW, contentDescription = null)
                },
                onClick = {
                    open = false
                    onReport()
                },
            )
        }
    }
}

/** A shared photo as a square tile. While it loads it holds its place; one that cannot be opened calls [onFailed]. */
@Composable
private fun SharedPhotoFigure(
    photo: SharedPhoto,
    credit: String?,
    loadPhoto: suspend (SharedPhoto) -> ByteArray?,
    onFailed: () -> Unit,
) {
    var bytes by remember(photo.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(photo.id) {
        if (bytes == null) {
            bytes = loadPhoto(photo)
            if (bytes == null) onFailed()
        }
    }
    val description = stringResource(R.string.connection_detail_photo_a11y)

    Column(modifier = Modifier.width(TILE_SIDE), verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.xs)) {
        Box(
            modifier =
                Modifier
                    .size(TILE_SIDE)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .semantics {
                        contentDescription = description
                        role = Role.Image
                    },
        ) {
            bytes?.let { data ->
                val context = LocalContext.current
                // Decoded from memory and out of Coil's caches: nothing of someone else's photo outlives the page.
                val request =
                    remember(data) {
                        ImageRequest
                            .Builder(context)
                            .data(data)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .build()
                    }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { onFailed() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        credit?.let {
            Text(
                text = stringResource(R.string.connection_detail_photo_by, it),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
