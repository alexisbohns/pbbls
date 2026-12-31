import Foundation
import Testing
@testable import Pebbles

@Suite("Who was there: the set and its write")
struct MomentPeopleTests {

    private let ana = UUID(uuidString: "0B7C3F5E-2D41-4A8E-9F6B-1C2D3E4F5A6B")!
    private let ben = UUID(uuidString: "AAAAAAAA-0000-4000-8000-000000000002")!

    @Test("merging keeps the order and never doubles anyone")
    func mergedKeepsOrderWithoutDoubles() {
        #expect(MomentPeople.merged([ana], adding: [ben, ana]) == [ana, ben])
        #expect(MomentPeople.merged([], adding: [ben, ben]) == [ben])
        #expect(MomentPeople.merged([ana], adding: []) == [ana])
    }

    @Test("set_moment_souls: lowercase ids, and an empty array clears")
    func soulsParamsAreLowercasedAndEmptyClears() throws {
        func json(_ souls: [UUID]) throws -> String {
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.sortedKeys]
            let data = try encoder.encode(SetMomentSoulsParams(momentId: ana, soulIds: souls))
            return try #require(String(bytes: data, encoding: .utf8))
        }
        #expect(try json([]) == #"{"p_moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b","p_soul_ids":[]}"#)
        #expect(try json([ben]).contains(#""p_soul_ids":["aaaaaaaa-0000-4000-8000-000000000002"]"#))
    }
}
