import Foundation
import Testing
@testable import Pebbles

/// The sharing that did not go through, kept beside the moment.
@Suite("Sharings that did not go through")
@MainActor
struct PendingSharesTests {
    private let id = UUID(), lea = UUID(), tom = UUID()

    private func pending(_ people: [UUID], _ names: [String],
                         _ failure: PendingShares.Failure = .refused) -> PendingShares.Pending {
        .init(sharing: MomentSharing(level: .people, connectionIds: Set(people)), failure: failure, names: names)
    }

    @Test("a refused one says who cannot see it; an unchecked one says nothing of who can")
    func messages() {
        #expect(pending([lea], ["Léa"]).message == ShareWords.one("Léa").notYet)
        #expect(pending([lea, tom], ["Léa", "Tom"]).message == ShareWords.two("Léa", "Tom").notYet)
        #expect(pending([lea], ["Léa"], .unchecked).message
            == String(localized: "Your moment is kept, but we couldn't check who can see it."))
    }

    @Test("seen shared, it is forgotten; seen at Me, it may be asked again")
    func settledByARead() {
        let shares = PendingShares()
        shares.set(pending([lea], ["Léa"], .unchecked), for: id)
        shares.settle(id, seenAs: .onlyMe)
        #expect(shares.pending(for: id)?.failure == .refused)
        shares.settle(id, seenAs: MomentSharing(level: .people, connectionIds: [lea]))
        #expect(shares.pending(for: id) == nil)
    }

    @Test("asked for Me and found at Me: nothing is missing")
    func backAtMe() {
        let shares = PendingShares()
        shares.set(.init(sharing: .onlyMe, failure: .unchecked, names: []), for: id)
        shares.settle(id, seenAs: .onlyMe)
        #expect(shares.pending(for: id) == nil)
    }

    @Test("each moment has its own, and sign-out forgets them all")
    func perMoment() {
        let shares = PendingShares(), other = UUID()
        shares.set(pending([lea], ["Léa"]), for: id)
        #expect(shares.pending(for: other) == nil)
        shares.clear(other)
        #expect(shares.pending(for: id) != nil)
        shares.removeAll()
        #expect(shares.pending(for: id) == nil)
    }
}
