#if DEBUG
import UIKit

/// The lab's sample photos, drawn in code once (the app bundles no sample
/// photo, and the lab never reaches the network): a seawall at the end of the
/// day, with a horizon, a low sun and its path on the water, hills, rocks and a
/// post, and a fine grain, so a print can be judged for light, cropping and
/// detail. One image per ratio, 2:3 and 3:2, at 400 × 600 (the opened print
/// is about 330 pt wide), its grain one small tiled image, served by path through
/// `SpineSnapSource.images`. Colours are Core Graphics sRGB values: this is a
/// photograph's content, not the app's chrome.
enum MomentObjectLabPhotos {
    static let portraitPath = "lab/moment-object-portrait.jpg"
    static let landscapePath = "lab/moment-object-landscape.jpg"

    static let source: SpineSnapSource = .images([
        portraitPath: scene(CGSize(width: 400, height: 600)),
        landscapePath: scene(CGSize(width: 600, height: 400))
    ])

    private static func rgb(_ hex: UInt32, _ alpha: CGFloat = 1) -> CGColor {
        CGColor(srgbRed: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                blue: CGFloat(hex & 0xFF) / 255, alpha: alpha)
    }

    private static func gradient(_ stops: [(UInt32, CGFloat)]) -> CGGradient? {
        CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB),
                   colors: stops.map { rgb($0.0) } as CFArray, locations: stops.map(\.1))
    }

    /// Where the scene's parts sit in an image of a given size.
    private struct Frame {
        let width: CGFloat
        let height: CGFloat
        let horizon: CGFloat
        let sun: CGPoint

        init(_ size: CGSize) {
            width = size.width
            height = size.height
            horizon = height * (height > width ? 0.56 : 0.54)
            sun = CGPoint(x: width * 0.68, y: horizon - min(width, height) * 0.12)
        }
    }

    private static func scene(_ size: CGSize) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: size, format: format).image { renderer in
            let context = renderer.cgContext
            let frame = Frame(size)
            var generator = Lcg(seed: 0x5EA_3A11)
            sky(context, frame)
            hills(context, frame, Ridge(rise: frame.height * 0.07, waves: 3.2, phase: 0.4), colour: rgb(0x6F6F8F))
            hills(context, frame, Ridge(rise: frame.height * 0.04, waves: 5.1, phase: 1.7), colour: rgb(0x4B4E6E))
            sea(context, frame, generator: &generator)
            foreground(context, frame)
            grain(context)
        }
    }

    /// The sky: deep blue at the top to a warm band on the horizon, the sun's
    /// glow and disc, and a thin cloud bank across it.
    private static func sky(_ context: CGContext, _ frame: Frame) {
        if let sky = gradient([(0x24416B, 0), (0x5D7FA6, 0.45), (0xE9A974, 0.9), (0xF6C98E, 1)]) {
            context.drawLinearGradient(sky, start: .zero, end: CGPoint(x: 0, y: frame.horizon), options: [])
        }
        let short = min(frame.width, frame.height)
        if let glow = CGGradient(colorsSpace: CGColorSpace(name: CGColorSpace.sRGB),
                                 colors: [rgb(0xFFF1C9, 0.95), rgb(0xFFD58A, 0.35), rgb(0xF6C98E, 0)] as CFArray,
                                 locations: [0, 0.25, 1]) {
            context.saveGState()
            context.clip(to: CGRect(x: 0, y: 0, width: frame.width, height: frame.horizon))
            context.drawRadialGradient(glow, startCenter: frame.sun, startRadius: 0, endCenter: frame.sun,
                                       endRadius: short * 0.45, options: [])
            context.restoreGState()
        }
        let disc = short * 0.045
        context.setFillColor(rgb(0xFFF6E0))
        context.fillEllipse(in: CGRect(x: frame.sun.x - disc, y: frame.sun.y - disc, width: disc * 2, height: disc * 2))
        context.setFillColor(rgb(0x9A7A86, 0.55))
        for index in 0..<5 {
            let y = frame.horizon * (0.62 + CGFloat(index) * 0.035)
            let x = frame.width * (0.2 + CGFloat(index % 3) * 0.22)
            context.fillEllipse(in: CGRect(x: x, y: y, width: frame.width * 0.42, height: frame.height * 0.012))
        }
    }

    /// A ridge's height over the horizon, its number of waves across the image and their phase.
    private struct Ridge {
        let rise: CGFloat
        let waves: CGFloat
        let phase: CGFloat
    }

    /// A range of hills: a sine ridge over the horizon, filled down to it.
    private static func hills(_ context: CGContext, _ frame: Frame, _ range: Ridge, colour: CGColor) {
        let path = CGMutablePath()
        path.move(to: CGPoint(x: 0, y: frame.horizon))
        for step in 0...64 {
            let angle = CGFloat(step) / 64 * range.waves * 2 * .pi + range.phase
            let ridge = (0.55 + 0.45 * sin(angle)) * (0.7 + 0.3 * sin(angle * 2.3 + 1))
            path.addLine(to: CGPoint(x: frame.width * CGFloat(step) / 64, y: frame.horizon - range.rise * ridge))
        }
        path.addLine(to: CGPoint(x: frame.width, y: frame.horizon))
        path.closeSubpath()
        context.addPath(path)
        context.setFillColor(colour)
        context.fillPath()
    }

    /// The sea, darker towards the viewer, and the sun's path on it: short
    /// bright strokes that widen as they come closer.
    private static func sea(_ context: CGContext, _ frame: Frame, generator: inout Lcg) {
        let depthSpan = frame.height - frame.horizon
        if let sea = gradient([(0xC58F6E, 0), (0x5A6F8A, 0.18), (0x2E4561, 0.6), (0x1A2A3D, 1)]) {
            context.saveGState()
            context.clip(to: CGRect(x: 0, y: frame.horizon, width: frame.width, height: depthSpan))
            context.drawLinearGradient(sea, start: CGPoint(x: 0, y: frame.horizon),
                                       end: CGPoint(x: 0, y: frame.height), options: [])
            context.restoreGState()
        }
        for _ in 0..<140 {
            let depth = generator.unit()
            let y = frame.horizon + depthSpan * 0.8 * depth * depth + 2
            let spread = frame.width * (0.03 + 0.16 * depth)
            let x = frame.sun.x + (generator.unit() - 0.5) * 2 * spread
            let length = frame.width * (0.01 + 0.05 * depth) * (0.5 + generator.unit())
            context.setFillColor(rgb(0xFFE2A8, 0.35 + 0.5 * (1 - depth)))
            context.fill(CGRect(x: x - length / 2, y: y, width: length, height: 1 + 2 * depth))
        }
    }

    /// The seawall's rocks in the foreground, and a mooring post lit on one side.
    private static func foreground(_ context: CGContext, _ frame: Frame) {
        context.setFillColor(rgb(0x14161C))
        let ground = frame.height * 0.86
        context.fill(CGRect(x: 0, y: ground, width: frame.width, height: frame.height - ground))
        for index in 0..<9 {
            let radius = frame.width * (0.06 + 0.03 * CGFloat(index % 4))
            let x = frame.width * (CGFloat(index) / 8) - radius * 0.6
            context.fillEllipse(in: CGRect(x: x, y: ground - radius * 0.55, width: radius * 2.1,
                                           height: radius * 1.3))
        }
        context.setFillColor(rgb(0x241D1A))
        let post = CGRect(x: frame.width * 0.22, y: frame.horizon + (frame.height - frame.horizon) * 0.32,
                          width: frame.width * 0.022, height: frame.height * 0.3)
        context.fill(post)
        context.setFillColor(rgb(0xF2B880, 0.5))
        context.fill(CGRect(x: post.maxX - post.width * 0.25, y: post.minY, width: post.width * 0.25,
                            height: post.height))
    }

    /// Grain: a 64 px tile, one pixel in five lifted or pressed a little,
    /// made once and laid over the whole image.
    private static let grainTile: CGImage? = {
        let side = 64
        var generator = Lcg(seed: 0x6A_A1)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format).image { renderer in
            for _ in 0..<(side * side / 5) {
                let x = (generator.unit() * CGFloat(side)).rounded(.down)
                let y = (generator.unit() * CGFloat(side)).rounded(.down)
                renderer.cgContext.setFillColor(generator.unit() < 0.5 ? rgb(0xFFFFFF, 0.07) : rgb(0x000000, 0.09))
                renderer.cgContext.fill(CGRect(x: x, y: y, width: 1, height: 1))
            }
        }.cgImage
    }()

    private static func grain(_ context: CGContext) {
        guard let tile = grainTile else { return }
        context.draw(tile, in: CGRect(x: 0, y: 0, width: tile.width, height: tile.height), byTiling: true)
    }

    /// A fixed linear congruential generator, so the photos are the same on every run.
    private struct Lcg {
        var state: UInt64

        init(seed: UInt64) { state = seed }

        mutating func unit() -> CGFloat {
            state = state &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
            return CGFloat(state >> 11) / CGFloat(UInt64(1) << 53)
        }
    }
}
#endif
