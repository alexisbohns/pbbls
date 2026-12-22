package app.pbbls.android.features.path.objects

import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.ui.render.stone.StoneBitmapCache
import app.pbbls.android.features.path.objects.forms.ObjectPeopleCompositions
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import java.util.Locale

/** The tag of the box an object is drawn in by [assertObjectStable]. */
internal const val OBJECT_HOST_TAG = "object-host"

/**
 * Review Focus 4 of the moment objects stack, shared by every model's UI test:
 * [model] drawing [snapshot] at [width] keeps the same size at font scale 2 and
 * in a right-to-left layout as at font scale 1 and left-to-right (an object is a
 * picture: it never reflows with the user's text size or reading direction), and
 * exactly one node carries [expectsLabel] in each of the three configurations.
 *
 * It calls `setContent` itself: the rule must be fresh (one call per test). The
 * three configurations are driven through state on one composition, so it also
 * proves the object survives the change without being rebuilt differently. No
 * signing cache is provided, so a photo draws its bed.
 *
 * [expectsLabel] is matched as the node's content description or its text. A model
 * that reads as a picture (`objectImage`) is then asserted to be one node with
 * nothing under it ([oneNode]); `classic`, whose host owns the reading
 * (`wearsCardShell`), passes `oneNode = false` and keeps the other checks.
 */
internal fun ComposeContentTestRule.assertObjectStable(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    expectsLabel: String,
    width: Dp = 300.dp,
    context: MomentObjectContext = MomentObjectContext(palette = null),
    oneNode: Boolean = true,
) {
    var fontScale by mutableFloatStateOf(1f)
    var direction by mutableStateOf(LayoutDirection.Ltr)
    setContent {
        val base = LocalDensity.current
        PebblesTestHarness {
            CompositionLocalProvider(
                LocalSnapURLCache provides null,
                LocalDensity provides Density(base.density, fontScale),
                LocalLayoutDirection provides direction,
            ) {
                PebblesTheme {
                    Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                        model.Draw(snapshot, width, context, Modifier)
                    }
                }
            }
        }
    }

    val labelled = hasContentDescription(expectsLabel) or hasText(expectsLabel)

    fun check(name: String): DpRect {
        waitForIdle()
        onAllNodes(labelled).assertCountEquals(1)
        if (oneNode) {
            val host = onNodeWithTag(OBJECT_HOST_TAG)
            host.onChildren().assertCountEquals(1)
            host.onChild().onChildren().assertCountEquals(0)
        }
        val bounds = onNodeWithTag(OBJECT_HOST_TAG).getBoundsInRoot()
        assertEquals("$name: the object is the width it was given", width, bounds.right - bounds.left)
        return bounds
    }

    val reference = check("font scale 1, ltr")
    fontScale = 2f
    val large = check("font scale 2")
    direction = LayoutDirection.Rtl
    val rtl = check("font scale 2, rtl")
    fontScale = 1f
    val rtlSmall = check("font scale 1, rtl")

    for ((name, bounds) in listOf("font scale 2" to large, "font scale 2, rtl" to rtl, "font scale 1, rtl" to rtlSmall)) {
        assertEquals("$name: same height", reference.bottom - reference.top, bounds.bottom - bounds.top)
        assertEquals("$name: same top", reference.top, bounds.top)
    }
}

/** A title and the names of three people, in a script the object's hand and caps have no glyphs for (Latin first, as the control). */
internal class ScriptCase(
    val name: String,
    val title: String,
    val people: List<String>,
)

internal val SCRIPT_CASES: List<ScriptCase> =
    listOf(
        ScriptCase("latin", "Sunday rehearsal", listOf("Mara", "Elio", "Nadia")),
        ScriptCase("arabic", "جلسة يوم الأحد", listOf("مريم", "إلياس", "نادية")),
        ScriptCase("hebrew", "חזרה של יום ראשון", listOf("מרים", "אליהו", "נעמי")),
        ScriptCase("japanese", "日曜日のリハーサル", listOf("まり", "えりお", "なでぃあ")),
        ScriptCase("thai", "ซ้อมวันอาทิตย์", listOf("มารีย์", "เอลีโอ", "นาเดีย")),
    )

/**
 * [base] drawn by [model] with each of [SCRIPT_CASES]'s title and names in turn, in one composition (a rule takes one
 * `setContent`), as the captured pixels. Souls come from the snapshot (the context has none of its own).
 */
internal fun ComposeContentTestRule.renderScripts(
    model: MomentObject,
    base: MomentObjectSnapshot,
    width: Dp = 300.dp,
): List<PixelMap> {
    var current by mutableStateOf(base)
    setContent {
        PebblesTestHarness {
            CompositionLocalProvider(LocalSnapURLCache provides null) {
                PebblesTheme {
                    Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                        model.Draw(current, width, ObjectFixtures.context(current).copy(soulsById = emptyMap()), Modifier)
                    }
                }
            }
        }
    }
    return SCRIPT_CASES.map { case ->
        current =
            base.copy(name = case.title, souls = base.souls.mapIndexed { i, soul -> soul.copy(name = case.people[i % case.people.size]) })
        waitForIdle()
        onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
    }
}

