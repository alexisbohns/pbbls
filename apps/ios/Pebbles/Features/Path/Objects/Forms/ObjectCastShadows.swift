import SwiftUI

/// One of an object's cast shadows on the ground (#1751), in units of the
/// object's width (`u`): its opacity on the scheme's cast colour
/// (`ObjectMaterials.cast`), its blur radius, its offset, and how far the
/// shape casting it is inset (a deep shadow is cast by a smaller sheet, the
/// boards' negative spread).
struct ObjectShadowLayer: Equatable {
    var opacity: Double
    var radius: CGFloat
    var x: CGFloat
    var y: CGFloat
    var inset: CGFloat

    init(opacity: Double, radius: CGFloat, x: CGFloat = 0, y: CGFloat, inset: CGFloat = 0) {
        self.opacity = opacity
        self.radius = radius
        self.x = x
        self.y = y
        self.inset = inset
    }

    /// A shadow this tight is a contact line, under a point at the Path's
    /// widths: drawn as an offset fill, not a blur (a blur that small costs a
    /// pass and shows nothing a fill does not).
    static let contactRadius: CGFloat = 0.15

    var isContact: Bool { radius <= Self.contactRadius }

    /// How far a blur reaches past its shape, in radii: past two radii a
    /// soft shadow is at most one or two levels of 255 over the ground
    /// (measured on screen for every model, by day and by night), so the
    /// raster cuts nothing that shows.
    static let reach: CGFloat = 2

    /// The room a raster must take round its object (`objectRaster(room:)`)
    /// so none of `layers` is clipped, plus `extra` (a tilt, a part that sticks
    /// out). Leading and trailing take the larger of the two sides, so the
    /// room holds under either layout direction.
    static func room(for layers: [ObjectShadowLayer], u: CGFloat, extra: EdgeInsets = .init()) -> EdgeInsets {
        var top: CGFloat = 0, bottom: CGFloat = 0, side: CGFloat = 0
        for layer in layers {
            let blur = layer.isContact ? 0 : reach * layer.radius
            top = max(top, blur - layer.y - layer.inset)
            bottom = max(bottom, blur + layer.y - layer.inset)
            side = max(side, blur + abs(layer.x) - layer.inset)
        }
        return EdgeInsets(top: top * u + extra.top, leading: side * u + extra.leading,
                          bottom: bottom * u + extra.bottom, trailing: side * u + extra.trailing)
    }
}

/// An object's cast shadows, to lay behind it (`.background`): each layer is
/// `shape` filled with `fill` (hidden under the object) casting one soft
/// shadow in the scheme's cast colour; a contact layer is the cast colour
/// itself, offset. Nothing animates; composited once by the object's raster.
func objectCastShadows<S: Shape>(_ shape: S, fill: Color, layers: [ObjectShadowLayer], u: CGFloat,
                                 scheme: ColorScheme) -> some View {
    let cast = ObjectMaterials.cast(scheme)
    return ZStack {
        ForEach(layers.indices, id: \.self) { index in
            let layer = layers[index]
            if layer.isContact {
                shape.fill(cast.opacity(layer.opacity))
                    .padding(layer.inset * u)
                    .offset(x: layer.x * u, y: layer.y * u)
            } else {
                shape.fill(fill)
                    .padding(layer.inset * u)
                    .shadow(color: cast.opacity(layer.opacity), radius: layer.radius * u, x: layer.x * u,
                            y: layer.y * u)
            }
        }
    }
    .allowsHitTesting(false)
    .accessibilityHidden(true)
}
