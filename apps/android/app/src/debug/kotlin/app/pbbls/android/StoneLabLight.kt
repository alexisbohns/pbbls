package app.pbbls.android

import android.content.Context
import android.graphics.Bitmap
import android.os.PowerManager
import android.util.Log
import android.view.Window
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.stones.GoldenStones
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.data.stones.LightSession
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.data.stones.StoneTilt
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.stones.OpenedStone
import app.pbbls.android.core.ui.stones.stoneJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The success step's stone, the largest there is. */
private val SIDE = 240.dp
private const val SECONDS_EACH = 4

/** One turn of the lean around the stone. */
private const val TURN_NANOS = 3e9

/** The plan's limit for a frame of the screen, milliseconds. */
private const val SHORT_FRAME = 16.6

/** Long enough for a stone whose programs are built from nothing on a slow phone. */
private const val PATIENCE_MS = 30_000L

/** The app's own pictures, whose lights are timed. */
private class TimedLights(
    private val real: StonePicturing,
) : StonePicturing by real {
    val opens = mutableListOf<Double>()
    val draws = mutableListOf<Double>()
    val drawnOnce = MutableStateFlow(false)

    override suspend fun openLight(job: StonePictureJob): LightSession? {
        val start = System.nanoTime()
        val session = real.openLight(job) ?: return null
        opens += (System.nanoTime() - start) / 1e6
        return object : LightSession by session {
            override suspend fun draw(lean: Pair<Float, Float>): ImageBitmap {
                val before = System.nanoTime()
                return session.draw(lean).also {
                    draws += (System.nanoTime() - before) / 1e6
                    drawnOnce.value = true
                }
            }
        }
    }

    fun startAgain() {
        opens.clear()
        draws.clear()
        drawnOnce.value = false
    }
}

/** A golden stone but for its pebble, as the app describes it. */
internal class LeaningSubject(
    val material: StoneMaterial,
    input: GoldenStones.Input,
) {
    val valence = Valence.entries.first { it.positiveness == input.positiveness && it.intensity == input.intensity }
    val families = input.families

    /** A new one each time, so that its picture is drawn, not read back: those on the device are compressed. */
    val pebbleId = UUID.randomUUID().toString()
    val glyph =
        input.sign?.let { sign ->
            PebbleGlyph(sign, null, GoldenStones.drawings.getValue(sign).map { GlyphStroke(it.d, it.width) }, "0 0 200 200", "domain")
        }
    val width = StoneGeometry.widthFor(valence.sizeGroup, SIDE)
}

/**
 * The light of each matter at the success step's size, on the app's own composable, queue and studio. The lean is a script:
 * it goes round the stone, never still.
 */
