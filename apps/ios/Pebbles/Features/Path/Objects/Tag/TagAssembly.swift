import CoreGraphics
import SwiftUI

/// The tag's assembly (#1751, board f2 "la ficelle"), in units of the
/// object's width (`u = width / 100`, so `size.width == 100`).
///
/// - Without a photo: the tag alone, 72u wide and centred, so a page is not
///   filled with kraft, under the loop of its string, which rises 22 tag units
///   above it (`loop`).
/// - With a photo: a small white-bordered print at (6, 6), the photo fitted
///   in a 71u × 66u box at its ratio (clamped to 0.5…2), and the tag, 52u
///   wide, at `x = 43`, hanging from the print's lower edge
///   (`y = max(print.maxY − 16, 30)`). The object ends at the tag's foot.
///
/// The print is drawn at −1.5° and the tag at +4° inside these upright
/// rectangles (`printTilt`, `tagTilt`): the layout frame the hosts measure
/// stays straight. The tag's own measures are in tag units, `t = tag.width / 100`.
enum TagAssembly {
    struct Layout: Equatable {
        let size: CGSize
        /// The print, border included; nil without a photo.
        let print: CGRect?
        let tag: CGRect
        /// True when the string rises from the eyelet in a loop (no photo).
        let loop: Bool

        /// The same assembly seen in a mirror, for right-to-left: rects flipped across the width.
        var mirrored: Layout {
            func flip(_ rect: CGRect) -> CGRect {
                CGRect(x: size.width - rect.maxX, y: rect.minY, width: rect.width, height: rect.height)
            }
            return Layout(size: size, print: print.map(flip), tag: flip(tag), loop: loop)
        }
    }

    /// The tag's height over its width (board f2: 276 / 176).
    static let tagShape: CGFloat = 1.57
    /// The lone tag's width, and its loop's rise above it, in tag units.
    static let loneTagWidth: CGFloat = 72
    static let loopRise: CGFloat = 22
    /// The photo's box inside the print, and the print's white border.
    static let photoBox = CGSize(width: 71, height: 66)
    static let border: CGFloat = 2.4
    static let printOrigin = CGPoint(x: 6, y: 6)
    /// The tag beside a print: its width, its leading edge, how far it rides up the print, and its highest top.
    static let assembledTagWidth: CGFloat = 52
    static let assembledTagX: CGFloat = 43
    static let tagOverlap: CGFloat = 16
    static let tagHighest: CGFloat = 30

    /// The print's and the tag's tilts in the assembly, in degrees (leading-to-trailing; mirrored for RTL).
    static let printTilt: Double = -1.5
    static let tagTilt: Double = 4

    // MARK: - The tag, in tag units

    /// The shoulders: cut from 25 % and 75 % of the width at the top to 11 % of the height at the sides.
    static let shoulderInset: CGFloat = 0.25
    static let shoulderDrop: CGFloat = 0.11
    /// The eyelet's centre from the tag's top, the reinforcing ring's and the eyelet's diameters.
    static let eyeletTop: CGFloat = 10
    static let ring: CGFloat = 17
    static let eyelet: CGFloat = 9
    /// The stone: its width, its tallest (so it ends above the words) and its top.
    static let stoneWidth: CGFloat = 44
    static let stoneHeight: CGFloat = 44
    static let stoneTop: CGFloat = 20
    /// The text block: its top, its sides and its foot.
    static let textTop: CGFloat = 68
    static let textLeading: CGFloat = 8.5
    static let textTrailing: CGFloat = 7.4
    static let textBottom: CGFloat = 6.8
    /// Type, in tag units.
    static let stamp: CGFloat = 4.9
    static let title: CGFloat = 13
    static let names: CGFloat = 4.8
    static let namesTracking: CGFloat = 0.13
    static let mark: CGFloat = 6
    static let excerpt: CGFloat = 6.8
    static let emotion: CGFloat = 4.8
    static let emotionTracking: CGFloat = 0.3
    /// The date stamp's tilt, in degrees.
    static let stampTilt: Double = -2.2
    /// The string's thickness, and its twist's dash and gap.
    static let string: CGFloat = 1.5
    static let twist: CGFloat = 0.7
    static let twistGap: CGFloat = 1.3
    /// Every model names a fixed count, so the Path and the opened page agree.
    static let namedInFull = 3

