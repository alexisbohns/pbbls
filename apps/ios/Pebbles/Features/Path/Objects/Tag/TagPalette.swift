import SwiftUI

/// The tag's materials and inks (#1751, board f2): the kraft card, its
/// reinforcing ring and metal eyelet, the string, the small white print, and
/// the inks struck or written on the kraft. Physical colours, through
/// `ObjectMaterials.hex`; at night the materials are multiplied by
/// `ObjectMaterials.dim`, the inks are not.
enum TagPalette {
    /// The kraft card's gradient at 174°.
    static let kraftTop = ObjectMaterials.hex(0xEFE4CB)
    static let kraftBottom = ObjectMaterials.hex(0xE2D2B0)

    /// The reinforcing ring glued round the hole.
    static let ringLight = ObjectMaterials.hex(0xE8DCC0)
    static let ringDark = ObjectMaterials.hex(0xD9C8A4)
    static let ringHighlight = ObjectMaterials.hex(0xFFFFFF, 0.6)
    static let ringShadow = ObjectMaterials.hex(0x503C1E, 0.25)

    /// The eyelet, from the hole out: the hole, the inner lip, the barrel, its lit rim, the flange, its edge.
    static let eyeletHole = ObjectMaterials.hex(0xE9E0CF)
    static let eyeletLip = ObjectMaterials.hex(0x6F695E)
    static let eyeletBarrel = ObjectMaterials.hex(0xC9C5BC)
    static let eyeletRim = ObjectMaterials.hex(0xF1EFE9)
    static let eyeletFlange = ObjectMaterials.hex(0xA19C92)
    static let eyeletEdge = ObjectMaterials.hex(0x7D786E)
    static let eyeletGlint = ObjectMaterials.hex(0xFFFFFF, 0.85)
    static let eyeletShadow = ObjectMaterials.hex(0x281E14, 0.35)

    /// The string: its fibre, its twist, the knot's strands (a shade deeper),
    /// the knot's core, and the turns seen behind the print.
    static let string = ObjectMaterials.hex(0xC9B48C)
    static let twist = ObjectMaterials.hex(0x9C8762)
    static let knot = ObjectMaterials.hex(0xC3AD84)
    static let knotCore = ObjectMaterials.hex(0xB39D74)
    static let stringBehind = ObjectMaterials.hex(0xA8936C)

    /// The print's paper at 160°, its photo's bed, cut edge and sheen.
    static let printTop = ObjectMaterials.hex(0xFDFCF8)
    static let printBottom = ObjectMaterials.hex(0xF3F0E8)
    static let photoBed = ObjectMaterials.hex(0x222222)
    static let photoEdge = ObjectMaterials.hex(0x000000, 0.18)
    static let sheen = ObjectMaterials.hex(0xFFFFFF, 0.2)

    /// The struck inks: the date stamp and the emotion, berry on kraft.
    static let berry = ObjectMaterials.hex(0x8E4955)
    /// The written title, the printed names, the excerpt.
    static let title = ObjectMaterials.hex(0x262127)
    static let people = ObjectMaterials.hex(0x1D1B16)
    static let excerpt = ObjectMaterials.hex(0x3D372F)
}
