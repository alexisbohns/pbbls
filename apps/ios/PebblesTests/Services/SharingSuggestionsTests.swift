import Foundation
import Testing
@testable import Pebbles

@Suite("Who to suggest")
struct SharingSuggestionsTests {
    private func body(_ momentId: UUID?, limit: Int = 8) throws -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        return String(decoding: try encoder.encode(SharingSuggestionsParams(momentId: momentId, limit: limit)),
                      as: UTF8.self)
    }

    @Test("a moment not kept yet sends no id")
    func newMoment() throws {
        #expect(try body(nil) == #"{"p_limit":8}"#)
    }

    @Test("a kept moment sends its id, lowercase")
    func keptMoment() throws {
        let id = try #require(UUID(uuidString: "57D15E67-AFEF-43F7-B467-E823AA2E8084"))
        #expect(try body(id, limit: 3) == #"{"p_limit":3,"p_moment_id":"57d15e67-afef-43f7-b467-e823aa2e8084"}"#)
    }

    @Test("the answer is a list of connection ids, in the server's order")
    func answer() throws {
        let json = #"["57d15e67-afef-43f7-b467-e823aa2e8084","1a323105-71a8-4881-93c1-66f23055ff85"]"#
        #expect(try JSONDecoder().decode([UUID].self, from: Data(json.utf8)).map { $0.uuidString.lowercased() }
            == ["57d15e67-afef-43f7-b467-e823aa2e8084", "1a323105-71a8-4881-93c1-66f23055ff85"])
    }
}
