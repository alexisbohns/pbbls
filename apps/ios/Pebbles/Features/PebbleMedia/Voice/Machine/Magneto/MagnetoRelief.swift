import SwiftUI

/// A CSS `box-shadow` outside a shape, ported as written: the shape grown by
/// `spread`, moved by `x`/`y`, blurred. CSS blur is twice the Gaussian σ,
/// which is what SwiftUI's blur radius takes. Layered behind the shape, one
/// view per shadow, so stacked shadows do not shadow each other.
struct MagnetoCast<S: Shape>: View {
    let shape: S
    let color: Color
    var x: CGFloat = 0
    var y: CGFloat = 0
    var blur: CGFloat = 0
    var spread: CGFloat = 0

    var body: some View {
        shape.fill(color)
            .padding(-spread)
            .offset(x: x, y: y)
            .blur(radius: blur / 2)
    }
}

/// A CSS inset `box-shadow`: everything outside the shape, moved and blurred,
/// seen only inside the shape.
struct MagnetoInset<S: Shape>: View {
    let shape: S
    let color: Color
    var x: CGFloat = 0
    var y: CGFloat = 0
    var blur: CGFloat = 0

    private var margin: CGFloat { blur * 2 + abs(x) + abs(y) + 4 }

    var body: some View {
        Color.clear
            .overlay {
                MagnetoOutside(shape: shape, margin: margin)
                    .fill(color, style: FillStyle(eoFill: true))
                    .padding(-margin)
                    .offset(x: x, y: y)
                    .blur(radius: blur / 2)
            }
            .mask(shape)
    }
}

/// A frame with `shape` cut out of it, `margin` in from each side: the
/// "outside" an inset shadow is cast from.
private struct MagnetoOutside<S: Shape>: Shape {
    let shape: S
    let margin: CGFloat

    func path(in rect: CGRect) -> Path {
        var path = Path(rect)
        path.addPath(shape.path(in: rect.insetBy(dx: margin, dy: margin)))
        return path
    }
}
