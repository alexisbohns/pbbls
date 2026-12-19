import Foundation
import Testing
@testable import Pebbles

/// #1146 D7: the scene keeps {momentId, printingFor}; a restore decodes
/// tolerantly, and a value it cannot read is no card, not a crash. A face saved
/// by a build that still turned the card is ignored: the page reopens at rest.
@Suite("HeldCardSnapshot")
struct HeldCardSnapshotTests {
    private let id = UUID(uuidString: "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b") ?? UUID()

    @Test("a snapshot round-trips through the scene's data")
    func roundTrip() throws {
        let snapshot = HeldCardSnapshot(momentId: id, printingFor: id)
        let data = try #require(snapshot.encoded)
        #expect(HeldCardSnapshot.decoded(from: data) == snapshot)
    }

    @Test("a missing print is none")
    func tolerant() throws {
        let data = Data(#"{"momentId": "0B7C3F5E-2D41-4A8E-9F6B-1C2D3E4F5A6B"}"#.utf8)
        let snapshot = try #require(HeldCardSnapshot.decoded(from: data))
        #expect(snapshot.printingFor == nil)
        #expect(snapshot.momentId == id)
    }

    @Test("a card saved on its verso by an earlier build restores at rest, its face forgotten")
    func legacyFaceIsIgnored() throws {
        let data = Data(#"{"momentId":"0B7C3F5E-2D41-4A8E-9F6B-1C2D3E4F5A01","face":"verso"}"#.utf8)
        let snapshot = try #require(HeldCardSnapshot.decoded(from: data))
        #expect(snapshot.printingFor == nil)
        #expect(String(decoding: try #require(snapshot.encoded), as: UTF8.self).contains("face") == false)
    }

    @Test("data that is not a snapshot is no card")
    func garbage() {
        #expect(HeldCardSnapshot.decoded(from: Data("{}".utf8)) == nil)
        #expect(HeldCardSnapshot.decoded(from: Data("not json".utf8)) == nil)
    }

    @Test("a request is identified by its moment")
    func requestIdentity() {
        let request = HeldCardRequest(momentId: id, origin: .path)
        #expect(request.id == id)
        #expect(request.seed == nil && request.soulOrder.isEmpty)
    }
}
