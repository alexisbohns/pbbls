#if DEBUG
import SwiftUI

/// A band wider than the screen, on trial in the lab (#1934). iOS lets a scroll run past its end: the cloth
/// stays on the screen's edge meanwhile, so nothing is ever seen beside it. `settles` stops it on a person.
///
/// It is laid out from left to right in every language, as the cloth is.
struct ClothBandScroll<Cloth: View>: View {
    /// Where each person is on the cloth, from its left.
    let people: [ClosedRange<Double>]
    let settles: Bool
    @ViewBuilder let cloth: Cloth

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            cloth.visualEffect { effect, place in
                let screen = place.bounds(of: .scrollView(axis: .horizontal))?.width ?? 0
                let left = place.frame(in: .scrollView(axis: .horizontal)).minX
                return effect.offset(x: ClothBandStops.hold(left: left, width: place.size.width, screen: screen))
            }
        }
        .scrollTargetBehavior(ClothBandStops(people: settles ? people : []))
        .environment(\.layoutDirection, .leftToRight)
    }
}

/// Where a band's scroll comes to rest. Without anyone, wherever it was going.
struct ClothBandStops: ScrollTargetBehavior {
    let people: [ClosedRange<Double>]

    /// How far inside a person the screen's edge falls for them to read as cut: `CUT` in the package's `row.ts`.
    static let cut = 8.0

    func updateTarget(_ target: inout ScrollTarget, context: TargetContext) {
        target.rect.origin.x = Self.rest(
            near: target.rect.minX, people: people, width: context.contentSize.width,
            screen: context.containerSize.width)
    }

    /// What puts the cloth's end back on the screen's edge, when its left is at `left` on the screen.
    static func hold(left: Double, width: Double, screen: Double) -> Double {
        guard width > screen else { return 0 }
        return min(max(left, screen - width), 0) - left
    }

    static func rest(near x: Double, people: [ClosedRange<Double>], width: Double, screen: Double) -> Double {
        guard !people.isEmpty else { return x }
        return stops(people, width: width, screen: screen).min { abs($0 - x) < abs($1 - x) } ?? x
    }

    /// Both ends, and between them each person whole at the start of the screen, with the first one's room
    /// before them. Someone stays cut at the far edge, which says that there is more: a stop moves for it.
    static func stops(_ people: [ClosedRange<Double>], width: Double, screen: Double) -> [Double] {
        let end = max(0, width - screen)
        guard let room = people.first?.lowerBound else { return [0, end] }
        let between = zip(people, people.dropFirst()).compactMap { before, person -> Double? in
            let stop = person.lowerBound - room
            guard stop < end else { return nil }
            let edge = stop + screen
            if people.contains(where: { $0.lowerBound + cut <= edge && edge <= $0.upperBound - cut }) { return stop }
            // Back to cut the one before the edge, or on to cut the one after, but never into this person
            // nor the one before them.
            let moves = people.flatMap { [$0.upperBound - cut - edge, $0.lowerBound + cut - edge] }
            return moves.map { stop + $0 }
                .filter { before.upperBound <= $0 && $0 <= person.lowerBound }
                .min { abs($0 - stop) < abs($1 - stop) }
        }
        return [0] + between.filter { $0 > 0 && $0 < end } + [end]
    }
}
#endif
