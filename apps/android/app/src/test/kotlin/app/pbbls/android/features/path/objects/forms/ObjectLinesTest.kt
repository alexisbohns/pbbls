package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.ceil

/**
 * A text's box is held to the lines it really shows, on real `Text` (real type): a Latin text, whose lines are already as
 * tall as the font's, is untouched to the pixel at one, two and three lines and when it shrinks to its floor; a script the
 * hand has no glyphs for, whose face is taller, gives back what it grew by and no more.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectLinesTest {
    @get:Rule
    val compose = createComposeRule()

    private class Ask(
        val text: String,
        val width: Int,
        val maxLines: Int,
        val bounded: Boolean,
    )

    private class Seen(
        val height: Int,
        val lines: Int,
        val size: Float,
    )

    private var ask by mutableStateOf(Ask("x", 100, 1, true))
    private var laid: TextLayoutResult? = null

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                val now = ask
                val shown = remember { ShownLines() }
                Box(
                    Modifier
                        .testTag("frame")
                        .background(Color.White)
                        .padding(20.dp)
                        .width(now.width.dp + 40.dp),
                ) {
                    Box(Modifier.width(now.width.dp)) {
                        Text(
                            now.text,
                            modifier =
                                Modifier
                                    .testTag(
                                        "text",
                                    ).let { if (now.bounded) it.boundedLines(shown, LINE, ObjectType.HAND_ASCENT) else it },
                            style =
                                ObjectType.hand(SIZE.sp).merge(
                                    TextStyle(
                                        lineHeight = LINE.em,
                                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                                    ),
                                ),
                            maxLines = now.maxLines,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = objectAutoSize(SIZE.sp, MIN_SCALE),
                            color = Color.Black,
                            onTextLayout = {
                                shown.result = it
                                laid = it
                            },
                        )
                    }
                }
            }
        }
    }

    private fun seen(
        text: String,
        width: Int,
        maxLines: Int,
        bounded: Boolean,
    ): Seen {
        ask = Ask(text, width, maxLines, bounded)
        compose.waitForIdle()
        val box = compose.onNodeWithTag("text").getBoundsInRoot()
        val l = requireNotNull(laid)
        return Seen(Math.round(box.bottom.value - box.top.value), l.lineCount, l.layoutInput.style.fontSize.value)
    }

    private fun assertUntouched(
        text: String,
        width: Int,
        maxLines: Int,
        lines: Int,
    ): Seen {
        val free = seen(text, width, maxLines, bounded = false)
        val held = seen(text, width, maxLines, bounded = true)
        assertEquals("$lines lines of '$text'", lines, held.lines)
        assertEquals("a Latin text keeps its box, to the pixel", free.height, held.height)
        return held
    }

    @Test
    fun `one line is untouched`() {
        show()
        assertUntouched("Sunday rehearsal", 380, 3, 1)
    }

    @Test
    fun `two lines are untouched`() {
        show()
        assertUntouched("We took the long way round the harbour and then", 190, 3, 2)
    }

    @Test
    fun `three lines are untouched, shrunk to the floor or not`() {
        show()
        val title = "We took the long way round the harbour and We took the long way round the harbour and We took the long way"
        for (width in listOf(150, 170, 190, 210)) {
            val held = assertUntouched(title, width, 3, 3)
            assertTrue("never under the floor (${held.size})", held.size >= SIZE * MIN_SCALE - 0.01f)
        }
        // And one that shrinks: more lines of text than the box would take at full size.
        val shrunk = assertUntouched(title, 170, 3, 3)
        assertTrue("it did shrink (${shrunk.size})", shrunk.size < SIZE)
    }

    @Test
    fun `a taller face gives back what it grew by, to the lines it shows`() {
        show()
        for (text in listOf("ซ้อมวันอาทิตย์", "جلسة يوم الأحد", "日曜日のリハーサル", "ဗမာစာ စမ်းသပ်ချက်")) {
            val free = seen(text, 380, 3, bounded = false)
            val held = seen(text, 380, 3, bounded = true)
            val line = ceil(LINE * held.size).toInt()
            assertEquals("$text: the box is its lines of the object's own line", held.lines * line, minOf(free.height, held.lines * line))
            assertTrue("$text: never taller than the free box (${held.height} of ${free.height})", held.height <= free.height)
            assertEquals("$text: at most its lines", minOf(free.height, held.lines * line), held.height)
        }
    }

    /** The pixels of ink in the text's frame (its box and 20 dp all round, nothing clips there). */
    private fun ink(): Int {
        val map = compose.onNodeWithTag("frame").captureToImage().toPixelMap()
        var count = 0
        for (y in 0 until map.height) for (x in 0 until map.width) if (map[x, y].red < 0.5f) count++
        return count
    }

    @Test
    fun `no glyph is cut - the ink is the same bounded or not, in every script`() {
        show()
        for (text in listOf("ซ้อมวันอาทิตย์", "جلسة يوم الأحد", "日曜日のリハーサル", "ဗမာစာ စမ်းသပ်ချက်", "ที่นี่ ผู้ใหญ่ ปู่ ฎ ฏ")) {
            seen(text, 380, 3, bounded = false)
            val free = ink()
            seen(text, 380, 3, bounded = true)
            val held = ink()
            assertTrue("$text has ink ($free)", free > 200)
            assertEquals("$text: nothing is cut", free, held)
        }
    }

    private companion object {
        const val SIZE = 20f
        const val LINE = 1.26f
        const val MIN_SCALE = 0.75f
    }
}