    // MARK: - Layout

    /// The assembly for a photo of ratio `ratio` (clamped to 0.5…2), or for no photo when nil.
    static func layout(ratio: CGFloat?) -> Layout {
        guard let ratio else {
            let tag = CGRect(x: (100 - loneTagWidth) / 2, y: loopRise * loneTagWidth / 100,
                             width: loneTagWidth, height: loneTagWidth * tagShape)
            return Layout(size: CGSize(width: 100, height: tag.maxY), print: nil, tag: tag, loop: true)
        }
        let r = ObjectSizes.clampedRatio(ratio)
        let photo = r >= photoBox.width / photoBox.height
            ? CGSize(width: photoBox.width, height: photoBox.width / r)
            : CGSize(width: photoBox.height * r, height: photoBox.height)
        let print = CGRect(x: printOrigin.x, y: printOrigin.y,
                           width: photo.width + 2 * border, height: photo.height + 2 * border)
        let tag = CGRect(x: assembledTagX, y: max(print.maxY - tagOverlap, tagHighest),
                         width: assembledTagWidth, height: assembledTagWidth * tagShape)
        return Layout(size: CGSize(width: 100, height: tag.maxY), print: print, tag: tag, loop: false)
    }

    /// Width over height: a lone tag for no photo, the assembly at the (clamped) ratio otherwise; a
    /// photo still probing is the pending square.
    static func aspect(ratio: CGFloat?, hasPhoto: Bool) -> CGFloat {
        let size = layout(ratio: hasPhoto ? ObjectSizes.clampedRatio(ratio) : nil).size
        return size.width / size.height
    }

    /// The eyelet's centre in object units, the tag's tilt applied (`tilt` in degrees, about the tag's centre).
    static func eyeletCentre(_ layout: Layout, tilt: Double) -> CGPoint {
        let tag = layout.tag
        let t = tag.width / 100
        let local = CGPoint(x: tag.midX, y: tag.minY + eyeletTop * t)
        return rotate(local, about: CGPoint(x: tag.midX, y: tag.midY), degrees: tilt)
    }

    /// How far the tilted print's and tag's corners pass the upright frame,
    /// in object units, either way round (left to right and mirrored, so
    /// leading and trailing are equal); zero where they stay inside. The
    /// raster's room takes it.
    static func overhang(_ layout: Layout) -> EdgeInsets {
        var top: CGFloat = 0, side: CGFloat = 0, bottom: CGFloat = 0
        for (placed, sign) in [(layout, 1.0), (layout.mirrored, -1.0)] {
            var tilted = [(placed.tag, placed.print == nil ? 0 : sign * tagTilt)]
            if let print = placed.print { tilted.append((print, sign * printTilt)) }
            for (rect, tilt) in tilted {
                for corner in corners(rect) {
                    let turned = rotate(corner, about: CGPoint(x: rect.midX, y: rect.midY), degrees: tilt)
                    top = max(top, -turned.y)
                    bottom = max(bottom, turned.y - layout.size.height)
                    side = max(side, -turned.x, turned.x - layout.size.width)
                }
            }
        }
        return EdgeInsets(top: top, leading: side, bottom: bottom, trailing: side)
    }

    /// The four corners of `rect`.
    static func corners(_ rect: CGRect) -> [CGPoint] {
        [CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
         CGPoint(x: rect.maxX, y: rect.maxY), CGPoint(x: rect.minX, y: rect.maxY)]
    }

    /// `point` turned by `degrees` (clockwise on screen, as `rotationEffect`) about `centre`.
    static func rotate(_ point: CGPoint, about centre: CGPoint, degrees: Double) -> CGPoint {
        guard degrees != 0 else { return point }
        let angle = CGFloat(degrees) * .pi / 180
        let dx = point.x - centre.x, dy = point.y - centre.y
        return CGPoint(x: centre.x + dx * cos(angle) - dy * sin(angle),
                       y: centre.y + dx * sin(angle) + dy * cos(angle))
    }
}
