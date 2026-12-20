import SwiftUI

/// The block's stone cell, two rows tall: a wide oval hollow centred in it
/// (`PebbleBlockLayout.oval`), the pebble's real stone resting in it bare, with
/// no rings, centred. No label. On a bare moment the
/// hollow is empty and says « Une pierre » in the muted ink.
struct StoneCell: View {
    let content: PebbleBlockContent
    let ink: Color
    let pulp: PulpPalette
    let pebble: MomentDetail.Pebble?
    let palette: EmotionPalette?
    let column: CGFloat

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        let oval = PebbleBlockLayout.oval(column: column)
        ZStack {
            if let pebble, let valence = content.valence {
                VersoStone(valence: valence, glyph: pebble.glyph, palette: palette, seed: StableHash.seed(pebble.id),
                           size: PebbleBlockLayout.stoneSize(valence.sizeGroup, column: column), rings: false)
            } else {
                Text(PebbleBlockWords.stoneQuestion)
                    .spineType(.blockValue)
                    .foregroundStyle(pulp.color(pulp.muted))
                    .multilineTextAlignment(.center)
            }
        }
        .frame(width: oval.width, height: oval.height)
        .pulpHollow(.oval, pulp: pulp)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .pulpHollow(.cell, pulp: pulp)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: PebbleBlockWords.accessibilityLabel(.stone, content, locale: locale)))
    }
}

#if DEBUG
#Preview("Light") {
    PebbleBlockPreview.page(.light, StoneCell(content: PebbleBlockPreview.content, ink: .clear, pulp: .light,
                                              pebble: PebbleBlockPreview.pebble, palette: PebbleBlockPreview.palette,
                                              column: 160).frame(width: 160, height: 179))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, StoneCell(content: PebbleBlockPreview.content, ink: .clear, pulp: .dark,
                                             pebble: PebbleBlockPreview.pebble, palette: PebbleBlockPreview.palette,
                                             column: 160).frame(width: 160, height: 179))
}
#endif
