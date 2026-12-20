import Foundation

/// What opens the held card (#1146 §State model). On iPhone the card covers
/// every list that could ask again, so there is no request counter (D7).
/// `seed` is the Spine's summary, so the first frame of a flight is a card
/// (E4); `soulOrder` names people as the Spine's page does (`[]` elsewhere);
/// `origin` is the tab whose list opened it, so `MomentsRevision` can tell its
/// own changes from another tab's; `onChanged` reloads that list.
struct HeldCardRequest: Identifiable {
    let momentId: UUID
    let seed: MomentSummary?
    let soulOrder: [String]
    let origin: AppTab
    let onChanged: @MainActor () -> Void

    var id: UUID { momentId }

    init(momentId: UUID, seed: MomentSummary? = nil, soulOrder: [String] = [],
         origin: AppTab, onChanged: @escaping @MainActor () -> Void = {}) {
        self.momentId = momentId
        self.seed = seed
        self.soulOrder = soulOrder
        self.origin = origin
        self.onChanged = onChanged
    }
}

extension HeldCardRequest {
    /// A Spine press, stone or slot: the summary that seeds the first frame and
    /// the page's persons order.
    init(_ open: SpineOpen, origin: AppTab, onChanged: @escaping @MainActor () -> Void) {
        self.init(momentId: open.momentId, seed: open.summary, soulOrder: open.soulOrder, origin: origin, onChanged: onChanged)
    }
}
