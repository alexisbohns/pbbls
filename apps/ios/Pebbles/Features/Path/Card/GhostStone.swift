import SwiftUI

/// The stone its card will carry, as a dashed outline: a medium neutral pebble,
/// whatever comes. The valence picker draws it for a stone not chosen yet.
struct GhostStone: View {
    var width: CGFloat = 64

    var body: some View {
        let stone = CardLayout.versoStoneSize(.medium)
        Canvas { context, size in
            let style = StrokeStyle(lineWidth: 1.25, dash: [4, 4])
            guard let outline = StoneRingGeometry.forStone(.neutralMedium)?.outline,
                  !outline.boundingRect.isEmpty else {
                context.stroke(Path(ellipseIn: CGRect(origin: .zero, size: size).insetBy(dx: 1, dy: 1)),
                               with: .color(Color.pebbles.outline), style: style)
                return
            }
            let box = outline.boundingRect
            let scale = min((size.width - 2) / box.width, (size.height - 2) / box.height)
            let fitted = outline.applying(CGAffineTransform(translationX: -box.minX, y: -box.minY)
                .concatenating(CGAffineTransform(scaleX: scale, y: scale))
                .concatenating(CGAffineTransform(translationX: 1, y: 1)))
            context.stroke(fitted, with: .color(Color.pebbles.outline), style: style)
        }
        .frame(width: width, height: width * stone.height / stone.width)
        .accessibilityHidden(true)
    }
}
