import SwiftUI

/// The held card (#1146): a still shell (`SpineCardShell`) around the recto,
/// the Path card scaled up, nothing added. The card does not turn: what the
/// verso showed is the page's pebble block now.
///
/// A model that brings its own ground (`wearsCardShell` false) has no still
/// shell: the card is the bare object at `width`.
struct PebbleCard: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble
    let palette: EmotionPalette?
    /// The emotions' families, for a model that lays the pebble's stone.
    let families: [String]
    /// The photo's ratio once probed; nil holds the square.
    let ratio: CGFloat?
    let width: CGFloat
    let soulGlyphs: [String: [GlyphStroke]]
    let soulOrder: [String]
    var focus: AccessibilityFocusState<CardFocus?>.Binding?
    /// The model to draw; nil resolves the pebble's own (the references and the lab pass one).
    var model: (any MomentObject.Type)?
    /// The recto's pebble mark, 0 (absent) to 1 (laid): the mark's print lands it (part C2).
    var markLanding: Double = 1

    var body: some View {
        let type = CardRecto.model(detail: detail, pebble: pebble, given: model)
        if type.wearsCardShell {
            SpineCardShell(emotion: palette, polarity: pebble.valence.polarity, intensity: pebble.intensity) {
                recto(type)
            }
            .accessibilityElement(children: .contain)
        } else {
            recto(type)
                .accessibilityElement(children: .contain)
        }
    }

    private func recto(_ type: any MomentObject.Type) -> some View {
        CardRecto(detail: detail, pebble: pebble, palette: palette, families: families, ratio: ratio, width: width,
                  soulGlyphs: soulGlyphs, soulOrder: soulOrder, focus: focus, model: type,
                  markLanding: markLanding)
            .frame(width: width)
    }
}
