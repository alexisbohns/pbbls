/// The people of a band, side by side: `rowOf` in `packages/cloth/src/row.ts`, copied so that the places
/// are there on the first frame, before the engine's script is open. Change it there first: the tests hold
/// this to the package's answers.
struct ClothRow: Equatable {
    let width: Double
    let centres: [Double]
    let scrolls: Bool

    /// A person takes their name's width, or their drawing and this much room if that is wider.
    private static let besideDrawing = 14.0
    /// How far inside a person the screen's edge must fall for them to read as cut.
    private static let cut = 8.0
    private static let widestExtraGap = 24

    /// A row that fits is centred in the viewport. One that does not starts at the first person, and its gaps
    /// may widen so that the viewport's edge cuts someone. `widths` are the names' own, `end` the room at
    /// each end.
    static func of(widths: [Double], side: Double, gap: Double, end: Double, viewport: Double) -> ClothRow {
        guard !widths.isEmpty else { return ClothRow(width: viewport, centres: [], scrolls: false) }
        let slots = widths.map { max($0, side + besideDrawing) }

        func spaced(_ between: Double) -> (width: Double, centres: [Double]) {
            var left = end
            let centres = slots.map { slot in
                let centre = left + slot / 2
                left += slot + between
                return centre
            }
            return (left - between + end, centres)
        }

        let packed = spaced(gap)
        if packed.width <= viewport {
            let shift = (viewport - packed.width) / 2
            return ClothRow(width: viewport, centres: packed.centres.map { $0 + shift }, scrolls: false)
        }
        for extra in 0...widestExtraGap {
            let widened = spaced(gap + Double(extra))
            if zip(widened.centres, slots).contains(where: { abs(viewport - $0) <= $1 / 2 - cut }) {
                return ClothRow(width: widened.width, centres: widened.centres, scrolls: true)
            }
        }
        return ClothRow(width: packed.width, centres: packed.centres, scrolls: true)
    }
}
