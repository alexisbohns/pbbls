package app.pbbls.android.features.path.batch

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.data.SnapProcessor
import app.pbbls.android.features.path.AndroidComposerMedia
import app.pbbls.android.features.path.ReadPhoto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.util.TimeZone
import kotlin.coroutines.ContinuationInterceptor

/** Reading one photo of a batch, over real files: its date before its pixels, and what cannot be read. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BatchMediaTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val zone = TimeZone.getDefault()

    @After
    fun backHome() = TimeZone.setDefault(zone)

    private fun jpeg(vararg tags: Pair<String, String>): File {
        val file = folder.newFile()
        val image = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (tags.isNotEmpty()) {
            ExifInterface(file).run {
                tags.forEach { (tag, value) -> setAttribute(tag, value) }
                saveAttributes()
            }
        }
        return file
    }

    private fun read(uri: Uri): ReadPhoto =
        runBlocking {
            val here = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
            AndroidComposerMedia(context, SnapProcessor(io = here, default = here)).read(uri)
        }

    private fun read(file: File) = read(Uri.fromFile(file))

    @Test
    fun `a photo is read with its date and its two renditions`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        val photo = read(jpeg(ExifInterface.TAG_DATETIME_ORIGINAL to "2026:10:05 18:20:31"))

        assertEquals(OffsetDateTime.parse("2026-10-05T18:20:31+02:00"), photo.takenAt)
        val sent = BitmapFactory.decodeByteArray(photo.processed.original, 0, photo.processed.original.size)
        val thumb = BitmapFactory.decodeByteArray(photo.processed.thumb, 0, photo.processed.thumb.size)
        assertTrue("${sent.width}", sent.width <= 1600)
        assertTrue("${thumb.width}", thumb.width in 1..420)
    }

    /** As the web and iOS: a photo taken abroad keeps the hour its clock showed. */
    @Test
    fun `the hour is the camera's own, whatever offset it wrote`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        val photo =
            read(
                jpeg(
                    ExifInterface.TAG_DATETIME_ORIGINAL to "2026:10:05 18:20:31",
                    ExifInterface.TAG_OFFSET_TIME_ORIGINAL to "+09:00",
                ),
            )
        assertEquals(OffsetDateTime.parse("2026-10-05T18:20:31+02:00"), photo.takenAt)
    }

    @Test
    fun `across a clock change, each photo has the offset of its own day`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        val before = read(jpeg(ExifInterface.TAG_DATETIME_ORIGINAL to "2026:10:24 23:30:00")).takenAt
        val after = read(jpeg(ExifInterface.TAG_DATETIME_ORIGINAL to "2026:10:25 23:30:00")).takenAt
        assertEquals(OffsetDateTime.parse("2026-10-24T23:30:00+02:00"), before)
        assertEquals(OffsetDateTime.parse("2026-10-25T23:30:00+01:00"), after)
    }

    @Test
    fun `no date, an empty one or one that cannot be is no date at all`() {
        assertNull(read(jpeg()).takenAt)
        assertNull(read(jpeg(ExifInterface.TAG_DATETIME_ORIGINAL to "0000:00:00 00:00:00")).takenAt)
        assertNull(read(jpeg(ExifInterface.TAG_DATETIME_ORIGINAL to "2026:02:31 10:00:00")).takenAt)
    }

    /** When it was changed or scanned is not when it was taken. */
    @Test
    fun `only the date it was taken counts`() {
        assertNull(read(jpeg(ExifInterface.TAG_DATETIME to "2026:10:05 18:20:31")).takenAt)
        assertEquals(
            LocalDateTime.parse("2026-10-05T18:20:31"),
            read(jpeg(ExifInterface.TAG_DATETIME_ORIGINAL to "2026:10:05 18:20:31")).takenAt?.toLocalDateTime(),
        )
    }

    @Test
    fun `what is not a photo, and one that no longer answers, throw`() {
        val text = folder.newFile().apply { writeText("not a photo") }
        assertThrows(Exception::class.java) { read(text) }
        assertThrows(Exception::class.java) { read(File(folder.root, "gone.jpg")) }
        assertThrows(Exception::class.java) { read(Uri.parse("content://nobody/1")) }
    }
}