internal class StoneLeaning(
    context: Context,
    pictures: StonePicturing,
    private val density: Float,
    private val say: (String) -> Unit,
) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val timed = TimedLights(pictures)
    val pictures: StonePicturing get() = timed

    /** The stone on screen. */
    var shown by mutableStateOf<LeaningSubject?>(null)
        private set

    private val isLeaning = MutableStateFlow(false)

    val tilt =
        StoneTilt {
            flow {
                isLeaning.first { it }
                val start = withFrameNanos { it }
                while (true) {
                    val turn = (withFrameNanos { it } - start) / TURN_NANOS * 2 * PI
                    emit(cos(turn).toFloat() to sin(turn).toFloat())
                }
            }
        }

    /** Needs the clock of the screen's frames. */
    suspend fun run(
        window: Window,
        options: StoneLabOptions,
    ): JSONObject {
        val report =
            JSONObject()
                .put("density", density.toDouble())
                .put("batterySaver", power.isPowerSaveMode)
                .put("thermalBefore", power.currentThermalStatus)
        val matters =
            if (options.seconds > 0) StoneMaterial.entries.filter { it.id == options.first } else StoneMaterial.entries
        require(matters.isNotEmpty()) { "no matter is called ${options.first}" }
        val seconds = options.seconds.takeIf { it > 0 } ?: SECONDS_EACH
        val each = JSONObject()
        val dark = mutableListOf<String>()
        try {
            for (material in matters) {
                say("light on ${material.id}")
                val found = lean(window, material, seconds)
                each.put(material.id, found)
                if (found.isNull("firstFrame")) dark += material.id
                Log.i(STONE_LAB_TAG, "light ${material.id}: $found")
            }
        } finally {
            shown = null
        }
        // There is no display yet when a run starts with its screen.
        report.put(
            "screenHz",
            window.decorView.display.refreshRate
                .toDouble(),
        )
        report.put("matters", each).put("thermalAfter", power.currentThermalStatus)
        Log.i(STONE_LAB_TAG, "light: thermal status ${report["thermalBefore"]} before, ${report["thermalAfter"]} after")
        if (dark.isNotEmpty()) {
            report.put(
                StoneLab.FAILED,
                "no light on ${dark.joinToString()}: battery saver, animations off, or see tag stones",
            )
        }
        return report
    }

    private suspend fun lean(
        window: Window,
        material: StoneMaterial,
        seconds: Int,
    ): JSONObject {
        val golden =
            GoldenStones.stones.first {
                it.expect.material == material.id &&
                    it.input.sign != null &&
                    it.input.sign !in DENSE_DRAWINGS
            }
        val subject = LeaningSubject(material, golden.input)
        val job = with(subject) { stoneJob(valence, pebbleId, families, glyph, width, Density(density), night = false) }
        timed.warm(job, PATIENCE_MS)
        val still = (timed.peek(job) as? StonePicture.Ready)?.takeIf { it.exact }?.image?.asAndroidBitmap()
        timed.startAgain()
        isLeaning.value = false
        shown = subject
        repeat(SETTLE_FRAMES) { withFrameNanos { } }

        val frames = FrameTimes(window)
        val start = System.nanoTime()
        isLeaning.value = true
        val isLit = withTimeoutOrNull(PATIENCE_MS) { timed.drawnOnce.first { it } } == true
        val first = (System.nanoTime() - start) / 1e6
        frames.start()
        delay(seconds * 1000L)
        frames.stop()
        shown = null
        val draws = timed.draws.toList()
        val short = frames.frames.count { it < SHORT_FRAME }
        return JSONObject()
            .put("firstFrame", if (isLit) rounded(first) else JSONObject.NULL)
            .put("open", timed.opens.summary())
            .put("draw", draws.summary())
            .put("frame", frames.frames.summary())
            .put("shareUnder16.6ms", rounded(short * 100.0 / frames.frames.size.coerceAtLeast(1)))
            .put("framesNotReported", frames.unseen)
            .put("atRest", if (still == null) "no picture" else atRest(job, still))
    }

    /** How far a light that does not lean is from the picture it takes the place of: the handover must not be seen. */
    private suspend fun atRest(
        job: StonePictureJob,
        still: Bitmap,
    ): JSONObject {
        val session = timed.openLight(job) ?: return JSONObject().put("light", "none")
        try {
            val lit = session.draw(0f to 0f).asAndroidBitmap()
            if (lit.width != still.width || lit.height != still.height) return JSONObject().put("size", "${lit.width} for ${still.width}")
            val a = still.bytes()
            val b = lit.copy(Bitmap.Config.ARGB_8888, false).bytes()
            val apart = a.indices.map { abs((a[it].toInt() and 0xFF) - (b[it].toInt() and 0xFF)) }
            return JSONObject()
                .put("side", lit.width)
                .put("worstLevel", apart.max())
                .put("shareOfOthers", rounded(apart.count { it > 0 } * 100.0 / apart.size))
                .put("shareBeyondOneLevel", rounded(apart.count { it > 1 } * 100.0 / apart.size))
        } finally {
            session.close()
        }
    }

    /** As they are kept, premultiplied: a faint pixel must not count for more than it shows. */
    private fun Bitmap.bytes() = ByteArray(byteCount).also { copyPixelsToBuffer(ByteBuffer.wrap(it)) }

    private companion object {
        /** The stone is placed, and its picture drawn, before its light is timed. */
        const val SETTLE_FRAMES = 5
    }
}

@Composable
internal fun LeaningStone(
    leaning: StoneLeaning,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalStonePictures provides leaning.pictures) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            leaning.shown?.let {
                key(it) { OpenedStone(it.valence, it.pebbleId, it.families, it.glyph, it.width, tilt = leaning.tilt) }
            }
        }
    }
}
