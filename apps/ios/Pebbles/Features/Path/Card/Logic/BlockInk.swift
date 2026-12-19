import SwiftUI

/// The emotion's ink on the pulp, stepped until it reads.
enum BlockInk {
    static let minimumContrast = 4.5

    /// The ink's contrast on the pulp: the worst over its grounds.
    static func contrast(_ ink: BlockRGB, on pulp: PulpPalette) -> Double {
        pulp.grounds
            .map { CassetteLayout.contrast(ink.luminance, $0.luminance) }
            .min() ?? 1
    }

    /// The emotion's own colour, deepened (light) or lightened (dark) until it
    /// reaches 4.5:1 on the pulp. Light starts from `shaded`, dark from
    /// `secondary`; `dark_color` is not used (it is near-black in the seed, so
    /// it would read as plain ink). A nil palette or an unreadable hex gives
    /// the pulp's plain ink.
    static func emotion(_ palette: EmotionPalette?, scheme: ColorScheme) -> BlockRGB {
        let pulp = PulpPalette.of(scheme)
        let plain = BlockRGB(pulp.ink)
        guard let palette else { return plain }
        let night = scheme == .dark
        guard var ink = BlockRGB(hex: night ? palette.secondaryHex : palette.shadedHex) else { return plain }
        let target = night ? BlockRGB(0xFFFFFF) : BlockRGB(0x000000)
        var steps = 0
        while contrast(ink, on: pulp) < minimumContrast && steps < maxSteps {
            ink = ink.mixed(toward: target, step)
            steps += 1
        }
        return ink
    }

    private static let step = 0.08
    private static let maxSteps = 12
}
