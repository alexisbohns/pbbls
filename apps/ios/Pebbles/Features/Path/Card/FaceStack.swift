import SwiftUI

/// Both faces at one width, the panel as tall as the face in front (#1146 D5):
/// the recto hugs its own height, as the Path's card hugs its face, and the
/// verso is as tall as the taller of the two (flexible, its stone centred in the
/// height it is given). Each face is measured at the width with a free height
/// and placed once, at its own constant height, so turning never reflows a
/// face; only the panel's height moves, from the recto's to the verso's with
/// the turn's progress (`TurnGeometry.versoShare`), which a spring, a drag or
/// the Reduce Motion crossfade animates (a `Layout` is `Animatable`). Neither
/// face is ever removed: the hidden one is laid out at opacity 0 (Android's
/// lesson: an unplaced face loses its display list).
///
/// The first subview is the recto, the second the verso.
struct FaceStack: Layout {
    /// 0 = the recto's height, 1 = the verso's.
    var versoShare: Double

    var animatableData: Double {
        get { versoShare }
        set { versoShare = newValue }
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
        return CGSize(width: width,
                      height: TurnGeometry.panelHeight(recto: heights.recto, verso: heights.verso,
                                                       versoShare: versoShare))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let heights = heights(width: bounds.width, subviews: subviews)
        for (subview, height) in zip(subviews, [heights.recto, heights.verso]) {
            subview.place(at: bounds.origin, anchor: .topLeading,
                          proposal: ProposedViewSize(width: bounds.width, height: height))
        }
    }
}
