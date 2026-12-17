import SwiftUI

/// The old print's materials and inks (#1751, board g6): the white paper, the
/// black frame and its printed edge, the photo's bed, and the inks of the
/// margin. Physical colours, through `ObjectMaterials.hex`; at night the paper
/// and the frame are multiplied by `ObjectMaterials.dim`, the inks are not.
enum OldPrintPalette {
    /// The paper's gradient at 160°: the board's `#F8F6F1 → #F1EEE7` round the brief's `#F4F1EA`.
    static let paperTop = ObjectMaterials.hex(0xF8F6F1)
    static let paper = ObjectMaterials.hex(0xF4F1EA)
    static let paperBottom = ObjectMaterials.hex(0xF1EEE7)
    /// The paper's lit top edge (the board's inset highlight).
    static let edgeLight = ObjectMaterials.hex(0xFFFFFF, 0.95)

    /// The frame: the negative's black border, printed.
    static let frame = ObjectMaterials.hex(0x141210)
    /// The frame's outer hairline.
    static let frameLine = ObjectMaterials.hex(0x000000, 0.3)
    /// The edge markings, printed light in the frame's foot.
    static let edgeInk = ObjectMaterials.hex(0xD8D0C2, 0.85)

    /// The photo's bed before (and around) the picture.
    static let photoBed = ObjectMaterials.hex(0x222222)
    /// The photo's cut edge.
    static let photoEdge = ObjectMaterials.hex(0x000000, 0.4)
    /// The vignette's warm dark, at the corners of the picture.
    static let vignette = ObjectMaterials.hex(0x140F0A, 0.22)
    /// The faint sheen across the picture.
    static let sheen = ObjectMaterials.hex(0xFFFFFF, 0.12)

    /// The title, in mono.
    static let title = ObjectMaterials.hex(0x1F1D18)
    /// The people's names and marks.
    static let people = ObjectMaterials.hex(0x2B2822)
    /// The emotion, in mono.
    static let emotion = ObjectMaterials.hex(0x6A645A)
}
