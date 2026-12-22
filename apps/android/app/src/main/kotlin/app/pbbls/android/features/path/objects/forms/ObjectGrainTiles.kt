package app.pbbls.android.features.path.objects.forms

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A material's grain tiles (port of iOS `ObjectGrain`, after the boards' `--grain`, `--fibre` and `--kraft`): an
 * alpha-only tile at the designed scale (512 px drawn over ~171 dp, as iOS draws it at scale 3, so one noise cell is
 * about one pixel), drawn tiled in the kind's ink by [drawObjectGrain].
 *
 * - paper and plastic: a fine tooth only (per-pixel noise, softened once with its neighbours), so the sheet reads matte;
 * - fibre: the tooth, faint, under a few hundred hairline strands a few pixels long, nearly horizontal (laid paper);
 * - kraft: speckle and short hairs in every direction, darker (multiplied) and, on a second tile, lighter than the base.
 *
 * Every tile wraps: the tooth is periodic per pixel and each strand is drawn again across the edges it crosses.
 *
 * Cost, bounded: one fixed seed per kind, so the process holds at most five tiles (paper, fibre, kraft dark and light,
 * plastic), each 8-bit alpha only (512 × 512 = 256 KiB). [prewarm] makes, off the main thread, only the tiles the
 * models on screen draw; a composition that draws before they land makes its tile lazily through [tile], once, never
 * inside a draw lambda.
 *
 * The strands are drawn y-down where iOS's Core Graphics context is y-up: the same distribution, mirrored, and every
 * recipe is symmetric about the horizontal.
 */
object ObjectGrainTiles {
    private const val TAG = "objects"

    /** The tile's side in pixels. */
    const val TILE = 512

    /** Pixels per dp the tile was designed for (iOS draws it at 3×). */
    const val SCALE = 3f

    /** A tile's pass: the dark (ink) one every kind has, and the light hairs only kraft has. */
    enum class Pass { DARK, LIGHT }

    data class Key(
        val kind: ObjectGrain,
        val pass: Pass,
    )

    /** The five tiles: every kind's dark pass, and kraft's light one. */
    val tiles: List<Key> =
        ObjectGrain.entries.flatMap { kind ->
            Pass.entries.mapNotNull { pass ->
                if (pass == Pass.DARK || lightStrands(kind) != null) Key(kind, pass) else null
            }
        }

    /** The tiles [kinds] draw: each kind's dark pass, and kraft's light one. */
    fun tiles(kinds: Set<ObjectGrain>): List<Key> = tiles.filter { it.kind in kinds }

    // ---- The kind's recipe ----

    /** The layer's opacity: the boards' `--grain` .07, `--fibre` .09, `--kraft` .5, plastic .05, raised where a one-pixel tooth does not show at 1:1. */
    fun opacity(kind: ObjectGrain): Float =
        when (kind) {
            ObjectGrain.PAPER -> 0.10f
            ObjectGrain.FIBRE -> 0.11f
            ObjectGrain.KRAFT -> 0.5f
            ObjectGrain.PLASTIC -> 0.05f
        }

    /** The opacity of the lighter hairs; 0 for a kind without them. */
    fun lightOpacity(kind: ObjectGrain): Float = if (kind == ObjectGrain.KRAFT) 0.35f else 0f

    /** Whether the kind's dark pass is multiplied over the material (kraft) rather than laid normally. */
    fun multiplies(kind: ObjectGrain): Boolean = kind == ObjectGrain.KRAFT

    /** The kind's one seed, so two kinds never share a pattern and no caller grows the memo. */
    private fun seed(kind: ObjectGrain): ULong =
        when (kind) {
            ObjectGrain.PAPER -> 0x5041_5045_5200_0001uL
            ObjectGrain.FIBRE -> 0x4649_4252_4500_0002uL
            ObjectGrain.KRAFT -> 0x4B52_4146_5400_0003uL
            ObjectGrain.PLASTIC -> 0x504C_4153_5400_0004uL
        }

    /** The tooth's strength in the tile's alpha (0…1, before the layer's opacity). */
    private fun tooth(kind: ObjectGrain): Float =
        when (kind) {
            ObjectGrain.PAPER, ObjectGrain.PLASTIC -> 1f
            ObjectGrain.FIBRE -> 0.55f
            ObjectGrain.KRAFT -> 0.3f
        }

