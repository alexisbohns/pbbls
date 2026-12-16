import SwiftUI

/// The cassette's materials (#1751, boards i5 and k3): the magnéto's cream
/// moulded plastic (its ramp, edges, shade and glints, so the cassette reads
/// as the machine's sibling), the label's paper and its printing, the smoked
/// window and the wound tape, the screws and the foot's holes. Physical
/// colours, through `ObjectMaterials.hex`; at night every material is
/// multiplied by `ObjectMaterials.dim`, the inks are not. The pebble's colours
/// (the hubs, the band, the emotion) come from its `StonePalette`.
enum CassettePalette {

    // MARK: - The shell (the magnéto's body)

    static let shellTop = ObjectMaterials.hex(0xFBF6EC)
    static let shellMiddle = ObjectMaterials.hex(0xF2EADC)
    static let shellBottom = ObjectMaterials.hex(0xE6DBC8)
    /// The moulded edge under the shell, near then far.
    static let edgeNear = ObjectMaterials.hex(0xCDBFA8)
    static let edgeFar = ObjectMaterials.hex(0xC4B59B)
    /// The shade that rounds the shell's lower half, and its lit top and side.
    static let shade = ObjectMaterials.hex(0x7A603C, 0.22)
    /// The shade at its deepest, where the shell turns under at its foot (1.5 × `shade`),
    /// and along its lower rim (1.4 ×): their own alphas, never an opacity above 1.
    static let shadeDeep = ObjectMaterials.hex(0x7A603C, 0.33)
    static let shadeRim = ObjectMaterials.hex(0x7A603C, 0.308)
    static let glint = ObjectMaterials.hex(0xFFFFFF, 0.95)
    static let sideGlint = ObjectMaterials.hex(0xFFFFFF, 0.5)
    static let contact = ObjectMaterials.hex(0x463016, 0.18)
    /// The lips of a step or a recess moulded into the shell: dark above, lit below.
    static let recessShade = ObjectMaterials.hex(0x78603C, 0.35)
    static let recessLight = ObjectMaterials.hex(0xFFFFFF, 0.95)

    // MARK: - The foot

    static let footTop = ObjectMaterials.hex(0xE9E0D0)
    static let footBottom = ObjectMaterials.hex(0xDDD1BD)
    static let footEdge = ObjectMaterials.hex(0xB8A88E, 0.8)
    /// The capstan and guide holes, through to the dark inside.
    static let hole = ObjectMaterials.hex(0x2A2420)

    // MARK: - Screws

    static let screwLight = ObjectMaterials.hex(0xE4DCCD)
    static let screwDark = ObjectMaterials.hex(0xB9AE9B)
    static let screwRing = ObjectMaterials.hex(0x9A8E7A)
    static let screwSlot = ObjectMaterials.hex(0x7D725F)

    // MARK: - The label

    static let paper = ObjectMaterials.hex(0xFBFAF6)
    static let paperFoot = ObjectMaterials.hex(0xF3EFE6)
    static let paperEdge = ObjectMaterials.hex(0xD8CFBE)
    /// The printed rule the title is written on.
    static let rule = ObjectMaterials.hex(0xB8AEA0)
    /// The printed side letter.
    static let side = ObjectMaterials.hex(0x1D1B16)
    /// The pen the title is written with, and the date's printing.
    static let pen = ObjectMaterials.hex(0x24252F)
    static let date = ObjectMaterials.hex(0x4A453D)
    /// The light that crosses the band's printing.
    static let bandSheen = ObjectMaterials.hex(0xFFFFFF, 0.12)

    // MARK: - The window (the magnéto's smoked glass)

    static let glassCentre = ObjectMaterials.hex(0x36302A)
    static let glassMiddle = ObjectMaterials.hex(0x211D19)
    static let glassEdge = ObjectMaterials.hex(0x1A1714)
    static let glassDepth = ObjectMaterials.hex(0x000000, 0.55)
    static let glassFoot = ObjectMaterials.hex(0xFFFFFF, 0.1)
    static let glare = ObjectMaterials.hex(0xFFFFFF)
    /// The smoke over the reels: they sit behind the glass.
    static let smoke = ObjectMaterials.hex(0x1A1714, 0.1)

    // MARK: - Tape and reels

    static let tapeLight = ObjectMaterials.hex(0x6B4330)
    static let tapeMiddle = ObjectMaterials.hex(0x45291D)
    static let tapeEdge = ObjectMaterials.hex(0x2B1912)
    static let tapeRing = ObjectMaterials.hex(0x2B1912, 0.3)
    static let hubLight = ObjectMaterials.hex(0xFFFDF8)
    static let hubDark = ObjectMaterials.hex(0xDDD4C4)
    static let hubRing = ObjectMaterials.hex(0xB9B0A2)
    static let hubTooth = ObjectMaterials.hex(0x2A2522)
    static let hubShade = ObjectMaterials.hex(0x000000, 0.3)
    static let hubGlint = ObjectMaterials.hex(0xFFFFFF, 0.45)
}
