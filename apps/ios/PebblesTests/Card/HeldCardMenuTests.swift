import Foundation
import Testing
@testable import Pebbles

/// #1146 D3: the ⋮ holds Who can see it, Edit moment, Edit pebble and Change card (pebbles
/// only), then Delete in the error colour, through stack A2's shared menu.
@Suite("HeldCardMenu")
@MainActor
struct HeldCardMenuTests {
    final class Calls: @unchecked Sendable { var names: [String] = [] }

    private func english(_ item: PebblesMenuItem) -> String {
        var copy = item.title
        copy.locale = Locale(identifier: "en")
        return String(localized: copy)
    }

    @Test("a pebble's menu: who can see it, the edits, change card, an orange delete last")
    func pebble() {
        let calls = Calls()
        let items = HeldCardMenu.items(hasPebble: true, shareURL: nil, share: { _ in }, whoCanSee: {},
                                       editMoment: { calls.names.append("moment") },
                                       editPebble: { calls.names.append("pebble") },
                                       changeCard: { calls.names.append("card") },
                                       delete: { calls.names.append("delete") })
        #expect(items.map(english) == ["Who can see it", "Edit moment", "Edit pebble", "Change card", "Delete"])
        #expect(items.map(\.isDestructive) == [false, false, false, false, true])
        items.forEach { $0.action() }
        #expect(calls.names == ["moment", "pebble", "card", "delete"])
    }

    @Test("a bare moment's menu: who can see it, edit moment and delete")
    func bare() {
        let items = HeldCardMenu.items(hasPebble: false, shareURL: nil, share: { _ in }, whoCanSee: {},
                                       editMoment: {}, editPebble: {},
                                       changeCard: {}, delete: {})
        #expect(items.map(english) == ["Who can see it", "Edit moment", "Delete"])
    }

    @Test("a public pebble's menu opens with Share, which hands its link to the page")
    func publicPebbleSharesFirst() throws {
        let link = try #require(URL(string: "https://pbbls.app/p/x"))
        let calls = Calls()
        var shared: [URL] = []
        let items = HeldCardMenu.items(hasPebble: true, shareURL: link, share: { shared.append($0) }, whoCanSee: {},
                                       editMoment: { calls.names.append("moment") }, editPebble: {},
                                       changeCard: {}, delete: {})
        #expect(items.map(english) == ["Share", "Who can see it", "Edit moment", "Edit pebble", "Change card", "Delete"])
        #expect(items.map(\.isDestructive) == [false, false, false, false, false, true])
        items.first?.action()
        #expect(shared == [link])
        #expect(calls.names.isEmpty)
    }

    @Test("a private pebble's menu has no Share")
    func privatePebbleHasNoShare() {
        let items = HeldCardMenu.items(hasPebble: true, shareURL: nil, share: { _ in }, whoCanSee: {}, editMoment: {},
                                       editPebble: {}, changeCard: {}, delete: {})
        #expect(!items.map(english).contains("Share"))
    }
}
