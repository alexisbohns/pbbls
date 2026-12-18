import SwiftUI

/// Part C2 (#1796): the one curve every model's pebble mark lands on (the ink
/// stamp, the postmark, the laid stone). `progress` runs from 0 (absent) to 1
/// (laid): the mark fades in over the first 0.35, falls from 1.6 times its
/// size to a press at 0.96 by `pressAt`, then settles at its size by 1.
/// Pure functions of the progress: no clock, no state. The print drives it.
enum PebbleMarkLanding {
    /// Where the mark is pressed into the object: its smallest.
    static let pressAt = 0.6

    private static let fadeEnd = 0.35
    private static let startScale = 1.6
    private static let pressScale = 0.96

    /// Ramps in over 0–0.35, eased out; 1 from there.
    static func opacity(_ progress: Double) -> Double {
        let x = min(max(progress / fadeEnd, 0), 1)
        return 1 - (1 - x) * (1 - x)
    }

    /// 1.6 → 0.96 by `pressAt`, eased in like a falling stamp; then 0.96 → 1, smoothly.
    static func scale(_ progress: Double) -> CGFloat {
        if progress <= 0 { return startScale }
        if progress >= 1 { return 1 }
        if progress <= pressAt {
            let rest = 1 - progress / pressAt
            return pressScale + (startScale - pressScale) * rest * rest
        }
        let x = (progress - pressAt) / (1 - pressAt)
        return pressScale + (1 - pressScale) * x * x * (3 - 2 * x)
    }
}

extension View {
    /// The mark at `progress` of its landing, scaled about its centre. At
    /// `>= 1` the content is returned untouched, so a sealed object at rest
    /// draws as it did before the landing existed; at `<= 0` it is hidden,
    /// its room kept.
    @ViewBuilder
    func pebbleMarkLanding(_ progress: Double) -> some View {
        if progress >= 1 {
            self
        } else if progress <= 0 {
            hidden()
        } else {
            opacity(PebbleMarkLanding.opacity(progress))
                .scaleEffect(PebbleMarkLanding.scale(progress), anchor: .center)
        }
    }

    /// A model's pebble mark: landing as `context.markLanding` says when the
    /// moment is a pebble; for a moment with no pebble (unsealed), nothing
    /// drawn and its `room` kept, so the object's layout and aspect are the
    /// sealed one's and the mark later lands in its own place.
    @ViewBuilder
    func pebbleMark(sealed: Bool, room: CGSize, landing: Double) -> some View {
        if sealed {
            pebbleMarkLanding(landing)
        } else {
            Color.clear
                .frame(width: room.width, height: room.height)
                .accessibilityHidden(true)
        }
    }
}
