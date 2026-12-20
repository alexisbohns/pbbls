import Foundation
import SwiftUI

/// Which palette slot each colour role takes, and at what opacity. The palette
/// itself is chosen on the page; the tones only say "body is `dark`".
struct StoneTones: Equatable, Codable {
    struct Pick: Equatable, Codable {
        var slot: StonePalette.Slot
        var opacity: Double
    }

    var body: Pick
    var ink: Pick
    var lipLight: Pick
    var lipShadow: Pick

    /// Straight (non-premultiplied) RGB for the shader.
    func rgb(_ pick: Pick, in palette: StonePalette, scheme: ColorScheme) -> SIMD3<Float> {
        palette.rgb(pick.slot, scheme: scheme)
    }

    func color(_ pick: Pick, in palette: StonePalette) -> Color {
        palette.color(pick.slot).opacity(pick.opacity)
    }
}
