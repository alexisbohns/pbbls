import SwiftUI

/// The tags' materials and inks, through `ObjectMaterials.hex` like every
/// moment object's. At night the paper and tape are multiplied by
/// `ObjectMaterials.dim`; the black tape gains a lit rim instead, or it would
/// sink into the night's ground.
enum DayTagPalette {
    // MARK: Embossed tape

    /// The tape's black plastic, lit from above: a gloss at the top, a rolled edge at the foot.
    static let tapeStops: [Gradient.Stop] = [
        .init(color: ObjectMaterials.hex(0x3B3B40), location: 0),
        .init(color: ObjectMaterials.hex(0x1F1F23), location: 0.16),
        .init(color: ObjectMaterials.hex(0x121215), location: 0.62),
        .init(color: ObjectMaterials.hex(0x1D1D21), location: 1)
    ]
    /// The tape's own black, under its cast shadows.
    static let tapeBody = ObjectMaterials.hex(0x121215)
    /// The gloss band's light, the lit top edge and the night rim.
    static let tapeGloss = ObjectMaterials.hex(0xFFFFFF, 0.10)
    static let tapeEdgeLight = ObjectMaterials.hex(0xFFFFFF, 0.24)
    static let tapeEdgeDark = ObjectMaterials.hex(0x000000, 0.7)
    static let tapeNightRim = ObjectMaterials.hex(0xFFFFFF, 0.16)
    /// The plastic's tooth, light on black.
    static let tapeTooth = ObjectMaterials.hex(0xFFFFFF)
    /// A raised letter: the plastic whitened where the die stretched it.
    static let letterTop = ObjectMaterials.hex(0xF3F2EC)
    static let letterBottom = ObjectMaterials.hex(0xC6C5BE)
    /// The haze of stretched plastic round each letter.
    static let letterHaze = ObjectMaterials.hex(0xFFFFFF, 0.22)
    /// The die's lit edge (above, before) and the letter's shade (below, after).
    static let letterLight = ObjectMaterials.hex(0xFFFFFF, 0.5)
    static let letterShade = ObjectMaterials.hex(0x000000, 0.9)
    /// The die's square impression round each letter.
    static let diePlate = ObjectMaterials.hex(0xFFFFFF, 0.035)

    // MARK: Typed strip

    static let stripTop = ObjectMaterials.hex(0xFFFEF9)
    static let stripBottom = ObjectMaterials.hex(0xF4EFE2)
    static let stripEdge = ObjectMaterials.hex(0x3C301E, 0.22)
    static let stripLight = ObjectMaterials.hex(0xFFFFFF, 0.7)
    /// The ribbon's black half and its red half (the still word).
    static let ribbonBlack = ObjectMaterials.hex(0x24201B)
    static let ribbonRed = ObjectMaterials.hex(0x9A3B2E)

    // MARK: Photo corners

    static let cardTop = ObjectMaterials.hex(0xFFFDF6)
    static let cardBottom = ObjectMaterials.hex(0xF6F0E2)
    static let cardEdge = ObjectMaterials.hex(0x3C301E, 0.16)
    /// The corners' black paper, a little lighter at the fold of the pocket's mouth.
    static let cornerTop = ObjectMaterials.hex(0x2A2724)
    static let cornerBottom = ObjectMaterials.hex(0x151412)
    static let cornerFold = ObjectMaterials.hex(0xFFFFFF, 0.18)
    static let cornerShade = ObjectMaterials.hex(0x000000, 0.28)
    /// The night's corners: the black paper lit enough to hold on the dark ground.
    static let cornerNightTop = ObjectMaterials.hex(0x55504A)
    static let cornerNightBottom = ObjectMaterials.hex(0x3A3632)
    /// The fountain pen, and its still word a shade lighter.
    static let penInk = ObjectMaterials.hex(0x23201C)
    static let penPale = ObjectMaterials.hex(0x6E675B)

    // MARK: Masking tape

    /// The crêpe paper, translucent by day; denser by night so it is not lost.
    static let maskingTop = ObjectMaterials.hex(0xE9D8AE, 0.78)
    static let maskingBottom = ObjectMaterials.hex(0xDDC99B, 0.78)
    static let maskingNightTop = ObjectMaterials.hex(0xE2D1A6, 0.92)
    static let maskingNightBottom = ObjectMaterials.hex(0xD3BF90, 0.92)
    static let maskingEdge = ObjectMaterials.hex(0x7D6638, 0.3)
    /// The felt pen.
    static let feltInk = ObjectMaterials.hex(0x1D1B16)
}
