import SwiftUI

/// A moment's stone. A real pebble shows its new stone (`StonePictureView`): the
/// one the web draws, from its family, sign, valence and id, kept as a picture.
/// An uncompleted moment draws as the blank stone (`blank(seed:)`, R4), still the
/// cached vector stone (`LitStoneImage`), fitted into the frame it is given.
///
/// Nothing redraws by itself, but for the opened pebble's stone (`opened`): a still stone is a still image.
struct PebbleStoneView: View {
    private enum Stone {
        case pebble(StoneInputs, CGSize, isHiddenUntilDrawn: Bool)
        case opened(StoneInputs, CGSize)
        /// `StableHash.seed(moment.id)`.
        case blank(UInt32)
    }

    private let stone: Stone

    /// A completed pebble, laid out at `size`; its shadow overflows it.
    /// `isHiddenUntilDrawn`: nothing is seen before its picture, not even its flat shape.
    init(inputs: StoneInputs, size: CGSize, isHiddenUntilDrawn: Bool = false) {
        stone = .pebble(inputs, size, isHiddenUntilDrawn: isHiddenUntilDrawn)
    }

    /// The stone of the opened pebble, whose light follows the phone where the page allows it.
    static func opened(inputs: StoneInputs, size: CGSize) -> PebbleStoneView {
        PebbleStoneView(stone: .opened(inputs, size))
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
        case let .pebble(inputs, size, isHiddenUntilDrawn):
            StonePictureView(inputs: inputs, size: size, isHiddenUntilDrawn: isHiddenUntilDrawn)
        case let .opened(inputs, size):
            StoneLightView(inputs: inputs, size: size)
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
