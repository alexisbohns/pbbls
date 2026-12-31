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
        shares.land(id, shares.beginReading(), seen: .onlyMe, isCheck: true)
        #expect(shares.pending(for: id)?.failure == .refused)
        shares.land(id, shares.beginReading(), seen: MomentSharing(level: .people, connectionIds: [lea]), isCheck: true)
        #expect(shares.pending(for: id) == nil)
    }

    @Test("asked for Me and found at Me: nothing is missing")
    func backAtMe() {
        let shares = PendingShares()
        shares.set(.init(sharing: .onlyMe, failure: .unchecked, names: []), for: id)
        shares.land(id, shares.beginReading(), seen: .onlyMe, isCheck: true)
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

    @Test("a read taken while a sharing may still be on its way names nobody, unless it finds what was asked")
    func readWhileUnchecked() async throws {
        let some = MomentSharing(level: .connections)
        for found in [MomentSharing.onlyMe, some, everyone] {
            let shares = PendingShares()
            shares.set(.init(sharing: everyone, failure: .unchecked, names: []), for: id)
            let read = try await shares.read(id, isCheck: false) { try seen(found) }
            #expect(shares.sharing(for: id, otherwise: read.sharing) == (found == everyone ? found : nil))
            #expect(shares.isUnchecked(id) == (found != everyone))
            _ = try await shares.read(id, isCheck: true) { try seen(found) }
            #expect(shares.sharing(for: id, otherwise: nil) == found, "asked for, it says")
        }
    }

    @Test("when the read before the pebble fails, a sharing saved is named, and one only read before is not")
    func unread() async throws {
        let shares = PendingShares()
        shares.saved(everyone, for: id)
        #expect(shares.whoSees(id, after: nil).sharing == everyone)
        let old = PendingShares()
        _ = try await old.read(id, isCheck: false) { try seen(.onlyMe) }
        let last = old.whoSees(id, after: nil)
        #expect(last.sharing == nil)
        #expect(old.sharing(for: id, since: last) == nil, "nor by the page that made the pebble")
        #expect(old.sharing(for: id, otherwise: nil) == .onlyMe, "the card that read it still says it")
        // What is learned after that is named: a save there, or a read.
        old.saved(everyone, for: id)
        #expect(old.sharing(for: id, since: last) == everyone)
    }

    @Test("a newer read that does not say who sees it clears what was known")
    func unsaid() async throws {
        let shares = PendingShares()
        shares.saved(.onlyMe, for: id)
        let read = try await shares.read(id, isCheck: false) {
            try KeepRow.make(payload("Swim"), id: id, ["audience": "circles"])
        }
        #expect(read.sharing == nil)
        #expect(shares.sharing(for: id, otherwise: .onlyMe) == nil)
        #expect(shares.whoSees(id, after: nil).sharing == nil)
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
