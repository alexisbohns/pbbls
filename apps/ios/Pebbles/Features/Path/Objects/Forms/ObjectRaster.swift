import SwiftUI

extension View {
    /// A moment object's last modifier (#1751), applied after its
    /// accessibility modifiers (`objectImage(label:)`), as every model does:
    /// `.drawingGroup()`, so an object at rest is one
    /// layer while the Path scrolls. The multiply grain, the silver photo's
    /// tone and every blend inside the object are composited once into that
    /// layer, never per frame.
    ///
    /// `drawingGroup` clips to the view's bounds: whatever falls past the
    /// object (its cast shadows, a tilted part, a laid stone's shadow) must lie
    /// inside `room`. The raster is padded by `room`, flattened, then unpadded,
    /// so the room grows the layer, never the layout; content drawn inside the
    /// room survives (verified by the tag's tilted shadow and the laid stone).
    /// Derive the room from the shadows themselves (`ObjectShadowLayer.room`).
    /// Each side is rounded up to a whole point, so the layer keeps the
    /// object on the pixel grid whatever its width.
    ///
    /// Cost: an offscreen buffer of about (width + leading + trailing) ×
    /// (height + top + bottom) × scale² × 4 bytes per visible object (a
    /// 340 × 220 pt object at 3× is about 2.7 MB before its room), freed when
    /// the object scrolls away. Use it once per object, never on a part of one.
    func objectRaster(room: EdgeInsets) -> some View {
        let room = EdgeInsets(top: room.top.rounded(.up), leading: room.leading.rounded(.up),
                              bottom: room.bottom.rounded(.up), trailing: room.trailing.rounded(.up))
        return padding(room)
            .drawingGroup()
            .padding(EdgeInsets(top: -room.top, leading: -room.leading, bottom: -room.bottom,
                                trailing: -room.trailing))
    }

    /// `objectRaster(room:)` for an object that draws nothing past its bounds.
    func objectRaster() -> some View {
        objectRaster(room: EdgeInsets())
    }

    /// A moment object read as one picture: its parts hidden, the model's
    /// sentence (`ObjectSpeech.label`) as its label, the image trait.
    func objectImage(label: String) -> some View {
        accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: label))
            .accessibilityAddTraits(.isImage)
    }
}
