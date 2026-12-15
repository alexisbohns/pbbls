import SwiftUI

/// The telegram's materials and inks (#1751, boards h7 and k2): the fibrous
/// form, its printed blue-grey rules and labels, the pasted strips of tape
/// and their black capitals. Physical colours, through `ObjectMaterials.hex`;
/// at night the form and the tape are multiplied by `ObjectMaterials.dim`,
/// the inks are not.
enum TelegramPalette {
    /// The form's stock at 170°.
    static let paperTop = ObjectMaterials.hex(0xF3EEE0)
    static let paperBottom = ObjectMaterials.hex(0xEAE3D0)
    /// The form's cut edge (the board's 0.5 px ring), its lit top and its pressed lip.
    static let paperEdge = ObjectMaterials.hex(0x463A24, 0.28)
    static let edgeLight = ObjectMaterials.hex(0xFFFFFF, 0.7)
    static let paperLip = ObjectMaterials.hex(0xD3C9B4)

    /// The printed form: header, rules and the inner frame.
    static let form = ObjectMaterials.hex(0x3F5569)
    /// The boxes' labels.
    static let label = ObjectMaterials.hex(0x4F6274)
    /// What the office filled in: the figures and the people.
    static let entry = ObjectMaterials.hex(0x1D1B16)

    /// The strip of tape, a shade brighter than the form.
    static let tapeTop = ObjectMaterials.hex(0xFBF8EF)
    static let tapeBottom = ObjectMaterials.hex(0xF4F0E4)
    static let tapeEdge = ObjectMaterials.hex(0x3C301E, 0.25)
    static let tapeShadow = ObjectMaterials.hex(0x281E0F, 0.18)
    /// The message's printed capitals.
    static let tapeInk = ObjectMaterials.hex(0x1D1B16)
}
