import SwiftUI

/// The magnéto's own materials: cream moulded plastic, smoked glass, wound
/// tape, reel metal and the key caps. Every value is ported from object a1 of
/// `docs/superpowers/specs/assets/2026-12-10-voice-machine-magneto.html`.
///
/// The one deliberate exception to `Color.pebbles` roles (allowlisted in
/// `ThemeLiteralsTests`): these are physical materials, not chrome. The record
/// key takes `Color.pebbles.primary` and the near-the-cap digits
/// `Color.pebbles.error`; everything else lives here.
///
/// Light and night share the materials, as in the prototype: at night the body
/// is dimmed (`nightDim`, the prototype's `brightness(.94)`) and its cast
/// shadows deepen (`cast(_:)`).
enum MagnetoPalette {

    /// An sRGB colour from `0xRRGGBB`.
    static func hex(_ value: UInt32, _ opacity: Double = 1) -> Color {
        Color(.sRGB, red: channel(value, 16), green: channel(value, 8), blue: channel(value, 0), opacity: opacity)
    }

    private static func channel(_ value: UInt32, _ shift: UInt32) -> Double {
        Double((value >> shift) & 0xFF) / 255
    }

    // MARK: - Light and night

    /// The body's long shadow on the ground (`--cast`).
    static func cast(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? hex(0x000000, 0.62) : hex(0x463016, 0.30)
    }

    /// Multiplied over the whole body at night; white (no change) by day.
    static func dim(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? hex(0xF0F0F0) : hex(0xFFFFFF)
    }

    // MARK: - Body

    static let bodyTop = hex(0xFBF6EC)
    static let bodyMiddle = hex(0xF2EADC)
    static let bodyBottom = hex(0xE6DBC8)
    static let bodyGlint = hex(0xFFFFFF, 0.95)
    static let bodySideGlint = hex(0xFFFFFF, 0.5)
    static let bodyShade = hex(0x7A603C, 0.22)
    /// The moulded edge under the body, near then far.
    static let bodyEdgeNear = hex(0xCDBFA8)
    static let bodyEdgeFar = hex(0xC4B59B)
    static let bodyContact = hex(0x463016, 0.18)

    // MARK: - Window

    static let glassCentre = hex(0x36302A)
    static let glassMiddle = hex(0x211D19)
    static let glassEdge = hex(0x1A1714)
    static let glassDepth = hex(0x000000, 0.6)
    static let glassFoot = hex(0xFFFFFF, 0.07)
    static let glare = hex(0xFFFFFF)
    /// The lips of a recess cut into the body: dark above, lit below.
    static let recessShade = hex(0x78603C, 0.35)
    static let recessShadeSoft = hex(0x78603C, 0.30)
    static let recessLight = hex(0xFFFFFF, 0.95)
    static let screwLight = hex(0x5A5149)
    static let screwDark = hex(0x2A2520)
    static let screwRing = hex(0x000000, 0.5)

    // MARK: - Tape

    static let tapeLight = hex(0x3C2C22)
    static let tapeDark = hex(0x33251D)
    static let tapePath = hex(0x3A2A20)
    static let packEdge = hex(0x000000, 0.6)
    static let packDepth = hex(0x000000, 0.4)
    static let rollerFace = hex(0xCFC8BC)
    static let rollerRing = hex(0x6F685E)
    static let headTop = hex(0xD9D3C8)
    static let headBottom = hex(0x9C958A)
    static let headGlint = hex(0xFFFFFF, 0.7)
    static let headShadow = hex(0x000000, 0.5)

    // MARK: - Reels

    static let reelLight = hex(0xFFFCF6)
    static let reelMiddle = hex(0xF1E9DC)
    static let reelEdge = hex(0xD8CCB8)
    static let reelRim = hex(0xFFFFFF, 0.8)
    static let reelOutline = hex(0xB9AB94)
    static let reelLip = hex(0xCFC3AF, 0.55)
    static let reelShadow = hex(0x000000, 0.55)
    static let hubLight = hex(0xB56A78)
    static let hubDark = hex(0x7A3A46)
    static let hubRing = hex(0x5E2C36)
    static let hubWell = hex(0x26201C)
    static let hubTab = hex(0x8E4955)
    static let spindle = hex(0xB4ACA0)
    static let spindleRing = hex(0x6E665C)
    static let hubGlint = hex(0xFFFFFF, 0.45)

    // MARK: - Grille

    static let grilleSlot = hex(0x3A332B)
    static let grilleDepth = hex(0x000000, 0.6)
    static let grilleLip = hex(0xFFFFFF, 0.9)

    // MARK: - Display

    static let displayTop = hex(0x2A2520)
    static let displayBottom = hex(0x1E1B17)
    static let displayDepth = hex(0x000000, 0.6)
    static let digits = hex(0xF1E7D4)
    static let digitsRecording = hex(0xF4BDC7)
    static let caption = hex(0xA89C8A)
    static let lampOffLight = hex(0x5A4148)
    static let lampOffDark = hex(0x3A2A2E)
    static let lampDepth = hex(0x000000, 0.6)
    static let lampOnCore = hex(0xF3B7C1)
    static let lampOnMiddle = hex(0xC2697A)
    static let lampOnEdge = hex(0x8E4955)
    static let lampGlowNear = hex(0xD66E82, 0.6)
    static let lampGlowFar = hex(0x8E4955, 0.35)

    // MARK: - Key tray

    static let trayTop = hex(0xDDD1BD)
    static let trayBottom = hex(0xE9E0D0)
    static let trayDepth = hex(0x6E5430, 0.30)
    static let trayFoot = hex(0xFFFFFF, 0.7)
    static let trayLip = hex(0xFFFFFF, 0.9)

    // MARK: - Keys

    static let keyInk = hex(0x4A4239)
    static let keyInkDisabled = hex(0x4A4239, 0.28)
    static let keyTop = hex(0xF6F0E6)
    static let keyMiddle = hex(0xE8DFD0)
    static let keyBottom = hex(0xDBD0BE)
    static let keyGlint = hex(0xFFFFFF)
    static let keyGlintDown = hex(0xFFFFFF, 0.7)
    static let keyShade = hex(0x6E5430, 0.18)
    static let keyShadeDown = hex(0x6E5430, 0.2)
    static let keySkirt = hex(0xB8A88E)
    static let keyContact = hex(0x463016, 0.28)
    static let keyContactDown = hex(0x463016, 0.35)
    static let keyCast = hex(0x463016, 0.22)
    static let keyCastDown = hex(0x463016, 0.15)

    // MARK: - Record key (its face is `Color.pebbles.primary`)

    static let recordInk = hex(0xF8E6E9)
    static let recordInkDisabled = hex(0xF8E6E9, 0.45)
    static let recordInkGlow = hex(0xFFD3DB)
    /// Light over the primary face at the top, a little at the middle, shade at the foot.
    static let recordSheenTop = hex(0xFFFFFF, 0.2)
    static let recordSheenMiddle = hex(0xFFFFFF, 0.05)
    static let recordSheenFoot = hex(0x000000, 0.1)
    static let recordGlint = hex(0xFFDCE2, 0.55)
    static let recordGlintDown = hex(0xFFDCE2, 0.35)
    static let recordShade = hex(0x3C141E, 0.3)
    static let recordSkirt = hex(0x5E2C36)
    static let recordContact = hex(0x461E1E, 0.3)
    static let recordContactDown = hex(0x461E1E, 0.4)
    static let recordCast = hex(0x461E1E, 0.25)
    static let recordGlow = hex(0xBE6072, 0.45)
}
