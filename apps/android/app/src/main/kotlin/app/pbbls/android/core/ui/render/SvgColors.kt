package app.pbbls.android.core.ui.render

/**
 * Pure string substitutions applied to SVG markup *before* parsing — the
 * Android analog of iOS `PebbleRenderView.coloredSvg`. It operates on raw
 * markup because the color arrives at render time while the SVG text comes
 * from a glyph's strokes or a bundled asset (the valence art).
 *
 * Injected hex values must be 6-digit `#RRGGBB` — SVG engines misparse the
 * 8-digit `#RRGGBBAA` form stored on `emotion_categories`. The callers
 * ([GlyphImage], [ValenceGlyph]) format it from a Compose colour, which drops
 * the alpha.
 */
object SvgColors {
    /**
     * Replaces every literal `currentColor` in a piece of artwork with the
     * stroke hex: it is authored as `stroke="currentColor"` precisely so the
     * colour can be injected this way.
     */
    fun injectStrokeColor(
        svg: String,
        strokeHex: String,
    ): String = svg.replace("currentColor", strokeHex)
}
