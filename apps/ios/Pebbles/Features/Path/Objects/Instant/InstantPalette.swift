import SwiftUI

/// The instant print's materials and inks (#1751, board l1 prise 1): the
/// print's matte white, the photo's dark bed, and the three inks written in
/// its bottom margin. Physical colours, through `ObjectMaterials.hex`; at
/// night the paper is multiplied by `ObjectMaterials.dim`, the inks are not.
enum InstantPalette {
    /// The paper's gradient at 172°: `#FBFAF6 → #F5F3EC (70 %) → #F1EFE7`.
    static let paperTop = ObjectMaterials.hex(0xFBFAF6)
    static let paperMiddle = ObjectMaterials.hex(0xF5F3EC)
    static let paperBottom = ObjectMaterials.hex(0xF1EFE7)
    /// The print's lit top edge and its lit sides (the board's inset highlights).
    static let edgeLight = ObjectMaterials.hex(0xFFFFFF, 0.95)
    /// The print's lower edge, turned from the light.
    static let edgeShade = ObjectMaterials.hex(0x000000, 0.06)

    /// The photo's window before (and around) the picture.
    static let photoBed = ObjectMaterials.hex(0x1D1B18)
    /// The window's cut edge and its inner shade.
    static let photoEdge = ObjectMaterials.hex(0x000000, 0.45)
    static let photoShade = ObjectMaterials.hex(0x000000, 0.35)
    /// The vignette's warm dark, at the corners of the picture.
    static let vignette = ObjectMaterials.hex(0x1E140A, 0.2)
    /// The glossy sheen across the picture.
    static let sheen = ObjectMaterials.hex(0xFFFFFF, 0.2)

    /// The title in the hand.
    static let title = ObjectMaterials.hex(0x1D1B16)
    /// The date, in mono.
    static let date = ObjectMaterials.hex(0x4A463E)
    /// The people's names and marks.
    static let people = ObjectMaterials.hex(0x2B2822)
}
