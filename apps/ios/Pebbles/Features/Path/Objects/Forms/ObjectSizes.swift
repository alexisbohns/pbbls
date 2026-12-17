import CoreGraphics
import Foundation
import os

/// How a model that brings its own ground is sized by the hosts (#1751). The
/// model gives its aspect; the Path gives it a width by intensity, under the
/// intensity's height cap (`CardSizes.cap`); the opened page gives it the held
/// card's width. Today's card (`classic`) keeps `CardSizes`.
enum ObjectSizes {
    /// The photo ratios a model draws: a panorama or a screenshot is cropped to these.
    static let ratioRange: ClosedRange<CGFloat> = 0.5...2
    /// No object is narrower than this on the Path (unless the column is):
    /// a very tall model is given at least this width under its height cap.
    static let minPathWidth: CGFloat = 120

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "objects")

    /// The photo's ratio clamped to `ratioRange`; nil, non-finite or not
    /// positive holds the pending square (`CardSizes.pendingRatio`).
    static func clampedRatio(_ ratio: CGFloat?) -> CGFloat {
        guard let ratio, ratio.isFinite, ratio > 0 else { return CardSizes.pendingRatio }
        return min(max(ratio, ratioRange.lowerBound), ratioRange.upperBound)
    }

    /// The share of the column an object takes on the Path, by intensity.
    private static func share(_ intensity: Int) -> CGFloat {
        switch intensity {
        case ...1: 0.84
        case 2: 0.92
        default: 1
        }
    }

    /// The object's width on the Path: its intensity's share of the column,
    /// narrowed so its height stays under the intensity's cap, and not under
    /// `CardSizes.minWidth` (or the column, if narrower), except where that
    /// floor would pass the cap: a tall object at a low intensity (an aspect
    /// of 0.5 at intensity 1 would stand 360 pt under a 330 pt cap). The cap
    /// wins, so no object grows past the Path's height cap, down to
    /// `minPathWidth`: the aspect used is at least `minPathWidth / cap`. An
    /// unusable aspect (zero, negative, not finite) is a model's bug: logged
    /// once per model (`slug`), not per body pass, and drawn as the pending square.
    static func pathWidth(aspect: CGFloat, intensity: Int, column: CGFloat, slug: String = "") -> CGFloat {
        let cap = CardSizes.cap(intensity)
        var usable = aspect
        if !(aspect.isFinite && aspect > 0) {
            if firstBadAspect(slug) {
                logger.error("""
                    pathWidth: \(slug, privacy: .public) gave an unusable aspect \(Double(aspect), privacy: .public), \
                    drawn square
                    """)
            }
            usable = CardSizes.pendingRatio
        }
        let capped = cap * max(usable, minPathWidth / cap)
        let floored = max(min(share(intensity) * column, capped), min(CardSizes.minWidth, column))
        return min(floored, capped)
    }

    private static let badAspectLock = NSLock()
    private static var badAspects: Set<String> = []

    /// True the first time `slug` gives an unusable aspect in this process.
    static func firstBadAspect(_ slug: String) -> Bool {
        badAspectLock.lock()
        defer { badAspectLock.unlock() }
        return badAspects.insert(slug).inserted
    }

    /// The object's width on the opened page: the held card's.
    static func openedWidth(available: CGFloat) -> CGFloat {
        CardLayout.cardWidth(available: available)
    }
}
