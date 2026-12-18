import SwiftUI

/// One moment on the Path without the rail (#1796 D2, D4): its slot alone
/// (`SpineSlot`), no stone and no leader. An object sits straight, centred in
/// the page; an entry (a photo-less `classic`) leads at the open margin, its
/// own 22 ch measure unchanged.
///
/// - A slot press asks for the recto at once, as the rail's slot does.
/// - A press request for this moment (a contents tap) is claimed when it
///   appears and plays a nudge on the object (1 → 0.97 → 1 over the stone
///   press's length; none under Reduce Motion). It never opens (D8).
///
/// The object reports its own frame from inside the slot (`SpineCard`'s or the
/// entry's geometry), so the held card flies from and back to the object. The
/// nudge is a visual effect: it moves no layout and no reported frame.
/// VoiceOver reads the slot alone, with the moment's sentence as its label.
struct SpineObjectRow: View {
    let moment: MomentSummary
    let context: SpineFeedContext
    /// The page's slot focus, for VoiceOver's return to a slot; nil in the eager stack.
    let slotFocus: AccessibilityFocusState<UUID?>.Binding?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// Bumped by a claimed press request; the nudge plays once per bump.
    @State private var nudge = 0

    init(moment: MomentSummary, context: SpineFeedContext, slotFocus: AccessibilityFocusState<UUID?>.Binding?) {
        self.moment = moment
        self.context = context
        self.slotFocus = slotFocus
    }

    /// The shared rule (`MomentObjects.drawsObject`): an object is centred, an entry leads.
    private var isObject: Bool { MomentObjects.drawsObject(moment) }

    var body: some View {
        SpineSlot(moment: moment, context: context, slotFocus: slotFocus, onPress: pressSlot)
            .keyframeAnimator(initialValue: 1.0, trigger: nudge) { content, scale in
                content.visualEffect { effect, _ in effect.scaleEffect(scale) }
            } keyframes: { _ in
                let total = StoneMotion.total(still: false)
                CubicKeyframe(0.97, duration: total * 0.3)
                CubicKeyframe(1, duration: total * 0.7)
            }
            .padding(.horizontal, SpineLayout.Open.margin)
            .frame(maxWidth: .infinity, alignment: isObject ? .top : .topLeading)
            .task(id: context.pressRequests.pending) { claim() }
    }

    private func pressSlot() {
        context.onOpen(moment, .recto)
    }

    /// A contents tap's press (D4, D8): played as a nudge, never opened, and only by the claim that wins.
    private func claim() {
        guard let request = context.pressRequests.pending, request.momentId == moment.id,
              context.pressRequests.claim(request) else { return }
        guard !reduceMotion else { return }
        nudge += 1
    }
}