/** The locales the dates are drawn in beyond English: digits and month names in a script the system monospace has no glyphs for. */
internal val DATE_LOCALES: List<String> = listOf("en-US", "ar-EG", "my-MM")

/**
 * [snapshot] drawn by [model] once per tag of [DATE_LOCALES], in one composition (a rule takes one `setContent`), as the
 * captured pixels: the first is the English control. Only the configuration's locale changes, so the strings stay English
 * and what moves is what the dates print: their digits, their month names and the face they fall to.
 */
internal fun ComposeContentTestRule.renderLocales(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    width: Dp = 300.dp,
): List<PixelMap> {
    var tag by mutableStateOf(DATE_LOCALES.first())
    setContent {
        val base = LocalConfiguration.current
        val configuration =
            remember(base, tag) { Configuration(base).apply { setLocales(LocaleList(Locale.forLanguageTag(tag))) } }
        PebblesTestHarness {
            CompositionLocalProvider(LocalSnapURLCache provides null, LocalConfiguration provides configuration) {
                PebblesTheme {
                    Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                        // A fresh composition for each locale: nothing the last one laid out (a text's layout, a remembered size) is reused.
                        key(tag) { model.Draw(snapshot, width, ObjectFixtures.context(snapshot), Modifier) }
                    }
                }
            }
        }
    }
    return DATE_LOCALES.map {
        tag = it
        waitForIdle()
        onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
    }
}

/**
 * How many times the people line composed, beyond its first, while [model] drew [snapshot] through a landing of [frames]
 * frames (the mark's `markLanding` from 0 to 1, one recomposition each). The line reads the souls, never the landing: 0.
 * It calls `setContent` itself: the rule must be fresh.
 */
internal fun ComposeContentTestRule.extraPeopleCompositions(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    width: Dp = 300.dp,
    frames: Int = 20,
): Int {
    var landing by mutableFloatStateOf(0f)
    setContent {
        PebblesTestHarness {
            CompositionLocalProvider(LocalSnapURLCache provides null) {
                PebblesTheme {
                    Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                        model.Draw(snapshot, width, ObjectFixtures.context(snapshot, markLanding = landing), Modifier)
                    }
                }
            }
        }
    }
    waitForIdle()
    val first = ObjectPeopleCompositions.count
    check(first > 0) { "the people line never composed: the snapshot has nobody to name" }
    for (frame in 1..frames) {
        landing = frame / frames.toFloat()
        waitForIdle()
    }
    return ObjectPeopleCompositions.count - first
}

/** The rows, in object units (a hundredth of the width), where [across] holds a pixel that [ink] calls text: one range per line. */
internal fun PixelMap.textBands(
    rows: ClosedFloatingPointRange<Float>,
    across: ClosedFloatingPointRange<Float>,
    ink: (Color) -> Boolean = { (it.red + it.green + it.blue) / 3f < 0.5f },
): List<ClosedFloatingPointRange<Float>> {
    val unit = width / 100f
    val bands = ArrayList<ClosedFloatingPointRange<Float>>()
    var start = -1
    val to = minOf((rows.endInclusive * unit).toInt(), height)
    for (y in (rows.start * unit).toInt()..to) {
        val hit =
            y < to &&
                (((across.start * unit).toInt()) until ((across.endInclusive * unit).toInt().coerceAtMost(width))).any { ink(this[it, y]) }
        if (hit && start < 0) start = y
        if (!hit && start >= 0) {
            bands += (start / unit)..(y / unit)
            start = -1
        }
    }
    return bands
}

/** [snapshot] drawn by [model] at [width] with the lab's context for it, as the captured pixels. */
internal fun ComposeContentTestRule.renderOne(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    width: Dp = 300.dp,
): PixelMap {
    setContent {
        PebblesTestHarness {
            CompositionLocalProvider(LocalSnapURLCache provides null) {
                PebblesTheme {
                    Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                        model.Draw(snapshot, width, ObjectFixtures.context(snapshot), Modifier)
                    }
                }
            }
        }
    }
    waitForIdle()
    return onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
}

/**
 * The lit stone is painted off the main thread (`LitStone` rasterises on `Dispatchers.Default` and swaps the picture
 * in), and a compose test's idle does not wait for it: a capture can show the flat placeholder on one side and the
 * lit stone on the other. Clear the cache before the object is drawn, then [awaitLitStone] before any capture that
 * compares stone pixels.
 */
internal fun clearLitStones() = StoneBitmapCache.clear()

/** Waits, on the real condition (a painted stone is in the cache), then lets the frame that swaps it in settle. */
internal fun ComposeContentTestRule.awaitLitStone(timeoutMillis: Long = 10_000L) {
    waitUntil(timeoutMillis) { paintedStones() > 0 }
    waitForIdle()
}

/** How many stones are painted: the cache has no accessor, and the tests are its only readers. */
private fun paintedStones(): Int {
    val field = StoneBitmapCache::class.java.getDeclaredField("lru").apply { isAccessible = true }
    return (field.get(null) as android.util.LruCache<*, *>).size()
}
