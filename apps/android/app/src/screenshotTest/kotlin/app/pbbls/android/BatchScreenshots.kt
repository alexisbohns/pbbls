package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.batch.BatchActions
import app.pbbls.android.features.path.batch.BatchContent
import app.pbbls.android.features.path.batch.BatchItem
import app.pbbls.android.features.path.batch.BatchNaming
import app.pbbls.android.features.path.batch.BatchPhase
import app.pbbls.android.features.path.batch.BatchQuestion
import app.pbbls.android.features.path.batch.BatchStatus
import app.pbbls.android.features.path.batch.BatchTexts
import app.pbbls.android.features.path.batch.BatchUiState
import app.pbbls.android.features.path.flow.steps.MomentField
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.android.tools.screenshot.PreviewTest
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Previews for several photos at once (F6, #1915), on the canvas's own boards: L2, L3, L3k and L4, and what leaving asks.
 * Fixed dates, in the renderer's own zone.
 *
 * Render-to-view, not a regression gate — see `apps/android/CLAUDE.md`.
 */
private fun at(date: String): OffsetDateTime = LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).toOffsetDateTime()

private val taken =
    listOf("2026-12-19T10:08", "2026-12-19T12:41", "2026-12-19T17:26", "2026-12-20T09:15", "2026-12-20T14:02", "2026-12-20T18:55")
private val skies = listOf(0xFFE9C9A6, 0xFF9CB8CC, 0xFFD9A08B, 0xFFBFD0B8, 0xFFE6DDBE, 0xFF7C86A6).map { it.toInt() }

/** A stand-in photo: a sky, and a hill that moves from one to the next. */
private fun picture(place: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(480, 400, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, 400f, skies[place], 0xFFF1E9DD.toInt(), Shader.TileMode.CLAMP)
    Canvas(bitmap).run {
        drawRect(0f, 0f, 480f, 400f, paint)
        paint.shader = null
        paint.color = 0xFF5F6B5C.toInt()
        drawOval(-160f + place * 50f, 250f, 420f + place * 50f, 560f, paint)
    }
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

private val pictures by lazy { taken.indices.associate { "$it" to picture(it) } }

private fun items(status: (Int) -> BatchStatus = { BatchStatus.WAITING }) =
    taken.mapIndexed { place, date ->
        BatchItem(
            snapId = "$place",
            uri = Uri.EMPTY,
            happenedAt = at(date),
            fromPhoto = place != 5,
            status = status(place),
            momentId = "m-$place".takeIf { status(place) == BatchStatus.KEPT },
        )
    }

private val board = BatchUiState(items = items(), isRead = true, thumbs = pictures)
private val allKept = board.copy(items = items { BatchStatus.KEPT })
private val naming =
    allKept.copy(
        phase = BatchPhase.NAMING,
        naming = BatchNaming(taken.indices.map { "$it" }, at = 0),
        draft = BatchTexts(name = "Lac gelé avec Tom"),
        picture = pictures["0"],
    )
private val summary =
    board.copy(
        phase = BatchPhase.SUMMARY,
        items = items { if (it == 2) BatchStatus.FAILED else BatchStatus.KEPT },
        names = mapOf("0" to "Lac gelé avec Tom", "1" to "Ferry"),
    )

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun BatchPreview(
    uiState: BatchUiState,
    typing: MomentField? = null,
) = PebblesTheme {
    val decoded =
        AsyncImagePreviewHandler { request ->
            val jpeg = request.data as ByteArray
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).asImage()
        }
    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides decoded) {
        BatchContent(uiState, BatchActions(), isKeyboardUp = typing != null, initialField = typing)
    }
}

@Preview(name = "fr", locale = "fr", heightDp = 800)
@Preview(name = "fr_fs2", locale = "fr", fontScale = 2f, heightDp = 800)
@Preview(name = "fr_night", locale = "fr", uiMode = UI_MODE_NIGHT_YES, heightDp = 800)
private annotation class PreviewBatch

/** What the keyboard leaves of a phone. */
@Preview(name = "fr", locale = "fr", heightDp = 450)
@Preview(name = "fr_fs2", locale = "fr", fontScale = 2f, heightDp = 450)
@Preview(name = "fr_night", locale = "fr", uiMode = UI_MODE_NIGHT_YES, heightDp = 450)
private annotation class PreviewOverKeyboard

@PreviewTest
@PreviewBatch
@Composable
fun BatchBoardPreview() = BatchPreview(board.copy(left = 5))

@PreviewTest
@Preview(name = "fr", locale = "fr", heightDp = 800)
@Composable
fun BatchBoardReadingPreview() = BatchPreview(board.copy(isRead = false, thumbs = pictures - setOf("3", "4", "5")))

@PreviewTest
@PreviewBatch
@Composable
fun BatchKeepingPreview() =
    BatchPreview(
        board.copy(
            phase = BatchPhase.KEEPING,
            isSending = true,
            items =
                items {
                    when {
                        it < 2 -> BatchStatus.KEPT
                        it < 4 -> BatchStatus.SENDING
                        else -> BatchStatus.WAITING
                    }
                },
        ),
    )

@PreviewTest
@PreviewBatch
@Composable
fun BatchNamingPreview() = BatchPreview(naming)

@PreviewTest
@Preview(name = "fr", locale = "fr", heightDp = 800)
@Composable
fun BatchNamingEmptyPreview() = BatchPreview(naming.copy(naming = naming.naming?.copy(at = 5), draft = BatchTexts(), picture = null))

@PreviewTest
@PreviewOverKeyboard
@Composable
fun BatchTypingNamePreview() = BatchPreview(naming, typing = MomentField.NAME)

@PreviewTest
@PreviewOverKeyboard
@Composable
fun BatchTypingWordsPreview() =
    BatchPreview(
        naming.copy(draft = BatchTexts("Lac gelé avec Tom", "On a marché jusqu’à l’île. La glace chantait sous nos pieds.")),
        typing = MomentField.WORDS,
    )

@PreviewTest
@PreviewBatch
@Composable
fun BatchSummaryPreview() = BatchPreview(summary)

@PreviewTest
@Preview(name = "fr", locale = "fr", heightDp = 800)
@Composable
fun BatchSummaryRetryingPreview() =
    BatchPreview(
        summary.copy(
            items = items { if (it == 2) BatchStatus.SENDING else BatchStatus.KEPT },
            isSending = true,
            isRetrying = true,
            unsaved = 2,
        ),
    )

@PreviewTest
@Preview(name = "fr", locale = "fr", heightDp = 800)
@Composable
fun BatchSummaryNothingKeptPreview() = BatchPreview(summary.copy(items = items { BatchStatus.FAILED }, names = emptyMap()))

@PreviewTest
@PreviewBatch
@Composable
fun BatchLeavePhotosPreview() = BatchPreview(board.copy(phase = BatchPhase.KEEPING, question = BatchQuestion.PHOTOS))

@PreviewTest
@Preview(name = "fr", locale = "fr", heightDp = 800)
@Composable
fun BatchLeaveTextsPreview() = BatchPreview(summary.copy(unsaved = 2, question = BatchQuestion.TEXTS))
