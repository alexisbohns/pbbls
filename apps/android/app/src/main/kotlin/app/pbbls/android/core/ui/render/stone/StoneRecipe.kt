package app.pbbls.android.core.ui.render.stone

import app.pbbls.android.core.model.ValenceSizeGroup
import java.util.Locale
import kotlin.math.floor

/**
 * The glint of a press: the web's `stone-recipe.ts` transcribed (#1122), in
 * canvas units ([StoneGeometry.SEED_CANVAS]). Every drawn number goes through
 * the web's `r2` (two decimals) so the geometry is identical across surfaces,
 * not merely close.
 */
internal data class StoneEllipse(
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
    val rotate: Float,
    val opacity: Float,
)

/** The glint a press runs across the stone: fixed per size, in canvas units. */
internal data class GlintGeometry(
    val sheen: StoneEllipse,
    /** The sweep band before it travels; it crosses [travel] units to the right. */
    val sweep: Sweep,
    val travel: Float,
    /** SVG path data of the spark. */
    val spark: String,
) {
    data class Sweep(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val rotate: Float,
        val cx: Float,
        val cy: Float,
    )
}

internal object StoneRecipes {
    /** The web's `r2`: two decimals, halves up as JS `Math.round` (Kotlin's `round` is half-to-even). */
    private fun round2(n: Double): Double = floor(n * 100 + 0.5) / 100

    /** [round2], then narrowed for the recipe. */
    private fun r2(n: Double): Float = round2(n).toFloat()

    /** A number the way JS prints an `r2` result: no trailing zeros, no bare point. */
    private fun fmt(n: Double): String {
        val s = String.format(Locale.ROOT, "%.2f", round2(n))
        val trimmed = s.trimEnd('0').trimEnd('.')
        return if (trimmed == "-0") "0" else trimmed
    }

    /** A four-point star, its arms bowed in to `0.16` of the radius; the web's path data byte for byte. */
    fun starPath(
        cx: Float,
        cy: Float,
        r: Float,
    ): String = starPath(cx.toDouble(), cy.toDouble(), r.toDouble())

    private fun starPath(
        cx: Double,
        cy: Double,
        r: Double,
    ): String {
        val k = r * 0.16

        fun p(
            x: Double,
            y: Double,
        ) = "${fmt(x)} ${fmt(y)}"
        return "M${p(cx, cy - r)}Q${p(cx + k, cy - k)} ${p(cx + r, cy)}Q${p(cx + k, cy + k)} ${p(cx, cy + r)}" +
            "Q${p(cx - k, cy + k)} ${p(cx - r, cy)}Q${p(cx - k, cy - k)} ${p(cx, cy - r)}Z"
    }

    fun glint(size: ValenceSizeGroup): GlintGeometry {
        val canvas = StoneGeometry.SEED_CANVAS.getValue(size)
        val w = canvas.width.toDouble()
        val h = canvas.height.toDouble()
        return GlintGeometry(
            sheen = ellipse(0.38 * w, 0.3 * h, 0.3 * w, 0.14 * h, -24f, 0.9f),
            sweep =
                GlintGeometry.Sweep(
                    x = (-0.55 * w).toFloat(),
                    y = (-0.4 * h).toFloat(),
                    width = (0.38 * w).toFloat(),
                    height = (1.8 * h).toFloat(),
                    rotate = 22f,
                    cx = (w / 2).toFloat(),
                    cy = (h / 2).toFloat(),
                ),
            travel = (1.6 * w).toFloat(),
            spark = starPath(0.33 * w, 0.25 * h, 0.085 * w),
        )
    }

    private fun ellipse(
        cx: Double,
        cy: Double,
        rx: Double,
        ry: Double,
        rotate: Float,
        opacity: Float,
    ) = StoneEllipse(cx.toFloat(), cy.toFloat(), rx.toFloat(), ry.toFloat(), rotate, opacity)
}
