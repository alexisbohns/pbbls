import SwiftUI

/// A band wider than the screen. iOS lets a scroll run past its end: the cloth stays on the screen's edge
/// meanwhile, so nothing is ever seen beside it. It comes to rest with a person whole at the start of the
/// screen, or on one of its ends.
///
/// It is laid out from left to right in every language, as the cloth is.
struct ClothBandScroll<Cloth: View>: View {
    /// Where each person is on the cloth, from its left.
    let people: [ClosedRange<Double>]
    @ViewBuilder let cloth: Cloth

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            cloth.visualEffect { effect, place in
                let screen = place.bounds(of: .scrollView(axis: .horizontal))?.width ?? 0
                let left = place.frame(in: .scrollView(axis: .horizontal)).minX
                return effect.offset(x: ClothBandStops.hold(left: left, width: place.size.width, screen: screen))
            }
        }
        .scrollTargetBehavior(ClothBandStops(people: people))
        .environment(\.layoutDirection, .leftToRight)
    }
}

/// Where a band's scroll comes to rest. Without anyone, wherever it was going.
struct ClothBandStops: ScrollTargetBehavior {
    let people: [ClosedRange<Double>]

    func updateTarget(_ target: inout ScrollTarget, context: TargetContext) {
        target.rect.origin.x = Self.rest(
            near: target.rect.minX, people: people, width: context.contentSize.width,
            screen: context.containerSize.width)
    }

    /// What puts the cloth's end back on the screen's edge, when its left is at `left` on the screen. A cloth
    /// that just shrank to the screen's width may still be scrolled; a narrower one is left where it is laid.
    static func hold(left: Double, width: Double, screen: Double) -> Double {
        // Half a point: the two widths come from two measures.
        guard width > screen - 0.5 else { return 0 }
        return min(max(left, screen - width), 0) - left
    }

    static func rest(near x: Double, people: [ClosedRange<Double>], width: Double, screen: Double) -> Double {
        guard !people.isEmpty else { return x }
        return stops(people, width: width, screen: screen).min { abs($0 - x) < abs($1 - x) } ?? x
    }

    /// Everyone has a stop, at the same place on the screen: where the first one is when nothing has moved.
    /// Whoever is too near the end to get there is seen from the end's own stop. It is `stopsOf` in
    /// `packages/cloth/src/row.ts`, and the tests hold it to the package's answers.
    static func stops(_ people: [ClosedRange<Double>], width: Double, screen: Double) -> [Double] {
        let end = max(0, width - screen)
        let room = people.first?.lowerBound ?? 0
        return people.map { $0.lowerBound - room }.filter { $0 < end } + [end]
    }
}
