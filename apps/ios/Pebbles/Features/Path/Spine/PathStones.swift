/// What readies the materials of the stones the Path loaded: each pebble at its
/// size on the Spine, told only when the set of them changed.
struct PathStones {
    let families: (MomentSummary.PebbleSummary) -> [String]
    let prepare: ([StoneInputs]) -> Void
    private var prepared: Set<StoneInputs> = []

    init(families: @escaping (MomentSummary.PebbleSummary) -> [String], prepare: @escaping ([StoneInputs]) -> Void) {
        self.families = families
        self.prepare = prepare
    }

    @MainActor
    mutating func ready(_ moments: [MomentSummary]) {
        let inputs = moments.compactMap(\.pebble).map {
            StoneInputs(pebble: $0, families: families($0), size: SpineLayout.stoneSize($0.valence.sizeGroup))
        }
        let set = Set(inputs)
        guard set != prepared else { return }
        prepared = set
        prepare(inputs)
    }
}
