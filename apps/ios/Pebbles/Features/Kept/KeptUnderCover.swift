import Foundation

/// What was done under a cover that keeps moments, for whoever opened it.
struct KeptUnderCover: Equatable {
    private var hasKept = false
    private var hasPebble = false

    /// A moment was kept and none became a pebble: a pebble's own flow checks the
    /// achievements itself, and nothing kept earns none.
    var needsCheck: Bool { hasKept && !hasPebble }

    /// `id` is nil when nobody knows whether a moment is there.
    mutating func changed(_ id: UUID?) { if id != nil { hasKept = true } }

    mutating func pebbleMade() { hasPebble = true }
}
