package app.pbbls.android

import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.common.stones.EngineStone
import app.pbbls.android.core.common.stones.GoldenStones
import app.pbbls.android.core.common.stones.stoneFor
import app.pbbls.android.core.data.stones.StonePictureSize
import app.pbbls.android.core.data.stones.StoneRenderer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

private const val ROWS = 300
private val ROW = 72.dp
private const val SECONDS = 10

/** The limit of the plan, milliseconds. */
internal const val LONG_FRAME = 34.0

/** What the system says of each frame of [window], from the vsync it was meant for to the end of its drawing. */
internal class FrameTimes(
    private val window: Window,
) : Window.OnFrameMetricsAvailableListener {
    val frames = mutableListOf<Double>()
    var late = 0
    var unseen = 0

    override fun onFrameMetricsAvailable(
        window: Window,
        metrics: FrameMetrics,
        dropped: Int,
    ) {
        unseen += dropped
        val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
        frames += total / 1e6
        if (total > metrics.getMetric(FrameMetrics.DEADLINE)) late++
    }

    fun start() = window.addOnFrameMetricsAvailableListener(this, Handler(Looper.getMainLooper()))

    fun stop() = window.removeOnFrameMetricsAvailableListener(this)
}

/**
 * A long list that scrolls by itself, three times: while the programs are built and the stones drawn, while the stones
 * are drawn, and with every stone already there. The renderer lives on [thread], which must have one thread.
 */
internal class StoneScroll(
    private val lab: StoneLab,
    private val thread: CoroutineDispatcher,
    private val say: (String) -> Unit,
) {
    val list = LazyListState()
    val pictures = mutableStateMapOf<Int, ImageBitmap>()

    /** A new one asks every visible row for its stone again. 0: nothing is drawn. */
    var round by mutableIntStateOf(0)
        private set

    private var stones: List<EngineStone> = emptyList()
    private var renderer: StoneRenderer? = null
    private val draws = mutableListOf<Double>()
    private var failure: Throwable? = null

    /** The stone of a row, drawn in its turn. A row that has left the screen before its turn is not drawn. */
    suspend fun draw(row: Int) {
        if (row in pictures) return
        runCatchingCancellable {
            withContext(thread) {
                val stone = stones[row]
                val size = StonePictureSize(stone.px, LIST_SIZE, lab.density)
                var picture: ImageBitmap? = null
                draws += millis { picture = renderer?.draw(stone, size, night = false)?.asImageBitmap() }
                picture
            }
        }.onSuccess { picture -> if (picture != null) pictures[row] = picture }
            .onFailure { failure = it }
    }

    /** Needs the clock of the screen's frames. */
    suspend fun run(window: Window): JSONObject {
        val report = JSONObject()
        try {
            withContext(thread) {
                val inputs = GoldenStones.stones.map { it.input }.filter { it.sign !in DENSE_DRAWINGS }
                stones =
                    List(ROWS) { row ->
                        stoneFor(inputs[row % inputs.size].toStoneInputs(LIST_SIZE, UUID(row.toLong(), row.toLong()).toString()))
                    }
                renderer = StoneRenderer(lab::asset, NoPrograms)
                report.put("phone", lab.phone())
            }
            // Built from nothing, or found again by the driver in its own cache.
            report.put("programs", if (lab.isDriverCold) "built from nothing" else "driver warm, run clear first")
            report.put(
                "screenHz",
                window.decorView.display.refreshRate
                    .toDouble(),
            )
            for ((i, phase) in listOf("building and drawing", "drawing", "not drawing").withIndex()) {
                say(phase)
                round = 0
                if (i < 2) pictures.clear() else repeat(ROWS) { draw(it) }
                failure?.let { throw it }
                list.scrollToItem(0)
                if (i < 2) round = i + 1
                report.put(phase, scroll(window))
                failure?.let { throw it }
            }
        } finally {
            round = 0
            withContext(thread) {
                renderer?.close()
                renderer = null
            }
        }
        return report
    }

    private suspend fun scroll(window: Window): JSONObject {
        withContext(thread) { draws.clear() }
        val times = FrameTimes(window)
        val gaps = mutableListOf<Double>()
        // Not an animation: those stop on a phone that has them off.
        list.scroll {
            val speed = ROWS * ROW.value * lab.density / SECONDS
            val start = withFrameNanos { it }
            var last = start
            times.start()
            while (last - start < SECONDS * 1_000_000_000L) {
                val now = withFrameNanos { it }
                gaps += (now - last) / 1e6
                scrollBy(speed * (now - last) / 1e9f)
                last = now
            }
        }
        // The last frames are reported a little late.
        delay(300)
        times.stop()
        val drawn = withContext(thread) { draws.toList() }
        return JSONObject()
            .put("frame", times.frames.summary())
            .put("framesOverTheLimit", times.frames.count { it > LONG_FRAME })
            .put("framesPastTheirDeadline", times.late)
            .put("framesNotReported", times.unseen)
            .put("betweenFrames", gaps.summary())
            .put("draw", drawn.summary())
            .put("picturesPresent", pictures.size)
            .put("rows", ROWS)
            .put("lastRow", list.firstVisibleItemIndex)
    }
}

@Composable
internal fun StoneScrollList(
    scroll: StoneScroll,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxWidth(), state = scroll.list) {
        items(ROWS) { row ->
            val round = scroll.round
            LaunchedEffect(round) { if (round > 0) scroll.draw(row) }
            Row(
                Modifier.fillMaxWidth().height(ROW).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(LIST_SIZE.dp), contentAlignment = Alignment.Center) {
                    val picture = scroll.pictures[row]
                    if (picture == null) {
                        Box(Modifier.size((LIST_SIZE - 8).dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape))
                    } else {
                        Image(picture, contentDescription = null, Modifier.requiredSize((LIST_SIZE * 3 / 2).dp))
                    }
                }
                Column {
                    Text("Moment $row", style = MaterialTheme.typography.titleMedium)
                    Text("A line under it, as in a list", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
