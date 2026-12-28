package app.pbbls.android.core.ui.render.stone

import androidx.compose.ui.graphics.Color
import app.pbbls.android.core.model.BlankPalette
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.ValencePolarity
import kotlin.math.cbrt
import kotlin.math.pow

/**
 * The five tones a stone's seal, card and figures read from its emotion
 * palette: the web's `stone-tones.ts` declares them as CSS variables
 * (`--p --s --l --sh --d`) and lets the browser mix; here every tone is a
 * concrete colour.
 */
internal data class StonePalette(
    val primary: Color,
    val secondary: Color,
    val light: Color,
    val shaded: Color,
    val dark: Color,
)

internal fun EmotionPalette.toStonePalette(): StonePalette =
    StonePalette(
        primary = primary,
        secondary = secondary,
        light = light,
        shaded = shaded,
        dark = dark,
    )

/**
 * A moment with no emotion yet (the moments split) prints in a grey ramp. The greys are [BlankPalette]'s (the shame category's own), the
 * one place the app writes them.
 */
internal val BLANK_STONE_PALETTE: StonePalette = BlankPalette.toStonePalette()

/**
 * What reads a stone's tones: the glint's strength, the palette-dependent
 * Spine colours the brand-scheme spec lists (`spot`, `deep`, `edge`: §The rule
 * set) and the web's two `color-mix` spaces. `SpineColors` stays
 * palette-free; everything that needs an emotion palette lives here.
 */
internal object StoneTones {
    /** How strongly a press glints: gem, pebble, lava. A matte pebble barely does. */
    fun glintStrength(polarity: ValencePolarity): Float =
        when (polarity) {
            ValencePolarity.HIGHLIGHT -> 1f
            ValencePolarity.NEUTRAL -> 0.3f
            ValencePolarity.LOWLIGHT -> 0.34f
        }

    /** The spot ink a pebble prints with: `primary` on Paper, `secondary` at Night. */
    fun spot(
        p: StonePalette,
        night: Boolean,
    ): Color = if (night) p.secondary else p.primary

    /** The lowlight seal's deep: `shaded` on Paper; at Night `secondary` mixed 80 % toward the ground. */
    fun deep(
        p: StonePalette,
        ground: Color,
        night: Boolean,
    ): Color = if (night) mixOklab(p.secondary, 0.8f, ground) else p.shaded

    /** The card's painted edge by valence: Paper `primary` / `secondary` / `dark`, Night `secondary` / `primary` / `shaded`. */
    fun edge(
        p: StonePalette,
        polarity: ValencePolarity,
        night: Boolean,
    ): Color =
        when (polarity) {
            ValencePolarity.HIGHLIGHT -> if (night) p.secondary else p.primary
            ValencePolarity.NEUTRAL -> if (night) p.primary else p.secondary
            ValencePolarity.LOWLIGHT -> if (night) p.shaded else p.dark
        }

    /**
     * CSS `color-mix(in srgb, a aWeight%, b)`: a per-channel linear
     * interpolation of the sRGB-encoded values, opaque.
     */
    fun mixSrgb(
        a: Color,
        aWeight: Float,
        b: Color,
    ): Color {
        val w = aWeight.coerceIn(0f, 1f)
        return Color(
            red = lerp(b.red, a.red, w),
            green = lerp(b.green, a.green, w),
            blue = lerp(b.blue, a.blue, w),
        )
    }

    /**
     * CSS `color-mix(in oklab, a aWeight%, b)`: sRGB → linear → OKLab (Björn
     * Ottosson's matrices), interpolate, back to sRGB, clamped, opaque. The
     * endpoints return the input colour itself, so a `var(--d)`-style stop
     * stays byte-exact rather than drifting a float through the round trip.
     */
    fun mixOklab(
        a: Color,
        aWeight: Float,
        b: Color,
    ): Color {
        val w = aWeight.coerceIn(0f, 1f)
        if (w == 1f) return a
        if (w == 0f) return b
        val la = toOklab(a)
        val lb = toOklab(b)
        val mixed = DoubleArray(3) { i -> lb[i] + (la[i] - lb[i]) * w }
        return fromOklab(mixed)
    }

    private fun lerp(
        from: Float,
        to: Float,
        t: Float,
    ): Float = from + (to - from) * t

    private fun srgbToLinear(c: Double): Double = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double {
        val v = c.coerceIn(0.0, 1.0)
        return if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055
    }

    private fun toOklab(color: Color): DoubleArray {
        val r = srgbToLinear(color.red.toDouble())
        val g = srgbToLinear(color.green.toDouble())
        val b = srgbToLinear(color.blue.toDouble())
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    private fun fromOklab(lab: DoubleArray): Color {
        val (lightness, a, b) = lab
        val l = (lightness + 0.3963377774 * a + 0.2158037573 * b).let { it * it * it }
        val m = (lightness - 0.1055613458 * a - 0.0638541728 * b).let { it * it * it }
        val s = (lightness - 0.0894841775 * a - 1.2914855480 * b).let { it * it * it }
        val r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val bl = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        return Color(
            red = linearToSrgb(r).toFloat(),
            green = linearToSrgb(g).toFloat(),
            blue = linearToSrgb(bl).toFloat(),
        )
    }
}
