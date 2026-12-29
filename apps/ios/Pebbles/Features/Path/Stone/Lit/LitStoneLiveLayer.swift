import SwiftUI

/// A live `Canvas` laid out exactly like `LitStoneImage` (#1691): the outline's aspect,
/// unclipped, its origin where the image's body sits, so a layer drawn in it lands on
/// the cached stone to the pixel. The scheme and Low Power Mode are read into the spec's
/// `night` and `flat`, as the image reads them, and the box is the one the cache paints.
/// `margin` is how far the layer's drawing reaches past the box on each side.
struct LitStoneLiveLayer: View {
    let spec: LitStoneSpec
    let margin: (LitStoneSpec, CGSize) -> EdgeInsets
    let draw: (LitStoneSpec, inout GraphicsContext, CGSize, CGFloat) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled

    var body: some View {
        let outline = LitStoneGeometry.outlineBox(spec.size)
        Color.clear
            .aspectRatio(outline.width / outline.height, contentMode: .fit)
            .overlay(alignment: .topLeading) {
                GeometryReader { proxy in
                    layer(box: proxy.size)
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)
                .receive(on: DispatchQueue.main)) { _ in
                lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
            }
            .accessibilityHidden(true)
    }

    @ViewBuilder
    private func layer(box raw: CGSize) -> some View {
        if raw.width > 0, raw.height > 0 {
            let live = LitStoneSpec(size: spec.size, polarity: spec.polarity, palette: spec.palette,
                                    glyph: spec.glyph, seed: spec.seed,
                                    night: colorScheme == .dark, flat: lowPower)
            // The box the cache paints, so the live layer and the image are the same size.
            let box = LitStoneCache.snapped(raw, scale: displayScale)
            let inset = margin(live, box)
            Canvas { context, _ in
                var context = context
                context.translateBy(x: inset.leading, y: inset.top)
                draw(live, &context, box, displayScale)
            }
            .frame(width: inset.leading + box.width + inset.trailing,
                   height: inset.top + box.height + inset.bottom)
            .offset(x: -inset.leading, y: -inset.top)
            .allowsHitTesting(false)
        }
    }
}
