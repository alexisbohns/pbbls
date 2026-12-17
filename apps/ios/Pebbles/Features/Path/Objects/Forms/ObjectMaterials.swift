import SwiftUI

/// The physical materials every moment object shares (#1751): the one hex
/// builder the models' palettes name their paper, kraft, plastic, string and
/// metal through, the night's dim and the cast shadow, and the few materials
/// the shared parts draw (the grain's inks, the silver print's tone).
///
/// The one deliberate exception to `Color.pebbles` roles for moment objects
/// (allowlisted in `ThemeLiteralsTests`): these are materials, not chrome.
/// Inks and chrome stay on `Color.pebbles` roles; the pebble's colour on its
/// `StonePalette`.
///
/// Light and night share the materials, as the magnéto does: at night a
/// material is multiplied by `dim(_:)` and its cast shadow deepens (`cast(_:)`).
enum ObjectMaterials {

    /// An sRGB colour from `0xRRGGBB`: the only colour literal of the moment objects.
    static func hex(_ value: UInt32, _ opacity: Double = 1) -> Color {
        Color(.sRGB, red: channel(value, 16), green: channel(value, 8), blue: channel(value, 0), opacity: opacity)
    }

    private static func channel(_ value: UInt32, _ shift: UInt32) -> Double {
        Double((value >> shift) & 0xFF) / 255
    }

    // MARK: - Light and night

    /// Multiplied over a material at night; white (no change) by day.
    static func dim(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? hex(0xDBDBDB) : hex(0xFFFFFF)
    }

    /// An object's shadow on the ground: the magnéto's `--cast`.
    static func cast(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? hex(0x000000, 0.62) : hex(0x463016, 0.30)
    }

    // MARK: - Shared materials

    /// The paper grain's ink: the board's `--grain` colour matrix (.1, .08, .05).
    static let grainInk = hex(0x1A140D)
    /// The fibre's ink: the board's `--fibre` (.2, .18, .15).
    static let fibreInk = hex(0x332E26)
    /// The kraft's ink: the board's `--kraft` (.25, .15, .06).
    static let kraftInk = hex(0x40260F)
    /// Kraft's lighter hairs, laid over its multiplied grain.
    static let kraftLight = hex(0xF4E6CB)
    /// Moulded plastic's grain: a cool near-black, so a cassette shell does not read as paper.
    static let plasticInk = hex(0x14161A)
    /// The silver print's warm tone, multiplied at 13 % (the board's `sepia(.13)`).
    static let sepia = hex(0x704214)
}
