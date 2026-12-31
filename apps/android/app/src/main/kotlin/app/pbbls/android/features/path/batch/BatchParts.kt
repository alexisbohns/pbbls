package app.pbbls.android.features.path.batch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.features.path.objects.forms.ObjectDates
import app.pbbls.android.features.path.sharing.LARGE_TEXT
import app.pbbls.android.features.path.spine.logic.DayDates
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

// What the pages of a batch share.

private const val TILE_RATIO = 6f / 5f
private const val FADED = 0.4f
private const val DISC_ALPHA = 0.9f
private val MARK_SIZE = 28.dp

/** The type of a batch: an object's dates in mono, the names in the hand. All follow the reader's text size. */
internal object BatchType {
    val time = ObjectType.mono(13.sp, weight = 400)
    val failed = ObjectType.mono(13.sp, weight = 700)

    /** A name under its photo. */
    val name = ObjectType.hand(20.sp)

    /** The one being written. */
    val nameInput = ObjectType.hand(28.sp)
}

/** How a batch says when. The days and the times are the phone's own. */
internal object BatchWhen {
    fun time(
        at: OffsetDateTime,
        locale: Locale,
    ): String = ObjectDates.time(at.toInstant(), ZoneId.systemDefault(), locale)

    /** "Samedi 19 décembre", and the year when it is another one. */
    fun day(
        day: LocalDate,
        locale: Locale,
        today: LocalDate = LocalDate.now(),
    ): String =
        (if (day.year == today.year) DayDates.longDay(day, locale) else DayDates.longDayAndYear(day, locale))
            .replaceFirstChar { it.titlecase(locale) }

    /** "Sam. 19 déc. 2026 · 10:08": both, on the photo being named. */
    fun dayAndTime(
        at: OffsetDateTime,
        locale: Locale,
    ): String =
        "${ObjectDates.stampDate(at.toInstant(), ZoneId.systemDefault(), locale)} · ${time(at, locale)}"
            .replaceFirstChar { it.titlecase(locale) }
}

/** Three to a row, two in a large text. Twenty at most, so nothing is lazy. */
@Composable
internal fun BatchGrid(
    items: List<BatchItem>,
    modifier: Modifier = Modifier,
    tile: @Composable (BatchItem, Modifier) -> Unit,
) {
    val columns = if (LocalDensity.current.fontScale >= LARGE_TEXT) 2 else 3
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                row.forEach { tile(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** One photo of the batch, plain when it could not be read. Its caption speaks for it. */
@Composable
internal fun BatchTile(
    id: String,
    thumb: ByteArray?,
    modifier: Modifier = Modifier,
    isFaded: Boolean = false,
    status: BatchStatus? = null,
) {
    Box(modifier.fillMaxWidth().aspectRatio(TILE_RATIO)) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(if (isFaded) FADED else 1f)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            BatchPicture(thumb, key = "thumb-$id", Modifier.fillMaxSize())
        }
        BatchMark(status)
    }
}

/** A JPEG in hand, decoded off the main thread at the size it is shown. */
@Composable
internal fun BatchPicture(
    jpeg: ByteArray?,
    /** One per picture: bytes have no name of their own to be remembered under. */
    key: String,
    modifier: Modifier = Modifier,
    before: String? = null,
) {
    val context = LocalPlatformContext.current
    val request =
        remember(jpeg, key, context) {
            jpeg?.let {
                ImageRequest
                    .Builder(context)
                    .data(it)
                    .memoryCacheKey("batch-$key")
                    .placeholderMemoryCacheKey(before?.let { "batch-$before" })
                    .build()
            }
        } ?: return
    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

/** On its way, or kept. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BatchMark(status: BatchStatus?) {
    val colors = MaterialTheme.colorScheme
    val disc = Modifier.background(colors.surfaceContainerLowest.copy(alpha = DISC_ALPHA), CircleShape)
    Box(Modifier.fillMaxSize().padding(Spacing.sm)) {
        when (status) {
            BatchStatus.SENDING ->
                Box(disc.align(Alignment.Center), Alignment.Center) {
                    LoadingIndicator(Modifier.padding(Spacing.xs).size(MARK_SIZE), color = colors.onSurface)
                }
            BatchStatus.KEPT ->
                Box(disc.align(Alignment.BottomEnd).size(MARK_SIZE), Alignment.Center) {
                    PbblsGlyphImage(PbblsGlyph.CHECKMARK, contentDescription = null, size = PbblsGlyphSize.INLINE, tint = colors.onSurface)
                }
            else -> Unit
        }
    }
}

/** Who sees the moments of a batch: their owner alone. */
@Composable
internal fun BatchLockLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        PbblsGlyphImage(PbblsGlyph.LOCK, contentDescription = null, tint = colors.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
    }
}

/** What is under the page, and over the keyboard. */
@Composable
internal fun BatchBar(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .readableWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            content = content,
        )
    }
}

/** Said by TalkBack each time [text] changes, and never seen; nothing while it is null. */
@Composable
internal fun Announced(text: String?) {
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            text?.let { contentDescription = it }
        },
    )
}
