/// What readies the materials of the stones the Path loaded. One pebble stands for
/// each kind, so the history is not handed over, and no sign is hashed.
/// `StonePictures` remembers which kinds it has readied, across every return to the tab.
struct PathStones {
    let families: (MomentSummary.PebbleSummary) -> [String]
    let prepare: ([StoneInputs]) -> Void

    @MainActor
    func ready(_ moments: [MomentSummary]) {
        var kinds: [StoneInputs] = []
        for pebble in moments.compactMap(\.pebble) {
            let kind = StoneInputs.kind(positiveness: pebble.positiveness, intensity: pebble.intensity,
                                        families: families(pebble))
            if !kinds.contains(kind) { kinds.append(kind) }
        }
        prepare(kinds)
    }
}
