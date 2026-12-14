import SwiftUI

/// The date row's two arrangements (`FooterArrangement`): side by side while the
/// turn takes at most half the width, else the turn under the date,
/// trailing-aligned. Both rows are at least the turn target tall.
struct FooterLayout: Layout {
    /// Stack whatever the widths: the page's date row at an accessibility type size.
    var forcesStack = false

    private struct Sizes {
        var stacked: Bool
        var left: CGSize
        var leftWidth: CGFloat
        var turn: CGSize
        var height: CGFloat
    }

    private func sizes(width: CGFloat, subviews: Subviews) -> Sizes {
        let natural = subviews[1].sizeThatFits(.unspecified)
        let turn = CGSize(width: min(natural.width, width), height: natural.height)
        let stacked = FooterArrangement.stacked(turnWidth: turn.width, available: width, accessibilitySize: forcesStack)
        let leftWidth = stacked ? width : max(0, width - turn.width - CardLayout.footerGap)
        let left = subviews[0].sizeThatFits(ProposedViewSize(width: leftWidth, height: nil))
        let turnHeight = max(turn.height, CardLayout.turnTarget)
        let height = stacked ? left.height + turnHeight : max(left.height, turnHeight)
        return Sizes(stacked: stacked, left: left, leftWidth: leftWidth, turn: turn, height: height)
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard subviews.count == 2 else { return .zero }
        let width = proposal.width ?? subviews[0].sizeThatFits(.unspecified).width
            + CardLayout.footerGap + subviews[1].sizeThatFits(.unspecified).width
        return CGSize(width: width, height: sizes(width: width, subviews: subviews).height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        guard subviews.count == 2 else { return }
        let sizes = sizes(width: bounds.width, subviews: subviews)
        let leftProposal = ProposedViewSize(width: sizes.leftWidth, height: nil)
        if sizes.stacked {
            subviews[0].place(at: bounds.origin, anchor: .topLeading, proposal: leftProposal)
            subviews[1].place(at: CGPoint(x: bounds.maxX, y: bounds.minY + sizes.left.height), anchor: .topTrailing,
                              proposal: ProposedViewSize(sizes.turn))
        } else {
            subviews[0].place(at: CGPoint(x: bounds.minX, y: bounds.midY), anchor: .leading, proposal: leftProposal)
            subviews[1].place(at: CGPoint(x: bounds.maxX, y: bounds.midY), anchor: .trailing,
                              proposal: ProposedViewSize(sizes.turn))
        }
    }
}
