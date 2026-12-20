import SwiftUI

/// A length of tape cut by scissors: a rectangle whose ends lean by `cuts`.
struct CutTapeShape: Shape {
    var cuts: TapeCuts

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + cuts.leadingTop, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX - cuts.trailingTop, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX - cuts.trailingBottom, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX + cuts.leadingBottom, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

/// A piece of masking tape torn at both ends: straight factory edges along
/// its length, each end a zigzag through its profile's insets (`DayTagMarks.tear`).
struct TornTapeShape: Shape {
    var leading: [CGFloat]
    var trailing: [CGFloat]

    func path(in rect: CGRect) -> Path {
        var path = Path()
        func y(_ index: Int, of count: Int) -> CGFloat {
            rect.minY + rect.height * CGFloat(index) / CGFloat(max(count - 1, 1))
        }
        let lead = leading.isEmpty ? [0, 0] : leading
        let trail = trailing.isEmpty ? [0, 0] : trailing
        path.move(to: CGPoint(x: rect.minX + lead[0], y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX - trail[0], y: rect.minY))
        for index in trail.indices.dropFirst() {
            path.addLine(to: CGPoint(x: rect.maxX - trail[index], y: y(index, of: trail.count)))
        }
        path.addLine(to: CGPoint(x: rect.minX + lead[lead.count - 1], y: rect.maxY))
        for index in lead.indices.reversed().dropFirst() {
            path.addLine(to: CGPoint(x: rect.minX + lead[index], y: y(index, of: lead.count)))
        }
        path.closeSubpath()
        return path
    }
}

/// A photo corner: a right triangle whose right angle sits at the rect's
/// `corner`, its two legs along the rect's edges, its long side the pocket's mouth.
struct PhotoCornerShape: Shape {
    enum Corner { case topLeading, topTrailing, bottomTrailing, bottomLeading }

    var corner: Corner
    /// Only the long side: the fold of the pocket's mouth, to stroke in light.
    var mouthOnly = false

    func path(in rect: CGRect) -> Path {
        let points: [CGPoint]
        switch corner {
        case .topLeading:
            points = [CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                      CGPoint(x: rect.minX, y: rect.maxY)]
        case .topTrailing:
            points = [CGPoint(x: rect.maxX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.maxY),
                      CGPoint(x: rect.minX, y: rect.minY)]
        case .bottomTrailing:
            points = [CGPoint(x: rect.maxX, y: rect.maxY), CGPoint(x: rect.minX, y: rect.maxY),
                      CGPoint(x: rect.maxX, y: rect.minY)]
        case .bottomLeading:
            points = [CGPoint(x: rect.minX, y: rect.maxY), CGPoint(x: rect.minX, y: rect.minY),
                      CGPoint(x: rect.maxX, y: rect.maxY)]
        }
        var path = Path()
        if mouthOnly {
            path.move(to: points[1])
            path.addLine(to: points[2])
            return path
        }
        path.addLines(points)
        path.closeSubpath()
        return path
    }
}
