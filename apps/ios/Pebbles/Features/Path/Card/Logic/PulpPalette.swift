import SwiftUI

/// An sRGB colour as numbers, so the pebble block can mix it and measure its
/// contrast without a round trip through `Color`.
struct BlockRGB: Equatable {
    let red: Double
    let green: Double
    let blue: Double

    init(red: Double, green: Double, blue: Double) {
        self.red = red
        self.green = green
        self.blue = blue
    }

    /// From `0xRRGGBB`.
    init(_ value: UInt32) {
        self.init(
            red: Double((value >> 16) & 0xFF) / 255,
            green: Double((value >> 8) & 0xFF) / 255,
            blue: Double(value & 0xFF) / 255)
    }

    /// From `#RRGGBB` or `#RRGGBBAA` (the alpha byte is dropped). Hex digits
    /// only: anything else, a sign included, is `nil`.
    init?(hex: String) {
        var digits = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        if digits.hasPrefix("#") { digits.removeFirst() }
        guard digits.count == 6 || digits.count == 8,
              digits.allSatisfy(\.isHexDigit),
              let value = UInt32(digits, radix: 16) else { return nil }
        self.init(digits.count == 8 ? value >> 8 : value)
    }

    /// WCAG relative luminance.
    var luminance: Double {
        CassetteLayout.luminance(red: red, green: green, blue: blue)
    }

    /// This colour moved `k` (0…1) of the way toward `other`.
    func mixed(toward other: BlockRGB, _ k: Double) -> BlockRGB {
        BlockRGB(
            red: red + (other.red - red) * k,
            green: green + (other.green - green) * k,
            blue: blue + (other.blue - blue) * k)
    }

    /// As a `Color`, through `ObjectMaterials.hex` (the one colour literal
    /// of the objects): channels round to the 8 bits a display shows anyway.
    var color: Color {
        func byte(_ channel: Double) -> UInt32 { UInt32((min(max(channel, 0), 1) * 255).rounded()) }
        return ObjectMaterials.hex(byte(red) << 16 | byte(green) << 8 | byte(blue))
    }
}

/// The moulded pulp of the pebble block, by scheme. Literals go through
/// `ObjectMaterials.hex` (see `PulpPalette.color`), as `TagPalette` does.
///
/// Light is the board's paper pulp. Dark is a proposal for the maintainer to
/// validate on the render: darker and cooler, same hollows.
///
/// - Light: face `0xDED6C6`, hollow `0xD3CBBB`, lip `0xE9E3D6`, shade
///   `0xB9B09E`, ink `0x3B342B`, muted `0x5A5247`.
/// - Dark: face `0x34363A`, hollow `0x2C2D2F`, lip `0x3F4146`, shade
///   `0x1F2022`, ink `0xE6E1D8`, muted `0xB5B0A7`.
///
/// `ink` and `muted` reach 4.5:1 on both `face` and `hollow` (pinned in
/// `BlockInkTests`).
struct PulpPalette: Equatable {
    /// The raised surface of the box.
    let face: UInt32
    /// The hollow a cell is pressed into.
    let hollow: UInt32
    /// The lit rim of a hollow.
    let lip: UInt32
    /// The shadowed rim of a hollow.
    let shade: UInt32
    /// The floor of a figure cut into a hollow: a step below the hollow toward the shade.
    let groove: UInt32
    /// The shadowed top wall of a figure cut into a hollow: darker than the shade.
    let wall: UInt32
    /// The plain ink of values.
    let ink: UInt32
    /// The quieter ink (labels, the empty block's questions).
    let muted: UInt32

    static let light = PulpPalette(
        face: 0xDED6C6, hollow: 0xD3CBBB, lip: 0xE9E3D6, shade: 0xB9B09E, groove: 0xC6BDAA, wall: 0x9E9480,
        ink: 0x3B342B, muted: 0x5A5247)

    static let dark = PulpPalette(
        face: 0x34363A, hollow: 0x2C2D2F, lip: 0x3F4146, shade: 0x1F2022, groove: 0x252628, wall: 0x141516,
        ink: 0xE6E1D8, muted: 0xB5B0A7)

    static func of(_ scheme: ColorScheme) -> PulpPalette {
        scheme == .dark ? .dark : .light
    }

    /// The surfaces text sits on: face and hollow.
    var grounds: [BlockRGB] { [BlockRGB(face), BlockRGB(hollow)] }

    func color(_ value: UInt32) -> Color { ObjectMaterials.hex(value) }
}