    /** [count] hairs of [length] and [width] px, at [alpha], within [spread] radians of the horizontal (π: every direction). */
    private class Strands(
        val count: Int,
        val length: ClosedFloatingPointRange<Double>,
        val width: ClosedFloatingPointRange<Double>,
        val alpha: ClosedFloatingPointRange<Double>,
        val spread: Double,
    )

    private fun darkStrands(kind: ObjectGrain): Strands? =
        when (kind) {
            ObjectGrain.PAPER, ObjectGrain.PLASTIC -> null
            ObjectGrain.FIBRE -> Strands(320, 8.0..26.0, 0.6..1.1, 0.35..0.85, 0.18)
            ObjectGrain.KRAFT -> Strands(170, 4.0..12.0, 0.6..1.1, 0.2..0.5, PI)
        }

    private fun lightStrands(kind: ObjectGrain): Strands? =
        if (kind == ObjectGrain.KRAFT) Strands(150, 4.0..12.0, 0.6..1.2, 0.3..0.8, PI) else null

    /** Kraft's dark flecks: a share of pixels set near full alpha. */
    private fun speckRate(kind: ObjectGrain): Double = if (kind == ObjectGrain.KRAFT) 0.004 else 0.0

    // ---- The memoised tiles ----

    /** A made tile, kept as the [ImageBitmap] every draw reads, so `tile(k) === tile(k)`. */
    private class Tile(
        val image: ImageBitmap,
    )

    /**
     * A failed tile is remembered as null, so a later ask does not make it, and log it, again (two asks at the same moment
     * may each log it once). Guarded by itself, and held only to look a tile up or to store it: a tile is made outside the
     * lock, so a row drawn on the main thread never waits for the background warm-up to make another tile. Two threads
     * asking for the same tile at once may both make it; a made tile is stored over a failure and never over another tile,
     * so the first one stored stays and both get that one.
     */
    private val memo = HashMap<Key, Tile?>()

    /** How many tiles the process holds; at most `tiles.size` (five). */
    val memoCount: Int get() = synchronized(memo) { memo.size }

    /**
     * The tile of [kind]'s [pass], made on first ask and remembered; null for a pass the kind has none of (any light
     * pass but kraft's) and for a tile that could not be made (logged once, drawn flat).
     */
    fun tile(
        kind: ObjectGrain,
        pass: Pass = Pass.DARK,
    ): ImageBitmap? {
        val key = Key(kind, pass)
        if (key !in tiles) return null
        synchronized(memo) { if (memo.containsKey(key)) return memo[key]?.image }
        val made = makeTile(key)?.asImageBitmap()
        return synchronized(memo) {
            if (memo[key] == null) memo[key] = made?.let(::Tile)
            memo[key]?.image
        }
    }

    /** What makes a tile: [make], unless a test puts a slower or counting one in its place. */
    @VisibleForTesting
    internal var makeTile: (Key) -> Bitmap? = { make(it) }

    /** The tiles of [kinds] not made yet: what [prewarm] would make. */
    fun missing(kinds: Set<ObjectGrain>): List<Key> = synchronized(memo) { tiles(kinds).filter { !memo.containsKey(it) } }

    /**
     * Makes the tiles [kinds] draw and hands them to the memo. Blocking and idempotent: nothing happens for no kind or
     * once the tiles exist. Call it on an injected background dispatcher (`@DefaultDispatcher`), with the grains of
     * the Path's loaded models (`MomentObjects.grains`), the lab with every drawn kind.
     */
    fun prewarm(kinds: Set<ObjectGrain>) {
        for (key in missing(kinds)) tile(key.kind, key.pass)
    }

    /** Drops every tile, so a test can watch what a warm-up makes. */
    @VisibleForTesting
    fun forgetTiles() {
        synchronized(memo) { memo.clear() }
    }

    // ---- Making a tile (pure, any thread) ----

