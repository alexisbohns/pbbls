import SwiftUI

/// A moment's stone. A real pebble shows its new stone (`StonePictureView`): the
/// one the web draws, from its family, sign, valence and id, kept as a picture.
/// An uncompleted moment draws as the blank stone (`blank(seed:)`, R4), still the
/// cached vector stone (`LitStoneImage`), fitted into the frame it is given.
///
/// Nothing redraws by itself: a still stone is a still image.
struct PebbleStoneView: View {
    private enum Stone {
        case pebble(StoneInputs, CGSize)
        /// `StableHash.seed(moment.id)`.
        case blank(UInt32)
    }

    private let stone: Stone

    /// A completed pebble, laid out at `size`; its shadow overflows it.
    init(inputs: StoneInputs, size: CGSize) {
        stone = .pebble(inputs, size)
    }

    private init(stone: Stone) {
        self.stone = stone
    }

    /// An uncompleted moment (R4): neutral-medium silhouette, outline only,
    /// the fixed grey ramp, labelled "Not a pebble yet" for VoiceOver.
    static func blank(seed: UInt32) -> PebbleStoneView {
        PebbleStoneView(stone: .blank(seed))
    }

    var body: some View {
        switch stone {
        case let .pebble(inputs, size):
            StonePictureView(inputs: inputs, size: size)
        case let .blank(seed):
            // `LitStoneImage` reads the scheme and Low Power Mode itself; the spec's own are not used.
            LitStoneImage(spec: LitStoneSpec(size: Valence.neutralMedium.sizeGroup,
                                             polarity: Valence.neutralMedium.polarity,
                                             palette: nil, glyph: nil, seed: seed, night: false, flat: false))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text("Not a pebble yet"))
                .accessibilityAddTraits(.isImage)
        }
    }
}
