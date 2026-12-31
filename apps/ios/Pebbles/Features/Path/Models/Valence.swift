import Foundation
import CoreGraphics
import os

/// A duration and a polarity together, nine in all.
/// Maps to the `pebbles.positiveness` and `pebbles.intensity` columns on save.
enum Valence: String, CaseIterable, Identifiable, Hashable {
    case lowlightSmall, lowlightMedium, lowlightLarge
    case neutralSmall, neutralMedium, neutralLarge
    case highlightSmall, highlightMedium, highlightLarge

    var id: String { rawValue }

    /// Maps to `pebbles.positiveness` (-1, 0, +1).
    var positiveness: Int {
        switch self {
        case .lowlightSmall, .lowlightMedium, .lowlightLarge:    return -1
        case .neutralSmall, .neutralMedium, .neutralLarge:       return 0
        case .highlightSmall, .highlightMedium, .highlightLarge: return 1
        }
    }

    /// Maps to `pebbles.intensity` (1, 2, 3).
    var intensity: Int {
        switch self {
        case .lowlightSmall, .neutralSmall, .highlightSmall:    return 1
        case .lowlightMedium, .neutralMedium, .highlightMedium: return 2
        case .lowlightLarge, .neutralLarge, .highlightLarge:    return 3
        }
    }

    /// High distress (positiveness -1, intensity 3): the completion screen stays
    /// quiet (no karma line, sound, haptic or achievement) and offers support.
    var quietSuccess: Bool { self == .lowlightLarge }
}

extension Valence {
    /// Rebuild a valence from the decomposed `(positiveness, intensity)` pair the
    /// wire and the local Complete draft store (M47 introduced the pair for the
    /// server drafts table, since dropped). Returns nil for any pair outside the
    /// 3×3 grid so a malformed draft leaves the picker unset rather than
    /// silently claiming a value the user never chose.
    ///
    /// Note: `Valence.resolved` wraps this for the non-optional read path,
    /// logging and falling back to `.neutralMedium` on a malformed pair.
    static func from(positiveness: Int, intensity: Int) -> Valence? {
        switch (positiveness, intensity) {
        case (-1, 1): return .lowlightSmall
        case (-1, 2): return .lowlightMedium
        case (-1, 3): return .lowlightLarge
        case (0, 1):  return .neutralSmall
        case (0, 2):  return .neutralMedium
        case (0, 3):  return .neutralLarge
        case (1, 1):  return .highlightSmall
        case (1, 2):  return .highlightMedium
        case (1, 3):  return .highlightLarge
        default:      return nil
        }
    }
}

/// Groups the nine `Valence` cases by how long the moment marked: a day, a week, a month.
enum ValenceSizeGroup: String, CaseIterable, Identifiable {
    case small, medium, large

    var id: String { rawValue }
}

/// From negative to positive.
enum ValencePolarity: String, CaseIterable {
    case lowlight, neutral, highlight
}

extension Valence {
    var sizeGroup: ValenceSizeGroup {
        switch self {
        case .lowlightSmall, .neutralSmall, .highlightSmall:    return .small
        case .lowlightMedium, .neutralMedium, .highlightMedium: return .medium
        case .lowlightLarge, .neutralLarge, .highlightLarge:    return .large
        }
    }

    var polarity: ValencePolarity {
        switch self {
        case .lowlightSmall, .lowlightMedium, .lowlightLarge:    return .lowlight
        case .neutralSmall, .neutralMedium, .neutralLarge:       return .neutral
        case .highlightSmall, .highlightMedium, .highlightLarge: return .highlight
        }
    }

    /// The size as one lowercase word: "week".
    var spanWord: LocalizedStringResource {
        switch sizeGroup {
        case .small:  return "day"
        case .medium: return "week"
        case .large:  return "month"
        }
    }
}

extension ValenceSizeGroup {
    /// Render height in the detail / edit sheets. Scales small pebbles down
    /// so a small render doesn't visually dominate a medium or large one —
    /// addresses issue #286 "small pebbles are full width, they should be a
    /// little bit smaller".
    var renderHeight: CGFloat {
        switch self {
        case .small:  return 180
        case .medium: return 220
        case .large:  return 260
        }
    }
}

extension Valence {
    /// The one case at a given cell. Total by construction: the 3×3 grid is
    /// covered, which `ValenceHelpersTests.lookupIsUnique` pins down.
    static func at(polarity: ValencePolarity, size: ValenceSizeGroup) -> Valence {
        for valence in Valence.allCases where valence.polarity == polarity && valence.sizeGroup == size {
            return valence
        }
        // Unreachable: every (polarity, size) pair has a case.
        return .neutralMedium
    }
}

extension Valence {
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "valence")

    /// `from(positiveness:intensity:)` for read paths that must render
    /// something: logs and falls back to `.neutralMedium` on a pair the DB
    /// CHECKs forbid (reachable only through decode drift).
    static func resolved(positiveness: Int, intensity: Int) -> Valence {
        if let valence = from(positiveness: positiveness, intensity: intensity) { return valence }
        logger.error(
            """
            unexpected (positiveness, intensity) pair: \
            (\(positiveness, privacy: .public), \(intensity, privacy: .public)) — neutralMedium
            """
        )
        return .neutralMedium
    }
}