    /** One tile: the tooth written straight into an 8-bit alpha buffer, then the strands stroked over it; null if it cannot be made (logged). */
    fun make(key: Key): Bitmap? =
        runCatchingCancellable {
            val kind = key.kind
            val random = SplitMix64(if (key.pass == Pass.DARK) seed(kind) else seed(kind).inv())
            val alphas = ByteArray(TILE * TILE)
            if (key.pass == Pass.DARK) writeTooth(kind, alphas, random)
            val bitmap = createBitmap(TILE, TILE, Bitmap.Config.ALPHA_8)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(alphas))
            val strands = if (key.pass == Pass.DARK) darkStrands(kind) else lightStrands(kind)
            if (strands != null) draw(strands, Canvas(bitmap), random)
            bitmap
        }.onFailure { Log.e(TAG, "object grain ${key.kind} ${key.pass} failed", it) }
            .getOrNull()

    /**
     * Per-pixel noise (one byte each) softened once with its four wrapped neighbours (a tooth of one to two pixels),
     * squared, times the kind's tooth, plus kraft's flecks. [TILE] is a power of two: wrap by mask.
     */
    private fun writeTooth(
        kind: ObjectGrain,
        alphas: ByteArray,
        random: SplitMix64,
    ) {
        val side = TILE
        val count = side * side
        val mask = side - 1
        val noise = IntArray(count)
        var index = 0
        while (index < count) {
            // Eight cells per draw of the generator.
            var bits = random.next()
            var cell = 0
            while (cell < 8 && index < count) {
                noise[index] = (bits and 0xFFuL).toInt()
                bits = bits shr 8
                index++
                cell++
            }
        }
        // (soft / 255)² × tooth × 255, with soft in 0…255.
        val tooth = tooth(kind) / 255f
        val specks = speckRate(kind)
        for (y in 0 until side) {
            val row = y * side
            val up = ((y - 1) and mask) * side
            val down = ((y + 1) and mask) * side
            for (x in 0 until side) {
                val left = (x - 1) and mask
                val right = (x + 1) and mask
                val around = (noise[row + left] + noise[row + right] + noise[up + x] + noise[down + x]).toFloat()
                val soft = 0.5f * noise[row + x] + 0.125f * around
                var alpha = soft * soft * tooth
                if (specks > 0 && random.nextUnit() < specks) {
                    alpha = 255f * (0.45 + 0.25 * random.nextUnit()).toFloat()
                }
                alphas[row + x] = min(alpha, 255f).roundToInt().toByte()
            }
        }
    }

    /** Short straight hairs, each drawn again across every edge it crosses, so the tile wraps. */
    private fun draw(
        strands: Strands,
        canvas: Canvas,
        random: SplitMix64,
    ) {
        fun pick(range: ClosedFloatingPointRange<Double>) = range.start + (range.endInclusive - range.start) * random.nextUnit()
        val size = TILE.toDouble()
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
        repeat(strands.count) {
            val x = random.nextUnit() * size
            val y = random.nextUnit() * size
            val angle = (random.nextUnit() * 2 - 1) * strands.spread
            val half = pick(strands.length) / 2
            val dx = cos(angle) * half
            val dy = sin(angle) * half
            paint.strokeWidth = pick(strands.width).toFloat()
            paint.setARGB((pick(strands.alpha) * 255).roundToInt().coerceIn(0, 255), 0, 0, 0)
            for (offsetX in WRAPS) {
                for (offsetY in WRAPS) {
                    val cx = x + offsetX * size
                    val cy = y + offsetY * size
                    if (cx + half > 0 && cx - half < size && cy + half > 0 && cy - half < size) {
                        canvas.drawLine((cx - dx).toFloat(), (cy - dy).toFloat(), (cx + dx).toFloat(), (cy + dy).toFloat(), paint)
                    }
                }
            }
        }
    }

    private val WRAPS = intArrayOf(-1, 0, 1)

    /** SplitMix64, as iOS's `SplitMix64` (the postmark's): the same stream for the same seed on both surfaces. */
    private class SplitMix64(
        private var state: ULong,
    ) {
        fun next(): ULong {
            state += 0x9E37_79B9_7F4A_7C15uL
            var z = state
            z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
            z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
            return z xor (z shr 31)
        }

        /** A double in [0, 1), from the top 53 bits. */
        fun nextUnit(): Double = (next() shr 11).toDouble() / (1L shl 53).toDouble()
    }
}
