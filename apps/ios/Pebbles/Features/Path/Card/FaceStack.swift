import SwiftUI

/// Both faces at one width, the panel as tall as the face in front (#1146 D5):
/// the recto hugs its own height, as the Path's card hugs its face, and the
/// verso is as tall as the taller of the two (flexible, its stone centred in the
/// height it is given). Each face is measured at the width with a free height
/// and placed once, at its own constant height, so turning never reflows a
/// face; only the panel's height moves, as a function of the committed `face`
/// and the turn's `progress` (`TurnGeometry.versoShare`).
///
/// The animatable data is the progress itself (a `Layout` is `Animatable`), so
/// the layout reads the same interpolated value as `CardTurnEffect` and
/// `CardFaceVisibility`, whatever drives it: the spring, a drag, a settle. The
/// committed face is a plain property: `settled()` changes it together with a
/// progress of 0 in one transaction without animation, and the height is the
/// same on both sides of that commit. Under Reduce Motion the card passes a
/// progress that is 0 on the recto and 1 on the verso with the face held on the
/// recto, so the 0.15 s crossfade transaction animates the height. Neither face
/// is ever removed: the hidden one is laid out at opacity 0 (Android's lesson:
/// an unplaced face loses its display list).
///
/// The first subview is the recto, the second the verso.
struct FaceStack: Layout {
    /// The committed face: the one `progress` runs from.
    var face: CardFace
    var progress: Double

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    /// The panel's height for the two faces' heights: the one the layout computes.
    func panelHeight(recto: CGFloat, verso: CGFloat) -> CGFloat {
        TurnGeometry.panelHeight(recto: recto, verso: max(recto, verso),
                                 versoShare: TurnGeometry.versoShare(face: face, progress: progress))
    }

    private func heights(width: CGFloat, subviews: Subviews) -> (recto: CGFloat, verso: CGFloat) {
        guard subviews.count == 2 else { return (0, 0) }
        let free = ProposedViewSize(width: width, height: nil)
        let recto = subviews[0].sizeThatFits(free).height
        return (recto, max(recto, subviews[1].sizeThatFits(free).height))
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 0
        let heights = heights(width: width, subviews: subviews)
        return CGSize(width: width, height: panelHeight(recto: heights.recto, verso: heights.verso))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let heights = heights(width: bounds.width, subviews: subviews)
        for (subview, height) in zip(subviews, [heights.recto, heights.verso]) {
            subview.place(at: bounds.origin, anchor: .topLeading,
                          proposal: ProposedViewSize(width: bounds.width, height: height))
        }
    }
}
