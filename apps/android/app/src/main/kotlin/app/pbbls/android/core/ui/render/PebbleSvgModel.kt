package app.pbbls.android.core.ui.render

/** The view box of a piece of SVG artwork, as the bundled assets and the glyphs carry it. */
internal object PebbleSvgModel {
    /** Parsed `viewBox="minX minY width height"`. */
    data class ViewBox(
        val minX: Float,
        val minY: Float,
        val width: Float,
        val height: Float,
    )
}

/**
 * A 2-D affine transform limited to the `translate`/`scale` forms the glyphs and
 * the outlines need (matrix `[[a c e] [b d f] [0 0 1]]`). Maps a point `(x, y)` to
 * `(a·x + c·y + e, b·x + d·y + f)`.
 */
internal data class Affine(
    val a: Float,
    val b: Float,
    val c: Float,
    val d: Float,
    val e: Float,
    val f: Float,
) {
    /** `this ∘ other` — the transform that applies [other] first, then this. */
    fun concat(other: Affine): Affine =
        Affine(
            a = a * other.a + c * other.b,
            b = b * other.a + d * other.b,
            c = a * other.c + c * other.d,
            d = b * other.c + d * other.d,
            e = a * other.e + c * other.f + e,
            f = b * other.e + d * other.f + f,
        )

    companion object {
        val IDENTITY = Affine(1f, 0f, 0f, 1f, 0f, 0f)
    }
}
