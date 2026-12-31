import Foundation
import Testing
@testable import Pebbles

/// The sharing that did not go through, kept beside the moment.
@Suite("Sharings that did not go through")
@MainActor
struct PendingSharesTests: KeepFixtures {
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
        shares.saved(.onlyMe, for: other)
        #expect(shares.pending(for: id) != nil)
        shares.removeAll()
        #expect(shares.pending(for: id) == nil)
    }

    // MARK: What may be said of who sees it

    private struct Failure: Error {}
    private let everyone = MomentSharing(level: .public)

    private func seen(_ sharing: MomentSharing) throws -> MomentDetail {
        try KeepRow.make(payload("Swim"), id: id, [
            "audience": sharing.level.rawValue, "photos_shared": sharing.photosShared,
            "audience_connection_ids": sharing.connectionIds.map(\.uuidString)
        ])
    }

    @Test("a read taken while a sharing may still be on its way names nobody, whatever it finds")
    func readWhileUnchecked() async throws {
        for found in [MomentSharing.onlyMe, everyone] {
            let shares = PendingShares()
            shares.set(.init(sharing: everyone, failure: .unchecked, names: []), for: id)
            let read = try await shares.read(id, isCheck: false) { try seen(found) }
            #expect(shares.sharing(for: id, otherwise: read.sharing) == nil)
            #expect(shares.pending(for: id)?.failure == .unchecked)
            _ = try await shares.read(id, isCheck: true) { try seen(found) }
            #expect(shares.sharing(for: id, otherwise: nil) == found, "asked for, it says")
        }
    }

    @Test("a sharing known to be saved stands when the read before the pebble fails")
    func savedThenUnread() async throws {
        let shares = PendingShares()
        shares.saved(everyone, for: id)
        _ = try? await shares.read(id, isCheck: false) { throw Failure() }
        #expect(shares.sharing(for: id, otherwise: nil) == everyone)
    }

    @Test("a read begun before a save, or before a lost answer, says nothing of it")
    func readBegunBefore() async throws {
        let shares = PendingShares()
        let read = try await shares.read(id, isCheck: true) {
            shares.saved(everyone, for: id)
            return try seen(.onlyMe)
        }
        #expect(shares.sharing(for: id, otherwise: read.sharing) == everyone)
        _ = try await shares.read(id, isCheck: true) {
            shares.set(.init(sharing: .onlyMe, failure: .unchecked, names: []), for: id)
            return try seen(everyone)
        }
        #expect(shares.sharing(for: id, otherwise: everyone) == nil)
    }

    @Test("of two reads, the one begun later says who sees it")
    func laterReadWins() async throws {
        let shares = PendingShares()
        _ = try await shares.read(id, isCheck: true) {
            _ = try await shares.read(id, isCheck: true) { try seen(everyone) }
            return try seen(.onlyMe)
        }
        #expect(shares.sharing(for: id, otherwise: nil) == everyone)
    }

    @Test("a refused one is at Me; sign-out forgets who saw what, a read on its way included")
    func forgotten() async throws {
        let shares = PendingShares()
        shares.set(pending([lea], ["Léa"]), for: id)
        #expect(shares.sharing(for: id, otherwise: everyone) == .onlyMe)
        _ = try await shares.read(id, isCheck: true) {
            shares.removeAll()
            return try seen(.onlyMe)
        }
        #expect(shares.sharing(for: id, otherwise: nil) == nil)
    }
}
