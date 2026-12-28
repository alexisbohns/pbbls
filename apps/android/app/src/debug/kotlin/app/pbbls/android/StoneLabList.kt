package app.pbbls.android

import android.util.Log
import android.view.Window
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.stones.StoneFamily
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesListSection
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.PebbleRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.util.UUID

private const val ROWS = 300

/** One way. */
private const val SECONDS = 10

/** The app's own pictures, and what was asked of them. */
private class CountedPictures(
    private val real: StonePicturing,
) : StonePicturing by real {
    var asks = 0
    val jobs = mutableSetOf<StonePictureJob>()

    override fun ask(
        job: StonePictureJob,
        away: () -> Float,
    ): Flow<StonePicture> {
        asks++
        jobs += job
        return real.ask(job, away)
    }
}

/**
 * The real rows of a person's or a collection's list, all composed at once as those screens do, with the app's own queue,
 * memory and device cache. It scrolls by itself to the end and back. The pebbles are new ones each time, so that every
 * stone is drawn, not read back.
 */
internal class StoneList(
    pictures: StonePicturing,
    private val density: Float,
    private val say: (String) -> Unit,
) {
    private val counted = CountedPictures(pictures)
    val pictures: StonePicturing get() = counted
    val state = ScrollState(0)
    val rows: List<Pair<PathMoment, List<String>>> = List(ROWS, ::row)

    /** The rows are there from the moment the run says so. */
    var isShown by mutableStateOf(false)
        private set

    /** Needs the clock of the screen's frames. */
    suspend fun run(window: Window): JSONObject {
        say("composing $ROWS rows")
        val composing = FrameTimes(window)
        composing.start()
        isShown = true
        while (state.maxValue == 0 || state.maxValue == Int.MAX_VALUE) withFrameNanos { }
        // The last frames are reported a little late.
        delay(REPORT_MS)
        composing.stop()

        say("scrolling")
        val times = FrameTimes(window)
        val gaps = mutableListOf<Double>()
        times.start()
        // Not an animation: those stop on a phone that has them off.
        state.scroll {
            for (way in listOf(1, -1)) {
                val speed = way * state.maxValue / SECONDS.toFloat()
                val start = withFrameNanos { it }
                var last = start
                while (if (way > 0) state.canScrollForward else state.canScrollBackward) {
                    val now = withFrameNanos { it }
                    gaps += (now - last) / 1e6
                    scrollBy(speed * (now - last) / 1e9f)
                    last = now
                }
            }
        }
        delay(REPORT_MS)
        times.stop()

        val held = counted.jobs.map(counted::peek)
        val own = held.filterIsInstance<StonePicture.Ready>().filter { it.exact }
        val bytes =
            own.sumOf {
                it.image
                    .asAndroidBitmap()
                    .allocationByteCount
                    .toLong()
            }
        val frame = times.frames.summary()
        Log.i(
            STONE_LAB_TAG,
            "list: frames worst ${frame.opt("worst")} ms, p95 ${frame.opt("p95")} ms; ${counted.jobs.size} pictures asked for; " +
                "$bytes bytes in memory (${own.size} pictures)",
        )
        return JSONObject()
            .put(
                "screenHz",
                window.decorView.display.refreshRate
                    .toDouble(),
            ).put("density", density.toDouble())
            .put("rows", ROWS)
            .put("composing", composing.frames.summary())
            .put("frame", frame)
            .put("framesOverTheLimit", times.frames.count { it > LONG_FRAME })
            .put("framesPastTheirDeadline", times.late)
            .put("framesNotReported", times.unseen)
            .put("betweenFrames", gaps.summary())
            .put("asks", counted.asks)
            .put("picturesAskedFor", counted.jobs.size)
            .put("picturesFailed", held.count { it == StonePicture.Failed })
            .put("picturesInMemory", own.size)
            .put("bytesInMemory", bytes)
            .apply { if (own.isEmpty()) put(StoneLab.FAILED, "no stone was drawn") }
    }

    private companion object {
        const val REPORT_MS = 300L

        /** Every valence with every family and glyph in turn, one stone in three with a second emotion, one in eight bare. */
        fun row(index: Int): Pair<PathMoment, List<String>> {
            val families = StoneFamily.entries.map { it.slug }
            val glyphs = SpineFixtureWeek.glyphs.values.toList()
            val valence = Valence.entries[index % Valence.entries.size]
            val glyph = glyphs[index / 2 % glyphs.size].takeUnless { index % 8 == 7 }
            val main = families[index % families.size]
            val second = families[(index + 3) % families.size].takeIf { index % 3 == 0 }
            val at =
                SpineFixtureWeek.today
                    .minusDays(index.toLong())
                    .atTime(10, 0)
                    .atZone(SpineFixtureWeek.zone)
                    .toOffsetDateTime()
            val pebble =
                PathPebble(
                    id = UUID.randomUUID().toString(),
                    intensity = valence.intensity,
                    positiveness = valence.positiveness,
                    glyph = glyph?.let { PebbleGlyph(it.id, it.name, it.strokes, it.viewBox, "domain") },
                )
            return PathMoment(id = "list-$index", name = "Moment $index", happenedAt = at, createdAt = at, pebble = pebble) to
                listOfNotNull(main, second)
        }
    }
}

/** As `SoulDetailScreen` lays its rows out. */
@Composable
internal fun StoneListRows(
    list: StoneList,
    modifier: Modifier = Modifier,
) {
    if (!list.isShown) return
    CompositionLocalProvider(LocalStonePictures provides list.pictures) {
        Column(
            modifier
                .fillMaxSize()
                .verticalScroll(list.state)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            PebblesListSection(
                rows =
                    list.rows.map { (moment, families) ->
                        { PebbleRow(moment = moment, families = families, onTap = {}, onDelete = {}, hapticsOn = false) }
                    },
            )
        }
    }
}
