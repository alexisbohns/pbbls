import SwiftUI

/// The pebble as an ink stamp cut to its silhouette (#1751, board l1 prise 1):
/// one stroke of ink on paper. The four signs: the shape is the stone's own
/// outline (rough, soft, faceted), the colour its palette's ink, the symbol
/// its glyph carved by the recipe, and the side the recipe's ink weight (a
/// solid relief for a luminous stone, a pale line for a neutral one, a dense
/// hatch for a dark one, as every stone print in the app).
///
/// One `Canvas`, its ink in one `drawLayer`: the recipe, then the shared
/// postmark noise cut out of it (`.destinationOut`), so the ink is uneven and
/// worn; the stamp is multiplied into the paper. No symbol is resolved (the
/// glyph is a path), no image is made (the noise is `PostmarkNoiseImage`'s,
/// under four fixed seeds), nothing animates. Drawn inside an object that ends
/// with `objectRaster()`, it costs no offscreen pass of its own beyond the
/// canvas's one ink layer. Hidden from VoiceOver: the object reads the moment.
struct PebbleInkStamp: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    let palette: StonePalette
    let seed: UInt32
    let width: CGFloat

    init(valence: Valence, glyph: PebbleGlyph?, palette: StonePalette, seed: UInt32, width: CGFloat) {
        self.valence = valence
        self.glyph = glyph
        self.palette = palette
        self.seed = seed
        self.width = width
    }

    var body: some View {
        let size = PebbleMarkGeometry.frame(width: width, valence: valence)
        let print = PebbleInkPrint(valence: valence, glyph: glyph, palette: palette, size: size)
        let noise = PostmarkNoiseImage.image(seed: PebbleMarkGeometry.noiseSeed(seed))
        let wear = PebbleMarkGeometry.Wear(seed)
        Canvas { context, canvasSize in
            let rect = CGRect(origin: .zero, size: canvasSize)
            context.drawLayer { layer in
                layer.drawPebbleInk(print, at: .zero, wear: wear)
                if let noise { layer.cutInkNoise(noise, in: rect, wear: wear) }
            }
        }
        .frame(width: size.width, height: size.height)
        .blendMode(.multiply)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Everything a printed pebble draws, resolved once in a body (paths, inks),
/// so a `Canvas` closure only fills and strokes. Shared by the ink stamp and
/// the postmark's centre.
struct PebbleInkPrint {
    let size: CGSize
    let recipe: PebbleMarkRecipe
    /// Nil when the outline asset is missing: nothing is printed.
    let body: Path?
    /// Empty for a pebble without a glyph: the silhouette and the recipe still print.
    let glyph: Path
    let carve: CGFloat
    let inks: PebbleMarkGeometry.Inks

    @MainActor
    init(valence: Valence, glyph: PebbleGlyph?, palette: StonePalette, size: CGSize) {
        self.size = size
        recipe = PebbleMarkRecipe.of(valence.polarity)
        body = PebbleMarkGeometry.silhouette(valence, in: size)
        self.glyph = glyph.map { PebbleMarkGeometry.glyph($0, in: size) } ?? Path()
        carve = PebbleMarkGeometry.carve(width: size.width)
        inks = PebbleMarkGeometry.Inks(palette)
    }
}

extension GraphicsContext {
    /// Prints `print` with its frame's top-left at `origin`. Knock-outs use
    /// `.destinationOut`: call it inside a `drawLayer`, so they cut the ink, not the paper.
    func drawPebbleInk(_ print: PebbleInkPrint, at origin: CGPoint, wear: PebbleMarkGeometry.Wear) {
        guard let body = print.body else { return }
        var context = self
        context.translateBy(x: origin.x, y: origin.y)
        let carve = print.carve
        let round = StrokeStyle(lineWidth: carve, lineCap: .round, lineJoin: .round)
        switch print.recipe {
        case .relief:
            context.fill(body, with: .color(print.inks.spot))
            var cut = context
            cut.blendMode = .destinationOut
            cut.stroke(print.glyph, with: .color(print.inks.spot), style: round)
        case .line:
            context.fill(body, with: .color(print.inks.spot.opacity(0.15)))
            var rim = context
            rim.clip(to: body)
            // Twice the carve, clipped: a rim of one carve inside the silhouette, which stays exact.
            rim.stroke(body, with: .color(print.inks.spot), lineWidth: 2 * carve)
            context.stroke(print.glyph, with: .color(print.inks.spot), style: round)
        case .engraving:
            context.fill(body, with: .color(print.inks.deep.opacity(0.09)))
            var hatch = context
            hatch.clip(to: body)
            let step = 0.05 * print.size.width
            hatch.stroke(PebbleMarkGeometry.hatch(in: print.size, step: step), with: .color(print.inks.deep),
                         lineWidth: 0.5 * step)
            // The ground's halo: the hatch cut back around the glyph, so it reads on the dark.
            var halo = context
            halo.blendMode = .destinationOut
            halo.stroke(print.glyph, with: .color(print.inks.deep),
                        style: StrokeStyle(lineWidth: 2.4 * carve, lineCap: .round, lineJoin: .round))
            context.stroke(print.glyph, with: .color(print.inks.deep), style: round)
        }
        // A rubber stamp's edge never prints whole: small bites out of the rim, broken unevenly.
        var bite = context
        bite.blendMode = .destinationOut
        let unit = max(carve, 1)
        let dash = [0.5, 2.6, 0.3, 1.7, 0.8, 3.4].map { $0 * unit }
        bite.stroke(body, with: .color(print.inks.spot.opacity(0.75)),
                    style: StrokeStyle(lineWidth: 0.45 * unit, lineCap: .round,
                                       dash: dash, dashPhase: CGFloat(wear.quadrant) * 2.1 * unit))
    }

    /// Cuts the ink's texture out of the current layer, three times over:
    /// the postmark noise across `rect` (pits and a fine drift), a quarter of it
    /// at twice the size (wider blotches), turned and mirrored by `wear`, and
    /// a gradient toward the side pressed less, where the ink thins.
    func cutInkNoise(_ noise: Image, in rect: CGRect, wear: PebbleMarkGeometry.Wear) {
        var context = self
        context.blendMode = .destinationOut
        context.translateBy(x: rect.midX, y: rect.midY)
        var fade = context
        let reach = max(rect.width, rect.height) / 2
        let light = CGFloat(wear.light)
        let toward = CGPoint(x: cos(light) * reach, y: sin(light) * reach)
        // Only the alpha cuts; the role is any opaque one.
        let cut = Color.pebbles.onSurface
        let loss = PebbleMarkGeometry.pressureLoss
        fade.fill(Path(CGRect(x: -reach, y: -reach, width: 2 * reach, height: 2 * reach)),
                  with: .linearGradient(Gradient(colors: [cut.opacity(0), cut.opacity(loss)]),
                                        startPoint: CGPoint(x: -toward.x, y: -toward.y), endPoint: toward))
        context.rotate(by: .degrees(90 * Double(wear.quarterTurns)))
        if wear.mirrored { context.scaleBy(x: -1, y: 1) }
        let side = 2 * reach
        context.draw(noise, in: CGRect(x: -side / 2, y: -side / 2, width: side, height: side))
        let blotch = 2 * side
        let dx = wear.quadrant % 2 == 0 ? -blotch / 4 : blotch / 4
        let dy = wear.quadrant < 2 ? -blotch / 4 : blotch / 4
        // Half strength: the doubled pits would read as flecks of snow, not wear.
        context.opacity = 0.45
        context.draw(noise, in: CGRect(x: dx - blotch / 2, y: dy - blotch / 2, width: blotch, height: blotch))
    }
}
