import Foundation
import Testing
@testable import Pebbles

/// `apps/web/lib/sharing/link-declines.test.ts`, on the phone.
@Suite("Declined links")
struct LinkDeclineStoreTests {
    private let owner = UUID(), soul = UUID(), peer = UUID()
    private let store: LinkDeclineStore

    init() throws {
        store = LinkDeclineStore(defaults: try #require(UserDefaults(suiteName: "link-declines-\(UUID())")))
    }

    private var key: String { LinkDeclineStore.prefix + owner.uuidString.lowercased() }

    @Test("remembers one pair, for one account")
    func onePair() {
        store.decline(soul, peer, ownerId: owner)
        #expect(store.isDeclined(soul, peer, ownerId: owner))
        #expect(!store.isDeclined(soul, UUID(), ownerId: owner))
        #expect(!store.isDeclined(UUID(), peer, ownerId: owner))
        #expect(!store.isDeclined(soul, peer, ownerId: UUID()), "another account on this phone")
    }

    @Test("adds to what is there, once, in lowercase ids")
    func once() throws {
        store.decline(soul, peer, ownerId: owner)
        store.decline(owner, peer, ownerId: owner)
        store.decline(soul, peer, ownerId: owner)
        #expect(store.isDeclined(soul, peer, ownerId: owner) && store.isDeclined(owner, peer, ownerId: owner))
        let pairs = try #require(store.defaults.stringArray(forKey: key))
        #expect(pairs.count == 2 && pairs.allSatisfy { $0 == $0.lowercased() })
    }

    @Test("an unreadable entry reads as nothing declined, and is written over")
    func unreadable() {
        store.defaults.set(["a": 1], forKey: key)
        #expect(!store.isDeclined(soul, peer, ownerId: owner))
        store.decline(soul, peer, ownerId: owner)
        #expect(store.isDeclined(soul, peer, ownerId: owner))
    }

    @Test("forgets every account's, and nothing else")
    func clearAll() {
        store.defaults.set("dark", forKey: "theme")
        store.decline(soul, peer, ownerId: owner)
        store.decline(soul, peer, ownerId: soul)
        #expect(store.isDeclined(soul, peer, ownerId: soul))
        store.clearAll()
        #expect(!store.isDeclined(soul, peer, ownerId: owner) && !store.isDeclined(soul, peer, ownerId: soul))
        #expect(store.defaults.string(forKey: "theme") == "dark")
    }
}
