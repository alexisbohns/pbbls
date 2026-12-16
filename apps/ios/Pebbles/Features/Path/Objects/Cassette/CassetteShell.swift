import SwiftUI

/// The cassette's moulded body (#1751, board i5): a rounded rectangle with
/// 3u corners, in units of its width (`u = rect.width / 100`). The foot, the
/// raised trapezoid where the tape meets the head (60u at its base, 46u at
/// its top, 13u tall, centred on the lower edge), is `footPath(in:)`: drawn
/// over the body, it shares its lower edge.
struct CassetteShell: InsettableShape {
    /// Inset for `strokeBorder`, in points; the corners keep the shell's own radius.
    var inset: CGFloat = 0

    func path(in rect: CGRect) -> Path {
        let u = rect.width / 100
        let radius = max(CassetteLayout.corner * u - inset, 0)
        return Path(roundedRect: rect.insetBy(dx: inset, dy: inset), cornerRadius: radius, style: .circular)
    }

    func inset(by amount: CGFloat) -> CassetteShell {
        var shell = self
        shell.inset += amount
        return shell
    }

    /// The foot's widths at its base and its top, and its height, in points.
    struct Foot: Equatable {
        let base: CGFloat
        let top: CGFloat
        let height: CGFloat
    }

    /// The foot's measures for a shell drawn in `rect`.
    static func foot(in rect: CGRect) -> Foot {
        let u = rect.width / 100
        return Foot(base: CassetteLayout.footBase * u, top: CassetteLayout.footTop * u,
                    height: CassetteLayout.footHeight * u)
    }

    /// The foot's trapezoid, standing on the body's lower edge.
    static func footPath(in rect: CGRect) -> Path {
        let foot = foot(in: rect)
        let top = rect.maxY - foot.height
        var path = Path()
        path.move(to: CGPoint(x: rect.midX - foot.base / 2, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.midX - foot.top / 2, y: top))
        path.addLine(to: CGPoint(x: rect.midX + foot.top / 2, y: top))
        path.addLine(to: CGPoint(x: rect.midX + foot.base / 2, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

/// The foot as a shape, for fills and strokes.
struct CassetteFoot: Shape {
    func path(in rect: CGRect) -> Path {
        // Drawn in the body's own frame: the trapezoid stands on its lower edge.
        CassetteShell.footPath(in: rect)
    }
}
